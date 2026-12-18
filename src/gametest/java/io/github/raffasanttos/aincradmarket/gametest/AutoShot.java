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
            {"DODGE", "wom:ender_step"}, {"GUARD", "wom:perfect_bulwark"}, {"PASSIVE1", "wom:vampirize"},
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
            case 2 -> {
                if (Boolean.getBoolean("aincradmarket.autoshot.quick")) { if (ticks > 100) { stage = 12; ticks = 0; } }
                else shot(mc, 120, "DODGE", "epicfight:roll", "equipadas_esquiva.png");
            }
            case 3 -> shot(mc, 40, "PASSIVE2", "epicfight:berserker", "equipadas_passiva.png");
            case 4 -> shot(mc, 40, "GUARD", "epicfight:impact_guard", "equipadas_bloqueio.png");
            case 5 -> shot(mc, 40, null, "epicfight:meteor_slam", "equipadas_fechada.png");
            case 6 -> book(mc, null, "livro_capa.png");
            case 7 -> book(mc, "aincradmarket:geral/caminhos", "livro_caminhos.png");
            case 8 -> book(mc, "aincradmarket:trofeus/chefes", "livro_trofeus.png");
            case 9 -> book(mc, "aincradmarket:facanhas/lista", "livro_facanhas.png");
            case 10 -> merchant(mc, "mercador_pergaminho.png");
            case 11 -> shot(mc, 40, "DODGE", "wom:ender_step", "equipadas_wom.png");
            case 12 -> screen(mc, () -> {
                // Status com o Pufferfish's Attributes carregado (os NaN de antes). Interface menor, como no jogo.
                mc.options.guiScale().set(2);
                mc.resizeDisplay();
                return new io.github.raffasanttos.aincradmarket.client.AttributesScreen(null);
            }, "status_atributos.png");
            case 13 -> {
                if (ticks == 1) {
                    var server = mc.getSingleplayerServer();
                    server.execute(() -> {
                        ServerPlayer p = server.getPlayerList().getPlayers().get(0);
                        io.github.raffasanttos.aincradmarket.economy.Col.set(p, 50_000);
                        io.github.raffasanttos.aincradmarket.progression.Leveling.setLevel(p, 40);
                        p.getInventory().clearContent();
                        p.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 3));
                        p.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STICK, 2));
                    });
                }
                if (ticks == 30) { stage = 14; ticks = 0; }
            }
            case 14 -> screen(mc, () -> new io.github.raffasanttos.aincradmarket.client.MarketScreen(mc.player.blockPosition(), "Ferreiro", false)
                    .preview(net.minecraft.world.item.Items.IRON_PICKAXE), "loja_materiais.png");
            case 15 -> {
                if (ticks > 20) {
                    stage = 16;
                    AincradMarket.LOG.info("AutoShot: prints salvos em {}", mc.gameDirectory.toPath().resolve("screenshots"));
                    mc.stop();
                }
            }
            default -> {}
        }
    }

    private static void screen(Minecraft mc, java.util.function.Supplier<net.minecraft.client.gui.screens.Screen> make, String file) {
        if (ticks == 1) mc.setScreen(make.get());
        if (ticks == 40) {
            Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), msg -> AincradMarket.LOG.info("AutoShot: {}", msg.getString()));
            stage++;
            ticks = 0;
        }
    }

    /** Abre o livro do Patchouli (na capa ou numa entrada) por reflexão e tira o print. */
    private static void book(Minecraft mc, String entry, String file) {
        if (ticks == 1) {
            try {
                Class<?> api = Class.forName("vazkii.patchouli.api.PatchouliAPI");
                Object inst = api.getMethod("get").invoke(null);
                var bookId = new net.minecraft.resources.ResourceLocation("aincradmarket", "habilidades_raras");
                if (entry == null) inst.getClass().getMethod("openBookGUI", net.minecraft.resources.ResourceLocation.class).invoke(inst, bookId);
                else inst.getClass().getMethod("openBookEntry", net.minecraft.resources.ResourceLocation.class, net.minecraft.resources.ResourceLocation.class, int.class)
                        .invoke(inst, bookId, new net.minecraft.resources.ResourceLocation(entry), 0);
            } catch (ReflectiveOperationException ex) {
                AincradMarket.LOG.warn("AutoShot: Patchouli", ex);
            }
        }
        if (ticks == 40) {
            Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), msg -> AincradMarket.LOG.info("AutoShot: {}", msg.getString()));
            stage++;
            ticks = 0;
        }
    }

    /** A tela do mercador com um pergaminho raro em primeiro. */
    private static void merchant(Minecraft mc, String file) {
        if (ticks == 1) {
            var rareEntry = io.github.raffasanttos.aincradmarket.progression.rare.RareSkills.all().stream()
                    .filter(e -> "merchant".equals(e.source())).findFirst();
            var offers = new java.util.ArrayList<io.github.raffasanttos.aincradmarket.merchant.TravelingMerchant.Offer>(
                    io.github.raffasanttos.aincradmarket.merchant.TravelingMerchant.generate(net.minecraft.util.RandomSource.create(7)));
            rareEntry.ifPresent(e -> {
                var book = io.github.raffasanttos.aincradmarket.progression.rare.RareSkills.book(e.skill());
                long price = io.github.raffasanttos.aincradmarket.progression.rare.RareSkills.merchantPrice();
                offers.removeIf(io.github.raffasanttos.aincradmarket.merchant.TravelingMerchant.Offer::isSkill);
                offers.add(0, new io.github.raffasanttos.aincradmarket.merchant.TravelingMerchant.Offer(book.getItem(), price, price, 1, e.skill()));
            });
            mc.setScreen(new io.github.raffasanttos.aincradmarket.client.MerchantScreen(mc.player.getId(), offers));
        }
        if (ticks == 40) {
            Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), msg -> AincradMarket.LOG.info("AutoShot: {}", msg.getString()));
            stage++;
            ticks = 0;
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
