package io.github.raffasanttos.aincradmarket.economy;

import io.github.raffasanttos.aincradmarket.Config;
import io.github.raffasanttos.aincradmarket.value.Values;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Desconto pelos materiais: ao comprar um item que tem receita de bancada, os ingredientes dela que já estão
 * no inventário entram como parte do pagamento (pelo valor de mercado de cada um) e são gastos na compra.
 * Conta só crafts inteiros (comprar 1 graveto não usa as tábuas, que dariam 4) e só itens "limpos"
 * (sem desgaste, encantamento ou NBT) que não deixam sobra na bancada (baldes etc.).
 * Mesma conta no cliente (para mostrar o preço) e no servidor (que é quem decide).
 */
public final class CraftCredit {
    public record Use(int slot, int count) {}

    public record Plan(long credit, List<Use> uses) {
        public static final Plan NONE = new Plan(0, List.of());

        public int items() {
            int n = 0;
            for (Use u : uses) n += u.count();
            return n;
        }
    }

    private static RecipeManager indexedFrom;
    private static Map<Item, List<CraftingRecipe>> byResult = Map.of();

    private CraftCredit() {}

    private static synchronized List<CraftingRecipe> recipesFor(RecipeManager rm, RegistryAccess access, Item item) {
        if (rm != indexedFrom) {
            Map<Item, List<CraftingRecipe>> map = new HashMap<>();
            for (CraftingRecipe r : rm.getAllRecipesFor(RecipeType.CRAFTING)) {
                ItemStack out;
                try {
                    out = r.getResultItem(access);
                } catch (RuntimeException e) {
                    continue;
                }
                if (out.isEmpty() || !plain(out) || r.isSpecial()) continue;
                map.computeIfAbsent(out.getItem(), k -> new ArrayList<>()).add(r);
            }
            byResult = map;
            indexedFrom = rm;
        }
        return byResult.getOrDefault(item, List.of());
    }

    /** O melhor desconto para comprar {@code count} de {@code item} com o que o jogador tem na bolsa e na hotbar. */
    public static Plan plan(Player p, Item item, int count) {
        if (p == null || count < 1 || !Config.CRAFT_CREDIT.get() || ColCoins.isCoin(item)) return Plan.NONE;
        RegistryAccess access = p.level().registryAccess();
        Plan best = Plan.NONE;
        for (CraftingRecipe r : recipesFor(p.level().getRecipeManager(), access, item)) {
            int crafts = count / r.getResultItem(access).getCount();
            if (crafts < 1) continue;
            Plan plan = simulate(p.getInventory(), r.getIngredients(), crafts);
            if (plan.credit() > best.credit()) best = plan;
        }
        return best;
    }

    /** Sem NBT, ou só com o "Damage: 0" que o jogo põe em todo item com durabilidade. */
    private static boolean plain(ItemStack s) {
        var tag = s.getTag();
        if (tag == null || tag.isEmpty()) return true;
        return tag.size() == 1 && tag.contains("Damage") && tag.getInt("Damage") == 0;
    }

    private static boolean usable(ItemStack s) {
        return !s.isEmpty() && plain(s) && !s.hasCraftingRemainingItem() && Values.of(s.getItem()) > 0;
    }

    private static Plan simulate(Inventory inv, List<Ingredient> ingredients, int crafts) {
        int[] used = new int[36];
        long credit = 0;
        for (int c = 0; c < crafts; c++) {
            for (Ingredient ing : ingredients) {
                if (ing.isEmpty()) continue;
                for (int i = 0; i < 36; i++) {
                    ItemStack s = inv.items.get(i);
                    if (used[i] < s.getCount() && usable(s) && ing.test(s)) {
                        used[i]++;
                        credit += Values.of(s.getItem());
                        break;
                    }
                }
            }
        }
        if (credit <= 0) return Plan.NONE;
        List<Use> uses = new ArrayList<>();
        for (int i = 0; i < 36; i++) if (used[i] > 0) uses.add(new Use(i, used[i]));
        return new Plan(credit, uses);
    }

    /** Gasta os materiais do plano (no servidor, já com o pagamento aprovado). */
    public static void consume(Player p, Plan plan) {
        Inventory inv = p.getInventory();
        for (Use u : plan.uses()) inv.items.get(u.slot()).shrink(u.count());
        inv.setChanged();
    }
}
