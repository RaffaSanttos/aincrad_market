package io.github.raffasanttos.aincradmarket.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.raffasanttos.aincradmarket.AincradMarket;
import io.github.raffasanttos.aincradmarket.progression.WeaponRequirements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.util.Map;

/** Tecla dos Atributos (I) e a linha "Requer: FOR 10" no tooltip das armas. */
public final class ProgressionKeys {
    public static final KeyMapping OPEN_ATTRIBUTES = new KeyMapping("key.aincradmarket.attributes",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_I, "key.categories.aincradmarket");
    /** Bolso do Ender. Começa sem tecla: no pack quase todas as letras já estão em uso. */
    public static final KeyMapping ENDER_CHEST = new KeyMapping("key.aincradmarket.ender_chest",
            InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "key.categories.aincradmarket");

    private ProgressionKeys() {}

    @Mod.EventBusSubscriber(modid = AincradMarket.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent event) {
            event.register(OPEN_ATTRIBUTES);
            event.register(ENDER_CHEST);
        }
    }

    @Mod.EventBusSubscriber(modid = AincradMarket.MOD_ID, value = Dist.CLIENT)
    public static final class ForgeEvents {
        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            while (OPEN_ATTRIBUTES.consumeClick()) {
                if (mc.player != null && mc.screen == null) ClientProgression.openAttributes();
            }
            while (ENDER_CHEST.consumeClick()) {
                if (mc.player == null || mc.screen != null) continue;
                var s = io.github.raffasanttos.aincradmarket.progression.unique.UniqueSkill.BOLSO_DO_ENDER;
                if (ClientProgression.active() && ClientProgression.uniqueUnlocked(s) && ClientProgression.uniqueEnabled(s)) {
                    io.github.raffasanttos.aincradmarket.progression.ProgressionNetwork.OpenEnderChest.request();
                } else {
                    mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                            "Bolso do Ender: requer INT " + s.requirement + " e a habilidade ligada."), true);
                }
            }
        }

        @SubscribeEvent
        public static void tooltip(ItemTooltipEvent event) {
            if (!ClientProgression.active()) return;
            ItemStack stack = event.getItemStack();
            Map<io.github.raffasanttos.aincradmarket.progression.AttributeType, Integer> req = WeaponRequirements.of(stack);
            if (!req.isEmpty()) event.getToolTip().add(WeaponRequirements.describe(req, ClientProgression.attributes()));
        }
    }
}
