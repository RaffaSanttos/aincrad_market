package io.github.raffasanttos.aincradmarket.value;

import io.github.raffasanttos.aincradmarket.AincradMarket;
import io.github.raffasanttos.aincradmarket.Config;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Tabela de valores atual. No servidor vem do ValueEngine; no cliente, do pacote de sincronização.
 * Os dois lados usam a mesma classe, então o tooltip e o mercado mostram os mesmos números.
 */
public final class Values {
    private static volatile Map<Item, Long> table = Collections.emptyMap();
    private static ValueEngine.Result last;

    private Values() {}

    public static ValueEngine.Result recompute(MinecraftServer server) {
        ValueEngine.Result r = ValueEngine.compute(server);
        table = Collections.unmodifiableMap(r.values());
        last = r;
        AincradMarket.LOG.info("Aincrad Market: {} itens com valor ({} sementes, {} receitas, {} passadas, {} ms)",
                r.values().size(), r.seeds(), r.conversions(), r.passes(), r.millis());
        return r;
    }

    public static ValueEngine.Result last() {
        return last;
    }

    /** Usado no cliente ao receber a tabela do servidor. */
    public static void replace(Map<Item, Long> values) {
        table = Collections.unmodifiableMap(new HashMap<>(values));
    }

    public static void clear() {
        table = Collections.emptyMap();
        last = null;
    }

    public static Map<Item, Long> table() {
        return table;
    }

    /** Valor de uma unidade do item, ou 0 se não tem valor. */
    public static long of(Item item) {
        Long v = table.get(item);
        return v == null ? 0 : v;
    }

    /**
     * Valor de uma unidade do stack: valor do item (descontando o desgaste) + encantamentos + raridade do Apotheosis.
     * Item sem valor continua sem valor, exceto gemas e itens do Apotheosis que só valem pela raridade.
     */
    public static long unit(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        long coin = io.github.raffasanttos.aincradmarket.economy.ColCoins.value(stack);
        if (coin > 0) return coin;
        long v = of(stack.getItem());
        long rarity = Bonuses.rarity(stack);
        if (v <= 0) return rarity;
        if (stack.isDamageableItem() && stack.getMaxDamage() > 0 && stack.isDamaged()) {
            v = v * (stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage();
        }
        v = Math.max(1, v);
        return v + Bonuses.enchantments(stack) + rarity;
    }

    /** Valor do stack inteiro. */
    public static long total(ItemStack stack) {
        return unit(stack) * stack.getCount();
    }

    /** Compra de um item, já tratando as moedas de Col (valor de face, sem taxa). */
    public static long buyFor(Item item, long count) {
        long coin = io.github.raffasanttos.aincradmarket.economy.ColCoins.value(item);
        return coin > 0 ? coin * Math.max(0, count) : buyTotal(of(item), count);
    }

    /** Venda de um stack, já tratando as moedas de Col (valor de face, sem taxa). */
    public static long sellFor(ItemStack stack, long count) {
        long coin = io.github.raffasanttos.aincradmarket.economy.ColCoins.value(stack);
        return coin > 0 ? coin * Math.max(0, count) : sellTotal(unit(stack), count);
    }

    /** Nível para comprar (moedas de Col não pedem nível). */
    public static int requiredLevel(Item item) {
        return io.github.raffasanttos.aincradmarket.economy.ColCoins.isCoin(item) ? 0 : Config.requiredLevel(of(item));
    }

    /** Preço de compra de uma unidade. */
    public static long buyPrice(long value) {
        return buyTotal(value, 1);
    }

    /** Preço de venda de uma unidade (pode dar 0 em itens de valor 1: a venda é somada na pilha toda). */
    public static long sellPrice(long value) {
        return sellTotal(value, 1);
    }

    /** Total de compra, arredondado para cima. */
    public static long buyTotal(long unit, long count) {
        if (unit <= 0 || count <= 0) return 0;
        return Math.max(1, (long) Math.ceil(unit * (double) count * Config.BUY_MULTIPLIER.get() - 1e-6));
    }

    /** Total de venda, arredondado para baixo; nunca maior que a compra. */
    public static long sellTotal(long unit, long count) {
        if (unit <= 0 || count <= 0) return 0;
        long sell = (long) Math.floor(unit * (double) count * Config.SELL_MULTIPLIER.get() + 1e-6);
        return Math.max(0, Math.min(sell, buyTotal(unit, count)));
    }
}
