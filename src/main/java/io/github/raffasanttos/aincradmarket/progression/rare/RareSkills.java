package io.github.raffasanttos.aincradmarket.progression.rare;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.raffasanttos.aincradmarket.AincradMarket;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.ModList;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Habilidades raras (as do Weapons of Miracles): cada uma tem um jeito próprio de ser conseguida, definido em
 * data/<ns>/rare_skills/*.json. Fontes: "boss" (primeira vitória contra o chefe), "feat" (façanha),
 * "merchant" (pergaminho do mercador, pago com moedas) e "treasure" (baú de estrutura).
 * Tudo depende do Epic Fight; sem ele (ou sem o mod da habilidade) nada acontece.
 */
public final class RareSkills {
    /** Uma habilidade rara e de onde ela vem. */
    public record Entry(String skill, String source, String boss, String feat, long goal, List<String> targets,
                        List<String> loot, double chance) {}

    private static List<Entry> entries = List.of();
    private static double merchantChance = 0.35;
    private static long merchantPrice = 25000;

    private RareSkills() {}

    public static List<Entry> all() {
        return entries;
    }

    public static double merchantChance() {
        return merchantChance;
    }

    public static long merchantPrice() {
        return merchantPrice;
    }

    public static boolean epicFight() {
        return ModList.get().isLoaded("epicfight");
    }

    /** O mod da habilidade está instalado (ex.: wom) e o Epic Fight também. */
    public static boolean available(Entry e) {
        if (!epicFight()) return false;
        ResourceLocation rl = ResourceLocation.tryParse(e.skill());
        return rl != null && ModList.get().isLoaded(rl.getNamespace())
                && io.github.raffasanttos.aincradmarket.compat.EpicFightLoadout.exists(e.skill());
    }

    /** O id é de uma habilidade que só sai pelos caminhos raros (fica fora do livro aleatório do Epic Fight). */
    public static boolean isRare(String skillId) {
        for (Entry e : entries) if (e.skill().equals(skillId)) return true;
        return false;
    }

    public static String name(String skillId) {
        if (!epicFight()) return skillId;
        String n = io.github.raffasanttos.aincradmarket.compat.EpicFightLoadout.displayName(skillId);
        return n.isEmpty() ? skillId : n;
    }

    public static boolean has(ServerPlayer p, String skillId) {
        return epicFight() && io.github.raffasanttos.aincradmarket.compat.EpicFightLoadout.hasLearned(p, skillId);
    }

    /** Ensina a habilidade e avisa no meio da tela, no estilo SAO. Devolve true se era nova. */
    public static boolean awaken(ServerPlayer p, String skillId, String reason) {
        if (!epicFight() || !io.github.raffasanttos.aincradmarket.compat.EpicFightLoadout.learnAny(p, skillId)) return false;
        String name = name(skillId);
        p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 60, 20));
        p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(name).withStyle(ChatFormatting.AQUA)));
        p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal("Habilidade despertada").withStyle(ChatFormatting.WHITE)));
        p.displayClientMessage(Component.literal("✦ Habilidade despertada: ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(name).withStyle(ChatFormatting.AQUA))
                .append(Component.literal("  (" + reason + ") — equipe em Perfil › Equipadas").withStyle(ChatFormatting.GRAY)), false);
        p.level().playSound(null, p.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8F, 1.4F);
        return true;
    }

    /** O livro de habilidade do Epic Fight com a habilidade dentro (o mesmo que cai dos mobs). */
    public static ItemStack book(String skillId) {
        Item item = BuiltInRegistries.ITEM.get(new ResourceLocation("epicfight", "skillbook"));
        if (item == Items.AIR) return ItemStack.EMPTY;
        ItemStack stack = new ItemStack(item);
        CompoundTag tag = stack.getOrCreateTag();
        tag.putString("skill", skillId);
        return stack;
    }

    /** A habilidade dentro de um livro do Epic Fight ("" se não for um). */
    public static String bookSkill(ItemStack stack) {
        if (stack.isEmpty() || stack.getTag() == null) return "";
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!"epicfight".equals(id.getNamespace()) || !"skillbook".equals(id.getPath())) return "";
        return stack.getTag().getString("skill");
    }

    // ---------------------------------------------------------------- dados

    public static final class Loader extends SimpleJsonResourceReloadListener {
        private static final Gson GSON = new Gson();

        public Loader() {
            super(GSON, "rare_skills");
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager rm, ProfilerFiller profiler) {
            List<Entry> list = new ArrayList<>();
            for (var file : files.entrySet()) {
                try {
                    JsonObject root = file.getValue().getAsJsonObject();
                    if (root.has("merchant")) {
                        JsonObject m = root.getAsJsonObject("merchant");
                        if (m.has("chance")) merchantChance = m.get("chance").getAsDouble();
                        if (m.has("price")) merchantPrice = m.get("price").getAsLong();
                    }
                    for (JsonElement el : root.getAsJsonArray("skills")) {
                        JsonObject o = el.getAsJsonObject();
                        list.add(new Entry(
                                o.get("skill").getAsString(),
                                o.get("source").getAsString(),
                                o.has("boss") ? o.get("boss").getAsString() : "",
                                o.has("feat") ? o.get("feat").getAsString() : "",
                                o.has("goal") ? o.get("goal").getAsLong() : 0,
                                strings(o, "targets"),
                                strings(o, "loot"),
                                o.has("chance") ? o.get("chance").getAsDouble() : 0.06));
                    }
                } catch (RuntimeException ex) {
                    AincradMarket.LOG.warn("rare_skills: arquivo inválido {}", file.getKey(), ex);
                }
            }
            entries = Collections.unmodifiableList(list);
            AincradMarket.LOG.info("rare_skills: {} habilidades raras carregadas", list.size());
        }

        private static List<String> strings(JsonObject o, String key) {
            List<String> out = new ArrayList<>();
            if (o.has(key)) for (JsonElement e : o.getAsJsonArray(key)) out.add(e.getAsString());
            return out;
        }
    }
}
