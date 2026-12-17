package io.github.raffasanttos.aincradmarket.item;

import io.github.raffasanttos.aincradmarket.economy.Col;
import io.github.raffasanttos.aincradmarket.economy.ColCoins;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Moeda de Col. Clique direito deposita a pilha da mão; agachado, todas as moedas do inventário. */
public class ColCoinItem extends Item {
    public ColCoinItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            if (player.isShiftKeyDown()) {
                var r = ColCoins.depositAll(sp);
                sp.displayClientMessage(Component.literal(r.message()).withStyle(r.ok() ? ChatFormatting.GOLD : ChatFormatting.RED), true);
            } else {
                long total = ColCoins.value(stack) * stack.getCount();
                stack.setCount(0);
                Col.add(sp, total);
                sp.displayClientMessage(Component.literal("Depositou " + Col.format(total) + ".").withStyle(ChatFormatting.GOLD), true);
            }
            level.playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.6F, 1.4F);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("Clique direito: depositar no saldo").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.literal("Agachado: depositar todas as moedas").withStyle(ChatFormatting.DARK_GRAY));
    }
}
