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

    // ---------------------------------------------------------------- 0.8.0 (substitutos do Just Leveling)

    @GameTest(template = PLATFORM, batch = "unique")
    public static void newSkillsKeepTheBitOrder(GameTestHelper h) {
        check(h, UniqueSkill.values().length == 33, "eram 33 habilidades: " + UniqueSkill.values().length);
        check(h, UniqueSkill.CACADOR_DE_TESOUROS.ordinal() == 21, "uma habilidade antiga mudou de posição");
        check(h, UniqueSkill.FOLEGO_PROFUNDO.ordinal() == 22 && UniqueSkill.MAOS_HABILIDOSAS.ordinal() == 32, "as novas não estão no fim");
        h.succeed();
    }

    @GameTest(template = PLATFORM, batch = "unique")
    public static void reachFollowsAttributeAndToggle(GameTestHelper h) {
        ServerPlayer p = player(h);
        run(h, p, () -> {
            double attack = p.getAttributeValue(net.minecraftforge.common.ForgeMod.ENTITY_REACH.get());
            double block = p.getAttributeValue(net.minecraftforge.common.ForgeMod.BLOCK_REACH.get());
            Attributes.set(p, AttributeType.DES, 22);
            Attributes.set(p, AttributeType.OFI, 8);
            check(h, p.getAttributeValue(net.minecraftforge.common.ForgeMod.ENTITY_REACH.get()) > attack, "Longo Alcance não aumentou o alcance");
            check(h, p.getAttributeValue(net.minecraftforge.common.ForgeMod.BLOCK_REACH.get()) > block, "Braço Longo não aumentou o alcance");
            UniqueEffects.setEnabled(p, UniqueSkill.LONGO_ALCANCE, false);
            UniqueEffects.setEnabled(p, UniqueSkill.BRACO_LONGO, false);
            check(h, p.getAttributeValue(net.minecraftforge.common.ForgeMod.ENTITY_REACH.get()) == attack, "desligar não tirou o alcance de ataque");
            check(h, p.getAttributeValue(net.minecraftforge.common.ForgeMod.BLOCK_REACH.get()) == block, "desligar não tirou o alcance de bloco");
        });
    }

    @GameTest(template = PLATFORM, batch = "unique")
    public static void potionsLastLongerAndGetStronger(GameTestHelper h) {
        ServerPlayer p = player(h);
        run(h, p, () -> {
            Attributes.set(p, AttributeType.INT, 20);
            var potion = net.minecraft.world.item.alchemy.PotionUtils.setPotion(
                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.POTION), net.minecraft.world.item.alchemy.Potions.SWIFTNESS);
            p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED, 3600, 0));
            p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WEAKNESS, 600, 0));
            UniqueEffects.onDrink(new net.minecraftforge.event.entity.living.LivingEntityUseItemEvent.Finish(p, potion, 0,
                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GLASS_BOTTLE)));
            var speed = p.getEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED);
            check(h, speed != null && speed.getAmplifier() == 1, "Alquimista não subiu o nível");
            check(h, speed != null && speed.getDuration() > 3600, "Essência Duradoura não alongou: " + (speed == null ? 0 : speed.getDuration()));
            check(h, p.getEffect(net.minecraft.world.effect.MobEffects.WEAKNESS).getDuration() == 600, "mexeu num efeito que não veio da poção");
        });
    }

    @GameTest(template = PLATFORM, batch = "unique")
    public static void pearlStopsHurting(GameTestHelper h) {
        ServerPlayer p = player(h);
        run(h, p, () -> {
            var pearl = new net.minecraft.world.entity.projectile.ThrownEnderpearl(h.getLevel(), p);
            var hit = net.minecraft.world.phys.BlockHitResult.miss(p.position(), net.minecraft.core.Direction.UP, p.blockPosition());
            var plain = net.minecraftforge.event.ForgeEventFactory.onEnderPearlLand(p, p.getX(), p.getY(), p.getZ(), pearl, 5F, hit);
            check(h, plain.getAttackDamage() == 5F, "sem a habilidade o dano mudou");
            Attributes.set(p, AttributeType.INT, 12);
            var safe = net.minecraftforge.event.ForgeEventFactory.onEnderPearlLand(p, p.getX(), p.getY(), p.getZ(), pearl, 5F, hit);
            check(h, safe.getAttackDamage() == 0F, "Passo do Ender não tirou o dano");
        });
    }

    @GameTest(template = PLATFORM, batch = "unique")
    public static void craftRefundNeedsTwoKinds(GameTestHelper h) {
        ServerPlayer p = player(h);
        run(h, p, () -> {
            Attributes.set(p, AttributeType.OFI, 5000);
            var block = new net.minecraft.world.SimpleContainer(9);
            for (int i = 0; i < 9; i++) block.setItem(i, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT));
            var torch = new net.minecraft.world.SimpleContainer(9);
            torch.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COAL));
            torch.setItem(3, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STICK));
            for (int i = 0; i < 200; i++) {
                net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new net.minecraftforge.event.entity.player.PlayerEvent.ItemCraftedEvent(p,
                        new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_BLOCK), block));
            }
            check(h, p.getInventory().countItem(net.minecraft.world.item.Items.IRON_INGOT) == 0, "devolveu ingrediente de receita de compactar");
            for (int i = 0; i < 200; i++) {
                net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new net.minecraftforge.event.entity.player.PlayerEvent.ItemCraftedEvent(p,
                        new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.TORCH, 4), torch));
            }
            int back = p.getInventory().countItem(net.minecraft.world.item.Items.COAL) + p.getInventory().countItem(net.minecraft.world.item.Items.STICK);
            check(h, back > 20 && back < 90, "Mãos Habilidosas devolveu " + back + " de 200 (esperado ~25%)");
        });
    }

    @GameTest(template = PLATFORM, batch = "unique")
    public static void snowStepAndAnchor(GameTestHelper h) {
        ServerPlayer p = player(h);
        run(h, p, () -> {
            check(h, !net.minecraft.world.level.block.PowderSnowBlock.canEntityWalkOnPowderSnow(p), "andou na neve fofa sem a habilidade");
            check(h, p.canFreeze(), "não congelava sem a habilidade");
            Attributes.set(p, AttributeType.VIT, 15);
            check(h, net.minecraft.world.level.block.PowderSnowBlock.canEntityWalkOnPowderSnow(p), "Passo de Neve não deixou andar na neve fofa");
            check(h, !p.canFreeze(), "Passo de Neve não tirou o congelamento");
            var levitation = new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.LEVITATION, 200);
            check(h, p.canBeAffected(levitation), "levitação comum foi bloqueada");
            var bullet = EntityType.SHULKER_BULLET.create(h.getLevel());
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new net.minecraftforge.event.entity.ProjectileImpactEvent(bullet,
                    new net.minecraft.world.phys.EntityHitResult(p)));
            check(h, !p.canBeAffected(levitation), "Âncora não bloqueou a levitação do shulker");
        });
    }
}
