package io.github.raffasanttos.aincradmarket.api;

import io.github.raffasanttos.aincradmarket.economy.Col;
import io.github.raffasanttos.aincradmarket.value.Values;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * API estável para outros mods (Epic Vanguard, Aincrad UI) usarem por reflexão, sem depender do mercado.
 * Só métodos estáticos com tipos simples. Não renomear.
 */
public final class MarketApi {
    private MarketApi() {}

    /** Saldo em Col (servidor). */
    public static long balance(ServerPlayer player) {
        return Col.get(player);
    }

    /** Tira Col se houver saldo. Devolve false e não mexe em nada se faltar. */
    public static boolean withdraw(ServerPlayer player, long amount) {
        if (amount <= 0) return true;
        long bal = Col.get(player);
        if (bal < amount) return false;
        Col.set(player, bal - amount);
        return true;
    }

    public static void deposit(ServerPlayer player, long amount) {
        if (amount > 0) Col.add(player, amount);
    }

    /** Valor de mercado de uma unidade do item (0 = sem valor). Funciona nos dois lados. */
    public static long value(Item item) {
        return Values.of(item);
    }

    /** LV do jogador (o próprio, ou o XP vanilla se o sistema estiver desligado). Servidor. */
    public static int level(ServerPlayer player) {
        return io.github.raffasanttos.aincradmarket.progression.Leveling.level(player);
    }

    /** Dá XP de LV (ex.: missão concluída em outro mod). Devolve quantos níveis subiu. */
    public static int addLevelXp(ServerPlayer player, long amount) {
        if (!io.github.raffasanttos.aincradmarket.progression.Leveling.enabled()) return 0;
        return io.github.raffasanttos.aincradmarket.progression.Leveling.addXp(player, amount);
    }

    /** Config do mercado: o Epic Vanguard usa as moedas de Col no lugar da Moeda de Ouro. */
    public static boolean vanguardRecruitWithCol() {
        return io.github.raffasanttos.aincradmarket.Config.VANGUARD_COL.get();
    }

    /** Quanto vale uma Moeda de Ouro do Vanguard em Col (os preços do Vanguard são multiplicados por isso). */
    public static long vanguardColPerCoin() {
        return io.github.raffasanttos.aincradmarket.Config.VANGUARD_COL_PER_COIN.get();
    }

    // ---------------------------------------------------------------- moedas de Col (item)

    /** Valor de face de uma moeda de Col (0 = não é moeda). Funciona nos dois lados. */
    public static long coinValue(ItemStack stack) {
        return io.github.raffasanttos.aincradmarket.economy.ColCoins.value(stack);
    }

    /** Col em moedas no inventário principal e na mão secundária. Funciona nos dois lados. */
    public static long coinTotal(Player player) {
        return io.github.raffasanttos.aincradmarket.economy.ColCoins.count(player);
    }

    /** Paga só com moedas (troco em moedas). false e nada muda se não bastar. */
    public static boolean payWithCoins(ServerPlayer player, long amount) {
        return io.github.raffasanttos.aincradmarket.economy.ColCoins.pay(player, amount);
    }

    /** Entrega moedas no valor pedido (o que não couber cai no chão). */
    public static void giveCoins(ServerPlayer player, long amount) {
        io.github.raffasanttos.aincradmarket.economy.ColCoins.give(player, amount);
    }

    /** Moedas que somam o valor pedido, da maior para a menor (para loot e troco). */
    public static java.util.List<ItemStack> coinStacks(long amount) {
        return io.github.raffasanttos.aincradmarket.economy.ColCoins.split(amount);
    }
}
