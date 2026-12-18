package io.github.raffasanttos.aincradmarket.progression.rare;

import io.github.raffasanttos.aincradmarket.progression.rare.RareSkills.Entry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;

import java.util.UUID;

/**
 * Os quatro caminhos das habilidades raras: troféus de chefe, façanhas, tesouros (o mercador fica em
 * TravelingMerchant). Também tira as raras do livro aleatório que o Epic Fight solta dos mobs.
 */
public final class RareSkillEvents {
    /** Contadores das façanhas: ficam no jogador (persistem depois da morte). */
    private static final String FEATS = "aincradmarket_feats";
    /** Quem bateu no chefe (lista de UUIDs), para dar o troféu só a quem lutou. */
    private static final String FIGHTERS = "aincradmarket_fighters";

    private RareSkillEvents() {}

    // ---------------------------------------------------------------- façanhas

    public static CompoundTag feats(Player p) {
        CompoundTag persisted = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        CompoundTag feats = persisted.getCompound(FEATS);
        persisted.put(FEATS, feats);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
        return feats;
    }

    public static long progress(Player p, Entry e) {
        return feats(p).getLong(e.skill());
    }

    /** Soma em todas as façanhas desse tipo e desperta as que chegaram à meta. */
    public static void count(ServerPlayer p, String feat, long amount) {
        if (RareSkills.all().isEmpty() || !RareSkills.epicFight()) return;
        CompoundTag feats = null;
        for (Entry e : RareSkills.all()) {
            if (!"feat".equals(e.source()) || !matches(e.feat(), feat)) continue;
            if (feats == null) feats = feats(p);
            long now = feats.getLong(e.skill()) + amount;
            feats.putLong(e.skill(), now);
            if (now >= e.goal() && RareSkills.available(e) && !RareSkills.has(p, e.skill())) {
                RareSkills.awaken(p, e.skill(), "façanha");
            }
        }
    }

    /** "block_or_dodge" soma bloqueios, defesas perfeitas e esquivas; "block" também conta defesas perfeitas. */
    private static boolean matches(String entryFeat, String happened) {
        if (entryFeat.equals(happened)) return true;
        if (entryFeat.equals("block") && happened.equals("parry")) return true;
        return entryFeat.equals("block_or_dodge") && (happened.equals("block") || happened.equals("parry") || happened.equals("dodge"));
    }

    /** Valor absoluto (ex.: distância corrida, que vem das estatísticas do Minecraft). */
    private static void set(ServerPlayer p, String feat, long value) {
        for (Entry e : RareSkills.all()) {
            if (!"feat".equals(e.source()) || !e.feat().equals(feat)) continue;
            CompoundTag feats = feats(p);
            if (feats.getLong(e.skill()) == value) continue;
            feats.putLong(e.skill(), value);
            if (value >= e.goal() && RareSkills.available(e) && !RareSkills.has(p, e.skill())) {
                RareSkills.awaken(p, e.skill(), "façanha");
            }
        }
    }

