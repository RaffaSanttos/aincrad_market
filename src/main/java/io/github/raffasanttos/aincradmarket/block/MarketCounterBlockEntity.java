package io.github.raffasanttos.aincradmarket.block;

import io.github.raffasanttos.aincradmarket.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** Guarda quem é o atendente do balcão. */
public class MarketCounterBlockEntity extends BlockEntity {
    /** O atendente precisa estar a até 16 blocos do balcão. */
    public static final double CLERK_RANGE = 16;
    /** O jogador precisa estar a até 8 blocos para negociar. */
    public static final double PLAYER_RANGE = 8;

    @Nullable private UUID clerk;
    private String clerkName = "";

    public MarketCounterBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.MARKET_COUNTER_BE.get(), pos, state);
    }

    public void hire(UUID id, String name) {
        clerk = id;
        clerkName = name;
        changed();
    }

    /** Salva e manda o atendente ao cliente (dica na mira e Jade). */
    private void changed() {
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    public boolean hasClerk() {
        return clerk != null;
    }

    public String clerkName() {
        return clerkName;
    }

    /** O atendente, se está vivo, carregado e perto do balcão. */
    @Nullable
    public Entity findClerk() {
        if (clerk == null || !(level instanceof ServerLevel server)) return null;
        Entity e = server.getEntity(clerk);
        if (e == null || !e.isAlive()) return null;
        if (e.distanceToSqr(Vec3.atCenterOf(worldPosition)) > CLERK_RANGE * CLERK_RANGE) return null;
        // MCA: o nome pode mudar; mantém atualizado.
        String name = e.getName().getString();
        if (!name.equals(clerkName)) { clerkName = name; changed(); }
        return e;
    }

    /** O atendente faz consertos: armeiro, ferreiro de armas ou ferramenteiro (ou qualquer um, pela config). */
    public boolean canRepair() {
        Entity e = findClerk();
        if (e == null) return false;
        if (io.github.raffasanttos.aincradmarket.Config.REPAIR_ANY_CLERK.get()) return true;
        if (!(e instanceof net.minecraft.world.entity.npc.Villager v)) return false;
        var prof = v.getVillagerData().getProfession();
        return prof == net.minecraft.world.entity.npc.VillagerProfession.ARMORER
                || prof == net.minecraft.world.entity.npc.VillagerProfession.WEAPONSMITH
                || prof == net.minecraft.world.entity.npc.VillagerProfession.TOOLSMITH;
    }

    /** Motivo para não poder negociar agora, ou null se está tudo certo. */
    @Nullable
    public String problem(ServerPlayer player) {
        if (player.distanceToSqr(Vec3.atCenterOf(worldPosition)) > PLAYER_RANGE * PLAYER_RANGE) return "Você está longe demais do balcão.";
        if (clerk == null) return "Este balcão não tem atendente. Use uma Carta de Contratação num aldeão e depois aqui.";
        if (findClerk() == null) return "O atendente " + clerkName + " não está perto do balcão.";
        return null;
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (clerk != null) tag.putUUID("Clerk", clerk);
        tag.putString("ClerkName", clerkName);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        clerk = tag.hasUUID("Clerk") ? tag.getUUID("Clerk") : null;
        clerkName = tag.getString("ClerkName");
    }
}
