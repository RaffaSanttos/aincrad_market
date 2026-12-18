package io.github.raffasanttos.aincradmarket.progression;

import io.github.raffasanttos.aincradmarket.Config;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.Tags;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingDeathEvent;

import java.util.List;

/** XP de LV por abate: proporcional à vida e à armadura do mob, com bônus para elites, bosses e First Clear. */
public final class KillXp {
    private KillXp() {}

    public enum Kind { PASSIVE, ENEMY, ELITE, BOSS }

    public static void onDeath(LivingDeathEvent event) {
        if (!Leveling.enabled()) return;
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || victim instanceof Player) return;
        ServerPlayer killer = killer(victim, event.getSource().getEntity());
        if (killer == null) return;

        Kind kind = kind(victim);
        long xp = xpFor(victim, kind);
        if (kind == Kind.BOSS) {
            String id = BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType()).toString();
            if (Leveling.markFirstClear(killer, id)) {
                long bonus = Math.round(Leveling.xpForNext(Leveling.entry(killer).level) * Config.FIRST_CLEAR_LEVELS.get());
                if (bonus > 0 && killer.connection != null) {
                    killer.sendSystemMessage(Component.literal("FIRST CLEAR! ").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
                            .append(victim.getDisplayName().copy().withStyle(ChatFormatting.WHITE)));
                }
                xp += bonus;
            }
        }
        io.github.raffasanttos.aincradmarket.progression.skills.TreeXp.onKill(killer, victim, event.getSource().getDirectEntity(), kind);
        if (xp <= 0) return;
        long own = io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects.onKill(killer, victim, xp);
        Leveling.addXp(killer, own);
        sharePartyXp(killer, xp);
    }

    /** Quem leva o crédito: o jogador que matou, o dono do pet/companheiro, ou o último jogador que bateu. */
    static ServerPlayer killer(LivingEntity victim, Entity source) {
        ServerPlayer p = asRealPlayer(source);
        if (p == null) p = Companions.owner(source); // pet, guerreiro do Epic Vanguard, aldeão do MCA
        if (p == null) p = asRealPlayer(victim.getKillCredit());
        return p;
    }

    private static ServerPlayer asRealPlayer(Entity e) {
        return e instanceof ServerPlayer sp && !(e instanceof FakePlayer) ? sp : null;
    }

    private static void sharePartyXp(ServerPlayer killer, long xp) {
        double radius = Config.PARTY_RADIUS.get();
        long share = Math.round(xp * Config.PARTY_SHARE.get());
        if (radius <= 0 || share <= 0) return;
        for (ServerPlayer other : killer.serverLevel().players()) {
            if (other != killer && !other.isSpectator() && other.distanceToSqr(killer) <= radius * radius) {
                Leveling.addXp(other, share);
            }
        }
    }

    public static Kind kind(LivingEntity e) {
        if (isBoss(e.getType())) return Kind.BOSS;
        if (!(e instanceof Enemy)) return Kind.PASSIVE;
        return e.getMaxHealth() >= Config.ELITE_HEALTH.get() ? Kind.ELITE : Kind.ENEMY;
    }

    public static long xpFor(LivingEntity e, Kind kind) {
        double base = (e.getMaxHealth() + 2.0 * e.getAttributeValue(Attributes.ARMOR)) * Config.KILL_MULTIPLIER.get();
        double mult = switch (kind) {
            case PASSIVE -> Config.PASSIVE_MULTIPLIER.get();
            case ENEMY -> 1.0;
            case ELITE -> Config.ELITE_MULTIPLIER.get();
            case BOSS -> Config.BOSS_MULTIPLIER.get();
        };
        return Math.max(0L, Math.round(base * mult));
    }

    public static boolean isBoss(EntityType<?> type) {
        if (type.is(Tags.EntityTypes.BOSSES)) return true;
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        return matches(id.toString(), Config.BOSSES.get());
    }

    /** "mod:id" exato, ou com * no fim ("slu:boss_*", "mod:*"). */
    static boolean matches(String id, List<? extends String> patterns) {
        for (String pat : patterns) {
            if (pat.endsWith("*") ? id.startsWith(pat.substring(0, pat.length() - 1)) : id.equals(pat)) return true;
        }
        return false;
    }
}
