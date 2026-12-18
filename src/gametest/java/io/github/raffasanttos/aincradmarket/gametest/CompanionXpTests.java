package io.github.raffasanttos.aincradmarket.gametest;

import com.mojang.authlib.GameProfile;
import io.github.raffasanttos.aincradmarket.AincradMarket;
import io.github.raffasanttos.aincradmarket.progression.Companions;
import io.github.raffasanttos.aincradmarket.progression.Leveling;
import io.github.raffasanttos.aincradmarket.progression.ProgressionData;
import io.github.raffasanttos.aincradmarket.progression.skills.SkillTrees;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** O que um companheiro faz (abate, dano recebido, colheita) conta para o dono. */
@GameTestHolder(AincradMarket.MOD_ID)
@PrefixGameTestTemplate(false)
public class CompanionXpTests {
    private static final String PLATFORM = "gametest/platform";

    private static ServerPlayer player(GameTestHelper helper, int x, int z) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "pet-test")) {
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

    private static void run(GameTestHelper h, Runnable body, ServerPlayer p) {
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

    private static long treeXp(ServerPlayer p, String id) {
        return ProgressionData.get(p.server).entry(p.getUUID()).tree(id).xp;
    }

    private static Wolf pet(GameTestHelper h, ServerPlayer owner) {
        Wolf wolf = h.spawn(EntityType.WOLF, 2, 1, 2);
        wolf.tame(owner);
        return wolf;
    }

    @GameTest(template = PLATFORM, batch = "lv_companion")
    public static void tamedPetBelongsToOwner(GameTestHelper h) {
        ServerPlayer p = player(h, 1, 1);
        run(h, () -> {
            check(h, Companions.owner(pet(h, p)) == p, "lobo domado não tem o jogador como dono");
            check(h, Companions.owner(h.spawn(EntityType.WOLF, 3, 1, 3)) == null, "lobo selvagem virou companheiro");
            check(h, Companions.owner(p) == null, "o próprio jogador virou companheiro");
        }, p);
    }

    @GameTest(template = PLATFORM, batch = "lv_companion")
    public static void petKillGivesOwnerXp(GameTestHelper h) {
        ServerPlayer p = player(h, 1, 1);
        run(h, () -> {
            Leveling.setLevel(p, 30); // LV alto: o XP do teste não sobe de nível
            Wolf wolf = pet(h, p);
            Zombie zombie = h.spawn(EntityType.ZOMBIE, 3, 1, 3);
            zombie.hurt(h.getLevel().damageSources().mobAttack(wolf), 1000.0F);
            check(h, Leveling.entry(p).xp == 24, "XP do dono depois do lobo matar o zumbi: " + Leveling.entry(p).xp);
            if (SkillTrees.present())
                check(h, treeXp(p, SkillTrees.SWORD) > 0, "o abate do lobo não subiu o Espadachim");
        }, p);
    }

    @GameTest(template = PLATFORM, batch = "lv_companion")
    public static void petTakingHitsRaisesGuardian(GameTestHelper h) {
        ServerPlayer p = player(h, 1, 1);
        run(h, () -> {
            Wolf wolf = pet(h, p);
            Zombie zombie = h.spawn(EntityType.ZOMBIE, 3, 1, 3);
            wolf.hurt(h.getLevel().damageSources().mobAttack(zombie), 2.0F);
            if (SkillTrees.present())
                check(h, treeXp(p, SkillTrees.GUARD) > 0, "o dano no lobo não subiu o Guardião");
        }, p);
    }

    @GameTest(template = PLATFORM, batch = "lv_companion")
    public static void companionHarvestRaisesCrafter(GameTestHelper h) {
        ServerPlayer p = player(h, 1, 1);
        run(h, () -> {
            Wolf wolf = pet(h, p);
            BlockPos farm = h.absolutePos(new BlockPos(3, 1, 1));
            h.getLevel().setBlockAndUpdate(farm.below(), Blocks.FARMLAND.defaultBlockState());
            h.getLevel().setBlockAndUpdate(farm, ((CropBlock) Blocks.WHEAT).getStateForAge(7));
            h.getLevel().destroyBlock(farm, false, wolf);
            if (SkillTrees.present())
                check(h, treeXp(p, SkillTrees.CRAFTER) > 0, "a colheita do companheiro não subiu o Artesão");

            long before = SkillTrees.present() ? treeXp(p, SkillTrees.CRAFTER) : 0;
            h.getLevel().setBlockAndUpdate(farm, ((CropBlock) Blocks.WHEAT).getStateForAge(2));
            h.getLevel().destroyBlock(farm, false, wolf);
            if (SkillTrees.present())
                check(h, treeXp(p, SkillTrees.CRAFTER) == before, "trigo verde deu XP de Artesão");
        }, p);
    }
}
