package io.github.raffasanttos.aincradmarket.gametest;

import io.github.raffasanttos.aincradmarket.AincradMarket;
import io.github.raffasanttos.aincradmarket.client.LoadoutScreen;
import io.github.raffasanttos.aincradmarket.compat.EpicFightLoadout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Só no runShotClient (-Daincradmarket.autoshot=true): cria um mundo, aprende habilidades do Epic Fight,
 * abre a tela Equipadas em alguns estados e salva os prints em run/screenshots. Depois fecha o jogo.
 */
@Mod.EventBusSubscriber(modid = AincradMarket.MOD_ID, value = Dist.CLIENT)
public final class AutoShot {
    private static final String[][] LEARN = {
            {"DODGE", "epicfight:roll"}, {"DODGE", "epicfight:step"},
            {"GUARD", "epicfight:guard"}, {"GUARD", "epicfight:parrying"}, {"GUARD", "epicfight:impact_guard"},
            {"MOVER", "epicfight:phantom_ascent"}, {"MOVER", "epicfight:demolition_leap"},
            {"IDENTITY", "epicfight:meteor_slam"},
            {"PASSIVE1", "epicfight:berserker"}, {"PASSIVE1", "epicfight:swordmaster"},
            {"PASSIVE1", "epicfight:hypervitality"}, {"PASSIVE1", "epicfight:adaptive_skin"},
    };
    private static int stage, ticks;

    private AutoShot() {}

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !Boolean.getBoolean("aincradmarket.autoshot")) return;
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        switch (stage) {
            case 0 -> {
                if (mc.screen instanceof TitleScreen && ticks > 40) {
                    stage = 1;
                    String name = "shot" + System.currentTimeMillis() % 100000;
                    LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                            new GameRules(), WorldDataConfiguration.DEFAULT);
                    mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(20261217L, false, false),
                            WorldPresets::createNormalWorldDimensions);
                }
            }
            case 1 -> {
                if (mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                    stage = 2;
                    ticks = 0;
                    var server = mc.getSingleplayerServer();
                    server.execute(() -> {
                        ServerPlayer p = server.getPlayerList().getPlayers().get(0);
                        for (String[] l : LEARN) EpicFightLoadout.learn(p, l[0], l[1]);
                        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "time set 6000");
                        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "gamerule doDaylightCycle false");
                    });
                }
            }
            case 2 -> shot(mc, 120, "DODGE", "epicfight:roll", "equipadas_esquiva.png");
            case 3 -> shot(mc, 40, "PASSIVE2", "epicfight:berserker", "equipadas_passiva.png");
            case 4 -> shot(mc, 40, "GUARD", "epicfight:impact_guard", "equipadas_bloqueio.png");
            case 5 -> shot(mc, 40, null, "epicfight:meteor_slam", "equipadas_fechada.png");
            case 6 -> {
                if (ticks > 20) {
                    stage = 7;
                    AincradMarket.LOG.info("AutoShot: prints salvos em {}", mc.gameDirectory.toPath().resolve("screenshots"));
                    mc.stop();
                }
            }
            default -> {}
        }
    }

    /** Abre a tela no estado pedido; depois de alguns ticks (animação), salva o print. */
    private static void shot(Minecraft mc, int wait, String slot, String skill, String file) {
        if (ticks == 1) mc.setScreen(new LoadoutScreen(null).preview(slot, skill));
        if (ticks == wait) {
            Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), msg -> AincradMarket.LOG.info("AutoShot: {}", msg.getString()));
            stage++;
            ticks = 0;
        }
    }
}
