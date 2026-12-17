package io.github.raffasanttos.aincradmarket.client;

import io.github.raffasanttos.aincradmarket.AincradMarket;
import io.github.raffasanttos.aincradmarket.Config;
import io.github.raffasanttos.aincradmarket.value.Values;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.text.NumberFormat;
import java.util.Locale;

/** Valor em Col no tooltip, como o EMC do ProjectE. */
@Mod.EventBusSubscriber(modid = AincradMarket.MOD_ID, value = Dist.CLIENT)
public final class ValueTooltip {
    private static final NumberFormat FMT = NumberFormat.getIntegerInstance(new Locale("pt", "BR"));

    private ValueTooltip() {}

    public static String col(long v) {
        return FMT.format(v) + " Col";
    }

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        if (!Config.SHOW_TOOLTIP.get()) return;
        ItemStack stack = event.getItemStack();
        long unit = Values.unit(stack);
        if (unit <= 0) return;

        event.getToolTip().add(Component.literal("Valor: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(col(unit)).withStyle(ChatFormatting.GOLD)));
        if (stack.getCount() > 1) {
            event.getToolTip().add(Component.literal("Pilha: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(col(unit * stack.getCount())).withStyle(ChatFormatting.GOLD)));
        }
        int level = Config.requiredLevel(Values.of(stack.getItem()));
        if (level > 0) {
            var player = Minecraft.getInstance().player;
            boolean ok = player != null && (ClientProgression.level() >= level || player.isCreative());
            event.getToolTip().add(Component.literal("Nível " + level + " para comprar")
                    .withStyle(ok ? ChatFormatting.DARK_GREEN : ChatFormatting.RED));
        }
    }
}
