package io.github.raffasanttos.aincradmarket.client;

import io.github.raffasanttos.aincradmarket.progression.ProgressionNetwork;
import io.github.raffasanttos.aincradmarket.progression.skills.TreeDefs;
import net.minecraft.client.Minecraft;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Árvores de habilidade no cliente: as definições e o progresso que o servidor mandou. */
public final class ClientTrees {
    private static List<TreeDefs.Tree> trees = List.of();
    private static Map<String, ProgressionNetwork.TreeState> states = Map.of();
    private static long generalFree;
    private static int transcendenceLevel = 100;

    private ClientTrees() {}

    public static void defs(Map<String, String> raw) {
        trees = TreeDefs.parse(raw);
        changed();
    }

    public static void update(ProgressionNetwork.TreeSync s) {
        Map<String, ProgressionNetwork.TreeState> m = new HashMap<>();
        for (ProgressionNetwork.TreeState t : s.trees()) m.put(t.id(), t);
        states = m;
        generalFree = s.generalFree();
        transcendenceLevel = s.transcendenceLevel();
        changed();
    }

    private static void changed() {
        if (Minecraft.getInstance().screen instanceof SkillTreeScreen screen) screen.refresh();
    }

    public static void reset() {
        trees = List.of();
        states = Map.of();
        generalFree = 0;
    }

    public static List<TreeDefs.Tree> trees() {
        return trees;
    }

    public static ProgressionNetwork.TreeState state(String tree) {
        return states.get(tree);
    }

    public static long generalFree() {
        return generalFree;
    }

    public static int transcendenceLevel() {
        return transcendenceLevel;
    }

    public static boolean available(TreeDefs.Tree t) {
        ProgressionNetwork.TreeState s = states.get(t.id());
        return s != null && s.available();
    }

    public static boolean unlocked(TreeDefs.Tree t, TreeDefs.Node n) {
        ProgressionNetwork.TreeState s = states.get(t.id());
        return s != null && s.unlocked().contains(n.id());
    }

    /** O nó já pode ser comprado (pai comprado ou raiz), mesmo que faltem pontos. */
    public static boolean reachable(TreeDefs.Tree t, TreeDefs.Node n) {
        if (!available(t) || unlocked(t, n)) return false;
        return n.parent() == null || states.get(t.id()).unlocked().contains(n.parent());
    }

    public static long free(TreeDefs.Tree t) {
        ProgressionNetwork.TreeState s = states.get(t.id());
        return s == null ? 0 : s.free();
    }

    /** null se dá para comprar; senão, o motivo (para a tela). */
    public static String blocker(TreeDefs.Tree t, TreeDefs.Node n) {
        if (!ClientProgression.active()) return "O LV próprio está desligado";
        if (unlocked(t, n)) return "Já aprendida";
        if (!available(t)) return "Abre no LV " + transcendenceLevel;
        if (!reachable(t, n)) {
            TreeDefs.Node parent = t.node(n.parent());
            return "Aprenda antes: " + (parent == null ? "?" : parent.title());
        }
        long free = free(t);
        if (free < n.cost()) return "Faltam " + (n.cost() - free) + (n.cost() - free == 1 ? " ponto" : " pontos");
        return null;
    }

    public static void unlock(TreeDefs.Tree t, TreeDefs.Node n) {
        ProgressionNetwork.UnlockNode.request(t.id(), n.id());
    }
}
