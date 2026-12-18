package io.github.raffasanttos.aincradmarket.progression;

import io.github.raffasanttos.aincradmarket.progression.skills.SkillTrees;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.util.FakePlayer;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Companheiros do jogador: o que eles fazem conta para o dono, como se ele tivesse feito.
 * São companheiros: pets domados (lobo, gato...), os guerreiros do Epic Vanguard e os aldeões do MCA
 * que estão seguindo o jogador ou fazendo um trabalho que ele mandou. Os mods de fora são lidos por
 * reflexão, então o Market funciona sem eles.
 */
public final class Companions {
    private Companions() {}

    private static final String VANGUARD = "io.github.raffasanttos.epicvanguard.entity.WarriorCompanionEntity";
    private static final String[] MCA = {"forge.net.mca", "net.mca"};

    /** Por classe: como achar o dono (ou {@link #NONE} se a classe não é de companheiro). */
    private static final Map<Class<?>, Kind> kinds = new ConcurrentHashMap<>();

    private enum Kind { NONE, VANGUARD, MCA }

    /** O jogador dono do companheiro {@code e}, ou null se não for companheiro de ninguém online. */
    public static ServerPlayer owner(Entity e) {
        if (e == null || e instanceof Player) return null;
        if (e instanceof OwnableEntity own) return real(own.getOwner());
        try {
            return switch (kinds.computeIfAbsent(e.getClass(), Companions::kindOf)) {
                case VANGUARD -> real((Entity) Reflect.vanguardOwner.invoke(e));
                case MCA -> mcaOwner((Mob) e);
                case NONE -> null;
            };
        } catch (Throwable t) {
            return null;
        }
    }

    private static Kind kindOf(Class<?> c) {
        for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) {
            String n = k.getName();
            if (n.equals(VANGUARD) && Reflect.vanguard(k)) return Kind.VANGUARD;
            for (String pkg : MCA)
                if (n.equals(pkg + ".entity.VillagerEntityMCA") && Reflect.mca(k, pkg)) return Kind.MCA;
        }
        return Kind.NONE;
    }

    /** Aldeão do MCA: o jogador que ele segue, ou quem mandou o trabalho (cortar, colher, caçar...). */
    private static ServerPlayer mcaOwner(Mob villager) throws Exception {
        Object brain = Reflect.mcaBrain.invoke(villager);
        if ("FOLLOW".equals(String.valueOf(Reflect.mcaMoveState.invoke(brain)))) {
            ServerPlayer followed = mcaFollowed(villager);
            if (followed != null) return followed;
        }
        Object job = Reflect.mcaJob.invoke(brain);
        if (job != null && !"NONE".equals(String.valueOf(job))) {
            Optional<?> assigner = (Optional<?>) Reflect.mcaJobAssigner.invoke(brain);
            if (assigner.isPresent()) return real((Entity) assigner.get());
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static ServerPlayer mcaFollowed(Mob villager) {
        if (Reflect.mcaFollowing != null) {
            try {
                Optional<?> m = villager.getBrain().getMemory((MemoryModuleType<Object>) Reflect.mcaFollowing);
                if (m.isPresent() && m.get() instanceof Entity p) return real(p);
            } catch (Throwable ignored) {
                // memória não registrada nesta versão: cai no jogador mais perto
            }
        }
        Player near = villager.level().getNearestPlayer(villager, 24);
        return real(near);
    }

    private static ServerPlayer real(Entity e) {
        return e instanceof ServerPlayer sp && !(e instanceof FakePlayer) && sp.isAlive() ? sp : null;
    }

    // ---------------------------------------------------------------- Andarilho

    /** Última posição de cada companheiro (some sozinha quando a entidade some). */
    private static final Map<Entity, double[]> lastPos = new java.util.WeakHashMap<>();
    private static final Map<UUID, Double> walked = new HashMap<>();

    /**
     * A cada segundo, por jogador: quanto o companheiro que mais andou andou a pé. Isso entra no Andarilho do
     * dono, além do que ele mesmo andou (só o que mais andou, para dez lobos não valerem dez vezes).
     */
    public static void walk(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        double best = 0;
        for (Entity e : level.getEntities(p, p.getBoundingBox().inflate(48), e -> e instanceof LivingEntity && owner(e) == p)) {
            double[] last = lastPos.get(e);
            double[] now = {e.getX(), e.getZ()};
            lastPos.put(e, now);
            if (last == null || e.isPassenger() || !e.onGround()) continue;
            double d = Math.hypot(now[0] - last[0], now[1] - last[1]);
            if (d <= 40) best = Math.max(best, d); // mais que isso é teleporte
        }
        if (best <= 0) return;
        double total = walked.getOrDefault(p.getUUID(), 0.0) + best;
        int xp = (int) (total / 8.0);
        walked.put(p.getUUID(), total - xp * 8.0);
        if (xp > 0) SkillTrees.addXp(p, SkillTrees.WANDERER, xp);
    }

    public static void forget(UUID player) {
        walked.remove(player);
    }

    /** Reflexão dos mods de fora, resolvida uma vez. */
    private static final class Reflect {
        static Method vanguardOwner;
        static Method mcaBrain, mcaMoveState, mcaJob, mcaJobAssigner;
        static Object mcaFollowing;

        static synchronized boolean vanguard(Class<?> c) {
            try {
                if (vanguardOwner == null) vanguardOwner = c.getMethod("getOwner");
                return true;
            } catch (Throwable t) {
                return false;
            }
        }

        static synchronized boolean mca(Class<?> c, String pkg) {
            try {
                if (mcaBrain == null) {
                    Method brain = c.getMethod("getVillagerBrain");
                    Class<?> b = brain.getReturnType();
                    mcaMoveState = b.getMethod("getMoveState");
                    mcaJob = b.getMethod("getCurrentJob");
                    mcaJobAssigner = b.getMethod("getJobAssigner");
                    try {
                        Object ref = Class.forName(pkg + ".entity.ai.MemoryModuleTypeMCA").getField("PLAYER_FOLLOWING").get(null);
                        mcaFollowing = ref.getClass().getMethod("get").invoke(ref);
                    } catch (Throwable ignored) {
                        mcaFollowing = null;
                    }
                    mcaBrain = brain;
                }
                return true;
            } catch (Throwable t) {
                return false;
            }
        }
    }
}
