package io.github.raffasanttos.aincradmarket.gametest;

import com.mojang.authlib.GameProfile;
import io.github.raffasanttos.aincradmarket.AincradMarket;
import io.github.raffasanttos.aincradmarket.progression.Leveling;
import io.github.raffasanttos.aincradmarket.progression.skills.SkillTrees;
import io.github.raffasanttos.aincradmarket.progression.skills.SkillTrees.Result;
import io.github.raffasanttos.aincradmarket.progression.skills.TreeDefs;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** Árvores de habilidade (motor próprio) com pontos mistos (opção C): próprios por árvore + gerais do LV. */
@GameTestHolder(AincradMarket.MOD_ID)
@PrefixGameTestTemplate(false)
public class SkillTreeTests {
    private static final String PLATFORM = "gametest/platform";

    private static ServerPlayer player(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "tree-test")) {
            @Override public boolean isSpectator() { return false; }
            @Override public boolean isCreative() { return false; }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player);
        Vec3 pos = helper.absoluteVec(new Vec3(1.5D, 1.0D, 1.5D));
        player.teleportTo(level, pos.x, pos.y, pos.z, 0.0F, 0.0F);
        SkillTrees.reset(player);
        Leveling.wipe(player);
        return player;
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

    private static void unlock(GameTestHelper h, ServerPlayer p, String tree, String node) {
        Result r = SkillTrees.unlock(p, tree, node);
        check(h, r == Result.OK, "comprar " + tree + "/" + node + " deu " + r);
    }

    @GameTest(template = PLATFORM, batch = "trees")
    public static void allEightTreesLoad(GameTestHelper h) {
        check(h, SkillTrees.present(), "nenhuma árvore carregada");
        check(h, SkillTrees.loadedCategories() == 8, "árvores carregadas: " + SkillTrees.loadedCategories());
        for (String id : SkillTrees.CATEGORIES) check(h, TreeDefs.serverTree(id) != null, "faltou a árvore " + id);
        TreeDefs.Tree sword = TreeDefs.serverTree(SkillTrees.SWORD);
        check(h, sword.node("lamina2") != null, "nó de dados do Espadachim sumiu");
        // Nós do Epic Fight só existem com o Epic Fight (o ambiente de teste não tem).
        boolean ef = ModList.get().isLoaded("epicfight");
        check(h, (sword.node("swordmaster") != null) == ef, "nó do Epic Fight com epicfight=" + ef);
        check(h, TreeDefs.serverTree(SkillTrees.TRANSCENDENCE).locked(), "Transcendência deveria começar fechada");
        h.succeed();
    }

    @GameTest(template = PLATFORM, batch = "trees")
    public static void levelCurveMatchesOldTrees(GameTestHelper h) {
        // Mesmo custo do Pufferfish: 100 + 60·nível por nível.
        check(h, SkillTrees.levelOf(0) == 0 && SkillTrees.levelOf(99) == 0 && SkillTrees.levelOf(100) == 1, "nível 1 em 100 XP");
        check(h, SkillTrees.levelOf(259) == 1 && SkillTrees.levelOf(260) == 2, "nível 2 em 260 XP");
        for (int l = 0; l < 500; l += 7) {
            check(h, SkillTrees.levelOf(SkillTrees.xpAtLevel(l)) == l, "levelOf(xpAtLevel(" + l + "))");
            check(h, SkillTrees.levelOf(SkillTrees.xpAtLevel(l + 1) - 1) == l, "um XP antes do nível " + (l + 1));
        }
        h.succeed();
    }

    @GameTest(template = PLATFORM, batch = "trees")
    public static void generalPointsSharedAcrossTrees(GameTestHelper h) {
        ServerPlayer p = player(h);
        run(h, p, () -> {
            Leveling.setLevel(p, 6); // 5 pontos gerais
            check(h, SkillTrees.freeIn(p, SkillTrees.SWORD) == 5, "Espadachim deveria ver 5, viu " + SkillTrees.freeIn(p, SkillTrees.SWORD));
            check(h, SkillTrees.freeIn(p, SkillTrees.CRAFTER) == 5, "Artesão deveria ver 5");

            unlock(h, p, SkillTrees.SWORD, "postura"); // custa 1
            unlock(h, p, SkillTrees.SWORD, "lamina");  // custa 1
            check(h, SkillTrees.freeIn(p, SkillTrees.SWORD) == 3, "Espadachim depois de gastar 2: " + SkillTrees.freeIn(p, SkillTrees.SWORD));
            check(h, SkillTrees.freeIn(p, SkillTrees.CRAFTER) == 3, "os gerais gastos no Espadachim devem sumir do Artesão: "
                    + SkillTrees.freeIn(p, SkillTrees.CRAFTER));
            check(h, SkillTrees.generalFree(p) == 3, "gerais livres: " + SkillTrees.generalFree(p));
        });
    }

    @GameTest(template = PLATFORM, batch = "trees")
    public static void ownTreePointsStayInTheirTree(GameTestHelper h) {
        ServerPlayer p = player(h);
        run(h, p, () -> {
            SkillTrees.addXp(p, SkillTrees.CRAFTER, (int) SkillTrees.xpForLevel(0)); // 1 ponto próprio do Artesão
            check(h, SkillTrees.categoryLevel(p, SkillTrees.CRAFTER) == 1, "Artesão deveria estar no nível 1");
            check(h, SkillTrees.freeIn(p, SkillTrees.CRAFTER) == 1, "Artesão deveria ter 1 ponto próprio, tem " + SkillTrees.freeIn(p, SkillTrees.CRAFTER));
            check(h, SkillTrees.freeIn(p, SkillTrees.SWORD) == 0, "ponto do Artesão vazou para o Espadachim");

            unlock(h, p, SkillTrees.CRAFTER, "ferramentas");
            Leveling.setLevel(p, 2); // 1 geral
            check(h, SkillTrees.generalFree(p) == 1, "gastar ponto próprio não deve consumir geral");
        });
    }

    @GameTest(template = PLATFORM, batch = "trees")
    public static void nodesNeedParentAndPoints(GameTestHelper h) {
        ServerPlayer p = player(h);
        run(h, p, () -> {
            Leveling.setLevel(p, 3); // 2 gerais
            check(h, SkillTrees.unlock(p, SkillTrees.SWORD, "lamina") == Result.NEEDS_PARENT, "comprou nó sem a raiz");
            unlock(h, p, SkillTrees.SWORD, "postura");
            check(h, SkillTrees.unlock(p, SkillTrees.SWORD, "postura") == Result.ALREADY, "comprou a raiz duas vezes");
            unlock(h, p, SkillTrees.SWORD, "lamina");
            check(h, SkillTrees.unlock(p, SkillTrees.SWORD, "lamina2") == Result.NO_POINTS, "comprou sem pontos (custa 2)");
            check(h, SkillTrees.unlock(p, SkillTrees.SWORD, "nao_existe") == Result.NO_NODE, "nó inexistente");
            check(h, SkillTrees.unlock(p, SkillTrees.TRANSCENDENCE, "desperto") == Result.TREE_LOCKED, "Transcendência antes do LV 100");
        });
    }

    @GameTest(template = PLATFORM, batch = "trees")
    public static void rewardsApplyAndResetRemovesThem(GameTestHelper h) {
        ServerPlayer p = player(h);
        run(h, p, () -> {
            double base = p.getAttributeValue(Attributes.ARMOR);
            Leveling.setLevel(p, 2);
            unlock(h, p, SkillTrees.GUARD, "couraca"); // +2 de armadura
            check(h, Math.abs(p.getAttributeValue(Attributes.ARMOR) - (base + 2)) < 1e-6,
                    "armadura com Couraça: " + p.getAttributeValue(Attributes.ARMOR) + " (base " + base + ")");
            SkillTrees.apply(p); // reaplicar não pode somar de novo
            check(h, Math.abs(p.getAttributeValue(Attributes.ARMOR) - (base + 2)) < 1e-6, "bônus somou duas vezes");
            SkillTrees.reset(p);
            check(h, Math.abs(p.getAttributeValue(Attributes.ARMOR) - base) < 1e-6, "reset deixou o bônus de armadura");
        });
    }

    @GameTest(template = PLATFORM, batch = "trees")
    public static void resetRefundsAndTranscendenceOpensAt100(GameTestHelper h) {
        ServerPlayer p = player(h);
        run(h, p, () -> {
            TreeDefs.Tree trans = TreeDefs.serverTree(SkillTrees.TRANSCENDENCE);
            check(h, !SkillTrees.available(p, trans), "Transcendência aberta antes do LV 100");
            Leveling.setLevel(p, 100);
            check(h, SkillTrees.available(p, trans), "Transcendência não abriu no LV 100");

            unlock(h, p, SkillTrees.GUARD, "couraca");
            check(h, SkillTrees.generalFree(p) == 98, "gerais depois de 1 gasto: " + SkillTrees.generalFree(p));
            unlock(h, p, SkillTrees.TRANSCENDENCE, "desperto"); // custa 3, só gerais
            check(h, SkillTrees.generalFree(p) == 95, "gerais depois da Transcendência: " + SkillTrees.generalFree(p));
            SkillTrees.reset(p);
            check(h, SkillTrees.generalFree(p) == 99, "reset não devolveu: " + SkillTrees.generalFree(p));
            check(h, SkillTrees.spent(p, SkillTrees.GUARD) == 0, "reset deixou nós comprados");
        });
    }
}
