package io.github.raffasanttos.aincradmarket.progression.skills;

import io.github.raffasanttos.aincradmarket.progression.Companions;
import io.github.raffasanttos.aincradmarket.progression.KillXp;
import io.github.raffasanttos.aincradmarket.progression.Leveling;
import io.github.raffasanttos.aincradmarket.progression.ProgressionData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * XP de uso (proficiência) de cada árvore, à parte do LV:
 * Espadachim mata corpo a corpo, Atirador mata à distância, Guardião recebe e bloqueia dano,
 * Andarilho anda, Artesão minera e fabrica, Explorador descobre estruturas e abre baús de loot,
 * Mercador compra e vende no mercado.
 */
public final class TreeXp {
    private static final Map<UUID, double[]> lastPos = new HashMap<>();
    private static final Map<UUID, Double> walked = new HashMap<>();

    private TreeXp() {}

    /** Chamado pelo {@link KillXp} quando um jogador leva o crédito de um abate. */
    public static void onKill(ServerPlayer killer, LivingEntity victim, Entity direct, KillXp.Kind kind) {
        int base = (int) Math.max(1, Math.round(victim.getMaxHealth() / 4.0));
        if (kind == KillXp.Kind.BOSS) base *= 5;
        else if (kind == KillXp.Kind.PASSIVE) base = 0;
        if (base <= 0) return;
        SkillTrees.addXp(killer, direct instanceof Projectile ? SkillTrees.ARCHER : SkillTrees.SWORD, base);
    }

    /** O jogador, ou o dono quando quem fez foi um companheiro dele. */
    private static ServerPlayer actor(Entity e) {
        return e instanceof ServerPlayer p ? p : Companions.owner(e);
    }

    /** Dano recebido de um atacante sobe o Guardião (também o que um companheiro recebe). */
    public static void onDamage(LivingDamageEvent event) {
        if (event.getAmount() <= 0 || !(event.getSource().getEntity() instanceof LivingEntity attacker)) return;
        ServerPlayer p = actor(event.getEntity());
        if (p != null && attacker != p) SkillTrees.addXp(p, SkillTrees.GUARD, (int) Math.ceil(event.getAmount() * 2));
    }

    /** Bloquear com escudo (ou guarda que dispare o evento) sobe o Guardião mais rápido. */
    public static void onShieldBlock(ShieldBlockEvent event) {
        ServerPlayer p = actor(event.getEntity());
        if (p != null && event.getBlockedDamage() > 0) {
            SkillTrees.addXp(p, SkillTrees.GUARD, (int) Math.ceil(event.getBlockedDamage() * 3));
        }
    }

    public static void onBreak(BlockEvent.BreakEvent event) {
        if (event.getPlayer() instanceof ServerPlayer p) breakBy(p, event.getState());
    }

    /** Um companheiro quebrou um bloco (aldeão do MCA cortando árvore ou colhendo): conta para o dono. */
    public static void onEntityBreak(Entity breaker, BlockState state) {
        if (breaker instanceof net.minecraft.world.entity.player.Player) return; // o jogador já conta pelo BreakEvent
        ServerPlayer p = Companions.owner(breaker);
        if (p != null) breakBy(p, state);
    }

    private static void breakBy(ServerPlayer p, BlockState state) {
        int xp;
        if (state.is(Tags.Blocks.ORES)) xp = 6;
        else if (state.is(BlockTags.LOGS)) xp = 2;
        else if (state.is(BlockTags.MINEABLE_WITH_PICKAXE)) xp = 1;
        else if (state.getBlock() instanceof net.minecraft.world.level.block.CropBlock crop && crop.isMaxAge(state)) xp = 1;
        else return;
        SkillTrees.addXp(p, SkillTrees.CRAFTER, xp);
    }

    public static void onCraft(PlayerEvent.ItemCraftedEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) SkillTrees.addXp(p, SkillTrees.CRAFTER, 1);
    }

    public static void onSmelt(PlayerEvent.ItemSmeltedEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) SkillTrees.addXp(p, SkillTrees.CRAFTER, 1);
    }

    /** Abrir um baú de loot ainda fechado (de estrutura ou dungeon) sobe o Explorador. */
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        BlockEntity be = p.level().getBlockEntity(event.getPos());
        if (be instanceof RandomizableContainerBlockEntity && be.saveWithoutMetadata().contains("LootTable")) {
            SkillTrees.addXp(p, SkillTrees.EXPLORER, 25);
        }
    }

    /** Andarilho pela distância a pé; Explorador por estrutura nova; e a cada 2 s, os pontos das árvores. */
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        if (p.tickCount % 20 == 0) {
            walk(p);
            Companions.walk(p); // o que os companheiros andam também sobe o Andarilho
        }
        if (p.tickCount % 100 == 0) structures(p);
        if (p.tickCount % 40 == 0 && Leveling.enabled()) SkillTrees.tick(p);
    }

    private static void walk(ServerPlayer p) {
        double[] last = lastPos.get(p.getUUID());
        double[] now = {p.getX(), p.getZ()};
        lastPos.put(p.getUUID(), now);
        if (last == null || p.isPassenger() || p.isFallFlying() || p.getAbilities().flying || !p.onGround()) return;
        double d = Math.hypot(now[0] - last[0], now[1] - last[1]);
        if (d > 40) return; // teleporte
        double total = walked.getOrDefault(p.getUUID(), 0.0) + d;
        int xp = (int) (total / 8.0);
        walked.put(p.getUUID(), total - xp * 8.0);
        if (xp > 0) SkillTrees.addXp(p, SkillTrees.WANDERER, xp);
    }

    private static void structures(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        BlockPos pos = p.blockPosition();
        var found = level.structureManager().getAllStructuresAt(pos);
        if (found.isEmpty()) return;
        ProgressionData data = ProgressionData.get(p.server);
        ProgressionData.Entry e = data.entry(p.getUUID());
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (Map.Entry<Structure, it.unimi.dsi.fastutil.longs.LongSet> s : found.entrySet()) {
            var id = registry.getKey(s.getKey());
            if (id == null) continue;
            for (long start : s.getValue()) {
                if (e.visitedStructures.add(id + "@" + start)) {
                    data.setDirty();
                    SkillTrees.addXp(p, SkillTrees.EXPLORER, 40);
                }
            }
        }
    }

    /** Compra ou venda no mercado: XP do Mercador cresce devagar com o valor. */
    public static void onTrade(ServerPlayer p, long col) {
        if (col <= 0) return;
        SkillTrees.addXp(p, SkillTrees.MERCHANT, (int) Math.min(200, Math.max(1, Math.round(Math.sqrt(col) / 2.0))));
    }

    public static void forget(UUID player) {
        lastPos.remove(player);
        walked.remove(player);
        Companions.forget(player);
    }
}
