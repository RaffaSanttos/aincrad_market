package io.github.raffasanttos.aincradmarket.progression;

import io.github.raffasanttos.aincradmarket.Config;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/**
 * Requisitos de arma no estilo Dark Souls. A arma nunca é bloqueada: sem o requisito, perde dano e velocidade
 * enquanto estiver na mão principal. As regras vêm do config; armas sem regra pedem FOR pelo dano (opcional).
 */
public final class WeaponRequirements {
    private static final UUID DAMAGE_PENALTY = uuid("damage");
    private static final UUID SPEED_PENALTY = uuid("speed");
    private static final UUID DRAW_PENALTY = uuid("draw");
    private static final ResourceLocation DRAW_SPEED = new ResourceLocation("attributeslib", "draw_speed");
    /** Último estado avisado por jogador, para não repetir a mensagem todo tick. */
    private static final Map<UUID, Item> warned = new java.util.HashMap<>();

    private WeaponRequirements() {}

    private static UUID uuid(String s) {
        return UUID.nameUUIDFromBytes(("aincradmarket:weapon_penalty:" + s).getBytes(StandardCharsets.UTF_8));
    }

    /** Requisitos do item (vazio = nenhum). Funciona nos dois lados. */
    public static Map<AttributeType, Integer> of(ItemStack stack) {
        Map<AttributeType, Integer> req = new EnumMap<>(AttributeType.class);
        if (stack.isEmpty()) return req;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        for (String rule : Config.WEAPON_REQUIREMENTS.get()) {
            int eq = rule.indexOf('=');
            if (eq < 0) continue;
            String target = rule.substring(0, eq);
            boolean hit;
            if (target.startsWith("#")) {
                ResourceLocation tag = ResourceLocation.tryParse(target.substring(1));
                hit = tag != null && stack.is(TagKey.create(Registries.ITEM, tag));
            } else {
                hit = target.equals(id.toString());
            }
            if (!hit) continue;
            for (String part : rule.substring(eq + 1).split(",")) {
                String[] kv = part.split(":");
                AttributeType t = kv.length == 2 ? AttributeType.byName(kv[0]) : null;
                if (t == null) continue;
                try {
                    req.put(t, Integer.parseInt(kv[1]));
                } catch (NumberFormatException ignored) {
                }
            }
            return req;
        }
        double perDamage = Config.AUTO_STRENGTH_PER_DAMAGE.get();
        if (perDamage > 0) {
            double damage = attackDamage(stack);
            int str = (int) Math.round((damage - 5.0) * perDamage);
            if (str > 0) req.put(AttributeType.FOR, str);
        }
        return req;
    }

    /** Dano total da arma na mão principal (1 do punho + modificadores de soma do item). */
    static double attackDamage(ItemStack stack) {
        double dmg = 0;
        boolean any = false;
        for (AttributeModifier m : stack.getAttributeModifiers(EquipmentSlot.MAINHAND)
                .get(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)) {
            if (m.getOperation() == AttributeModifier.Operation.ADDITION) {
                dmg += m.getAmount();
                any = true;
            }
        }
        return any ? dmg + 1.0 : 0;
    }

    /** Atributos que faltam (tipo → quanto exige), com os níveis do jogador. */
    public static Map<AttributeType, Integer> missing(ItemStack stack, int[] levels) {
        Map<AttributeType, Integer> miss = new EnumMap<>(AttributeType.class);
        of(stack).forEach((t, n) -> {
            if (levels[t.ordinal()] < n) miss.put(t, n);
        });
        return miss;
    }

    /** "Requer: FOR 10  DES 6", verde o que tem e vermelho o que falta. */
    public static Component describe(Map<AttributeType, Integer> req, int[] levels) {
        MutableComponent c = Component.literal("Requer:").withStyle(ChatFormatting.GRAY);
        req.forEach((t, n) -> c.append(Component.literal("  " + t.name() + " " + n)
                .withStyle(levels[t.ordinal()] >= n ? ChatFormatting.GREEN : ChatFormatting.RED)));
        return c;
    }

    /** A cada 10 ticks confere a mão principal e liga ou desliga a penalidade. */
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 10 != 0) return;
        update(p);
    }

    public static void update(ServerPlayer p) {
        ItemStack held = p.getMainHandItem();
        Map<AttributeType, Integer> miss = Leveling.enabled() && !p.isCreative()
                ? missing(held, Leveling.entry(p).attributes) : Map.of();
        boolean penalize = !miss.isEmpty();
        setPenalty(p, net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE, DAMAGE_PENALTY, penalize, Config.PENALTY_DAMAGE.get());
        setPenalty(p, net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED, SPEED_PENALTY, penalize, Config.PENALTY_SPEED.get());
        Attribute draw = ForgeRegistries.ATTRIBUTES.getValue(DRAW_SPEED);
        if (draw != null) setPenalty(p, draw, DRAW_PENALTY, penalize, Config.PENALTY_SPEED.get());

        Item last = warned.get(p.getUUID());
        if (penalize && last != held.getItem()) {
            warned.put(p.getUUID(), held.getItem());
            if (p.connection != null) {
                p.displayClientMessage(describe(of(held), Leveling.entry(p).attributes).copy()
                        .append(Component.literal("  (dano e velocidade reduzidos)").withStyle(ChatFormatting.DARK_RED)), true);
            }
        } else if (!penalize) {
            warned.remove(p.getUUID());
        }
    }

    private static void setPenalty(ServerPlayer p, Attribute attr, UUID id, boolean on, double fraction) {
        AttributeInstance inst = p.getAttribute(attr);
        if (inst == null) return;
        boolean has = inst.getModifier(id) != null;
        if (on && fraction > 0) {
            if (!has) inst.addTransientModifier(new AttributeModifier(id, "Aincrad requisito", -fraction, AttributeModifier.Operation.MULTIPLY_TOTAL));
        } else if (has) {
            inst.removeModifier(id);
        }
    }

    public static boolean penalized(ServerPlayer p) {
        AttributeInstance inst = p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
        return inst != null && inst.getModifier(DAMAGE_PENALTY) != null;
    }

    public static void forget(UUID player) {
        warned.remove(player);
    }
}
