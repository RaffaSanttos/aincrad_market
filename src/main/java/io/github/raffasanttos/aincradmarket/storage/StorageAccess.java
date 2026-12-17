package io.github.raffasanttos.aincradmarket.storage;

import io.github.raffasanttos.aincradmarket.Config;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Acesso aos inventários ligados: qualquer bloco que exponha IItemHandler (baús, barris, gavetas e o controlador
 * do Functional Storage, cabanas e armazém da MineColonies...). Funciona a qualquer distância na mesma dimensão:
 * se o chunk estiver descarregado, ele é carregado na hora.
 */
public final class StorageAccess {
    private StorageAccess() {}

    /** Item + NBT, sem quantidade: a chave da lista somada. */
    public record Key(Item item, @Nullable CompoundTag tag) {
        public static Key of(ItemStack s) {
            return new Key(s.getItem(), s.getTag() == null ? null : s.getTag().copy());
        }

        public ItemStack stack(int count) {
            ItemStack s = new ItemStack(item, count);
            if (tag != null) s.setTag(tag.copy());
            return s;
        }

        boolean matches(ItemStack s) {
            return !s.isEmpty() && s.getItem() == item && Objects.equals(s.getTag(), tag);
        }
    }

    public record Entry(ItemStack stack, long count) {}

