package io.github.raffasanttos.aincradmarket.progression.unique;

import io.github.raffasanttos.aincradmarket.economy.Col;
import io.github.raffasanttos.aincradmarket.progression.Leveling;
import io.github.raffasanttos.aincradmarket.progression.ProgressionData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerXpEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.Event;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Efeitos das habilidades únicas. Tudo no servidor. */
public final class UniqueEffects {
    private static final UUID STEP_ID = UUID.nameUUIDFromBytes("aincradmarket:unique/pes_ligeiros".getBytes());
    /** Tempo de jogo em que cada habilidade com recarga volta a valer. */
    private static final Map<UUID, long[]> ready = new HashMap<>();
    /** Até quando vale o Contra-ataque. */
    private static final Map<UUID, Long> counterUntil = new HashMap<>();

    private UniqueEffects() {}

    // ---------------------------------------------------------------- estado

    public static boolean unlocked(ServerPlayer p, UniqueSkill s) {
        return Leveling.entry(p).attributes[s.attribute.ordinal()] >= s.requirement;
    }

    public static boolean enabled(ServerPlayer p, UniqueSkill s) {
        return (Leveling.entry(p).disabledUnique & s.bit()) == 0;
    }

    /** Vale agora: sistema ligado, atributo no requisito e habilidade ligada. */
    public static boolean active(ServerPlayer p, UniqueSkill s) {
        return Leveling.enabled() && !p.isSpectator() && unlocked(p, s) && enabled(p, s);
    }

    public static double power(ServerPlayer p, UniqueSkill s) {
        return UniqueSkill.power(Leveling.entry(p).attributes[s.attribute.ordinal()]);
    }

    public static void setEnabled(ServerPlayer p, UniqueSkill s, boolean on) {
        ProgressionData.Entry e = Leveling.entry(p);
        e.disabledUnique = on ? e.disabledUnique & ~s.bit() : e.disabledUnique | s.bit();
        ProgressionData.get(p.server).setDirty();
        if (s == UniqueSkill.PES_LIGEIROS) updateStep(p);
        Leveling.sync(p);
    }

    private static boolean onCooldown(ServerPlayer p, UniqueSkill s) {
        long[] r = ready.get(p.getUUID());
        return r != null && p.level().getGameTime() < r[s.ordinal()];
    }

    private static void startCooldown(ServerPlayer p, UniqueSkill s, double seconds) {
        long[] r = ready.computeIfAbsent(p.getUUID(), k -> new long[UniqueSkill.values().length]);
        r[s.ordinal()] = p.level().getGameTime() + Math.round(seconds * 20);
    }

    private static boolean roll(ServerPlayer p, double chance) {
        return p.getRandom().nextDouble() < chance;
    }

    // ---------------------------------------------------------------- combate

    /** Dano antes da armadura: bônus de ataque do jogador e redução da Pele de Diamante. */
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity target = event.getEntity();
        Entity direct = event.getSource().getDirectEntity();
        float amount = event.getAmount();

