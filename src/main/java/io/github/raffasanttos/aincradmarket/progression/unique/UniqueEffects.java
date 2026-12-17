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
    private static final UUID ATTACK_REACH_ID = UUID.nameUUIDFromBytes("aincradmarket:unique/longo_alcance".getBytes());
    private static final UUID BLOCK_REACH_ID = UUID.nameUUIDFromBytes("aincradmarket:unique/braco_longo".getBytes());
    /** Tick em que um projétil de shulker acertou o jogador (a Âncora nega a levitação desse mesmo tick). */
    private static final Map<UUID, Long> shulkerHit = new HashMap<>();
    /**
     * Passo de Neve no cliente: a colisão com a neve fofa é prevista dos dois lados, então o cliente precisa saber
     * se a habilidade vale para o próprio jogador. O ClientProgression troca este teste ao carregar.
     */
    public static java.util.function.Predicate<net.minecraft.world.entity.player.Player> clientSnowStep = p -> false;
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
        updateModifiers(p);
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
                if (proj instanceof net.minecraft.world.entity.projectile.AbstractArrow && active(p, UniqueSkill.IMPETO_DO_ARQUEIRO))
                    p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED,
                            (int) Math.round(UniqueSkill.archerSpeed(power(p, UniqueSkill.IMPETO_DO_ARQUEIRO)) * 20), 1));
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
        Long hit = shulkerHit.get(p.getUUID());
        if (effect == MobEffects.LEVITATION && hit != null && hit == p.level().getGameTime() && active(p, UniqueSkill.ANCORA))
            event.setResult(Event.Result.DENY);
    }

    /** Âncora: marca o tick em que o projétil de shulker acertou, para negar só a levitação que vem dele. */
    public static void onImpact(net.minecraftforge.event.entity.ProjectileImpactEvent event) {
        if (event.getProjectile() instanceof net.minecraft.world.entity.projectile.ShulkerBullet
                && event.getRayTraceResult() instanceof net.minecraft.world.phys.EntityHitResult hit
                && hit.getEntity() instanceof ServerPlayer p && active(p, UniqueSkill.ANCORA))
            shulkerHit.put(p.getUUID(), p.level().getGameTime());
    }

    /** Essência Duradoura e Alquimista: reforça os efeitos benéficos da poção que o jogador acabou de beber. */
    public static void onDrink(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !(event.getItem().getItem() instanceof net.minecraft.world.item.PotionItem)) return;
        boolean longer = active(p, UniqueSkill.ESSENCIA_DURADOURA), stronger = active(p, UniqueSkill.ALQUIMISTA);
        if (!longer && !stronger) return;
        double extra = longer ? UniqueSkill.potionTime(power(p, UniqueSkill.ESSENCIA_DURADOURA)) : 0;
        for (MobEffectInstance fx : net.minecraft.world.item.alchemy.PotionUtils.getMobEffects(event.getItem())) {
            var effect = fx.getEffect();
            if (!effect.isBeneficial()) continue;
            int amp = fx.getAmplifier() + (stronger ? 1 : 0);
            if (effect.isInstantenous()) {
                // A poção já curou no nível dela; +1 nível dobra a cura, então basta aplicar de novo.
                if (stronger) effect.applyInstantenousEffect(null, null, p, fx.getAmplifier(), 1.0D);
                continue;
            }
            int duration = (int) Math.round(fx.getDuration() * (1 + extra));
            // Tira o efeito antes, porque addEffect não troca um nível maior por um mais longo.
            p.removeEffect(effect);
            p.addEffect(new MobEffectInstance(effect, duration, amp, fx.isAmbient(), fx.isVisible(), fx.showIcon()));
        }
    }

    /** Passo do Ender: a pérola não machuca. */
    public static void onPearl(net.minecraftforge.event.entity.EntityTeleportEvent.EnderPearl event) {
        if (active(event.getPlayer(), UniqueSkill.PASSO_DO_ENDER)) event.setAttackDamage(0F);
    }

    /** Passo de Neve, dos dois lados: vale para jogadores com a habilidade aberta e ligada. */
    public static boolean snowStep(Entity entity) {
        if (entity instanceof ServerPlayer p) return active(p, UniqueSkill.PASSO_DE_NEVE);
        return entity instanceof net.minecraft.world.entity.player.Player p && p.level().isClientSide && clientSnowStep.test(p);
    }

    /** Bolso do Ender: abre o baú do ender do jogador (pedido pela tecla). */
    public static void openEnderChest(ServerPlayer p) {
        if (!active(p, UniqueSkill.BOLSO_DO_ENDER)) return;
        var chest = p.getEnderChestInventory();
        p.openMenu(new net.minecraft.world.SimpleMenuProvider(
                (id, inv, pl) -> net.minecraft.world.inventory.ChestMenu.threeRows(id, inv, chest),
                net.minecraft.network.chat.Component.translatable("container.enderchest")));
        p.level().playSound(null, p.blockPosition(), SoundEvents.ENDER_CHEST_OPEN, SoundSource.PLAYERS, 0.5F, 1.2F);
    }

    /**
     * Mãos Habilidosas: chance de devolver um ingrediente. Só em receitas com dois ou mais itens diferentes,
     * para não virar duplicação em compactar e descompactar (lingote ↔ bloco, moedas).
     */
    public static void onCraft(PlayerEvent.ItemCraftedEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !active(p, UniqueSkill.MAOS_HABILIDOSAS)) return;
        var grid = event.getInventory();
        List<ItemStack> parts = new ArrayList<>();
        java.util.Set<net.minecraft.world.item.Item> kinds = new java.util.HashSet<>();
        for (int i = 0; i < grid.getContainerSize(); i++) {
            ItemStack st = grid.getItem(i);
            if (st.isEmpty()) continue;
            kinds.add(st.getItem());
            if (!st.hasCraftingRemainingItem()) parts.add(st);
        }
        if (kinds.size() < 2 || parts.isEmpty()) return;
        if (!roll(p, UniqueSkill.craftRefund(power(p, UniqueSkill.MAOS_HABILIDOSAS)))) return;
        ItemStack back = parts.get(p.getRandom().nextInt(parts.size())).copyWithCount(1);
        if (!p.getInventory().add(back)) p.drop(back, false);
        p.level().playSound(null, p.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.4F, 1.6F);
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
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        breathe(p);
        if (p.tickCount % 20 != 7) return;
        updateModifiers(p);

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

    /**
     * Fôlego Profundo: o ar cai 1 por tick debaixo d'água. Devolver 1 com chance (1 − 1/f) faz o ar durar f vezes mais.
     */
    private static void breathe(ServerPlayer p) {
        if (!p.isEyeInFluid(net.minecraft.tags.FluidTags.WATER) || p.getAirSupply() >= p.getMaxAirSupply()
                || p.getAirSupply() <= 0 || !active(p, UniqueSkill.FOLEGO_PROFUNDO)) return;
        double f = UniqueSkill.deepBreath(power(p, UniqueSkill.FOLEGO_PROFUNDO));
        if (roll(p, 1 - 1 / f)) p.setAirSupply(p.getAirSupply() + 1);
    }

    /** Modificadores de atributo das habilidades: Pés Ligeiros, Longo Alcance e Braço Longo. */
    public static void updateModifiers(ServerPlayer p) {
        modifier(p, ForgeMod.STEP_HEIGHT_ADDITION.get(), STEP_ID, "Pés Ligeiros",
                active(p, UniqueSkill.PES_LIGEIROS) && !p.isShiftKeyDown() ? 0.6 : 0);
        modifier(p, ForgeMod.ENTITY_REACH.get(), ATTACK_REACH_ID, "Longo Alcance",
                active(p, UniqueSkill.LONGO_ALCANCE) ? UniqueSkill.attackReach(power(p, UniqueSkill.LONGO_ALCANCE)) : 0);
        modifier(p, ForgeMod.BLOCK_REACH.get(), BLOCK_REACH_ID, "Braço Longo",
                active(p, UniqueSkill.BRACO_LONGO) ? UniqueSkill.blockReach(power(p, UniqueSkill.BRACO_LONGO)) : 0);
    }

    /** Põe, troca ou tira um modificador transitório (0 = sem modificador). */
    private static void modifier(ServerPlayer p, net.minecraft.world.entity.ai.attributes.Attribute attr, UUID id, String name, double amount) {
        AttributeInstance inst = p.getAttribute(attr);
        if (inst == null) return;
        AttributeModifier cur = inst.getModifier(id);
        if (cur != null && cur.getAmount() == amount) return;
        if (cur != null) inst.removeModifier(id);
        if (amount != 0) inst.addTransientModifier(new AttributeModifier(id, name, amount, AttributeModifier.Operation.ADDITION));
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
        shulkerHit.remove(player);
    }
}
