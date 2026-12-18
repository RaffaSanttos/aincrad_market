package io.github.raffasanttos.aincradmarket.gametest;

import com.mojang.authlib.GameProfile;
import io.github.raffasanttos.aincradmarket.AincradMarket;
import io.github.raffasanttos.aincradmarket.block.MarketCounterBlockEntity;
import io.github.raffasanttos.aincradmarket.economy.Col;
import io.github.raffasanttos.aincradmarket.economy.MarketService;
import io.github.raffasanttos.aincradmarket.registry.ModRegistry;
import io.github.raffasanttos.aincradmarket.value.Values;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** Saldo, compra, venda, trava por nível e o balcão com atendente. */
@GameTestHolder(AincradMarket.MOD_ID)
@PrefixGameTestTemplate(false)
public class MarketTests {
    private static final String PLATFORM = "gametest/platform";

    private static ServerPlayer player(GameTestHelper helper, int x, int z) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "market-test")) {
            @Override public boolean isSpectator() { return false; }
            @Override public boolean isCreative() { return false; }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player);
        Vec3 pos = helper.absoluteVec(new Vec3(x + 0.5D, 1.0D, z + 0.5D));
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
    public static void buyNeedsBalance(GameTestHelper h) {
        ServerPlayer p = player(h, 1, 1);
        run(h, p, () -> {
            Col.set(p, 100);
            check(h, !MarketService.buy(p, Items.IRON_INGOT, 1).ok(), "comprou ferro (256) com 100 Col");
            check(h, Col.get(p) == 100, "saldo mudou numa compra recusada");

            Col.set(p, 1000);
            MarketService.Result r = MarketService.buy(p, Items.IRON_INGOT, 3);
            check(h, r.ok(), "compra de 3 ferros falhou: " + r.message());
            check(h, Col.get(p) == 1000 - 768, "saldo depois da compra: " + Col.get(p));
            check(h, p.getInventory().countItem(Items.IRON_INGOT) == 3, "não recebeu os 3 ferros");
        });
    }

    @GameTest(template = PLATFORM)
    public static void craftMaterialsLowerThePrice(GameTestHelper h) {
        ServerPlayer p = player(h, 1, 1);
        run(h, p, () -> {
            io.github.raffasanttos.aincradmarket.progression.Leveling.setLevel(p, 40);
            long iron = Values.of(Items.IRON_INGOT);
            long full = Values.buyFor(Items.IRON_PICKAXE, 1);
            Col.set(p, 100_000);
            p.getInventory().add(new ItemStack(Items.IRON_INGOT, 5));
            MarketService.Result r = MarketService.buy(p, Items.IRON_PICKAXE, 1);
            check(h, r.ok(), "compra da picareta falhou: " + r.message());
            check(h, Col.get(p) == 100_000 - (full - 3 * iron),
                    "não descontou os 3 ferros: pagou " + (100_000 - Col.get(p)) + " de " + full);
            check(h, p.getInventory().countItem(Items.IRON_INGOT) == 2, "devia sobrar 2 ferros, sobrou " + p.getInventory().countItem(Items.IRON_INGOT));
            check(h, p.getInventory().countItem(Items.IRON_PICKAXE) == 1, "não recebeu a picareta");
        });
    }

    @GameTest(template = PLATFORM)
    public static void craftMaterialsNeedWholeCrafts(GameTestHelper h) {
        ServerPlayer p = player(h, 1, 1);
        run(h, p, () -> {
            Col.set(p, 100_000);
            p.getInventory().add(new ItemStack(Items.OAK_PLANKS, 2));
            long full = Values.buyFor(Items.STICK, 1);
            check(h, MarketService.buy(p, Items.STICK, 1).ok(), "compra do graveto falhou");
            check(h, Col.get(p) == 100_000 - full, "1 graveto usou as tábuas (a receita dá 4)");
            check(h, p.getInventory().countItem(Items.OAK_PLANKS) == 2, "gastou tábuas num graveto avulso");
            // Um item encantado nunca entra como material.
            ItemStack ench = new ItemStack(Items.IRON_INGOT, 3);
            ench.getOrCreateTag().putBoolean("marca", true);
            p.getInventory().add(ench);
            long pick = Values.buyFor(Items.IRON_PICKAXE, 1);
            io.github.raffasanttos.aincradmarket.progression.Leveling.setLevel(p, 40);
            long before = Col.get(p);
            check(h, MarketService.buy(p, Items.IRON_PICKAXE, 1).ok(), "compra da picareta falhou");
            check(h, p.getInventory().countItem(Items.IRON_INGOT) == 3, "usou ferro com NBT como material");
            check(h, before - Col.get(p) == pick - Values.of(Items.STICK), "devia descontar só o graveto: pagou " + (before - Col.get(p)) + " de " + pick);
        });
    }

    @GameTest(template = PLATFORM)
    public static void levelLocksExpensiveItems(GameTestHelper h) {
        ServerPlayer p = player(h, 1, 1);
        run(h, p, () -> {
            Col.set(p, 100_000);
            io.github.raffasanttos.aincradmarket.progression.Leveling.setLevel(p, 1);
            check(h, !MarketService.buy(p, Items.DIAMOND, 1).ok(), "comprou diamante (nível 10) no LV 1");
            io.github.raffasanttos.aincradmarket.progression.Leveling.setLevel(p, 10);
            check(h, MarketService.buy(p, Items.DIAMOND, 1).ok(), "não comprou diamante no nível 10");
        });
    }

    @GameTest(template = PLATFORM)
    public static void sellingPaysLessThanBuying(GameTestHelper h) {
        ServerPlayer p = player(h, 1, 1);
        run(h, p, () -> {
            Col.set(p, 0);
            p.getInventory().setItem(0, new ItemStack(Items.COBBLESTONE, 64));
            MarketService.Result r = MarketService.sell(p, 0, 64, Items.COBBLESTONE);
            check(h, r.ok(), "venda falhou: " + r.message());
            check(h, Col.get(p) == 57, "64 pedregulhos deveriam render 57 Col, renderam " + Col.get(p));
            check(h, p.getInventory().countItem(Items.COBBLESTONE) == 0, "pedregulho não saiu do inventário");

            // Comprar e revender nunca dá lucro.
            Col.set(p, 10_000);
            MarketService.buy(p, Items.GOLD_INGOT, 1);
            int slot = p.getInventory().findSlotMatchingItem(new ItemStack(Items.GOLD_INGOT));
            MarketService.sell(p, slot, 1, Items.GOLD_INGOT);
            check(h, Col.get(p) < 10_000, "comprar e vender ouro deu lucro: " + Col.get(p));

            // Item errado no slot (cliente dessincronizado) é recusado.
            p.getInventory().setItem(3, new ItemStack(Items.DIRT, 5));
            check(h, !MarketService.sell(p, 3, 5, Items.DIAMOND).ok(), "vendeu terra como diamante");
        });
    }

    @GameTest(template = PLATFORM)
    public static void sellAllOnlyIdentical(GameTestHelper h) {
        ServerPlayer p = player(h, 1, 1);
        run(h, p, () -> {
            Col.set(p, 0);
            p.getInventory().setItem(0, new ItemStack(Items.IRON_INGOT, 10));
            p.getInventory().setItem(5, new ItemStack(Items.IRON_INGOT, 6));
            ItemStack worn = new ItemStack(Items.IRON_SWORD);
            worn.setDamageValue(100);
            p.getInventory().setItem(6, worn);
            p.getInventory().setItem(7, new ItemStack(Items.IRON_SWORD));
            check(h, MarketService.sellAll(p, 0, Items.IRON_INGOT).ok(), "vender todos falhou");
            check(h, Col.get(p) == Values.sellTotal(256, 16), "16 ferros: " + Col.get(p));
            check(h, MarketService.sellAll(p, 7, Items.IRON_SWORD).ok(), "vender espada falhou");
            check(h, !p.getInventory().getItem(6).isEmpty(), "vendeu a espada gasta junto com a nova");
        });
    }

    @GameTest(template = PLATFORM)
    public static void counterNeedsClerkNearby(GameTestHelper h) {
        ServerPlayer p = player(h, 2, 2);
        run(h, p, () -> {
            BlockPos rel = new BlockPos(1, 1, 1);
            h.setBlock(rel, ModRegistry.MARKET_COUNTER.get());
            MarketCounterBlockEntity counter = (MarketCounterBlockEntity) h.getBlockEntity(rel);
            check(h, counter.problem(p) != null, "balcão sem atendente abriu");

            Villager v = h.spawn(EntityType.VILLAGER, new BlockPos(3, 1, 1));
            counter.hire(v.getUUID(), v.getName().getString());
            check(h, counter.problem(p) == null, "balcão com atendente perto não abriu: " + counter.problem(p));

            v.teleportTo(v.getX() + 40, v.getY(), v.getZ());
            check(h, counter.problem(p) != null, "abriu com o atendente a 40 blocos");
            v.discard();
        });
    }

    @GameTest(template = PLATFORM)
    public static void enchantmentsAndRarityAddValue(GameTestHelper h) {
        ServerPlayer p = player(h, 1, 1);
        run(h, p, () -> {
            ItemStack plain = new ItemStack(Items.DIAMOND_SWORD);
            long base = Values.unit(plain);
            ItemStack sharp = plain.copy();
            sharp.enchant(Enchantments.SHARPNESS, 5);          // comum: 5000/10*5
            check(h, Values.unit(sharp) == base + 2500, "Afiação V: " + Values.unit(sharp) + " (base " + base + ")");
            ItemStack mending = plain.copy();
            mending.enchant(Enchantments.MENDING, 1);           // rara: 5000/2
            check(h, Values.unit(mending) == base + 2500, "Remendo: " + Values.unit(mending));
            ItemStack cursed = plain.copy();
            cursed.enchant(Enchantments.VANISHING_CURSE, 1);
            check(h, Values.unit(cursed) == base, "maldição deu valor: " + Values.unit(cursed));

            ItemStack affix = plain.copy();
            CompoundTag data = new CompoundTag();
            data.putString("rarity", "apotheosis:epic");
            affix.getOrCreateTag().put("affix_data", data);
            check(h, Values.unit(affix) == base + 16384, "afixo épico: " + Values.unit(affix));

            ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
            net.minecraft.world.item.EnchantedBookItem.addEnchantment(book,
                    new net.minecraft.world.item.enchantment.EnchantmentInstance(Enchantments.MENDING, 1));
            check(h, Values.unit(book) > Values.unit(new ItemStack(Items.ENCHANTED_BOOK)), "livro de Remendo sem bônus");
        });
    }

    @GameTest(template = PLATFORM)
    public static void repairChargesTheLostValue(GameTestHelper h) {
        ServerPlayer p = player(h, 1, 1);
        run(h, p, () -> {
            ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
            sword.enchant(Enchantments.SHARPNESS, 5);
            sword.setDamageValue(sword.getMaxDamage() / 2);
            long cost = MarketService.repairCost(sword);
            long base = Values.of(Items.DIAMOND_SWORD);
            long expected = (long) Math.ceil(base * (double) sword.getDamageValue() / sword.getMaxDamage() - 1e-6);
            check(h, cost == expected, "conserto de meia espada: " + cost + ", esperado " + expected);
            p.getInventory().setItem(0, sword);

            Col.set(p, cost - 1);
            check(h, !MarketService.repair(p, 0, Items.DIAMOND_SWORD).ok(), "consertou sem saldo");
            Col.set(p, cost);
            check(h, MarketService.repair(p, 0, Items.DIAMOND_SWORD).ok(), "conserto falhou");
            ItemStack fixed = p.getInventory().getItem(0);
            check(h, !fixed.isDamaged(), "espada continua gasta");
            check(h, fixed.getEnchantmentLevel(Enchantments.SHARPNESS) == 5, "perdeu o encantamento");
            check(h, Col.get(p) == 0, "saldo depois do conserto: " + Col.get(p));

            // Consertar tudo: com saldo para só um, conserta o mais barato.
            ItemStack boots = new ItemStack(Items.IRON_BOOTS);
            boots.setDamageValue(boots.getMaxDamage() / 2);
            ItemStack chest = new ItemStack(Items.DIAMOND_CHESTPLATE);
            chest.setDamageValue(chest.getMaxDamage() / 2);
            p.getInventory().setItem(36, boots);
            p.getInventory().setItem(38, chest);
            Col.set(p, MarketService.repairCost(boots));
            check(h, MarketService.repairAll(p).ok(), "consertar tudo falhou");
            check(h, !p.getInventory().getItem(36).isDamaged(), "botas não foram consertadas");
            check(h, p.getInventory().getItem(38).isDamaged(), "consertou o peitoral sem saldo");
        });
    }

    @GameTest(template = PLATFORM)
    public static void onlySmithsRepair(GameTestHelper h) {
        ServerPlayer p = player(h, 2, 2);
        run(h, p, () -> {
            BlockPos rel = new BlockPos(1, 1, 1);
            h.setBlock(rel, ModRegistry.MARKET_COUNTER.get());
            MarketCounterBlockEntity counter = (MarketCounterBlockEntity) h.getBlockEntity(rel);
            Villager v = h.spawn(EntityType.VILLAGER, new BlockPos(3, 1, 1));
            v.setVillagerData(v.getVillagerData().setProfession(VillagerProfession.FARMER));
            counter.hire(v.getUUID(), "x");
            check(h, !counter.canRepair(), "fazendeiro consertando");
            v.setVillagerData(v.getVillagerData().setProfession(VillagerProfession.WEAPONSMITH));
            check(h, counter.canRepair(), "ferreiro de armas não conserta");
            v.discard();
        });
    }

    @GameTest(template = PLATFORM)
    public static void travelingMerchantSellsCheapButNoProfit(GameTestHelper h) {
        ServerPlayer p = player(h, 2, 2);
        run(h, p, () -> {
            var trader = h.spawn(EntityType.WANDERING_TRADER, new BlockPos(3, 1, 2));
            var offers = io.github.raffasanttos.aincradmarket.merchant.TravelingMerchant.generate(trader.getRandom());
            check(h, !offers.isEmpty(), "mercador sem ofertas");
            for (var o : offers) {
                long v = Values.of(o.item());
                check(h, v >= 512 && v <= 65536, "oferta fora da faixa: " + o.item() + " = " + v);
                check(h, o.price() < o.normal(), "sem desconto: " + o.item());
                check(h, o.price() > Values.sellPrice(v), "dá lucro revender " + o.item());
                check(h, o.stock() >= 1, "estoque zero");
            }
            io.github.raffasanttos.aincradmarket.merchant.TravelingMerchant.save(trader, offers);
            var first = offers.get(0);
            io.github.raffasanttos.aincradmarket.progression.Leveling.setLevel(p, 100);
            Col.set(p, first.price());
            var r = io.github.raffasanttos.aincradmarket.merchant.TravelingMerchant.buy(p, trader, 0);
            check(h, r.ok(), "compra no mercador falhou: " + r.message());
            check(h, Col.get(p) == 0, "saldo depois: " + Col.get(p));
            check(h, io.github.raffasanttos.aincradmarket.merchant.TravelingMerchant.load(trader).get(0).stock() == first.stock() - 1, "estoque não baixou");
            trader.discard();
        });
    }
}