        if (event.getSource().getEntity() instanceof ServerPlayer p && p != target) {
            double mult = 1;
            boolean melee = direct == p;
            if (melee) {
                if (active(p, UniqueSkill.GOLPE_DE_ALMA) && roll(p, UniqueSkill.soulChance(power(p, UniqueSkill.GOLPE_DE_ALMA)))) {
                    mult += UniqueSkill.soulBonus(power(p, UniqueSkill.GOLPE_DE_ALMA));
                    if (p.level() instanceof ServerLevel sl) {
                        sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, target.getX(), target.getY(0.6), target.getZ(), 12, 0.3, 0.3, 0.3, 0.05);
                        sl.playSound(null, target.blockPosition(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1F, 0.6F);
                    }
                }
                if (active(p, UniqueSkill.EXECUCAO) && target.getHealth() < target.getMaxHealth() * 0.3F)
                    mult += UniqueSkill.execution(power(p, UniqueSkill.EXECUCAO));
                if (active(p, UniqueSkill.FURIA_BERSERKER) && p.getHealth() < p.getMaxHealth() * 0.4F)
                    mult += UniqueSkill.berserk(power(p, UniqueSkill.FURIA_BERSERKER));
            } else if (direct instanceof Projectile proj) {
                if (active(p, UniqueSkill.TIRO_NA_CABECA) && proj.getY() >= target.getEyeY() - 0.35) {
                    mult += UniqueSkill.headshot(power(p, UniqueSkill.TIRO_NA_CABECA));
                    p.level().playSound(null, p.blockPosition(), SoundEvents.ARROW_HIT_PLAYER, SoundSource.PLAYERS, 0.6F, 1.4F);
                }
                double dist = p.distanceTo(target);
                if (active(p, UniqueSkill.OLHO_DE_AGUIA) && dist > 10)
                    mult += Math.min(UniqueSkill.eagleMax(power(p, UniqueSkill.OLHO_DE_AGUIA)), (dist - 10) * 0.01);
            }
            Long until = counterUntil.get(p.getUUID());
            if (until != null && active(p, UniqueSkill.CONTRA_ATAQUE) && p.level().getGameTime() <= until) {
                mult += UniqueSkill.counter(power(p, UniqueSkill.CONTRA_ATAQUE));
                counterUntil.remove(p.getUUID());
            }
            amount *= (float) mult;
        }

