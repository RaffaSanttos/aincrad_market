package io.github.raffasanttos.aincradmarket.economy;

import io.github.raffasanttos.aincradmarket.Config;
import io.github.raffasanttos.aincradmarket.value.Values;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Compra e venda. Tudo é conferido aqui, no servidor: o cliente só pede.
 * Sem estoque: compra-se enquanto houver saldo. Venda paga menos que a compra, então não há ciclo de lucro.
 */
public final class MarketService {
    /** Teto por compra: 36 pilhas de 64. */
    public static final int MAX_BUY = 36 * 64;

    public record Result(boolean ok, String message, long amount) {
        static Result fail(String msg) { return new Result(false, msg, 0); }
    }

    private MarketService() {}

    public static int requiredLevel(Item item) {
        return Values.requiredLevel(item);
    }

    public static boolean meetsLevel(ServerPlayer p, Item item) {
        return p.isCreative() || io.github.raffasanttos.aincradmarket.progression.Leveling.level(p) >= requiredLevel(item);
    }

    public static Result buy(ServerPlayer p, Item item, int count) {
        if (count < 1) return Result.fail("Quantidade inválida.");
        count = Math.min(count, MAX_BUY);
        // Moeda de Col: "comprar" é sacar do saldo pelo valor de face (sem taxa, sem XP de comércio).
        if (ColCoins.isCoin(item)) {
            Result r = ColCoins.withdraw(p, ColCoins.value(item) * count);
            return r;
        }
        long value = Values.of(item);
        if (value <= 0) return Result.fail("Esse item não está à venda.");
        if (!meetsLevel(p, item)) return Result.fail("Precisa do nível " + requiredLevel(item) + " para comprar isso.");
        long total = io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects.buyPrice(p, Values.buyTotal(value, count), Values.sellTotal(value, count));
        // Os materiais da receita que já estão no inventário pagam parte do preço (e são gastos).
        CraftCredit.Plan plan = CraftCredit.plan(p, item, count);
        long credit = Math.min(plan.credit(), total);
        total -= credit;
        long balance = Col.get(p);
        if (balance < total) return Result.fail("Saldo insuficiente: falta " + Col.format(total - balance) + ".");

        Col.set(p, balance - total);
        if (credit > 0) CraftCredit.consume(p, plan);
        if (total > 0) io.github.raffasanttos.aincradmarket.progression.skills.TreeXp.onTrade(p, total);
        give(p, item, count);
        String extra = credit > 0 ? " (usou " + plan.items() + " materiais seus: -" + Col.format(credit) + ")" : "";
        return new Result(true, "Comprou " + count + "× " + name(item) + " por " + Col.format(total) + extra + ".", total);
    }

    /** Vende parte de um slot do inventário principal (0–35). */
    public static Result sell(ServerPlayer p, int slot, int count, Item expected) {
        Inventory inv = p.getInventory();
        if (slot < 0 || slot >= inv.items.size() || count < 1) return Result.fail("Quantidade inválida.");
        ItemStack stack = inv.items.get(slot);
        if (stack.isEmpty() || stack.getItem() != expected) return Result.fail("O item mudou de lugar. Tente de novo.");
        long unit = Values.unit(stack);
        if (unit <= 0) return Result.fail("O mercado não compra esse item.");
        count = Math.min(count, stack.getCount());
        if (ColCoins.isCoin(stack.getItem())) {
            long face = ColCoins.value(stack) * count;
            stack.shrink(count);
            inv.setChanged();
            Col.add(p, face);
            return new Result(true, "Depositou " + Col.format(face) + ".", face);
        }
        long total = io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects.sellPrice(p, Values.sellTotal(unit, count), Values.buyTotal(unit, count));
        String name = stack.getHoverName().getString();
        stack.shrink(count);
        inv.setChanged();
        Col.add(p, total);
        io.github.raffasanttos.aincradmarket.progression.skills.TreeXp.onTrade(p, total);
        return new Result(true, "Vendeu " + count + "× " + name + " por " + Col.format(total) + ".", total);
    }

