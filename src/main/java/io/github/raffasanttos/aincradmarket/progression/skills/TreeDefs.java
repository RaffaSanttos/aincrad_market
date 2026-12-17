package io.github.raffasanttos.aincradmarket.progression.skills;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.raffasanttos.aincradmarket.AincradMarket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraftforge.fml.ModList;

import java.io.Reader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Definição das árvores de habilidade: data/&lt;mod&gt;/skill_trees/&lt;árvore&gt;.json (gerados por tools/gen_skill_trees.py).
 * O servidor lê do datapack e manda o JSON cru ao cliente, que monta as mesmas definições para a tela.
 */
public final class TreeDefs {
    public record Reward(String type, ResourceLocation attribute, double value, AttributeModifier.Operation op,
                         String unlock, String lock) {
        public boolean isAttribute() {
            return "attribute".equals(type);
        }

        public boolean isCommand() {
            return "command".equals(type);
        }
    }

    public record Node(String id, String title, String description, ResourceLocation icon, int cost, int x, int y,
                       String parent, boolean special, List<Reward> rewards) {
        public boolean root() {
            return parent == null;
        }
    }

    public record Tree(String id, int order, String title, String description, ResourceLocation icon, boolean locked,
                       boolean ownXp, List<Node> nodes, Map<String, Node> byId) {
        public Node node(String id) {
            return byId.get(id);
        }
    }

    private static volatile List<Tree> server = List.of();
    private static volatile Map<String, String> serverRaw = Map.of();

    private TreeDefs() {}

    /** Árvores carregadas no servidor, na ordem de exibição. */
    public static List<Tree> server() {
        return server;
    }

    public static Tree serverTree(String id) {
        for (Tree t : server) if (t.id().equals(id)) return t;
        return null;
    }

    /** JSON de cada árvore como veio do datapack, para mandar ao cliente. */
    public static Map<String, String> serverRaw() {
        return serverRaw;
    }

    /** Monta as árvores a partir do JSON (id → texto). Nós de mods ausentes somem, e com eles os filhos. */
    public static List<Tree> parse(Map<String, String> raw) {
        List<Tree> trees = new ArrayList<>();
        raw.forEach((id, json) -> {
            try {
                trees.add(tree(id, JsonParser.parseString(json).getAsJsonObject()));
            } catch (RuntimeException e) {
                AincradMarket.LOG.error("Árvore de habilidade inválida: {}", id, e);
            }
        });
        trees.sort(Comparator.comparingInt(Tree::order).thenComparing(Tree::id));
        return Collections.unmodifiableList(trees);
    }

    private static Tree tree(String id, JsonObject o) {
        Map<String, Node> byId = new LinkedHashMap<>();
        for (JsonElement el : o.getAsJsonArray("nodes")) {
            JsonObject n = el.getAsJsonObject();
            if (!modsPresent(n)) continue;
            String parent = n.has("parent") ? n.get("parent").getAsString() : null;
            if (parent != null && !byId.containsKey(parent)) continue; // o pai sumiu (mod ausente)
            List<Reward> rewards = new ArrayList<>();
            if (n.has("rewards")) for (JsonElement r : n.getAsJsonArray("rewards")) rewards.add(reward(r.getAsJsonObject()));
            Node node = new Node(n.get("id").getAsString(), str(n, "title", ""), str(n, "description", ""),
                    new ResourceLocation(str(n, "icon", "minecraft:book")), Math.max(0, n.has("cost") ? n.get("cost").getAsInt() : 1),
                    n.has("x") ? n.get("x").getAsInt() : 0, n.has("y") ? n.get("y").getAsInt() : 0, parent,
                    n.has("special") && n.get("special").getAsBoolean(), List.copyOf(rewards));
            byId.put(node.id(), node);
        }
        return new Tree(id, o.has("order") ? o.get("order").getAsInt() : 100, str(o, "title", id), str(o, "description", ""),
                new ResourceLocation(str(o, "icon", "minecraft:book")), o.has("locked") && o.get("locked").getAsBoolean(),
                !o.has("own_xp") || o.get("own_xp").getAsBoolean(), List.copyOf(byId.values()), Collections.unmodifiableMap(byId));
    }

    private static Reward reward(JsonObject r) {
        String type = str(r, "type", "");
        if (type.equals("attribute")) {
            AttributeModifier.Operation op = switch (str(r, "operation", "addition")) {
                case "multiply_base" -> AttributeModifier.Operation.MULTIPLY_BASE;
                case "multiply_total" -> AttributeModifier.Operation.MULTIPLY_TOTAL;
                default -> AttributeModifier.Operation.ADDITION;
            };
            return new Reward(type, new ResourceLocation(r.get("attribute").getAsString()), r.get("value").getAsDouble(), op, null, null);
        }
        return new Reward(type, null, 0, null, str(r, "unlock", null), str(r, "lock", null));
    }

    private static boolean modsPresent(JsonObject n) {
        if (!n.has("requires")) return true;
        JsonArray mods = n.getAsJsonArray("requires");
        for (JsonElement m : mods) if (ModList.get() == null || !ModList.get().isLoaded(m.getAsString())) return false;
        return true;
    }

    private static String str(JsonObject o, String key, String def) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : def;
    }

    /** Lê data/*&#47;skill_trees/*.json no /reload e na abertura do mundo. */
    public static final class Loader extends SimplePreparableReloadListener<Map<String, String>> {
        @Override
        protected Map<String, String> prepare(ResourceManager rm, ProfilerFiller profiler) {
            Map<String, String> raw = new TreeMap<>();
            for (Map.Entry<ResourceLocation, Resource> e : rm.listResources("skill_trees", rl -> rl.getPath().endsWith(".json")).entrySet()) {
                String path = e.getKey().getPath();
                String id = path.substring("skill_trees/".length(), path.length() - ".json".length());
                try (Reader reader = e.getValue().openAsReader()) {
                    StringBuilder sb = new StringBuilder();
                    char[] buf = new char[4096];
                    int n;
                    while ((n = reader.read(buf)) > 0) sb.append(buf, 0, n);
                    raw.put(id, sb.toString());
                } catch (Exception ex) {
                    AincradMarket.LOG.error("Não deu para ler a árvore {}", e.getKey(), ex);
                }
            }
            return raw;
        }

        @Override
        protected void apply(Map<String, String> raw, ResourceManager rm, ProfilerFiller profiler) {
            serverRaw = Collections.unmodifiableMap(new TreeMap<>(raw));
            server = parse(raw);
            AincradMarket.LOG.info("Árvores de habilidade: {} carregadas", server.size());
        }
    }
}
