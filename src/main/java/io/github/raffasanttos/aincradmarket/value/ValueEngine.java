package io.github.raffasanttos.aincradmarket.value;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.raffasanttos.aincradmarket.AincradMarket;
import io.github.raffasanttos.aincradmarket.Config;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.SingleItemRecipe;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;

import java.io.Reader;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Calcula o valor de cada item, como o ProjectE:
 * <ol>
 * <li>sementes: valores fixos de itens e tags (data/&lt;ns&gt;/market/*.json, mesmo formato dos
 *     pe_custom_conversions do ProjectE: "values.before" e "groups.*.conversions");</li>
 * <li>valores personalizados (/market setvalue) por cima de tudo;</li>
 * <li>propagação pelas receitas e conversões: saída = soma das entradas ÷ quantidade,
 *     sempre a mais barata, até nada mudar.</li>
 * </ol>
 */
public final class ValueEngine {
    private static final int MAX_PASSES = 200;
    private static final String SINGLE = "FAKE|single_emc";

    /** Uma entrada de receita: opções equivalentes (qualquer uma serve) e a quantidade (negativa = devolvida). */
    private record Input(List<Item> options, int count, boolean craftingGrid) {}

    /** extra = valor fixo somado (ingrediente "FAKE|single_emc" do ProjectE, que vale 1 cada). */
    private record Conversion(Item output, int count, List<Input> inputs, double extra) {
        Conversion(Item output, int count, List<Input> inputs) { this(output, count, inputs, 0); }
    }

    public record Result(Map<Item, Long> values, int seeds, int conversions, int passes, long millis) {}

    private ValueEngine() {}

    public static Result compute(MinecraftServer server) {
        long start = System.currentTimeMillis();
        RegistryAccess access = server.registryAccess();

        Map<Item, Long> fixed = new HashMap<>();
        Map<Item, Long> tagSeeds = new HashMap<>();
        List<Conversion> conversions = new ArrayList<>();

        // 1. Arquivos de dados (sementes e conversões especiais).
        Map<ResourceLocation, Resource> files = server.getResourceManager()
                .listResources("market", rl -> rl.getPath().endsWith(".json"));
        for (Map.Entry<ResourceLocation, Resource> f : files.entrySet()) {
            try (Reader r = f.getValue().openAsReader()) {
                readDataFile(JsonParser.parseReader(r).getAsJsonObject(), fixed, tagSeeds, conversions);
            } catch (Exception ex) {
                AincradMarket.LOG.error("Aincrad Market: erro lendo {}", f.getKey(), ex);
            }
        }
        // Semente de item tem prioridade sobre semente de tag.
        tagSeeds.forEach(fixed::putIfAbsent);

        // 2. Valores personalizados por cima de tudo (0 = fora do mercado).
        for (Map.Entry<ResourceLocation, Long> e : CustomValues.get().entrySet()) {
            Item item = BuiltInRegistries.ITEM.getOptional(e.getKey()).orElse(null);
            if (item != null && item != Items.AIR) fixed.put(item, e.getValue());
        }
        // Moedas de Col valem sempre o valor de face (nem valor à mão muda isso).
        for (var c : io.github.raffasanttos.aincradmarket.economy.ColCoins.Coin.values()) fixed.put(c.item.get(), c.value);
        // Moedas de Ouro antigas do Epic Vanguard (a receita delas some quando as moedas de Col assumem).
        BuiltInRegistries.ITEM.getOptional(new ResourceLocation("epicvanguard", "gold_coin"))
                .ifPresent(gold -> fixed.putIfAbsent(gold, Config.VANGUARD_COL_PER_COIN.get()));
        int seeds = fixed.size();

        // 3. Receitas.
        boolean modded = Config.MODDED_RECIPE_TYPES.get();
        for (Recipe<?> recipe : server.getRecipeManager().getRecipes()) {
            try {
                Conversion c = fromRecipe(recipe, access, modded);
                if (c != null) conversions.add(c);
            } catch (RuntimeException ex) {
                // Receita de mod que não gosta de ser lida fora da mesa: ignora.
            }
        }

        // 4. Propagação. Conta com frações (double) e só arredonda no fim, como o ProjectE:
        // senão o ciclo barra -> 9 pepitas -> barra perde valor a cada volta (2048 virava 2043).
        Map<Item, Double> exact = new HashMap<>();
        fixed.forEach((item, v) -> { if (v > 0) exact.put(item, (double) v); });
        int passes = 0;
        boolean changed = true;
        while (changed && passes < MAX_PASSES) {
            changed = false;
            passes++;
            for (Conversion c : conversions) {
                if (fixed.containsKey(c.output())) continue;
                double cost = c.extra();
                boolean ok = true;
                for (Input in : c.inputs()) {
                    double unit = cheapest(in, exact);
                    if (unit < 0) { ok = false; break; }
                    cost += unit * in.count();
                }
                if (!ok || cost <= 0) continue;
                double v = cost / c.count();
                Double cur = exact.get(c.output());
                if (cur == null || v < cur * (1 - 1e-9)) {
                    exact.put(c.output(), v);
                    changed = true;
                }
            }
        }
        Map<Item, Long> values = new HashMap<>();
        exact.forEach((item, v) -> {
            long rounded = (long) Math.floor(v + 1e-6);
            if (rounded >= 1) values.put(item, rounded);
        });
        values.remove(Items.AIR);
        return new Result(values, seeds, conversions.size(), passes, System.currentTimeMillis() - start);
    }

    /** Custo de uma entrada (a opção mais barata, descontando o que volta na grade). -1 se nenhuma tem valor. */
    private static double cheapest(Input in, Map<Item, Double> values) {
        double best = -1;
        for (Item item : in.options()) {
            Double v = values.get(item);
            if (v == null) continue;
            double cost = v;
            if (in.craftingGrid() && in.count() > 0) {
                ItemStack rem = new ItemStack(item).getCraftingRemainingItem();
                if (!rem.isEmpty()) {
                    Double rv = values.get(rem.getItem());
                    if (rv == null) continue; // não dá para descontar com segurança
                    cost -= rv * rem.getCount();
                }
            }
            if (cost < 0) continue;
            if (best < 0 || cost < best) best = cost;
        }
        return best;
    }

    // ---------------------------------------------------------------- receitas

    private static Conversion fromRecipe(Recipe<?> recipe, RegistryAccess access, boolean modded) {
        ItemStack result = recipe.getResultItem(access);
        if (result == null || result.isEmpty()) return null;

        List<Ingredient> ingredients = new ArrayList<>();
        boolean grid;
        if (recipe instanceof CraftingRecipe) {
            ingredients.addAll(recipe.getIngredients());
            grid = true;
        } else if (recipe instanceof AbstractCookingRecipe || recipe instanceof SingleItemRecipe) {
            ingredients.addAll(recipe.getIngredients());
            grid = false;
        } else if (recipe instanceof SmithingTransformRecipe) {
            ingredients.addAll(smithingIngredients(recipe));
            grid = false;
        } else if (modded) {
            ingredients.addAll(recipe.getIngredients());
            grid = false;
        } else {
            return null;
        }

        List<Input> inputs = new ArrayList<>();
        for (Ingredient ing : ingredients) {
            if (ing == null || ing.isEmpty()) continue;
            Set<Item> options = new LinkedHashSet<>();
            for (ItemStack s : ing.getItems()) if (!s.isEmpty()) options.add(s.getItem());
            if (options.isEmpty()) return null;
            inputs.add(new Input(new ArrayList<>(options), 1, grid));
        }
        if (inputs.isEmpty()) return null;
        return new Conversion(result.getItem(), result.getCount(), inputs);
    }

    /** A mesa de ferraria guarda modelo, base e adição em campos sem getter. */
    private static List<Ingredient> smithingIngredients(Recipe<?> recipe) {
        List<Ingredient> list = new ArrayList<>();
        for (Field f : recipe.getClass().getDeclaredFields()) {
            if (f.getType() != Ingredient.class || Modifier.isStatic(f.getModifiers())) continue;
            try {
                f.setAccessible(true);
                list.add((Ingredient) f.get(recipe));
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }
        return list;
    }

    // ---------------------------------------------------------------- arquivos de dados

    private static void readDataFile(JsonObject root, Map<Item, Long> fixed, Map<Item, Long> tagSeeds,
                                     List<Conversion> conversions) {
        if (root.has("values")) {
            JsonObject values = root.getAsJsonObject("values");
            if (values.has("before")) {
                for (Map.Entry<String, JsonElement> e : values.getAsJsonObject("before").entrySet()) {
                    if (!e.getValue().isJsonPrimitive() || !e.getValue().getAsJsonPrimitive().isNumber()) continue;
                    long v = e.getValue().getAsLong();
                    String key = e.getKey();
                    if (key.startsWith("#")) {
                        for (Item item : tagItems(key.substring(1))) tagSeeds.put(item, v);
                    } else {
                        Item item = item(key);
                        if (item != null) fixed.put(item, v);
                    }
                }
            }
            if (values.has("conversion")) readConversions(values.getAsJsonArray("conversion"), conversions);
        }
        if (root.has("groups")) {
            for (Map.Entry<String, JsonElement> g : root.getAsJsonObject("groups").entrySet()) {
                JsonObject group = g.getValue().getAsJsonObject();
                if (group.has("conversions")) readConversions(group.getAsJsonArray("conversions"), conversions);
            }
        }
    }

    private static void readConversions(JsonArray array, List<Conversion> conversions) {
        for (JsonElement el : array) {
            JsonObject o = el.getAsJsonObject();
            int count = o.has("count") ? o.get("count").getAsInt() : 1;
            String output = o.get("output").getAsString();
            List<Input> inputs = new ArrayList<>();
            double extra = 0;
            boolean ok = true;
            JsonElement ings = o.get("ingredients");
            if (ings.isJsonArray()) {
                for (JsonElement i : ings.getAsJsonArray()) {
                    if (SINGLE.equals(i.getAsString())) { extra += 1; continue; }
                    List<Item> opts = options(i.getAsString());
                    if (opts == null) { ok = false; break; }
                    inputs.add(new Input(opts, 1, false));
                }
            } else {
                for (Map.Entry<String, JsonElement> i : ings.getAsJsonObject().entrySet()) {
                    if (SINGLE.equals(i.getKey())) { extra += i.getValue().getAsInt(); continue; }
                    List<Item> opts = options(i.getKey());
                    if (opts == null) { ok = false; break; }
                    inputs.add(new Input(opts, i.getValue().getAsInt(), false));
                }
            }
            if (!ok || (inputs.isEmpty() && extra <= 0)) continue;
            // Saída de tag (propagateTags): vale para todos os itens da tag.
            List<Item> outs = output.startsWith("#") ? tagItems(output.substring(1)) : single(item(output));
            for (Item out : outs) conversions.add(new Conversion(out, count, inputs, extra));
        }
    }

    /** Opções de um ingrediente: item, ou todos os itens de uma tag. null se não dá para usar (NBT, fluido, FAKE). */
    private static List<Item> options(String key) {
        if (key.contains("|") || key.contains("{")) return null;
        if (key.startsWith("#")) {
            List<Item> items = tagItems(key.substring(1));
            return items.isEmpty() ? null : items;
        }
        Item item = item(key);
        return item == null ? null : List.of(item);
    }

    private static List<Item> single(Item item) {
        return item == null ? List.of() : List.of(item);
    }

    private static Item item(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null) return null;
        Item item = BuiltInRegistries.ITEM.getOptional(rl).orElse(null);
        return item == Items.AIR ? null : item;
    }

    private static List<Item> tagItems(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null) return List.of();
        List<Item> list = new ArrayList<>();
        for (Holder<Item> h : BuiltInRegistries.ITEM.getTagOrEmpty(TagKey.create(Registries.ITEM, rl))) list.add(h.value());
        return list;
    }
}
