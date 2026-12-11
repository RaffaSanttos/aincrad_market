package io.github.raffasanttos.aincradmarket.item;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Carta de Contratação: use num aldeão (vanilla, MCA Reborn, More Villagers…) para ele aceitar,
 * depois use no Balcão do Mercado para ele virar o atendente.
 */
public class HiringLetterItem extends Item {
    private static final String TAG_CLERK = "Clerk";
    private static final String TAG_NAME = "ClerkName";

    public HiringLetterItem(Properties props) {
        super(props);
    }

    @Nullable
    public static UUID clerk(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.hasUUID(TAG_CLERK) ? tag.getUUID(TAG_CLERK) : null;
    }

    public static String clerkName(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null ? tag.getString(TAG_NAME) : "";
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return clerk(stack) != null;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        if (clerk(stack) != null) {
            tip.add(Component.literal("Assinada por " + clerkName(stack)).withStyle(ChatFormatting.GOLD));
            tip.add(Component.literal("Use no Balcão do Mercado").withStyle(ChatFormatting.GRAY));
        } else {
            tip.add(Component.literal("Use num aldeão para contratá-lo como atendente").withStyle(ChatFormatting.GRAY));
        }
    }

    /**
     * O aldeão abre a tela de troca antes do item ser consultado, então a contratação é feita no evento,
     * que vem antes. Cancelado nos dois lados (o pacote de interação já foi mandado).
     */
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof HiringLetterItem) || !(event.getTarget() instanceof Villager villager)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        Player player = event.getEntity();
        if (event.getLevel().isClientSide) return;

        if (villager.isBaby()) {
            player.displayClientMessage(Component.literal("Crianças não podem trabalhar no balcão.").withStyle(ChatFormatting.RED), true);
            return;
        }
        ItemStack signed = stack.getCount() > 1 ? stack.split(1) : stack;
        String name = villager.getName().getString();
        signed.getOrCreateTag().putUUID(TAG_CLERK, villager.getUUID());
        signed.getOrCreateTag().putString(TAG_NAME, name);
        if (signed != stack && !player.getInventory().add(signed)) player.drop(signed, false);
        villager.playSound(SoundEvents.VILLAGER_YES, 1.0F, 1.0F);
        player.displayClientMessage(Component.literal(name + " aceitou ser atendente. Agora use a carta no Balcão do Mercado.")
                .withStyle(ChatFormatting.GREEN), true);
    }
}