        if (target instanceof ServerPlayer p) {
            if (active(p, UniqueSkill.PELE_DE_DIAMANTE))
                amount *= (float) (1 - UniqueSkill.diamondSkin(power(p, UniqueSkill.PELE_DE_DIAMANTE)));
            if (event.getSource().getEntity() instanceof LivingEntity attacker && attacker != p && active(p, UniqueSkill.CONTRA_ATAQUE))
                counterUntil.put(p.getUUID(), p.level().getGameTime() + 60);
        }
        event.setAmount(amount);
    }

    /** Dano final no jogador: Última Resistência e Segundo Fôlego. */
    public static void onDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        float after = p.getHealth() - event.getAmount();
        if (after <= 0 && active(p, UniqueSkill.ULTIMA_RESISTENCIA) && !onCooldown(p, UniqueSkill.ULTIMA_RESISTENCIA)
                && !event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setAmount(Math.max(0, p.getHealth() - 1));
            p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 60, 3));
            p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 80, 1));
            startCooldown(p, UniqueSkill.ULTIMA_RESISTENCIA, UniqueSkill.cooldown(300, 120, power(p, UniqueSkill.ULTIMA_RESISTENCIA)));
            p.level().playSound(null, p.blockPosition(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.6F, 1.3F);
            p.displayClientMessage(net.minecraft.network.chat.Component.literal("Última Resistência!").withStyle(net.minecraft.ChatFormatting.GOLD), true);
            after = 1;
        }
        if (after > 0 && after < p.getMaxHealth() * 0.35F && active(p, UniqueSkill.SEGUNDO_FOLEGO) && !onCooldown(p, UniqueSkill.SEGUNDO_FOLEGO)) {
            double e = power(p, UniqueSkill.SEGUNDO_FOLEGO);
            p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, (int) Math.round(UniqueSkill.regenSeconds(e) * 20), 1));
            startCooldown(p, UniqueSkill.SEGUNDO_FOLEGO, UniqueSkill.cooldown(90, 30, e));
        }
    }

    /**
     * Chamado pelo KillXp com o XP de LV do abate: aplica o Estudioso, paga o Saque de Col e dá a absorção
     * do Coração de Leão. Devolve o XP final.
     */
    public static long onKill(ServerPlayer p, LivingEntity victim, long xp) {
        if (active(p, UniqueSkill.ESTUDIOSO)) xp = Math.round(xp * (1 + UniqueSkill.scholar(power(p, UniqueSkill.ESTUDIOSO))));
        if (active(p, UniqueSkill.SAQUE_DE_COL) && xp > 0) {
            long col = Math.round(xp * UniqueSkill.colLoot(power(p, UniqueSkill.SAQUE_DE_COL)));
            if (col > 0) Col.add(p, col);
        }
        if (active(p, UniqueSkill.CORACAO_DE_LEAO) && victim instanceof Enemy) {
            float max = UniqueSkill.lionHearts(power(p, UniqueSkill.CORACAO_DE_LEAO)) * 2F;
            p.setAbsorptionAmount(Math.min(max, Math.max(p.getAbsorptionAmount(), 0) + 2F));
        }
        return xp;
    }

    public static void onDrops(LivingDropsEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || !(event.getEntity() instanceof Enemy)) return;
        if (event.getDrops().isEmpty() || !active(p, UniqueSkill.DROP_DA_SORTE)) return;
        if (!roll(p, UniqueSkill.luckyDrop(power(p, UniqueSkill.DROP_DA_SORTE)))) return;
        List<ItemEntity> drops = new ArrayList<>(event.getDrops());
        ItemEntity pick = drops.get(p.getRandom().nextInt(drops.size()));
        ItemStack copy = pick.getItem().copyWithCount(1);
        LivingEntity v = event.getEntity();
        event.getDrops().add(new ItemEntity(v.level(), v.getX(), v.getY(), v.getZ(), copy));
    }

    // ---------------------------------------------------------------- sobrevivência

    public static void onEffect(MobEffectEvent.Applicable event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        var effect = event.getEffectInstance().getEffect();
        if ((effect == MobEffects.HUNGER || effect == MobEffects.CONFUSION) && active(p, UniqueSkill.ESTOMAGO_DE_FERRO))
            event.setResult(Event.Result.DENY);
    }

    public static void onEat(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !active(p, UniqueSkill.ESTOMAGO_DE_FERRO)) return;
        FoodProperties food = event.getItem().getFoodProperties(p);
        if (food == null) return;
        float extra = (float) (food.getNutrition() * food.getSaturationModifier() * 2F * UniqueSkill.ironStomach(power(p, UniqueSkill.ESTOMAGO_DE_FERRO)));
        var fd = p.getFoodData();
        fd.setSaturation(Math.min(fd.getFoodLevel(), fd.getSaturationLevel() + extra));
    }

    public static void onXpPickup(PlayerXpEvent.PickupXp event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !active(p, UniqueSkill.MENTE_AFIADA)) return;
        double extra = event.getOrb().getValue() * UniqueSkill.sharpMind(power(p, UniqueSkill.MENTE_AFIADA));
        int whole = (int) extra;
        if (roll(p, extra - whole)) whole++;
        if (whole > 0) p.giveExperiencePoints(whole);
    }

    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 7) return;
        updateStep(p);

        boolean dark = p.getY() < p.level().getSeaLevel() && p.level().getMaxLocalRawBrightness(p.blockPosition()) < 6
                && !p.level().canSeeSky(p.blockPosition());
        MobEffectInstance nv = p.getEffect(MobEffects.NIGHT_VISION);
        if (dark && active(p, UniqueSkill.VISAO_DE_CAVERNA)) {
            if (nv == null || (nv.isAmbient() && nv.getDuration() <= 300))
                p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 400, 0, true, false, true));
        } else if (nv != null && nv.isAmbient() && nv.getDuration() <= 400) {
            p.removeEffect(MobEffects.NIGHT_VISION);
        }

        if (p.getMainHandItem().getItem() instanceof DiggerItem && active(p, UniqueSkill.FERVOR_DE_MINERADOR)) {
            int amp = power(p, UniqueSkill.FERVOR_DE_MINERADOR) >= 30 ? 1 : 0;
            MobEffectInstance haste = p.getEffect(MobEffects.DIG_SPEED);
            if (haste == null || (haste.isAmbient() && (haste.getDuration() <= 40 || haste.getAmplifier() != amp)))
                p.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 60, amp, true, false, true));
        }
    }

    private static void updateStep(ServerPlayer p) {
        AttributeInstance inst = p.getAttribute(ForgeMod.STEP_HEIGHT_ADDITION.get());
        if (inst == null) return;
        boolean want = active(p, UniqueSkill.PES_LIGEIROS) && !p.isShiftKeyDown();
        boolean has = inst.getModifier(STEP_ID) != null;
        if (want && !has) inst.addTransientModifier(new AttributeModifier(STEP_ID, "Pés Ligeiros", 0.6, AttributeModifier.Operation.ADDITION));
        else if (!want && has) inst.removeModifier(STEP_ID);
    }

    // ---------------------------------------------------------------- coleta

    /** Servidor. O cliente aplica o mesmo fator em ClientProgression (a quebra é prevista dos dois lados). */
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        if (!(event.getEntity() instanceof ServerPlayer sp) || !active(sp, UniqueSkill.QUEBRA_OBSIDIANA)) return;
        apply(event, UniqueSkill.obsidian(power(sp, UniqueSkill.QUEBRA_OBSIDIANA)));
    }

    public static void apply(PlayerEvent.BreakSpeed event, double factor) {
        BlockPos pos = event.getPosition().orElse(null);
        if (pos == null) return;
        float hardness = event.getState().getDestroySpeed(event.getEntity().level(), pos);
        if (hardness >= 20F) event.setNewSpeed((float) (event.getNewSpeed() * factor));
    }

    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer p) || p.isCreative()) return;
        BlockState state = event.getState();
        if (!state.is(Tags.Blocks.ORES) || !active(p, UniqueSkill.CACADOR_DE_TESOUROS)) return;
        ItemStack tool = p.getMainHandItem();
        if (EnchantmentHelper.getItemEnchantmentLevel(Enchantments.SILK_TOUCH, tool) > 0) return;
        if (!state.canHarvestBlock(p.level(), event.getPos(), p)) return;
        if (!roll(p, UniqueSkill.treasure(power(p, UniqueSkill.CACADOR_DE_TESOUROS)))) return;
        ServerLevel level = p.serverLevel();
        for (ItemStack drop : Block.getDrops(state, level, event.getPos(), level.getBlockEntity(event.getPos()), p, tool)) {
            Block.popResource(level, event.getPos(), drop);
        }
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, event.getPos().getX() + 0.5, event.getPos().getY() + 0.5, event.getPos().getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0);
    }

    // ---------------------------------------------------------------- mercado

    /*
     * Pechincha e Bom Vendedor nunca cruzam o ponto médio entre o preço cheio de compra e o de venda:
     * a venda fica no máximo no meio, a compra no mínimo um acima dele. Assim comprar e revender nunca dá lucro.
     */

    /** Preço de compra com a Pechincha. {@code sellBase} = o que o mercado pagaria pelos mesmos itens. */
    public static long buyPrice(ServerPlayer p, long buyBase, long sellBase) {
        if (!active(p, UniqueSkill.PECHINCHA)) return buyBase;
        long cut = Math.round(buyBase * (1 - UniqueSkill.bargain(power(p, UniqueSkill.PECHINCHA))));
        long floor = Math.min(buyBase, (buyBase + sellBase) / 2 + 1);
        return Math.max(floor, cut);
    }

    /** Preço de venda com o Bom Vendedor. {@code buyBase} = quanto custaria comprar os mesmos itens. */
    public static long sellPrice(ServerPlayer p, long sellBase, long buyBase) {
        if (!active(p, UniqueSkill.BOM_VENDEDOR)) return sellBase;
        long up = Math.round(sellBase * (1 + UniqueSkill.seller(power(p, UniqueSkill.BOM_VENDEDOR))));
        long ceiling = Math.max(sellBase, (buyBase + sellBase) / 2);
        return Math.min(ceiling, up);
    }

    public static void forget(UUID player) {
        ready.remove(player);
        counterUntil.remove(player);
    }
}
