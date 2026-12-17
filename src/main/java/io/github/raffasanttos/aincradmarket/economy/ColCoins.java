package io.github.raffasanttos.aincradmarket.economy;

import io.github.raffasanttos.aincradmarket.registry.ModRegistry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Moedas de Col: o saldo em forma de item. Valor de face fixo (1, 100, 1.000 e 10.000 Col),
 * sem taxa de compra ou venda: sacar e depositar nunca perde nem ganha Col.
 */
public final class ColCoins {
    /** Do maior para o menor (ordem usada para dar troco). */
    public enum Coin {
        PLATINUM(10_000, ModRegistry.COL_COIN_PLATINUM),
        GOLD(1_000, ModRegistry.COL_COIN_GOLD),
        SILVER(100, ModRegistry.COL_COIN_SILVER),
        BRONZE(1, ModRegistry.COL_COIN_BRONZE);

        public final long value;
        public final RegistryObject<Item> item;

        Coin(long value, RegistryObject<Item> item) {
            this.value = value;
            this.item = item;
        }
    }

    private ColCoins() {}

    /** Valor de uma unidade (0 = não é moeda de Col). */
    public static long value(Item item) {
        for (Coin c : Coin.values()) if (c.item.isPresent() && c.item.get() == item) return c.value;
        return 0;
    }

    public static long value(ItemStack stack) {
        return stack.isEmpty() ? 0 : value(stack.getItem());
    }

    public static boolean isCoin(Item item) {
        return value(item) > 0;
    }

    /** Valor total das moedas de Col no inventário principal e na mão secundária. Funciona nos dois lados. */
    public static long count(Player p) {
        long total = 0;
        for (ItemStack s : stacks(p)) total += value(s) * s.getCount();
        return total;
    }

    /** Moedas para um valor, do maior para o menor (menos itens possível). */
    public static List<ItemStack> split(long amount) {
        List<ItemStack> out = new ArrayList<>();
        for (Coin c : Coin.values()) {
            long n = amount / c.value;
            amount -= n * c.value;
            while (n > 0) {
                int k = (int) Math.min(n, 64);
                out.add(new ItemStack(c.item.get(), k));
                n -= k;
            }
        }
        return out;
    }

    /** Entrega moedas no valor pedido; o que não couber cai no chão aos pés do jogador. */
    public static void give(ServerPlayer p, long amount) {
        if (amount <= 0) return;
        for (ItemStack s : split(amount)) {
            if (!p.getInventory().add(s) && !s.isEmpty()) p.drop(s, false);
        }
        p.inventoryMenu.broadcastChanges();
    }

    /**
     * Paga um valor só com moedas do inventário. Usa primeiro as moedas pequenas e devolve o troco em moedas.
     * Não mexe em nada se as moedas não bastarem.
     */
    public static boolean pay(ServerPlayer p, long amount) {
        if (amount <= 0) return true;
        if (count(p) < amount) return false;
        long taken = 0;
        Coin[] order = Coin.values();
        for (int i = order.length - 1; i >= 0 && taken < amount; i--) {
            Coin c = order[i];
            for (ItemStack s : stacks(p)) {
                if (taken >= amount) break;
                if (s.isEmpty() || s.getItem() != c.item.get()) continue;
                long need = amount - taken;
                int n = (int) Math.min(s.getCount(), (need + c.value - 1) / c.value);
                s.shrink(n);
                taken += n * c.value;
            }
        }
        p.getInventory().setChanged();
        give(p, taken - amount);
        p.inventoryMenu.broadcastChanges();
        return true;
    }

    /** Saca do saldo para moedas. */
    public static MarketService.Result withdraw(ServerPlayer p, long amount) {
        if (amount <= 0) return new MarketService.Result(false, "Valor inválido.", 0);
        long bal = Col.get(p);
        if (bal < amount) return new MarketService.Result(false, "Saldo insuficiente: falta " + Col.format(amount - bal) + ".", 0);
        Col.set(p, bal - amount);
        give(p, amount);
        return new MarketService.Result(true, "Sacou " + Col.format(amount) + " em moedas.", amount);
    }

    /** Deposita todas as moedas de Col do inventário no saldo. */
    public static MarketService.Result depositAll(ServerPlayer p) {
        long total = 0;
        for (ItemStack s : stacks(p)) {
            long v = value(s);
            if (v <= 0) continue;
            total += v * s.getCount();
            s.setCount(0);
        }
        if (total <= 0) return new MarketService.Result(false, "Nenhuma moeda de Col no inventário.", 0);
        p.getInventory().setChanged();
        p.inventoryMenu.broadcastChanges();
        Col.add(p, total);
        return new MarketService.Result(true, "Depositou " + Col.format(total) + ".", total);
    }

    private static List<ItemStack> stacks(Player p) {
        List<ItemStack> list = new ArrayList<>(p.getInventory().items);
        list.addAll(p.getInventory().offhand);
        return list;
    }
}
