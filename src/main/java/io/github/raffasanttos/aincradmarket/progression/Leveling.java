package io.github.raffasanttos.aincradmarket.progression;

import io.github.raffasanttos.aincradmarket.Config;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerXpEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * Regras do LV: curva de XP, ganho de XP e níveis, pontos por nível, migração do XP vanilla.
 * Todo método que muda algo sincroniza com o cliente.
 */
public final class Leveling {
    /** Teto só técnico, inalcançável na prática (a curva cresce sem parar). */
    public static final int MAX_LEVEL = Integer.MAX_VALUE - 1;

    private Leveling() {}

    public static boolean enabled() {
        return Config.PROGRESSION.get();
    }

    /** XP para passar do nível {@code level} para o próximo. */
    public static long xpForNext(int level) {
        double v = Config.XP_BASE.get() * Math.pow(Math.max(1, level), Config.XP_EXPONENT.get());
        if (!(v < Long.MAX_VALUE / 4.0)) return Long.MAX_VALUE / 4;
        return Math.max(1L, Math.round(v));
    }

    public static ProgressionData.Entry entry(ServerPlayer p) {
        return ProgressionData.get(p.server).entry(p.getUUID());
    }

    /** O nível que vale para o resto do mod (trava do mercado etc.). Com o sistema desligado, é o XP vanilla. */
    public static int level(ServerPlayer p) {
        return enabled() ? entry(p).level : p.experienceLevel;
    }

    /** Soma XP e sobe quantos níveis couberem. Devolve quantos níveis subiu. */
    /** Resto fracionário do XP vanilla convertido, por jogador (multiplicadores quebrados não perdem XP). */
    private static final java.util.Map<java.util.UUID, Double> vanillaRest = new java.util.HashMap<>();

    /** Todo XP vanilla que o jogador ganha (orbes, comandos, habilidades) também soma ao LV. */
    public static void onVanillaXp(PlayerXpEvent.XpChange event) {
        if (event.isCanceled() || event.getAmount() <= 0 || !enabled()) return;
        if (!(event.getEntity() instanceof ServerPlayer p) || p instanceof FakePlayer) return;
        double mult = Config.VANILLA_XP_MULTIPLIER.get();
        if (mult <= 0) return;
        double total = event.getAmount() * mult + vanillaRest.getOrDefault(p.getUUID(), 0.0);
        long whole = (long) Math.floor(total);
        vanillaRest.put(p.getUUID(), total - whole);
        if (whole > 0) addXp(p, whole);
    }

    public static int addXp(ServerPlayer p, long amount) {
        if (amount <= 0) return 0;
        ProgressionData data = ProgressionData.get(p.server);
        ProgressionData.Entry e = data.entry(p.getUUID());
        int before = e.level;
        e.xp = e.xp > Long.MAX_VALUE - amount ? Long.MAX_VALUE : e.xp + amount;
        while (e.level < MAX_LEVEL && e.xp >= xpForNext(e.level)) {
            e.xp -= xpForNext(e.level);
            e.level++;
            grantLevelPoints(e, 1);
        }
        if (e.level >= MAX_LEVEL) e.xp = 0;
        data.setDirty();
        ProgressionNetwork.XpGain.send(p, "LV", amount, true, e.xp, xpForNext(e.level));
        int gained = e.level - before;
        if (gained > 0) announce(p, before, e.level);
        sync(p);
        return gained;
    }

    /**
     * Muda o nível direto (comando). Os pontos acompanham a diferença: subir dá pontos,
     * descer tira dos pontos livres (sem ficar negativo). O XP dentro do nível zera.
     */
    public static void setLevel(ServerPlayer p, int level) {
        ProgressionData data = ProgressionData.get(p.server);
        ProgressionData.Entry e = data.entry(p.getUUID());
        int target = Math.max(1, Math.min(MAX_LEVEL, level));
        grantLevelPoints(e, (long) target - e.level);
        e.level = target;
        e.xp = 0;
        data.setDirty();
        sync(p);
    }

    public static void addLevels(ServerPlayer p, int levels) {
        setLevel(p, (int) Math.max(1, Math.min(MAX_LEVEL, (long) entry(p).level + levels)));
    }

    private static void grantLevelPoints(ProgressionData.Entry e, long levels) {
        e.attributePoints = Math.max(0, e.attributePoints + levels * Config.ATTRIBUTE_POINTS_PER_LEVEL.get());
        e.skillPoints = Math.max(0, e.skillPoints + levels * Config.SKILL_POINTS_PER_LEVEL.get());
    }

    public static void setAttributePoints(ServerPlayer p, long points) {
        ProgressionData data = ProgressionData.get(p.server);
        data.entry(p.getUUID()).attributePoints = Math.max(0, points);
        data.setDirty();
        sync(p);
    }

    public static void setSkillPoints(ServerPlayer p, long points) {
        ProgressionData data = ProgressionData.get(p.server);
        data.entry(p.getUUID()).skillPoints = Math.max(0, points);
        data.setDirty();
        sync(p);
    }

    /** Zera tudo: LV 1, sem XP, sem pontos, sem First Clears. Não reimporta do XP vanilla sozinho. */
    public static void wipe(ServerPlayer p) {
        ProgressionData.get(p.server).wipe(p.getUUID());
        Attributes.apply(p);
        sync(p);
    }

    /**
     * Importa o LV do XP vanilla: LV = nível de XP (mínimo 1), com os pontos de todos os níveis acima do 1.
     * O XP vanilla não é gasto. Refazer apaga o progresso atual do LV.
     */
    public static void migrate(ServerPlayer p) {
        ProgressionData data = ProgressionData.get(p.server);
        data.wipe(p.getUUID());
        ProgressionData.Entry e = data.entry(p.getUUID());
        e.migrated = true;
        e.level = Math.max(1, p.experienceLevel);
        grantLevelPoints(e, e.level - 1L);
        data.setDirty();
        Attributes.apply(p);
        sync(p);
    }

    /** No login: importa uma vez (se ligado) e manda o estado ao cliente. */
    public static void onLogin(ServerPlayer p) {
        if (enabled()) {
            ProgressionData data = ProgressionData.get(p.server);
            ProgressionData.Entry e = data.entry(p.getUUID());
            if (!e.migrated) {
                if (Config.MIGRATE_VANILLA.get()) {
                    migrate(p);
                } else {
                    e.migrated = true;
                    data.setDirty();
                }
            }
        }
        Attributes.apply(p);
        sync(p);
    }

    /** Marca o First Clear deste boss. Devolve true só na primeira vez. */
    public static boolean markFirstClear(ServerPlayer p, String bossId) {
        ProgressionData data = ProgressionData.get(p.server);
        boolean first = data.entry(p.getUUID()).firstClears.add(bossId);
        if (first) data.setDirty();
        return first;
    }

    private static void announce(ServerPlayer p, int from, int to) {
        if (p.connection == null) return;
        p.sendSystemMessage(Component.literal("LV UP! ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                .append(Component.literal("LV " + from + " → LV " + to).withStyle(ChatFormatting.YELLOW)));
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8F, 1.2F);
    }

    public static void sync(ServerPlayer p) {
        if (p.connection == null) return;
        ProgressionData.Entry e = entry(p);
        ProgressionNetwork.send(p, new ProgressionNetwork.Sync(enabled(), e.level, e.xp, xpForNext(e.level),
                e.attributePoints, io.github.raffasanttos.aincradmarket.progression.skills.SkillTrees.generalFree(p), e.attributes.clone(), e.disabledUnique));
        io.github.raffasanttos.aincradmarket.progression.skills.SkillTrees.sync(p);
    }
}
