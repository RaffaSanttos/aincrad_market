package io.github.raffasanttos.aincradmarket.storage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Blocos ligados ao Cristal de Armazém, por jogador e por dimensão, separados em pastas.
 * Como o baú do Ender: qualquer cristal abre só o que o próprio jogador ligou.
 */
public class StorageLinks extends SavedData {
    private static final String NAME = "aincradmarket_storage_links";
    /** Alvo dos novos links: criar uma pasta nova para cada grupo ligado. */
    public static final int NEW_FOLDER = -1;

    public static final class Folder {
        public final int id;
        public String name;
        public final Set<BlockPos> blocks = new LinkedHashSet<>();

        Folder(int id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    /** Pastas de um jogador numa dimensão. */
    public static final class Dim {
        public final List<Folder> folders = new ArrayList<>();
        int nextId = 1;
        public int target = NEW_FOLDER;
        /** Última pasta aberta na tela (0 = todas). */
        public int view = 0;

        @Nullable
        public Folder folder(int id) {
            for (Folder f : folders) if (f.id == id) return f;
            return null;
        }

        @Nullable
        public Folder folderOf(BlockPos pos) {
            for (Folder f : folders) if (f.blocks.contains(pos)) return f;
            return null;
        }

        public int totalBlocks() {
            int n = 0;
            for (Folder f : folders) n += f.blocks.size();
            return n;
        }

        public Folder create(String name) {
            Folder f = new Folder(nextId++, name == null ? "Armazém " + (folders.size() + 1) : name);
            folders.add(f);
            return f;
        }
    }

    private final Map<UUID, Map<ResourceKey<Level>, Dim>> data = new HashMap<>();

    public static StorageLinks get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(StorageLinks::load, StorageLinks::new, NAME);
    }

    public Dim of(UUID player, ResourceKey<Level> dim) {
        return data.computeIfAbsent(player, k -> new HashMap<>()).computeIfAbsent(dim, k -> new Dim());
    }

    /** Apaga as pastas vazias (menos o alvo dos novos links). */
    public void cleanup(Dim d) {
        d.folders.removeIf(f -> f.blocks.isEmpty() && f.id != d.target);
        setDirty();
    }

    private static StorageLinks load(CompoundTag tag) {
        StorageLinks links = new StorageLinks();
        for (Tag t : tag.getList("Players", Tag.TAG_COMPOUND)) {
            CompoundTag pc = (CompoundTag) t;
            if (!pc.hasUUID("Player")) continue;
            Map<ResourceKey<Level>, Dim> dims = new HashMap<>();
            for (Tag dt : pc.getList("Dims", Tag.TAG_COMPOUND)) {
                CompoundTag dc = (CompoundTag) dt;
                ResourceLocation id = ResourceLocation.tryParse(dc.getString("Dim"));
                if (id == null) continue;
                Dim d = new Dim();
                if (dc.contains("Folders")) {
                    d.nextId = Math.max(1, dc.getInt("NextId"));
                    d.target = dc.contains("Target") ? dc.getInt("Target") : NEW_FOLDER;
                    d.view = dc.getInt("View");
                    for (Tag ft : dc.getList("Folders", Tag.TAG_COMPOUND)) {
                        CompoundTag fc = (CompoundTag) ft;
                        Folder f = new Folder(fc.getInt("Id"), fc.getString("Name"));
                        for (long l : fc.getLongArray("Pos")) f.blocks.add(BlockPos.of(l));
                        d.folders.add(f);
                        d.nextId = Math.max(d.nextId, f.id + 1);
                    }
                } else if (dc.contains("Pos")) {
                    // Formato antigo, sem pastas: tudo vira "Armazém 1".
                    Folder f = d.create(null);
                    for (long l : dc.getLongArray("Pos")) f.blocks.add(BlockPos.of(l));
                }
                if (d.folder(d.target) == null) d.target = NEW_FOLDER;
                dims.put(ResourceKey.create(Registries.DIMENSION, id), d);
            }
            links.data.put(pc.getUUID("Player"), dims);
        }
        return links;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag players = new ListTag();
        data.forEach((player, dims) -> {
            CompoundTag pc = new CompoundTag();
            pc.putUUID("Player", player);
            ListTag dl = new ListTag();
            dims.forEach((dim, d) -> {
                CompoundTag dc = new CompoundTag();
                dc.putString("Dim", dim.location().toString());
                dc.putInt("NextId", d.nextId);
                dc.putInt("Target", d.target);
                dc.putInt("View", d.view);
                ListTag fl = new ListTag();
                for (Folder f : d.folders) {
                    CompoundTag fc = new CompoundTag();
                    fc.putInt("Id", f.id);
                    fc.putString("Name", f.name);
                    fc.put("Pos", new LongArrayTag(f.blocks.stream().mapToLong(BlockPos::asLong).toArray()));
                    fl.add(fc);
                }
                dc.put("Folders", fl);
                dl.add(dc);
            });
            pc.put("Dims", dl);
            players.add(pc);
        });
        tag.put("Players", players);
        return tag;
    }
}