    /** Liga as escutas do Epic Fight sempre que o jogador entra no mundo (inclusive depois de morrer). */
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide || !(event.getEntity() instanceof ServerPlayer p) || !RareSkills.epicFight()) return;
        try {
            io.github.raffasanttos.aincradmarket.compat.EpicFightLoadout.watchFeats(p, (pl, feat) -> count(pl, feat, 1));
        } catch (RuntimeException | LinkageError ex) {
            io.github.raffasanttos.aincradmarket.AincradMarket.LOG.warn("Não consegui ligar as façanhas ao Epic Fight", ex);
        }
    }

    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 0) return;
        if (RareSkills.all().isEmpty()) return;
        // Meditação: agachado, no chão e parado.
        if (p.isShiftKeyDown() && p.onGround() && p.getDeltaMovement().horizontalDistanceSqr() < 1.0E-4) count(p, "meditate", 20);
        set(p, "sprint_cm", p.getStats().getValue(Stats.CUSTOM.get(Stats.SPRINT_ONE_CM)));
    }

    public static void onHurt(LivingHurtEvent event) {
        DamageSource src = event.getSource();
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        if (victim instanceof ServerPlayer p && src.getDirectEntity() instanceof AbstractArrow) count(p, "arrow_hit", 1);
        if (src.getEntity() instanceof ServerPlayer p && src.getDirectEntity() == p) {
            if (p.isSprinting()) count(p, "dash_hit", 1);
            if (isBoss(victim)) {
                CompoundTag data = victim.getPersistentData();
                ListTag list = data.getList(FIGHTERS, Tag.TAG_STRING);
                String id = p.getUUID().toString();
                boolean found = false;
                for (Tag t : list) if (t.getAsString().equals(id)) found = true;
                if (!found) {
                    list.add(StringTag.valueOf(id));
                    data.put(FIGHTERS, list);
                }
            }
        }
    }

    public static void onDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || RareSkills.all().isEmpty()) return;
        String type = BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType()).toString();

        // Troféus: todos que lutaram e ainda não têm a habilidade.
        for (Entry e : RareSkills.all()) {
            if (!"boss".equals(e.source()) || !e.boss().equals(type) || !RareSkills.available(e)) continue;
            for (Tag t : victim.getPersistentData().getList(FIGHTERS, Tag.TAG_STRING)) {
                try {
                    Player pl = victim.level().getPlayerByUUID(UUID.fromString(t.getAsString()));
                    if (pl instanceof ServerPlayer sp && sp.distanceToSqr(victim) < 128 * 128) {
                        RareSkills.awaken(sp, e.skill(), "vitória sobre " + victim.getType().getDescription().getString());
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
        }

        // Façanhas de abate.
        if (event.getSource().getEntity() instanceof ServerPlayer p) {
            for (Entry e : RareSkills.all()) {
                if ("feat".equals(e.source()) && "kill".equals(e.feat()) && e.targets().contains(type)) {
                    CompoundTag feats = feats(p);
                    long now = feats.getLong(e.skill()) + 1;
                    feats.putLong(e.skill(), now);
                    if (now >= e.goal() && RareSkills.available(e) && !RareSkills.has(p, e.skill())) RareSkills.awaken(p, e.skill(), "façanha");
                }
            }
            if (event.getSource().getDirectEntity() == p && p.getMainHandItem().isEmpty()) count(p, "unarmed_kill", 1);
            if (p.getHealth() < p.getMaxHealth() * 0.2F) count(p, "low_health_kill", 1);
        }
    }

    private static boolean isBoss(LivingEntity e) {
        String type = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
        for (Entry en : RareSkills.all()) if ("boss".equals(en.source()) && en.boss().equals(type)) return true;
        return false;
    }

    // ---------------------------------------------------------------- livros

    /** O livro aleatório do Epic Fight não traz mais as habilidades raras. */
    public static void onDrops(LivingDropsEvent event) {
        if (RareSkills.all().isEmpty()) return;
        event.getDrops().removeIf(drop -> RareSkills.isRare(RareSkills.bookSkill(drop.getItem())));
    }

    /** Tesouros: um livro raro com chance pequena nos baús das estruturas escolhidas (chamado pelo RareTreasureModifier). */
    public static void addTreasure(String table, it.unimi.dsi.fastutil.objects.ObjectArrayList<ItemStack> loot, net.minecraft.util.RandomSource rnd) {
        if (!RareSkills.epicFight()) return;
        for (Entry e : RareSkills.all()) {
            if (!"treasure".equals(e.source()) || !RareSkills.available(e)) continue;
            boolean match = false;
            for (String prefix : e.loot()) if (table.startsWith(prefix)) match = true;
            if (match && rnd.nextDouble() < e.chance()) {
                ItemStack book = RareSkills.book(e.skill());
                if (!book.isEmpty()) loot.add(book);
            }
        }
    }

    // ---------------------------------------------------------------- comando

    /** Linhas para "/market facanhas": cada habilidade rara e onde está o jogador nela. */
    public static void describe(ServerPlayer p, java.util.function.Consumer<Component> out) {
        out.accept(Component.literal("Habilidades raras (Weapons of Miracles)").withStyle(ChatFormatting.GOLD));
        for (Entry e : RareSkills.all()) {
            if (!RareSkills.available(e)) continue;
            boolean has = RareSkills.has(p, e.skill());
            String how = switch (e.source()) {
                case "boss" -> "Troféu: " + bossName(e.boss());
                case "feat" -> "Façanha: " + featText(e) + " (" + Math.min(progress(p, e), e.goal()) + "/" + e.goal() + ")";
                case "merchant" -> "Mercador ambulante";
                case "treasure" -> "Tesouro de estrutura";
                default -> e.source();
            };
            out.accept(Component.literal((has ? " ✔ " : " · ") + RareSkills.name(e.skill()) + " — ").withStyle(has ? ChatFormatting.GREEN : ChatFormatting.WHITE)
                    .append(Component.literal(how).withStyle(ChatFormatting.GRAY)));
        }
    }

    private static String bossName(String id) {
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.tryParse(id));
        return type.map(t -> t.getDescription().getString()).orElse(id);
    }

    public static String featText(Entry e) {
        return switch (e.feat()) {
            case "kill" -> "derrotar " + String.join(", ", e.targets().stream().map(RareSkillEvents::bossName).toList());
            case "dodge" -> "esquivas";
            case "dodge_success" -> "esquivas que evitaram dano";
            case "parry" -> "defesas perfeitas";
            case "block" -> "bloqueios";
            case "block_or_dodge" -> "bloqueios e esquivas";
            case "unarmed_kill" -> "inimigos derrotados sem arma";
            case "low_health_kill" -> "inimigos derrotados com menos de 20% de vida";
            case "arrow_hit" -> "flechas recebidas";
            case "sprint_cm" -> "distância corrida (cm)";
            case "meditate" -> "tempo agachado parado (ticks)";
            case "dash_hit" -> "ataques correndo";
            default -> e.feat();
        };
    }
}
