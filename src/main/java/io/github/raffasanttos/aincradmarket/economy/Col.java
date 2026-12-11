package io.github.raffasanttos.aincradmarket.economy;

import io.github.raffasanttos.aincradmarket.net.Network;
import net.minecraft.server.level.ServerPlayer;

import java.text.NumberFormat;
import java.util.Locale;

/** Saldo do jogador. Toda mudança é mandada ao cliente. */
public final class Col {
    private static final NumberFormat FMT = NumberFormat.getIntegerInstance(new Locale("pt", "BR"));

    private Col() {}

    public static String format(long v) {
        return FMT.format(v) + " Col";
    }

    public static long get(ServerPlayer p) {
        return BalanceData.get(p.server).get(p.getUUID());
    }

    public static void set(ServerPlayer p, long col) {
        BalanceData.get(p.server).set(p.getUUID(), col);
        sync(p);
    }

    public static void add(ServerPlayer p, long col) {
        long cur = get(p);
        long next = col > 0 && cur > Long.MAX_VALUE - col ? Long.MAX_VALUE : cur + col;
        set(p, next);
    }

    public static void sync(ServerPlayer p) {
        if (p.connection != null) Network.sendBalance(p, get(p));
    }
}
