package io.github.raffasanttos.aincradmarket.gametest;

import com.mojang.authlib.GameProfile;
import io.github.raffasanttos.aincradmarket.AincradMarket;
import io.github.raffasanttos.aincradmarket.api.MarketApi;
import io.github.raffasanttos.aincradmarket.economy.CoinDrops;
import io.github.raffasanttos.aincradmarket.economy.Col;
import io.github.raffasanttos.aincradmarket.economy.ColCoins;
import io.github.raffasanttos.aincradmarket.economy.MarketService;
import io.github.raffasanttos.aincradmarket.progression.KillXp;
import io.github.raffasanttos.aincradmarket.registry.ModRegistry;
import io.github.raffasanttos.aincradmarket.value.Values;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** Moedas de Col: valor fixo, sacar/depositar sem perda, pagar com troco, drops. */
@GameTestHolder(AincradMarket.MOD_ID)
@PrefixGameTestTemplate(false)
public class CoinTests {
    private static final String PLATFORM = "gametest/platform";

    private static ServerPlayer player(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "coin-test")) {
            @Override public boolean isSpectator() { return false; }
            @Override public boolean isCreative() { return false; }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player);
        Vec3 pos = helper.absoluteVec(new Vec3(1.5D, 1.0D, 1.5D));
        player.teleportTo(level, pos.x, pos.y, pos.z, 0.0F, 0.0F);
        player.getInventory().clearContent();
        return player;
    }

    private static void run(GameTestHelper h, ServerPlayer p, Runnable body) {
        try {
            if (Values.table().isEmpty()) Values.recompute(h.getLevel().getServer());
            body.run();
            h.succeed();
        } finally {
            p.getServer().getPlayerList().remove(p);
        }
    }

    private static void check(GameTestHelper h, boolean ok, String msg) {
        if (!ok) h.fail(msg);
    }

    @GameTest(template = PLATFORM)
    public static void coinsHaveFaceValue(GameTestHelper h) {
        ServerPlayer p = player(h);
        run(h, p, () -> {
            check(h, Values.of(ModRegistry.COL_COIN_BRONZE.get()) == 1, "bronze != 1");
            check(h, Values.of(ModRegistry.COL_COIN_SILVER.get()) == 100, "prata != 100");
            check(h, Values.of(ModRegistry.COL_COIN_GOLD.get()) == 1_000, "ouro != 1000");
            check(h, Values.of(ModRegistry.COL_COIN_PLATINUM.get()) == 10_000, "platina != 10000");
            check(h, Values.buyFor(ModRegistry.COL_COIN_GOLD.get(), 3) == 3_000, "sacar 3 ouro não custa 3000");
            check(h, Values.sellFor(new ItemStack(ModRegistry.COL_COIN_GOLD.get()), 3) == 3_000, "depositar 3 ouro não rende 3000");
            check(h, Values.requiredLevel(ModRegistry.COL_COIN_PLATINUM.get()) == 0, "moeda pede nível");
        });
    }

    @GameTest(template = PLATFORM)
    public static void withdrawDepositRoundTrip(GameTestHelper h) {
        ServerPlayer p = player(h);
        run(h, p, () -> {
            Col.set(p, 12_345);
            check(h, ColCoins.withdraw(p, 12_345).ok(), "saque falhou");
            check(h, Col.get(p) == 0, "saldo não zerou: " + Col.get(p));
            check(h, ColCoins.count(p) == 12_345, "moedas somam " + ColCoins.count(p));
            check(h, p.getInventory().countItem(ModRegistry.COL_COIN_PLATINUM.get()) == 1, "não veio 1 platina");
            check(h, p.getInventory().countItem(ModRegistry.COL_COIN_BRONZE.get()) == 45, "não vieram 45 bronze");
            check(h, !ColCoins.withdraw(p, 1).ok(), "sacou sem saldo");

            check(h, ColCoins.depositAll(p).ok(), "depósito falhou");
            check(h, Col.get(p) == 12_345, "saldo depois do depósito: " + Col.get(p));
            check(h, ColCoins.count(p) == 0, "sobrou moeda");
        });
    }

    @GameTest(template = PLATFORM)
    public static void counterTradesCoinsAtFace(GameTestHelper h) {
        ServerPlayer p = player(h);
        run(h, p, () -> {
            Col.set(p, 500);
            MarketService.Result r = MarketService.buy(p, ModRegistry.COL_COIN_SILVER.get(), 5);
            check(h, r.ok(), "sacar no balcão falhou: " + r.message());
            check(h, Col.get(p) == 0, "balcão cobrou taxa no saque: saldo " + Col.get(p));
            int slot = p.getInventory().findSlotMatchingItem(new ItemStack(ModRegistry.COL_COIN_SILVER.get()));
            r = MarketService.sell(p, slot, 5, ModRegistry.COL_COIN_SILVER.get());
            check(h, r.ok(), "depositar no balcão falhou: " + r.message());
            check(h, Col.get(p) == 500, "balcão cobrou taxa no depósito: saldo " + Col.get(p));
        });
    }

    @GameTest(template = PLATFORM)
    public static void payWithCoinsGivesChange(GameTestHelper h) {
        ServerPlayer p = player(h);
        run(h, p, () -> {
            p.getInventory().add(new ItemStack(ModRegistry.COL_COIN_PLATINUM.get(), 1));
            p.getInventory().add(new ItemStack(ModRegistry.COL_COIN_SILVER.get(), 3));
            check(h, !MarketApi.payWithCoins(p, 20_000), "pagou 20.000 com 10.300");
            check(h, ColCoins.count(p) == 10_300, "pagamento recusado mexeu nas moedas");
            check(h, MarketApi.payWithCoins(p, 2_000), "não pagou 2.000 com 10.300");
            check(h, ColCoins.count(p) == 8_300, "troco errado: sobrou " + ColCoins.count(p));
            check(h, Col.get(p) == 0, "pagamento com moedas mexeu no saldo");
        });
    }

    @GameTest(template = PLATFORM)
    public static void dropsScaleWithKind(GameTestHelper h) {
        ServerPlayer p = player(h);
        run(h, p, () -> {
            Zombie z = EntityType.ZOMBIE.create(h.getLevel());
            check(h, z != null, "sem zumbi");
            check(h, CoinDrops.amount(z, KillXp.Kind.PASSIVE, 0, 0.5) == 0, "passivo largou moeda");
            check(h, CoinDrops.amount(z, KillXp.Kind.ENEMY, 0.99, 0.5) == 0, "comum largou moeda com roll alto");
            long common = CoinDrops.amount(z, KillXp.Kind.ENEMY, 0.0, 0.5);
            long boss = CoinDrops.amount(z, KillXp.Kind.BOSS, 0.99, 0.5);
            check(h, common > 0, "comum não largou com roll baixo");
            check(h, boss > common * 10, "boss (" + boss + ") não larga bem mais que comum (" + common + ")");
        });
    }
}
