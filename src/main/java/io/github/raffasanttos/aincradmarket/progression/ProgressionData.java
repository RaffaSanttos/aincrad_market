package io.github.raffasanttos.aincradmarket.progression;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * LV no estilo SAO, salvo no mundo (data/aincradmarket_progression.dat). Nunca cai sozinho e não tem teto.
 * Separado do XP vanilla, que continua livre para encantar, bigorna, Just Leveling e Epic Arcana.
 */
public class ProgressionData extends SavedData {
    private static final String NAME = "aincradmarket_progression";
    private final Map<UUID, Entry> players = new HashMap<>();

    /** Progresso de um jogador. Os pontos guardados são os ainda não gastos. */
    public static final class Entry {
        public int level = 1;
        /** XP acumulado dentro do nível atual. */
        public long xp;
        public long attributePoints;
        /** Pontos gerais de habilidade ganhos (total). Os livres são calculados com as árvores (SkillTrees). */
        public long skillPoints;
        /** Já importou o LV do XP vanilla (só uma vez por jogador). */
        public boolean migrated;
        /** Tipos de boss que este jogador já derrotou (bônus de First Clear só na primeira vez). */
        public final Set<String> firstClears = new HashSet<>();
        /** Nível de cada atributo, na ordem de {@link AttributeType}. */
        public final int[] attributes = new int[AttributeType.values().length];
        /** Estruturas já descobertas ("id@início"), para o XP do Explorador só na primeira vez. */
        public final Set<String> visitedStructures = new HashSet<>();
        /** Habilidades únicas desligadas pelo jogador (bits de UniqueSkill). */
        public long disabledUnique;
        /** Árvores de habilidade: XP de uso (total) e nós comprados de cada uma. */
        public final Map<String, TreeProgress> trees = new HashMap<>();

        public TreeProgress tree(String id) {
            return trees.computeIfAbsent(id, k -> new TreeProgress());
        }

        public long attributesSpent() {
            long sum = 0;
            for (int a : attributes) sum += a;
            return sum;
        }

        CompoundTag save() {
            CompoundTag c = new CompoundTag();
            CompoundTag tr = new CompoundTag();
            trees.forEach((id, t) -> {
                CompoundTag one = new CompoundTag();
                one.putLong("Xp", t.xp);
                ListTag nodes = new ListTag();
                for (String n : t.unlocked) nodes.add(StringTag.valueOf(n));
                one.put("Unlocked", nodes);
                tr.put(id, one);
            });
            c.put("Trees", tr);
            c.putInt("Level", level);
            c.putLong("Xp", xp);
            c.putLong("AttributePoints", attributePoints);
            c.putLong("SkillPoints", skillPoints);
            c.putLong("DisabledUnique", disabledUnique);
            c.putBoolean("Migrated", migrated);
            ListTag clears = new ListTag();
            for (String id : firstClears) clears.add(StringTag.valueOf(id));
            c.put("FirstClears", clears);
            CompoundTag attrs = new CompoundTag();
            for (AttributeType t : AttributeType.values()) attrs.putInt(t.name(), attributes[t.ordinal()]);
            c.put("Attributes", attrs);
            ListTag visited = new ListTag();
            for (String id : visitedStructures) visited.add(StringTag.valueOf(id));
            c.put("VisitedStructures", visited);
            return c;
        }

        static Entry load(CompoundTag c) {
            Entry e = new Entry();
            e.level = Math.max(1, c.getInt("Level"));
            e.xp = Math.max(0, c.getLong("Xp"));
            e.attributePoints = Math.max(0, c.getLong("AttributePoints"));
            e.skillPoints = Math.max(0, c.getLong("SkillPoints"));
            e.disabledUnique = c.getLong("DisabledUnique");
            e.migrated = c.getBoolean("Migrated");
            for (Tag t : c.getList("FirstClears", Tag.TAG_STRING)) e.firstClears.add(t.getAsString());
            CompoundTag attrs = c.getCompound("Attributes");
            for (AttributeType t : AttributeType.values()) e.attributes[t.ordinal()] = Math.max(0, attrs.getInt(t.name()));
            for (Tag t : c.getList("VisitedStructures", Tag.TAG_STRING)) e.visitedStructures.add(t.getAsString());
            CompoundTag tr = c.getCompound("Trees");
            for (String id : tr.getAllKeys()) {
                CompoundTag one = tr.getCompound(id);
                TreeProgress t = e.tree(id);
                t.xp = Math.max(0, one.getLong("Xp"));
                for (Tag n : one.getList("Unlocked", Tag.TAG_STRING)) t.unlocked.add(n.getAsString());
            }
            return e;
        }
    }

    /** Progresso numa árvore de habilidade. */
    public static final class TreeProgress {
        /** XP de uso acumulado desde o começo (o nível da árvore sai dele). */
        public long xp;
        /** Nós comprados, na ordem da compra. */
        public final Set<String> unlocked = new java.util.LinkedHashSet<>();
    }

    public static ProgressionData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(ProgressionData::load, ProgressionData::new, NAME);
    }

    private static ProgressionData load(CompoundTag tag) {
        ProgressionData data = new ProgressionData();
        for (Tag t : tag.getList("Players", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            if (c.hasUUID("Player")) data.players.put(c.getUUID("Player"), Entry.load(c));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        players.forEach((id, e) -> {
            CompoundTag c = e.save();
            c.putUUID("Player", id);
            list.add(c);
        });
        tag.put("Players", list);
        return tag;
    }

    /** Sempre devolve um registro (cria com LV 1). Quem mudar o registro chama {@link #setDirty()}. */
    public Entry entry(UUID player) {
        return players.computeIfAbsent(player, id -> new Entry());
    }

    /** Apaga tudo do jogador, menos a marca de migração (para não reimportar sozinho). */
    public void wipe(UUID player) {
        Entry e = new Entry();
        e.migrated = true;
        players.put(player, e);
        setDirty();
    }
}
