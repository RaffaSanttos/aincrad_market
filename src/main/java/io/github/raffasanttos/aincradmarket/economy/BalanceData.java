package io.github.raffasanttos.aincradmarket.economy;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.Map;
import java.util.UUID;

/** Saldo em Col de cada jogador, salvo no mundo (data/aincradmarket_balances.dat). Não se perde ao morrer. */
public class BalanceData extends SavedData {
    private static final String NAME = "aincradmarket_balances";
    private final Map<UUID, Long> balances = new HashMap<>();
    /** Quem já converteu o EMC do ProjectE (só uma vez por jogador). */
    private final Set<UUID> emcConverted = new HashSet<>();

    public static BalanceData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(BalanceData::load, BalanceData::new, NAME);
    }

    private static BalanceData load(CompoundTag tag) {
        BalanceData data = new BalanceData();
        for (Tag t : tag.getList("Balances", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            if (c.hasUUID("Player")) data.balances.put(c.getUUID("Player"), Math.max(0, c.getLong("Col")));
        }
        for (Tag t : tag.getList("EmcConverted", Tag.TAG_INT_ARRAY)) data.emcConverted.add(net.minecraft.nbt.NbtUtils.loadUUID(t));
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        balances.forEach((id, col) -> {
            CompoundTag c = new CompoundTag();
            c.putUUID("Player", id);
            c.putLong("Col", col);
            list.add(c);
        });
        tag.put("Balances", list);
        ListTag conv = new ListTag();
        for (UUID id : emcConverted) conv.add(net.minecraft.nbt.NbtUtils.createUUID(id));
        tag.put("EmcConverted", conv);
        return tag;
    }

    public long get(UUID player) {
        return balances.getOrDefault(player, 0L);
    }

    public boolean emcConverted(UUID player) {
        return emcConverted.contains(player);
    }

    public void markEmcConverted(UUID player) {
        emcConverted.add(player);
        setDirty();
    }

    public void set(UUID player, long col) {
        balances.put(player, Math.max(0, col));
        setDirty();
    }
}
