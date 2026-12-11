package io.github.raffasanttos.aincradmarket.api;

import io.github.raffasanttos.aincradmarket.economy.Col;
import io.github.raffasanttos.aincradmarket.value.Values;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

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

    /** Config do mercado: o Epic Vanguard pode cobrar o recrutamento em Col. */
    public static boolean vanguardRecruitWithCol() {
        return io.github.raffasanttos.aincradmarket.Config.VANGUARD_COL.get();
    }
}
