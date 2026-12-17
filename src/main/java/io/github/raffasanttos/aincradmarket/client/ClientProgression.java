package io.github.raffasanttos.aincradmarket.client;

import io.github.raffasanttos.aincradmarket.progression.ProgressionNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

/**
 * LV do jogador no cliente, como o servidor mandou.
 * O Aincrad UI lê estes métodos por reflexão: não renomear.
 */
public final class ClientProgression {
    private static boolean enabled;
    private static boolean received;
    private static int level = 1;
    private static long xp;
    private static long xpNext = 1;
    private static long attributePoints;
    private static long skillPoints;
    private static long disabledUnique;
    private static int[] attributes = new int[io.github.raffasanttos.aincradmarket.progression.AttributeType.values().length];

    private ClientProgression() {}

    public static void update(ProgressionNetwork.Sync s) {
        received = true;
        enabled = s.enabled();
        level = s.level();
        xp = s.xp();
        xpNext = Math.max(1, s.xpNext());
        attributePoints = s.attributePoints();
        skillPoints = s.skillPoints();
        int[] a = new int[attributes.length];
        System.arraycopy(s.attributes(), 0, a, 0, Math.min(a.length, s.attributes().length));
        attributes = a;
        disabledUnique = s.disabledUnique();
        var snow = io.github.raffasanttos.aincradmarket.progression.unique.UniqueSkill.PASSO_DE_NEVE;
        io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects.clientSnowStep =
                p -> p == net.minecraft.client.Minecraft.getInstance().player && active() && uniqueUnlocked(snow) && uniqueEnabled(snow);
        if (Minecraft.getInstance().screen instanceof AttributesScreen screen) screen.refresh();
    }

    /** Níveis dos atributos, na ordem de AttributeType (cópia). */
    public static int[] attributes() {
        return attributes.clone();
    }

    public static int attribute(int index) {
        return index >= 0 && index < attributes.length ? attributes[index] : 0;
    }

    /** Pede ao servidor para gastar pontos num atributo (índice de AttributeType). */
    public static void spendAttribute(int index, int amount) {
        var all = io.github.raffasanttos.aincradmarket.progression.AttributeType.values();
        if (index >= 0 && index < all.length && amount > 0)
            io.github.raffasanttos.aincradmarket.progression.ProgressionNetwork.SpendAttribute.request(all[index], amount);
    }

    /** Abre a tela de Atributos (o menu do Aincrad UI chama por reflexão). */
    public static void openAttributes() {
        Minecraft.getInstance().setScreen(new AttributesScreen(Minecraft.getInstance().screen));
    }

    /** Há árvores de habilidade (o servidor mandou as definições)? O Aincrad UI chama por reflexão. */
    public static boolean canOpenSkills() {
        return !ClientTrees.trees().isEmpty();
    }

    /** Abre as árvores de habilidade (o menu do Aincrad UI chama por reflexão). */
    public static void openSkills() {
        Minecraft.getInstance().setScreen(new SkillTreeScreen(Minecraft.getInstance().screen));
    }

    /** O nível que vale: o LV próprio, ou o XP vanilla se o sistema estiver desligado ou ainda sem dados. */
    public static int level() {
        if (enabled && received) return level;
        Player p = Minecraft.getInstance().player;
        return p == null ? 0 : p.experienceLevel;
    }

    /** true quando o LV próprio está ativo (o Aincrad UI usa para trocar o LV da HUD). */
    public static boolean active() {
        return enabled && received;
    }

    public static long xp() {
        return xp;
    }

    public static long xpNext() {
        return xpNext;
    }

    /** Progresso dentro do nível, de 0 a 1. */
    public static float progress() {
        return (float) Math.min(1.0, (double) xp / xpNext);
    }

    public static long attributePoints() {
        return attributePoints;
    }

    public static long skillPoints() {
        return skillPoints;
    }

    @net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = io.github.raffasanttos.aincradmarket.AincradMarket.MOD_ID,
            value = net.minecraftforge.api.distmarker.Dist.CLIENT)
    public static final class Events {
        @net.minecraftforge.eventbus.api.SubscribeEvent
        public static void loggingOut(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
            reset();
        }

        @net.minecraftforge.eventbus.api.SubscribeEvent
        public static void breakSpeed(net.minecraftforge.event.entity.player.PlayerEvent.BreakSpeed event) {
            if (!event.getEntity().level().isClientSide) return;
            double f = obsidianFactor();
            if (f > 1) io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects.apply(event, f);
        }
    }

    /** Ao sair do mundo, para não mostrar o LV de outro mundo. */
    public static void reset() {
        received = false;
        enabled = false;
        level = 1;
        xp = 0;
        xpNext = 1;
        attributePoints = 0;
        skillPoints = 0;
        attributes = new int[attributes.length];
        disabledUnique = 0;
        ClientTrees.reset();
    }

    // ---------------------------------------------------------------- habilidades únicas

    public static boolean uniqueUnlocked(io.github.raffasanttos.aincradmarket.progression.unique.UniqueSkill s) {
        return active() && attribute(s.attribute.ordinal()) >= s.requirement;
    }

    public static boolean uniqueEnabled(io.github.raffasanttos.aincradmarket.progression.unique.UniqueSkill s) {
        return (disabledUnique & s.bit()) == 0;
    }

    public static void toggleUnique(io.github.raffasanttos.aincradmarket.progression.unique.UniqueSkill s) {
        boolean on = !uniqueEnabled(s);
        disabledUnique = on ? disabledUnique & ~s.bit() : disabledUnique | s.bit(); // resposta imediata; o servidor confirma
        ProgressionNetwork.ToggleUnique.request(s, on);
    }

    /** Fator do Quebra-Obsidiana para a previsão de quebra no cliente (1 = sem efeito). */
    public static double obsidianFactor() {
        var s = io.github.raffasanttos.aincradmarket.progression.unique.UniqueSkill.QUEBRA_OBSIDIANA;
        if (!uniqueUnlocked(s) || !uniqueEnabled(s)) return 1;
        return io.github.raffasanttos.aincradmarket.progression.unique.UniqueSkill.obsidian(
                io.github.raffasanttos.aincradmarket.progression.unique.UniqueSkill.power(attribute(s.attribute.ordinal())));
    }
}
