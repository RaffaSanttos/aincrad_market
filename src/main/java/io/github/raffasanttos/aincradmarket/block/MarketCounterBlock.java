package io.github.raffasanttos.aincradmarket.block;

import io.github.raffasanttos.aincradmarket.item.HiringLetterItem;
import io.github.raffasanttos.aincradmarket.net.Network;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/** Balcão do Mercado: abre a loja quando tem um atendente por perto. */
public class MarketCounterBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = Shapes.or(box(1, 0, 1, 15, 13, 15), box(0, 13, 0, 16, 16, 16));

    public MarketCounterBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    @SuppressWarnings("deprecation")
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MarketCounterBlockEntity(pos, state);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level.getBlockEntity(pos) instanceof MarketCounterBlockEntity counter) || !(player instanceof ServerPlayer sp))
            return InteractionResult.PASS;

        ItemStack held = player.getItemInHand(hand);
        if (held.getItem() instanceof HiringLetterItem) {
            if (HiringLetterItem.clerk(held) == null) {
                tell(sp, "Primeiro use a carta num aldeão.", false);
                return InteractionResult.CONSUME;
            }
            counter.hire(HiringLetterItem.clerk(held), HiringLetterItem.clerkName(held));
            if (!player.getAbilities().instabuild) held.shrink(1);
            Entity clerk = counter.findClerk();
            if (clerk instanceof Mob mob) mob.setPersistenceRequired();
            level.playSound(null, pos, SoundEvents.VILLAGER_WORK_LIBRARIAN, net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 1.0F);
            tell(sp, counter.clerkName() + " agora atende neste balcão."
                    + (clerk == null ? " (Traga-o para perto: até 16 blocos.)" : ""), true);
            return InteractionResult.CONSUME;
        }

        String problem = counter.problem(sp);
        if (problem != null) {
            tell(sp, problem, false);
            return InteractionResult.CONSUME;
        }
        Entity clerk = counter.findClerk();
        if (clerk instanceof Mob mob) mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
        Network.openMarket(sp, pos, counter.clerkName(), counter.canRepair());
        return InteractionResult.CONSUME;
    }

    private static void tell(ServerPlayer p, String msg, boolean ok) {
        p.displayClientMessage(Component.literal(msg).withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED), true);
    }
}
