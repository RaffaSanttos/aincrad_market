package io.github.raffasanttos.aincradmarket.storage;

import io.github.raffasanttos.aincradmarket.Config;
import io.github.raffasanttos.aincradmarket.net.Network;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Cristal de Armazém: abre de qualquer lugar da dimensão os inventários que o jogador ligou, separados em pastas.
 * Como o baú do Ender, cada jogador vê só os próprios links, com qualquer cristal.
 * <ul>
 * <li>Botão direito: abre o armazém (num baú, o baú abre normalmente).</li>
 * <li>Agachado + botão direito num inventário: liga ele e todos os inventários encostados (parede de gavetas)
 *     na pasta marcada "Ligar aqui", ou numa pasta nova. Se já estava ligado, desliga o grupo.</li>
 * </ul>
 */
public class StorageCrystalItem extends Item {
    public StorageCrystalItem(Properties props) {
        super(props);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.literal("Botão direito: abrir o armazém").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Agachado num baú ou gaveta: ligar o grupo encostado").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Agachado num bloco já ligado: desligar o grupo").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Cada jogador vê só o que ele mesmo ligou").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && player instanceof ServerPlayer sp) StorageService.open(sp);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** Roda antes do bloco abrir: só age agachado; sem agachar, o baú abre normalmente. */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext ctx) {
        Player player = ctx.getPlayer();
        if (player == null || !player.isShiftKeyDown()) return InteractionResult.PASS;
        BlockPos pos = ctx.getClickedPos();
        if (ctx.getLevel().getBlockEntity(pos) == null) return InteractionResult.PASS;
        if (ctx.getLevel().isClientSide) return InteractionResult.SUCCESS;
        if (!(ctx.getLevel() instanceof ServerLevel level) || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        if (!StorageAccess.isInventory(level, pos)) {
            StorageService.open(sp);
            return InteractionResult.CONSUME;
        }
        link(sp, level, pos);
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.2F);
        return InteractionResult.CONSUME;
    }

    /** Liga o grupo encostado (ou desliga, se o bloco já estava ligado). */
    public static void link(ServerPlayer sp, ServerLevel level, BlockPos pos) {
        StorageLinks data = StorageLinks.get(sp.server);
        StorageLinks.Dim dim = data.of(sp.getUUID(), level.dimension());
        boolean single = StorageAccess.isAggregator(level, pos);
        List<BlockPos> group = single ? List.of(pos) : StorageAccess.connected(level, pos, Config.STORAGE_GROUP_LIMIT.get());

        StorageLinks.Folder owner = dim.folderOf(pos);
        if (owner != null) {
            int n = 0;
            for (BlockPos b : group) if (owner.blocks.remove(b)) n++;
            tell(sp, n + " blocos desligados de «" + owner.name + "»", ChatFormatting.YELLOW);
            data.cleanup(dim);
            return;
        }
        int max = Config.STORAGE_MAX_LINKS.get();
        int total = dim.totalBlocks();
        if (total >= max) {
            tell(sp, "Limite de " + max + " blocos ligados.", ChatFormatting.RED);
            return;
        }
        StorageLinks.Folder target = dim.folder(dim.target);
        if (target == null) target = dim.create(null);
        int n = 0;
        for (BlockPos b : group) {
            if (total >= max) break;
            if (dim.folderOf(b) != null) continue; // já está em outra pasta
            if (target.blocks.add(b)) {
                n++;
                total++;
            }
        }
        data.setDirty();
        tell(sp, n + " blocos ligados em «" + target.name + "»" + (total >= max ? " (limite atingido)" : ""), ChatFormatting.GREEN);
    }

    private static void tell(ServerPlayer p, String msg, ChatFormatting color) {
        p.displayClientMessage(Component.literal(msg).withStyle(color), true);
    }
}
