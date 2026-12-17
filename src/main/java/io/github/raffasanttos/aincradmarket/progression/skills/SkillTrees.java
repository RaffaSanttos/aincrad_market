package io.github.raffasanttos.aincradmarket.progression.skills;

import io.github.raffasanttos.aincradmarket.AincradMarket;
import io.github.raffasanttos.aincradmarket.Config;
import io.github.raffasanttos.aincradmarket.progression.Leveling;
import io.github.raffasanttos.aincradmarket.progression.ProgressionData;
import io.github.raffasanttos.aincradmarket.progression.ProgressionNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraftforge.registries.ForgeRegistries;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Árvores de habilidade do Aincrad Market (motor próprio; antes era o Pufferfish's Skills).
 * As definições vêm de data/aincradmarket/skill_trees ({@link TreeDefs}); o progresso fica em {@link ProgressionData}.
 *
 * Pontos no modelo misto (opção C do plano):
 *   - cada árvore com XP próprio dá 1 ponto próprio por nível dela, que só vale nela;
 *   - o LV dá pontos gerais, que valem em qualquer árvore e são gastos depois dos próprios:
 *   usados_c = max(0, gastos_c − próprios_c)
 *   gerais_livres = gerais − Σ usados_c
 *   livres_c = max(0, próprios_c − gastos_c) + gerais_livres
 */
public final class SkillTrees {
    public static final String SWORD = "espadachim", GUARD = "guardiao", WANDERER = "andarilho", ARCHER = "atirador",
            CRAFTER = "artesao", EXPLORER = "explorador", MERCHANT = "mercador", TRANSCENDENCE = "transcendencia";
    public static final List<String> CATEGORIES = List.of(SWORD, GUARD, WANDERER, ARCHER, CRAFTER, EXPLORER, MERCHANT, TRANSCENDENCE);

    /** Por que a compra de um nó falhou. */
    public enum Result { OK, NO_TREE, TREE_LOCKED, NO_NODE, ALREADY, NEEDS_PARENT, NO_POINTS, DISABLED }

    /** Jogadores com XP de árvore mudado e ainda não mandado ao cliente. */
    private static final Set<UUID> dirty = ConcurrentHashMap.newKeySet();

    private SkillTrees() {}

    public static boolean present() {
        return !TreeDefs.server().isEmpty();
    }

    public static int loadedCategories() {
        return TreeDefs.server().size();
    }

    public static int transcendenceLevel() {
        return Config.TRANSCENDENCE_LEVEL.get();
    }

    // ---------------------------------------------------------------- nível da árvore

    /** XP para passar do nível {@code level} da árvore ao seguinte. */
    public static long xpForLevel(int level) {
        return 100L + level * 60L;
    }

    /** XP total para chegar ao nível {@code level}: soma de 100 + 60·i para i < level. */
    public static long xpAtLevel(int level) {
        return 100L * level + 30L * level * (level - 1L);
    }

    public static int levelOf(long totalXp) {
        // Raiz de 30L² + 70L − xp = 0, depois acerta o arredondamento.
        int l = (int) Math.max(0, Math.floor((-70 + Math.sqrt(4900.0 + 120.0 * totalXp)) / 60.0));
        while (xpAtLevel(l + 1) <= totalXp) l++;
        while (l > 0 && xpAtLevel(l) > totalXp) l--;
        return l;
    }

    // ---------------------------------------------------------------- pontos

    private static ProgressionData.Entry entry(ServerPlayer p) {
        return Leveling.entry(p);
    }

    public static boolean available(ServerPlayer p, TreeDefs.Tree t) {
        return !t.locked() || entry(p).level >= transcendenceLevel();
    }

    public static int categoryLevel(ServerPlayer p, String id) {
        TreeDefs.Tree t = TreeDefs.serverTree(id);
        return t == null || !t.ownXp() ? 0 : levelOf(entry(p).tree(id).xp);
    }

    public static int spent(ServerPlayer p, String id) {
        TreeDefs.Tree t = TreeDefs.serverTree(id);
        if (t == null) return 0;
        int sum = 0;
        for (String n : entry(p).tree(id).unlocked) {
            TreeDefs.Node node = t.node(n);
            if (node != null) sum += node.cost();
        }
        return sum;
    }

    /** Pontos gerais (do LV) ainda livres. */
    public static long generalFree(ServerPlayer p) {
        long used = 0;
        for (TreeDefs.Tree t : TreeDefs.server()) used += Math.max(0, spent(p, t.id()) - categoryLevel(p, t.id()));
        return Math.max(0, entry(p).skillPoints - used);
    }

    /** Pontos que o jogador pode gastar nesta árvore agora (próprios livres + gerais livres). */
    public static long freeIn(ServerPlayer p, String id) {
        TreeDefs.Tree t = TreeDefs.serverTree(id);
        if (t == null || !available(p, t)) return 0;
        return Math.max(0, categoryLevel(p, id) - spent(p, id)) + generalFree(p);
    }

    /** Mantido para quem chamava o motor antigo: devolve os gerais livres. */
    public static long recompute(ServerPlayer p) {
        return generalFree(p);
    }

    public static boolean isUnlocked(ServerPlayer p, String tree, String node) {
        return entry(p).tree(tree).unlocked.contains(node);
    }

    // ---------------------------------------------------------------- XP de uso

    /** XP de uso de uma árvore (proficiência). */
    public static void addXp(ServerPlayer p, String id, int amount) {
        if (amount <= 0 || !Leveling.enabled() || p.isCreative()) return;
        TreeDefs.Tree t = TreeDefs.serverTree(id);
        if (t == null || !t.ownXp()) return;
        ProgressionData data = ProgressionData.get(p.server);
        ProgressionData.TreeProgress tp = data.entry(p.getUUID()).tree(id);
        int before = levelOf(tp.xp);
        long add = Math.max(1, Math.round(amount * Config.TREE_XP_MULTIPLIER.get()));
        tp.xp = tp.xp > Long.MAX_VALUE - add ? Long.MAX_VALUE : tp.xp + add;
        data.setDirty();
        int after = levelOf(tp.xp);
        io.github.raffasanttos.aincradmarket.progression.ProgressionNetwork.XpGain.send(p, t.title(), add, false,
                tp.xp - xpAtLevel(after), xpForLevel(after));
        if (after > before) {
            announce(p, t, after, after - before);
            Leveling.sync(p);
        } else {
            dirty.add(p.getUUID());
        }
    }

    private static void announce(ServerPlayer p, TreeDefs.Tree t, int level, int gained) {
        if (p.connection == null) return;
        p.displayClientMessage(Component.literal(t.title() + " ").withStyle(ChatFormatting.AQUA)
                .append(Component.literal("nível " + level).withStyle(ChatFormatting.WHITE))
                .append(Component.literal("  +" + gained + (gained == 1 ? " ponto" : " pontos")).withStyle(ChatFormatting.GOLD)), true);
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.5F, 1.6F);
    }

    /** A cada 2 s: manda o XP das árvores se mudou. */
    public static void tick(ServerPlayer p) {
        if (dirty.remove(p.getUUID())) sync(p);
    }

    public static void forget(UUID id) {
        dirty.remove(id);
    }

    // ---------------------------------------------------------------- compra e respec

    public static Result unlock(ServerPlayer p, String treeId, String nodeId) {
        if (!Leveling.enabled()) return Result.DISABLED;
        TreeDefs.Tree t = TreeDefs.serverTree(treeId);
        if (t == null) return Result.NO_TREE;
        if (!available(p, t)) return Result.TREE_LOCKED;
        TreeDefs.Node node = t.node(nodeId);
        if (node == null) return Result.NO_NODE;
        ProgressionData data = ProgressionData.get(p.server);
        ProgressionData.TreeProgress tp = data.entry(p.getUUID()).tree(treeId);
        if (tp.unlocked.contains(nodeId)) return Result.ALREADY;
        if (node.parent() != null && !tp.unlocked.contains(node.parent())) return Result.NEEDS_PARENT;
        if (freeIn(p, treeId) < node.cost()) return Result.NO_POINTS;

        tp.unlocked.add(nodeId);
        data.setDirty();
        for (TreeDefs.Reward r : node.rewards()) if (r.isCommand()) run(p, r.unlock());
        apply(p);
        Leveling.sync(p);
        return Result.OK;
    }

    /** Respec das árvores: desfaz os nós (e as skills do Epic Fight que eles deram) e devolve os pontos. O XP fica. */
    public static void reset(ServerPlayer p) {
        ProgressionData data = ProgressionData.get(p.server);
        ProgressionData.Entry e = data.entry(p.getUUID());
        for (TreeDefs.Tree t : TreeDefs.server()) {
            List<String> nodes = new ArrayList<>(e.tree(t.id()).unlocked);
            for (int i = nodes.size() - 1; i >= 0; i--) {
                TreeDefs.Node node = t.node(nodes.get(i));
                if (node != null) for (TreeDefs.Reward r : node.rewards()) if (r.isCommand()) run(p, r.lock());
            }
        }
        for (ProgressionData.TreeProgress tp : e.trees.values()) tp.unlocked.clear();
        data.setDirty();
        apply(p);
        Leveling.sync(p);
    }

    /** "epicfight skill add @s <slot> <skill>": aprender, e só equipar se o espaço estiver vazio. */
    private static final java.util.regex.Pattern EF_ADD =
            java.util.regex.Pattern.compile("^/?epicfight skill add @s (\\w+) (\\S+)$");

    private static void run(ServerPlayer p, String command) {
        if (command == null || command.isBlank()) return;
        java.util.regex.Matcher m = EF_ADD.matcher(command.trim());
        if (m.matches() && net.minecraftforge.fml.ModList.get().isLoaded("epicfight")) {
            try {
                if (io.github.raffasanttos.aincradmarket.compat.EpicFightLoadout.learn(p, m.group(1), m.group(2))) return;
            } catch (RuntimeException | LinkageError ex) {
                AincradMarket.LOG.warn("Não consegui aprender {} pelo Epic Fight; usando o comando", m.group(2), ex);
            }
        }
        try {
            p.server.getCommands().performPrefixedCommand(
                    p.createCommandSourceStack().withPermission(2).withSuppressedOutput(), command);
        } catch (RuntimeException ex) {
            AincradMarket.LOG.warn("Comando de recompensa falhou: {}", command, ex);
        }
    }

    // ---------------------------------------------------------------- atributos

    private static UUID modifierId(String tree, String node, int index) {
        return UUID.nameUUIDFromBytes(("aincradmarket:tree:" + tree + ":" + node + ":" + index).getBytes(StandardCharsets.UTF_8));
    }

    /** Reaplica os bônus de atributo de todos os nós comprados (no login, ao renascer e a cada compra). */
    public static void apply(ServerPlayer p) {
        ProgressionData.Entry e = entry(p);
        boolean on = Leveling.enabled();
        for (TreeDefs.Tree t : TreeDefs.server()) {
            Set<String> unlocked = e.tree(t.id()).unlocked;
            for (TreeDefs.Node node : t.nodes()) {
                for (int i = 0; i < node.rewards().size(); i++) {
                    TreeDefs.Reward r = node.rewards().get(i);
                    if (!r.isAttribute()) continue;
                    Attribute attr = ForgeRegistries.ATTRIBUTES.getValue(r.attribute());
                    AttributeInstance inst = attr == null ? null : p.getAttribute(attr);
                    if (inst == null) continue;
                    UUID id = modifierId(t.id(), node.id(), i);
                    inst.removeModifier(id);
                    if (on && unlocked.contains(node.id())) {
                        inst.addTransientModifier(new AttributeModifier(id, "Aincrad " + t.id() + "/" + node.id(), r.value(), r.op()));
                    }
                }
            }
        }
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
    }

    // ---------------------------------------------------------------- rede

    /** Manda as definições das árvores (no login e depois de um /reload). */
    public static void syncDefs(ServerPlayer p) {
        if (p.connection != null) ProgressionNetwork.send(p, new ProgressionNetwork.TreeDefsMsg(TreeDefs.serverRaw()));
    }

    /** Manda o progresso de todas as árvores. */
    public static void sync(ServerPlayer p) {
        if (p.connection == null) return;
        dirty.remove(p.getUUID());
        ProgressionData.Entry e = entry(p);
        List<ProgressionNetwork.TreeState> states = new ArrayList<>();
        for (TreeDefs.Tree t : TreeDefs.server()) {
            ProgressionData.TreeProgress tp = e.tree(t.id());
            int level = t.ownXp() ? levelOf(tp.xp) : 0;
            long into = t.ownXp() ? tp.xp - xpAtLevel(level) : 0;
            states.add(new ProgressionNetwork.TreeState(t.id(), available(p, t), level, into, xpForLevel(level),
                    freeIn(p, t.id()), List.copyOf(tp.unlocked)));
        }
        ProgressionNetwork.send(p, new ProgressionNetwork.TreeSync(generalFree(p), transcendenceLevel(), states));
    }
}