    /** Vende todas as pilhas idênticas à do slot (mesmo item, mesmo desgaste, mesmos encantamentos). */
    public static Result sellAll(ServerPlayer p, int slot, Item expected) {
        Inventory inv = p.getInventory();
        if (slot < 0 || slot >= inv.items.size()) return Result.fail("Quantidade inválida.");
        ItemStack template = inv.items.get(slot).copy();
        if (template.isEmpty() || template.getItem() != expected) return Result.fail("O item mudou de lugar. Tente de novo.");
        long unit = Values.unit(template);
        if (unit <= 0) return Result.fail("O mercado não compra esse item.");
        int sold = 0;
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack s = inv.items.get(i);
            if (!s.isEmpty() && ItemStack.isSameItemSameTags(s, template)) {
                sold += s.getCount();
                inv.items.set(i, ItemStack.EMPTY);
            }
        }
        inv.setChanged();
        if (ColCoins.isCoin(template.getItem())) {
            long face = ColCoins.value(template) * sold;
            Col.add(p, face);
            return new Result(true, "Depositou " + Col.format(face) + ".", face);
        }
        long total = io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects.sellPrice(p, Values.sellTotal(unit, sold), Values.buyTotal(unit, sold));
        Col.add(p, total);
        io.github.raffasanttos.aincradmarket.progression.skills.TreeXp.onTrade(p, total);
        return new Result(true, "Vendeu " + sold + "× " + template.getHoverName().getString() + " por " + Col.format(total) + ".", total);
    }

    // ---------------------------------------------------------------- conserto (Ferreiro)

    /** Slots consertáveis: 0–35 bolsa e hotbar, 36–39 armadura, 40 mão secundária. */
    public static final int REPAIR_SLOTS = 41;

    /** Preço do conserto: o valor que o desgaste tirou do item. 0 = não dá para consertar. */
    public static long repairCost(ItemStack stack) {
        if (stack.isEmpty() || !stack.isDamageableItem() || !stack.isDamaged() || stack.getMaxDamage() <= 0) return 0;
        long base = Values.of(stack.getItem());
        if (base <= 0) return 0;
        double worn = stack.getDamageValue() / (double) stack.getMaxDamage();
        return Math.max(1, (long) Math.ceil(base * worn * Config.REPAIR_MULTIPLIER.get() - 1e-6));
    }

    public static Result repair(ServerPlayer p, int slot, Item expected) {
        if (slot < 0 || slot >= REPAIR_SLOTS) return Result.fail("Slot inválido.");
        ItemStack stack = p.getInventory().getItem(slot);
        if (stack.isEmpty() || stack.getItem() != expected) return Result.fail("O item mudou de lugar. Tente de novo.");
        long cost = repairCost(stack);
        if (cost <= 0) return Result.fail(stack.isDamaged() ? "Esse item não tem valor de mercado: o ferreiro não sabe consertar." : "Esse item não está gasto.");
        long balance = Col.get(p);
        if (balance < cost) return Result.fail("Saldo insuficiente: falta " + Col.format(cost - balance) + ".");
        Col.set(p, balance - cost);
        stack.setDamageValue(0);
        p.getInventory().setChanged();
        p.inventoryMenu.broadcastChanges();
        return new Result(true, stack.getHoverName().getString() + " consertado por " + Col.format(cost) + ".", cost);
    }

    /** Conserta tudo que der, do mais barato ao mais caro, até o saldo acabar. */
    public static Result repairAll(ServerPlayer p) {
        java.util.List<Integer> slots = new java.util.ArrayList<>();
        for (int i = 0; i < REPAIR_SLOTS; i++) if (repairCost(p.getInventory().getItem(i)) > 0) slots.add(i);
        if (slots.isEmpty()) return Result.fail("Nada para consertar.");
        slots.sort(java.util.Comparator.comparingLong(i -> repairCost(p.getInventory().getItem(i))));
        long balance = Col.get(p), spent = 0;
        int fixed = 0;
        for (int i : slots) {
            ItemStack s = p.getInventory().getItem(i);
            long cost = repairCost(s);
            if (cost > balance - spent) break;
            spent += cost;
            s.setDamageValue(0);
            fixed++;
        }
        if (fixed == 0) return Result.fail("Saldo insuficiente para consertar qualquer item.");
        Col.set(p, balance - spent);
        p.getInventory().setChanged();
        p.inventoryMenu.broadcastChanges();
        String rest = fixed < slots.size() ? " Faltou saldo para " + (slots.size() - fixed) + "." : "";
        return new Result(true, "Consertou " + fixed + " itens por " + Col.format(spent) + "." + rest, spent);
    }

    private static void give(ServerPlayer p, Item item, int count) {
        int max = new ItemStack(item).getMaxStackSize();
        while (count > 0) {
            int n = Math.min(count, max);
            count -= n;
            ItemStack s = new ItemStack(item, n);
            if (!p.getInventory().add(s) && !s.isEmpty()) p.drop(s, false);
        }
        p.inventoryMenu.broadcastChanges();
    }

    private static String name(Item item) {
        return new ItemStack(item).getHoverName().getString();
    }
}
