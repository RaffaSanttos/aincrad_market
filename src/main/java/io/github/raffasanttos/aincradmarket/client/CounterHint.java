package io.github.raffasanttos.aincradmarket.client;

import io.github.raffasanttos.aincradmarket.AincradMarket;
import io.github.raffasanttos.aincradmarket.block.MarketCounterBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/**
 * Dica embaixo da mira quando se olha para o balcão: "[Botão direito] Ver mercadorias".
 * Com o Jade instalado a dica vai no tooltip dele (JadePlugin) e esta some.
 */
public final class CounterHint {
    private CounterHint() {}

    @Mod.EventBusSubscriber(modid = AincradMarket.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        @SubscribeEvent
        public static void overlays(RegisterGuiOverlaysEvent event) {
            event.registerAbove(VanillaGuiOverlay.CROSSHAIR.id(), "counter_hint", CounterHint::render);
        }

        @SubscribeEvent
        public static void screens(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent event) {
            event.enqueueWork(() -> net.minecraft.client.gui.screens.MenuScreens.register(
                    io.github.raffasanttos.aincradmarket.registry.ModRegistry.STORAGE_MENU.get(), StorageScreen::new));
        }
    }

    @Mod.EventBusSubscriber(modid = AincradMarket.MOD_ID, value = Dist.CLIENT)
    public static final class ForgeEvents {
        /** Saiu do mundo: zera o saldo, o próximo servidor manda o dele. */
        @SubscribeEvent
        public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
            ClientMarket.setBalance(0);
        }
    }

    private static Boolean jade;

    static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen != null || mc.level == null) return;
        if (jade == null) jade = ModList.get().isLoaded("jade");
        if (jade) return;
        HitResult hit = mc.hitResult;
        if (!(hit instanceof BlockHitResult bhr) || hit.getType() != HitResult.Type.BLOCK) return;
        if (!(mc.level.getBlockEntity(bhr.getBlockPos()) instanceof MarketCounterBlockEntity counter)) return;

        var font = mc.font;
        String top = counter.hasClerk() ? "Atendente: " + counter.clerkName() : "Sem atendente";
        String bottom = counter.hasClerk() ? "[Botão direito] Ver mercadorias" : "Use uma Carta de Contratação";
        int y = height / 2 + 12;
        g.drawString(font, top, (width - font.width(top)) / 2, y, counter.hasClerk() ? 0xFFFFD27A : 0xFFFF7070, true);
        g.drawString(font, bottom, (width - font.width(bottom)) / 2, y + 10, 0xFFE0E0E0, true);
    }
}