    @Nullable
    public static IItemHandler handlerAt(ServerLevel level, BlockPos pos, boolean load) {
        if (!level.isLoaded(pos)) {
            if (!load || !Config.STORAGE_LOAD_CHUNKS.get()) return null;
            level.getChunkAt(pos); // carrega o chunk na hora
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) return null;
        IItemHandler h = be.getCapability(ForgeCapabilities.ITEM_HANDLER, null).resolve().orElse(null);
        if (h == null) h = be.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).resolve().orElse(null);
        return h;
    }

    /**
     * Bloco que já soma outros: controlador do Functional Storage, cabanas/armazém da MineColonies.
     * Ligado sozinho; numa ligação em grupo é pulado para não contar os itens duas vezes.
     */
    public static boolean isAggregator(ServerLevel level, BlockPos pos) {
        BlockEntity be = level.isLoaded(pos) ? level.getBlockEntity(pos) : null;
        for (Class<?> c = be == null ? null : be.getClass(); c != null && c != BlockEntity.class; c = c.getSuperclass()) {
            String n = c.getSimpleName();
            if (n.contains("Controller") || n.contains("ColonyBuilding")) return true;
        }
        return false;
    }

    public static boolean isInventory(ServerLevel level, BlockPos pos) {
        return handlerAt(level, pos, false) != null;
    }

    /** Inventários ligados do jogador nesta dimensão. Links de blocos que não existem mais são apagados. */
    /** Vista "Todas as pastas". */
    public static final int ALL = 0;

    /**
     * Inventários de uma pasta (ou de todas, com {@link #ALL}) do jogador nesta dimensão.
     * Links de blocos que não existem mais são apagados.
     */
    public static List<IItemHandler> handlers(ServerPlayer p, int folder) {
        ServerLevel level = p.serverLevel();
        StorageLinks data = StorageLinks.get(p.server);
        StorageLinks.Dim dim = data.of(p.getUUID(), level.dimension());
        List<IItemHandler> list = new ArrayList<>();
        boolean pruned = false;
        for (StorageLinks.Folder f : dim.folders) {
            if (folder != ALL && f.id != folder) continue;
            for (Iterator<BlockPos> it = f.blocks.iterator(); it.hasNext(); ) {
                BlockPos pos = it.next();
                IItemHandler h = handlerAt(level, pos, true);
                if (h != null) {
                    list.add(h);
                } else if (level.isLoaded(pos)) {
                    it.remove(); // bloco quebrado ou trocado
                    pruned = true;
                }
            }
        }
        if (pruned) data.setDirty();
        return list;
    }

    /** Tudo somado. */
    public static List<Entry> contents(List<IItemHandler> handlers) {
        Map<Key, Long> sum = new LinkedHashMap<>();
        Map<Key, ItemStack> sample = new LinkedHashMap<>();
        for (IItemHandler h : handlers) {
            for (int i = 0; i < h.getSlots(); i++) {
                ItemStack s = h.getStackInSlot(i);
                if (s.isEmpty()) continue;
                Key k = Key.of(s);
                sum.merge(k, (long) s.getCount(), Long::sum);
                sample.putIfAbsent(k, s.copyWithCount(1));
            }
        }
        List<Entry> out = new ArrayList<>(sum.size());
        sum.forEach((k, n) -> out.add(new Entry(sample.get(k), n)));
        return out;
    }

    /** Tira até {@code amount} unidades do item, de onde houver. */
    public static ItemStack extract(List<IItemHandler> handlers, Key key, int amount) {
        int max = Math.min(amount, key.stack(1).getMaxStackSize());
        ItemStack got = ItemStack.EMPTY;
        for (IItemHandler h : handlers) {
            for (int i = 0; i < h.getSlots() && (got.isEmpty() ? 0 : got.getCount()) < max; i++) {
                if (!key.matches(h.getStackInSlot(i))) continue;
                int want = max - (got.isEmpty() ? 0 : got.getCount());
                ItemStack out = h.extractItem(i, want, false);
                if (out.isEmpty()) continue;
                if (got.isEmpty()) got = out;
                else got.grow(out.getCount());
            }
            if (!got.isEmpty() && got.getCount() >= max) break;
        }
        return got;
    }

    /** Motivo, em palavras, de {@link #extract} não ter tirado nada. */
    public static String whyNotExtracted(List<IItemHandler> handlers, Key key) {
        boolean sameItem = false;
        for (IItemHandler h : handlers) {
            for (int i = 0; i < h.getSlots(); i++) {
                ItemStack s = h.getStackInSlot(i);
                if (key.matches(s)) {
                    String block = h.getClass().getSimpleName();
                    return "O bloco de origem não deixou tirar o item (" + block + " recusou a retirada).";
                }
                if (!s.isEmpty() && s.getItem() == key.item()) sameItem = true;
            }
        }
        return sameItem ? "O item no baú tem dados (NBT) diferentes do mostrado. Lista atualizada; tente de novo."
                : "O item não está mais nesta pasta (alguém ou algo tirou). Lista atualizada.";
    }

    /**
     * Guarda o stack: primeiro onde já tem o mesmo item (gavetas só aceitam o item delas), depois em qualquer lugar.
     * onlyWhereExists: só onde o item já está (vista "Todas": o item volta para a pasta dele).
     */
    public static ItemStack insert(List<IItemHandler> handlers, ItemStack stack, boolean onlyWhereExists) {
        ItemStack rest = stack;
        for (IItemHandler h : handlers) {
            if (rest.isEmpty()) return rest;
            if (contains(h, rest)) rest = ItemHandlerHelper.insertItemStacked(h, rest, false);
        }
        if (onlyWhereExists) return rest;
        for (IItemHandler h : handlers) {
            if (rest.isEmpty()) return rest;
            rest = ItemHandlerHelper.insertItemStacked(h, rest, false);
        }
        return rest;
    }

    private static boolean contains(IItemHandler h, ItemStack s) {
        for (int i = 0; i < h.getSlots(); i++) if (ItemStack.isSameItemSameTags(h.getStackInSlot(i), s)) return true;
        return false;
    }

    /** Blocos com inventário encostados uns nos outros, a partir de {@code start} (uma parede de gavetas). */
    public static List<BlockPos> connected(ServerLevel level, BlockPos start, int limit) {
        List<BlockPos> out = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start.immutable());
        seen.add(start.immutable());
        while (!queue.isEmpty() && out.size() < limit) {
            BlockPos pos = queue.poll();
            if (!isInventory(level, pos)) continue;
            if (!isAggregator(level, pos)) out.add(pos);
            for (Direction d : Direction.values()) {
                BlockPos n = pos.relative(d);
                if (seen.add(n)) queue.add(n);
            }
        }
        return out;
    }
}
