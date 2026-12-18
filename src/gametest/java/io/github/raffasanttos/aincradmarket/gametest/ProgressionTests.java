package io.github.raffasanttos.aincradmarket.gametest;

import com.mojang.authlib.GameProfile;
import io.github.raffasanttos.aincradmarket.AincradMarket;
import io.github.raffasanttos.aincradmarket.economy.MarketService;
import io.github.raffasanttos.aincradmarket.progression.KillXp;
import io.github.raffasanttos.aincradmarket.progression.Leveling;
import io.github.raffasanttos.aincradmarket.progression.ProgressionData;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** LV no estilo SAO: curva, pontos, migração do XP vanilla, XP por abate, bosses e grupo. */
@GameTestHolder(AincradMarket.MOD_ID)
@PrefixGameTestTemplate(false)
public class ProgressionTests {
    private static final String PLATFORM = "gametest/platform";

    private static ServerPlayer player(GameTestHelper helper, int x, int z) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "lv-test")) {
            @Override public boolean isSpectator() { return false; }
            @Override public boolean isCreative() { return false; }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player);
        Vec3 pos = helper.absoluteVec(new Vec3(x + 0.5D, 1.0D, z + 0.5D));
        player.teleportTo(level, pos.x, pos.y, pos.z, 0.0F, 0.0F);
        Leveling.wipe(player);
        return player;
    }

    private static void run(GameTestHelper h, Runnable body, ServerPlayer... players) {
        try {
            body.run();
            h.succeed();
        } finally {
            for (ServerPlayer p : players) p.getServer().getPlayerList().remove(p);
        }
    }

    private static void check(GameTestHelper h, boolean ok, String msg) {
        if (!ok) h.fail(msg);
    }

    @GameTest(template = PLATFORM)
    public static void curveGrowsWithoutCap(GameTestHelper h) {
        // Curva padrão: 20 × n^1,3.
        check(h, Leveling.xpForNext(1) == 20, "LV 1→2 deveria pedir 20, pediu " + Leveling.xpForNext(1));
        check(h, Leveling.xpForNext(4) == 121, "LV 4→5 deveria pedir 121, pediu " + Leveling.xpForNext(4));
        check(h, Leveling.xpForNext(17) == 795, "LV 17→18 deveria pedir 795, pediu " + Leveling.xpForNext(17));
        check(h, Leveling.xpForNext(1_000_000) > Leveling.xpForNext(999_999), "a curva parou de crescer");
        check(h, Leveling.xpForNext(Leveling.MAX_LEVEL) > 0, "estourou no nível máximo técnico");
        h.succeed();
    }

    @GameTest(template = PLATFORM)
    public static void vanillaXpCountsForLv(GameTestHelper h) {
        ServerPlayer p = player(h, 1, 1);
        run(h, () -> {
            Leveling.setLevel(p, 30); // LV alto: o XP do teste não sobe de nível
            p.giveExperiencePoints(5); // um zumbi, uma fornalha cheia, um minério...
            check(h, Leveling.entry(p).xp == 50, "5 de XP vanilla deveriam dar 50 de LV (×10), deu " + Leveling.entry(p).xp);
            check(h, p.totalExperience == 5, "o XP vanilla tem que ficar com o jogador, ficou " + p.totalExperience);
            p.giveExperiencePoints(-5); // gastar XP vanilla não mexe no LV
            check(h, Leveling.entry(p).xp == 50, "gastar XP vanilla mexeu no LV: " + Leveling.entry(p).xp);
        }, p);
    }

    @GameTest(template = PLATFORM)
    public static void xpLevelsUpAndGivesPoints(GameTestHelper h) {
        ServerPlayer p = player(h, 1, 1);
        run(h, () -> {
            int gained = Leveling.addXp(p, Leveling.xpForNext(1) + Leveling.xpForNext(2) + 10);
            ProgressionData.Entry e = Leveling.entry(p);
            check(h, gained == 2 && e.level == 3, "esperava LV 3 (+2), veio LV " + e.level + " (+" + gained + ")");
            check(h, e.xp == 10, "sobra de XP errada: " + e.xp);
            check(h, e.attributePoints == 2 && e.skillPoints == 2, "pontos: " + e.attributePoints + "/" + e.skillPoints);
        }, p);
    }

    @GameTest(template = PLATFORM)
    public static void setLevelMovesPointsAlong(GameTestHelper h) {
        ServerPlayer p = player(h, 1, 1);
        run(h, () -> {
            Leveling.setLevel(p, 10);
            check(h, Leveling.entry(p).attributePoints == 9, "LV 10 deveria ter 9 pontos de atributo");
            Leveling.setLevel(p, 5);
            ProgressionData.Entry e = Leveling.entry(p);
            check(h, e.level == 5 && e.attributePoints == 4 && e.skillPoints == 4, "descer para LV 5 deixou " + e.attributePoints);
            Leveling.setAttributePoints(p, 0);
            Leveling.setLevel(p, 1);
            check(h, Leveling.entry(p).attributePoints == 0, "pontos ficaram negativos");
        }, p);
    }

    @GameTest(template = PLATFORM)
    public static void migrationStartsFromVanillaXp(GameTestHelper h) {
        ServerPlayer p = player(h, 1, 1);
        run(h, () -> {
            p.experienceLevel = 30;
            Leveling.migrate(p);
            ProgressionData.Entry e = Leveling.entry(p);
            check(h, e.level == 30 && e.migrated, "migração deu LV " + e.level);
            check(h, e.attributePoints == 29 && e.skillPoints == 29, "pontos retroativos: " + e.attributePoints);
            check(h, p.experienceLevel == 30, "a migração gastou o XP vanilla");
            p.experienceLevel = 0;
            check(h, Leveling.level(p) == 30, "gastar XP vanilla derrubou o LV");
        }, p);
    }

    @GameTest(template = PLATFORM)
    public static void marketLockUsesOwnLevel(GameTestHelper h) {
        ServerPlayer p = player(h, 1, 1);
        run(h, () -> {
            p.experienceLevel = 50;
            Leveling.setLevel(p, 1);
            check(h, !MarketService.meetsLevel(p, net.minecraft.world.item.Items.DIAMOND), "a trava usou o XP vanilla");
            Leveling.setLevel(p, 10);
            check(h, MarketService.meetsLevel(p, net.minecraft.world.item.Items.DIAMOND), "LV 10 não liberou o diamante");
        }, p);
    }

    /** Lote próprio: o XP dividido em grupo de outro teste por perto mudaria a conta. */
    @GameTest(template = PLATFORM, batch = "lv_kill")
    public static void killGivesXpByHealthAndArmor(GameTestHelper h) {
        ServerPlayer p = player(h, 1, 1);
        run(h, () -> {
            Leveling.setLevel(p, 30); // LV alto: o XP do teste não sobe de nível
            Zombie zombie = h.spawn(EntityType.ZOMBIE, 2, 1, 2);
            long expected = KillXp.xpFor(zombie, KillXp.kind(zombie));
            check(h, KillXp.kind(zombie) == KillXp.Kind.ENEMY, "zumbi não é inimigo comum");
            check(h, expected == 24, "zumbi (20 de vida, 2 de armadura) deveria dar 24, deu " + expected);
            zombie.hurt(h.getLevel().damageSources().playerAttack(p), 1000.0F);
            check(h, Leveling.entry(p).xp == 24, "XP depois de matar o zumbi: " + Leveling.entry(p).xp);

            Cow cow = h.spawn(EntityType.COW, 2, 1, 2);
            check(h, KillXp.kind(cow) == KillXp.Kind.PASSIVE, "vaca não é passiva");
            check(h, KillXp.xpFor(cow, KillXp.Kind.PASSIVE) == 2, "vaca deveria dar 2");
        }, p);
    }

    @GameTest(template = PLATFORM)
    public static void bossesAndFirstClear(GameTestHelper h) {
        ServerPlayer p = player(h, 1, 1);
        run(h, () -> {
            check(h, KillXp.isBoss(EntityType.WITHER), "Wither não é boss");
            check(h, KillXp.isBoss(EntityType.WARDEN), "Warden não é boss");
            check(h, !KillXp.isBoss(EntityType.ZOMBIE), "zumbi virou boss");
            check(h, Leveling.markFirstClear(p, "minecraft:wither"), "primeiro Wither não contou");
            check(h, !Leveling.markFirstClear(p, "minecraft:wither"), "First Clear contou duas vezes");
        }, p);
    }

    /** Lote próprio: o XP dividido em grupo de outro teste por perto mudaria a conta. */
    @GameTest(template = PLATFORM, batch = "lv_party")
    public static void nearbyPlayersShareXp(GameTestHelper h) {
        ServerPlayer killer = player(h, 1, 1);
        ServerPlayer friend = player(h, 3, 3);
        run(h, () -> {
            Leveling.setLevel(killer, 30); // LV alto: o XP do teste não sobe de nível
            Leveling.setLevel(friend, 30); // LV alto: o XP do teste não sobe de nível
            Zombie zombie = h.spawn(EntityType.ZOMBIE, 2, 1, 2);
            zombie.hurt(h.getLevel().damageSources().playerAttack(killer), 1000.0F);
            check(h, Leveling.entry(killer).xp == 24, "quem matou: " + Leveling.entry(killer).xp);
            check(h, Leveling.entry(friend).xp == 12, "amigo por perto: " + Leveling.entry(friend).xp);
        }, killer, friend);
    }

    @GameTest(template = PLATFORM)
    public static void softCapsLikeDarkSouls(GameTestHelper h) {
        check(h, io.github.raffasanttos.aincradmarket.progression.Attributes.effective(10) == 10.0, "10 pontos deveriam valer 10");
        check(h, io.github.raffasanttos.aincradmarket.progression.Attributes.effective(30) == 25.0, "30 pontos: 20 + 10×0,5 = 25");
        check(h, io.github.raffasanttos.aincradmarket.progression.Attributes.effective(60) == 35.0, "60 pontos: 20 + 10 + 5 = 35");
        check(h, Math.abs(io.github.raffasanttos.aincradmarket.progression.Attributes.effective(100) - 42.0) < 1e-9, "100 pontos: 20 + 10 + 10 + 2 = 42");
        check(h, io.github.raffasanttos.aincradmarket.progression.Attributes.effective(1_000_000) > 100_000, "sem teto");
        h.succeed();
    }

    @GameTest(template = PLATFORM)
    public static void spendingVigorRaisesHealthAndResetRefunds(GameTestHelper h) {
        ServerPlayer p = player(h, 1, 1);
        run(h, () -> {
            var A = io.github.raffasanttos.aincradmarket.progression.AttributeType.VIG;
            Leveling.setLevel(p, 11);
            double before = p.getMaxHealth();
            int spent = io.github.raffasanttos.aincradmarket.progression.Attributes.spend(p, A, 25);
            check(h, spent == 10, "gastou " + spent + " com 10 pontos livres");
            check(h, Leveling.entry(p).attributePoints == 0, "sobraram pontos");
            check(h, Math.abs(p.getMaxHealth() - (before + 10)) < 1e-6, "vida máxima: " + before + " → " + p.getMaxHealth());
            long back = io.github.raffasanttos.aincradmarket.progression.Attributes.reset(p);
            check(h, back == 10 && Leveling.entry(p).attributePoints == 10, "respec devolveu " + back);
            check(h, Math.abs(p.getMaxHealth() - before) < 1e-6, "vida não voltou depois do respec");
        }, p);
    }

    @GameTest(template = PLATFORM)
    public static void weakWeaponLosesDamageButIsNotBlocked(GameTestHelper h) {
        ServerPlayer p = player(h, 1, 1);
        run(h, () -> {
            var WR = io.github.raffasanttos.aincradmarket.progression.WeaponRequirements.class;
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.NETHERITE_SWORD));
            var req = io.github.raffasanttos.aincradmarket.progression.WeaponRequirements.of(p.getMainHandItem());
            check(h, req.get(io.github.raffasanttos.aincradmarket.progression.AttributeType.FOR) == 16, "espada de netherite deveria pedir FOR 16: " + req);
            io.github.raffasanttos.aincradmarket.progression.WeaponRequirements.update(p);
            check(h, io.github.raffasanttos.aincradmarket.progression.WeaponRequirements.penalized(p), "sem FOR, a espada deveria perder dano");
            check(h, p.getMainHandItem().is(net.minecraft.world.item.Items.NETHERITE_SWORD), "a arma saiu da mão");
            io.github.raffasanttos.aincradmarket.progression.Attributes.set(p, io.github.raffasanttos.aincradmarket.progression.AttributeType.FOR, 16);
            io.github.raffasanttos.aincradmarket.progression.Attributes.set(p, io.github.raffasanttos.aincradmarket.progression.AttributeType.DES, 10);
            io.github.raffasanttos.aincradmarket.progression.WeaponRequirements.update(p);
            check(h, !io.github.raffasanttos.aincradmarket.progression.WeaponRequirements.penalized(p), "com o requisito, a penalidade ficou");
            check(h, io.github.raffasanttos.aincradmarket.progression.WeaponRequirements.of(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STICK)).isEmpty(), "graveto tem requisito");
        }, p);
    }
}
