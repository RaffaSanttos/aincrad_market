package io.github.raffasanttos.aincradmarket.value;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.raffasanttos.aincradmarket.AincradMarket;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/**
 * Valores definidos à mão (comando /market setvalue), em config/aincradmarket/custom_values.json.
 * Mesmo formato do custom_emc.json do ProjectE ({"entries":[{"item":..., "value":...}]}), e aceita
 * "emc" no lugar de "value". Valor 0 = item fora do mercado.
 */
public final class CustomValues {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<ResourceLocation, Long> VALUES = new TreeMap<>();
    private static boolean loaded;

    private CustomValues() {}

    public static Path dir() {
        return FMLPaths.CONFIGDIR.get().resolve(AincradMarket.MOD_ID);
    }

    public static Path file() {
        return dir().resolve("custom_values.json");
    }

    public static Path projectEFile() {
        return FMLPaths.CONFIGDIR.get().resolve("ProjectE").resolve("custom_emc.json");
    }

    public static synchronized Map<ResourceLocation, Long> get() {
        if (!loaded) load();
        return VALUES;
    }

    public static synchronized void load() {
        loaded = true;
        VALUES.clear();
        Path f = file();
        if (!Files.exists(f)) {
            // Primeira vez: se o ProjectE tem valores personalizados, começa com eles (mesma escala).
            if (Files.exists(projectEFile())) {
                int n = importFrom(projectEFile(), false);
                AincradMarket.LOG.info("Aincrad Market: importados {} valores personalizados do ProjectE", n);
            }
            return;
        }
        read(f, VALUES, true);
    }

    /** Lê entradas de um arquivo no formato do ProjectE. Devolve quantas leu. */
    private static int read(Path f, Map<ResourceLocation, Long> into, boolean overwrite) {
        int n = 0;
        try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
            JsonElement root = JsonParser.parseReader(r);
            JsonArray entries = root.isJsonObject() && root.getAsJsonObject().has("entries")
                    ? root.getAsJsonObject().getAsJsonArray("entries") : new JsonArray();
            for (JsonElement e : entries) {
                if (!e.isJsonObject()) continue;
                JsonObject o = e.getAsJsonObject();
                if (!o.has("item")) continue;
                String id = o.get("item").getAsString();
                // O ProjectE aceita item com NBT ("x{...}") e "#tag"; aqui só itens simples.
                if (id.contains("{") || id.startsWith("#")) continue;
                ResourceLocation rl = ResourceLocation.tryParse(id);
                JsonElement v = o.has("value") ? o.get("value") : o.get("emc");
                if (rl == null || v == null) continue;
                long value = v.getAsLong();
                if (overwrite || !into.containsKey(rl)) {
                    into.put(rl, Math.max(0, value));
                    n++;
                }
            }
        } catch (IOException | RuntimeException ex) {
            AincradMarket.LOG.error("Aincrad Market: não foi possível ler {}", f, ex);
        }
        return n;
    }

    /** Importa do ProjectE. overwrite=false mantém o que já foi definido aqui. */
    public static synchronized int importFrom(Path f, boolean overwrite) {
        if (!loaded) { loaded = true; if (Files.exists(file())) read(file(), VALUES, true); }
        int n = read(f, VALUES, overwrite);
        save();
        return n;
    }

    public static synchronized void set(ResourceLocation item, long value) {
        get().put(item, Math.max(0, value));
        save();
    }

    public static synchronized boolean reset(ResourceLocation item) {
        boolean had = get().remove(item) != null;
        if (had) save();
        return had;
    }

    public static synchronized void save() {
        JsonArray entries = new JsonArray();
        for (Map.Entry<ResourceLocation, Long> e : VALUES.entrySet()) {
            JsonObject o = new JsonObject();
            o.addProperty("item", e.getKey().toString());
            o.addProperty("value", e.getValue());
            entries.add(o);
        }
        JsonObject root = new JsonObject();
        root.addProperty("comment", "Valores definidos à mão (/market setvalue). 0 = fora do mercado. Mesmo formato do custom_emc.json do ProjectE.");
        root.add("entries", entries);
        try {
            Files.createDirectories(dir());
            try (Writer w = Files.newBufferedWriter(file(), StandardCharsets.UTF_8)) {
                GSON.toJson(root, w);
            }
        } catch (IOException ex) {
            AincradMarket.LOG.error("Aincrad Market: não foi possível salvar {}", file(), ex);
        }
    }
}
