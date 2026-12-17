package io.github.raffasanttos.aincradmarket.gametest;

import com.mojang.authlib.GameProfile;
import io.github.raffasanttos.aincradmarket.AincradMarket;
import io.github.raffasanttos.aincradmarket.economy.Col;
import io.github.raffasanttos.aincradmarket.progression.AttributeType;
import io.github.raffasanttos.aincradmarket.progression.Attributes;
import io.github.raffasanttos.aincradmarket.progression.Leveling;
import io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects;
import io.github.raffasanttos.aincradmarket.progression.unique.UniqueSkill;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** Habilidades únicas (Fase 4): abrem pelo atributo, ligam/desligam e não quebram a economia. */
@GameTestHolder(AincradMarket.MOD_ID)
@PrefixGameTestTemplate(false)
public class UniqueSkillTests {
    private static final String PLATFORM = "gametest/platform";

    private static ServerPlayer player(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "unique-test")) {
            @Override public boolean isSpectator() { return false; }
            @Override public boolean isCreative() { return false; }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player);
        Vec3 pos = helper.absoluteVec(new Vec3(1.5D, 1.0D, 1.5D));
        player.teleportTo(level, pos.x, pos.y, pos.z, 0.0F, 0.0F);
        Leveling.wipe(player);
        noSpawnProtection(player);
        return player;
    }

    /** O jogador recém-colocado fica 3 s invulnerável; no ambiente dev o campo tem o nome do mojmap. */
    private static void noSpawnProtection(ServerPlayer p) {
        try {
            var f = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            f.setAccessible(true);
            f.setInt(p, 0);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void run(GameTestHelper h, ServerPlayer p, Runnable body) {
        try {
            body.run();
            h.succeed();
        } finally {
            p.getServer().getPlayerList().remove(p);
        }
    }

    private static void check(GameTestHelper h, boolean ok, String msg) {
        if (!ok) h.fail(msg);
    }

    @GameTest(template = PLATFORM, batch = "unique")
    public static void unlocksByAttributeAndToggles(GameTestHelper h) {
        ServerPlayer p = player(h);
        run(h, p, () -> {
            Attributes.set(p, AttributeType.FOR, 4);
            check(h, !UniqueEffects.active(p, UniqueSkill.GOLPE_DE_ALMA), "abriu antes do requisito");
            Attributes.set(p, AttributeType.FOR, 5);
            check(h, UniqueEffects.active(p, UniqueSkill.GOLPE_DE_ALMA), "não abriu no requisito");
            check(h, UniqueSkill.GOLPE_DE_ALMA.skillLevel(5) == 1 && UniqueSkill.GOLPE_DE_ALMA.skillLevel(14) == 10, "nível da habilidade errado");
            UniqueEffects.setEnabled(p, UniqueSkill.GOLPE_DE_ALMA, false);
            check(h, !UniqueEffects.active(p, UniqueSkill.GOLPE_DE_ALMA), "desligada continuou ativa");
            UniqueEffects.setEnabled(p, UniqueSkill.GOLPE_DE_ALMA, true);
            check(h, UniqueEffects.active(p, UniqueSkill.GOLPE_DE_ALMA), "religada não voltou");
            check(h, UniqueSkill.soulChance(UniqueSkill.power(10_000)) <= 0.40, "chance passou do teto");
        });
    }

    @GameTest(template = PLATFORM, batch = "unique")
    public static void lastStandSavesFromLethalHit(GameTestHelper h) {
        ServerPlayer p = player(h);
        run(h, p, () -> {
            Attributes.set(p, AttributeType.VIT, 20);
            p.setHealth(p.getMaxHealth());
            boolean hit = p.hurt(p.damageSources().generic(), 1000F);
            check(h, hit, "o golpe nem acertou (invulnerável?)");
            check(h, p.isAlive() && p.getHealth() >= 1F, "Última Resistência não segurou: vida " + p.getHealth());
        });
    }

    @GameTest(template = PLATFORM, batch = "unique")
    public static void diamondSkinCutsDamage(GameTestHelper h) {
        ServerPlayer p = player(h);
        run(h, p, () -> {
            p.setHealth(p.getMaxHealth());
            p.hurt(p.damageSources().generic(), 10F);
            float plain = p.getMaxHealth() - p.getHealth();
            Attributes.set(p, AttributeType.VIT, 8);
            p.setHealth(p.getMaxHealth());
            p.invulnerableTime = 0;
            p.hurt(p.damageSources().generic(), 10F);
            float skin = p.getMaxHealth() - p.getHealth();
            check(h, skin < plain, "Pele de Diamante não reduziu: " + skin + " vs " + plain);
        });
    }

    @GameTest(template = PLATFORM, batch = "unique")
    public static void scholarAndColLootOnKill(GameTestHelper h) {
        ServerPlayer p = player(h);
        run(h, p, () -> {
            Zombie z = EntityType.ZOMBIE.create(h.getLevel());
            check(h, UniqueEffects.onKill(p, z, 100) == 100, "sem atributo mudou o XP");
            Attributes.set(p, AttributeType.INT, 18);
            Attributes.set(p, AttributeType.SOR, 10);
            long before = Col.get(p);
            long xp = UniqueEffects.onKill(p, z, 100);
            check(h, xp > 100, "Estudioso não aumentou o XP: " + xp);
            check(h, Col.get(p) > before, "Saque de Col não pagou");
        });
    }

    @GameTest(template = PLATFORM, batch = "unique")
    public static void marketSkillsNeverMakeInfiniteProfit(GameTestHelper h) {
        ServerPlayer p = player(h);
        run(h, p, () -> {
            Attributes.set(p, AttributeType.SOR, 5000);
            long buy = UniqueEffects.buyPrice(p, 100, 95);
            long sell = UniqueEffects.sellPrice(p, 95, 100);
            check(h, buy == 98 && sell == 97, "preços no ponto médio: compra " + buy + ", venda " + sell);
            check(h, buy > sell, "comprar e vender deu lucro: compra " + buy + ", venda " + sell);
            check(h, UniqueEffects.buyPrice(p, 1000, 500) < 1000, "Pechincha não deu desconto");
            check(h, UniqueEffects.sellPrice(p, 500, 1000) > 500, "Bom Vendedor não pagou a mais");
        });
    }
}
