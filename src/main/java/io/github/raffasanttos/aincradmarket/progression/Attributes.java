package io.github.raffasanttos.aincradmarket.progression;

import io.github.raffasanttos.aincradmarket.Config;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraftforge.registries.ForgeRegistries;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Atributos no estilo Dark Souls: cada ponto sobe 1 nível, o efeito tem retorno decrescente (soft caps) e não há teto.
 * Os efeitos viram modificadores transitórios no jogador, reaplicados no login, ao renascer e a cada mudança.
 * As contas (soft cap, efeitos) servem também ao cliente, para a tela mostrar os bônus.
 */
public final class Attributes {
    private Attributes() {}

    /** Um efeito do config já interpretado. */
    public record Effect(AttributeType type, ResourceLocation attribute, AttributeModifier.Operation op, double perPoint, UUID uuid) {
        public Attribute resolve() {
            return ForgeRegistries.ATTRIBUTES.getValue(attribute);
        }
    }

    private static List<? extends String> cachedSource;
    private static List<Effect> cachedEffects = List.of();

    /** Efeitos do config (lista guardada até o config mudar). */
    public static synchronized List<Effect> effects() {
        List<? extends String> src = Config.ATTRIBUTE_EFFECTS.get();
        if (src != cachedSource) {
            List<Effect> list = new ArrayList<>();
            for (String line : src) {
                Effect e = parse(line);
                if (e != null) list.add(e);
            }
            cachedEffects = List.copyOf(list);
            cachedSource = src;
        }
        return cachedEffects;
    }

    static Effect parse(String line) {
        String[] p = line.split("\\|");
        if (p.length != 4) return null;
        AttributeType type = AttributeType.byName(p[0].trim());
        ResourceLocation id = ResourceLocation.tryParse(p[1].trim());
        AttributeModifier.Operation op = switch (p[2].trim().toLowerCase()) {
            case "addition" -> AttributeModifier.Operation.ADDITION;
            case "multiply_base" -> AttributeModifier.Operation.MULTIPLY_BASE;
            case "multiply_total" -> AttributeModifier.Operation.MULTIPLY_TOTAL;
            default -> null;
        };
        double value;
        try {
            value = Double.parseDouble(p[3].trim());
        } catch (NumberFormatException ex) {
            return null;
        }
        if (type == null || id == null || op == null) return null;
        UUID uuid = UUID.nameUUIDFromBytes(("aincradmarket:attribute:" + type.name() + ":" + id).getBytes(StandardCharsets.UTF_8));
        return new Effect(type, id, op, value, uuid);
    }

    /**
     * Pontos efetivos de um atributo com {@code level} pontos gastos, pelos soft caps do config.
     * Padrão: 100% até 20, 50% até 40, 25% até 80 e 10% para sempre.
     */
    public static double effective(int level) {
        double total = 0;
        int done = 0;
        for (String band : Config.SOFT_CAPS.get()) {
            String[] p = band.split("=");
            double eff;
            try {
                eff = Double.parseDouble(p[1]);
            } catch (NumberFormatException ex) {
                continue;
            }
            if (p[0].equals("*")) return total + Math.max(0, level - done) * eff;
            int upTo;
            try {
                upTo = Integer.parseInt(p[0]);
            } catch (NumberFormatException ex) {
                continue;
            }
            if (upTo <= done) continue;
            int inBand = Math.min(level, upTo) - done;
            if (inBand <= 0) return total;
            total += inBand * eff;
            done = upTo;
        }
        return total;
    }

    /** Eficiência do próximo ponto (para a tela mostrar "próximo ponto: 50%"). */
    public static double nextPointEfficiency(int level) {
        return effective(level + 1) - effective(level);
    }

    /** Reaplica todos os efeitos de atributo no jogador. */
    public static void apply(ServerPlayer p) {
        ProgressionData.Entry e = Leveling.entry(p);
        boolean on = Leveling.enabled();
        for (Effect fx : effects()) {
            Attribute attr = fx.resolve();
            if (attr == null) continue;
            AttributeInstance inst = p.getAttribute(attr);
            if (inst == null) continue;
            inst.removeModifier(fx.uuid());
            double amount = on ? effective(e.attributes[fx.type().ordinal()]) * fx.perPoint() : 0;
            if (amount != 0) {
                inst.addTransientModifier(new AttributeModifier(fx.uuid(), "Aincrad " + fx.type().name(), amount, fx.op()));
            }
        }
        io.github.raffasanttos.aincradmarket.progression.skills.SkillTrees.apply(p); // bônus dos nós das árvores
        io.github.raffasanttos.aincradmarket.progression.unique.UniqueEffects.updateModifiers(p); // alcance, passo
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
    }

    /** Gasta pontos num atributo. Devolve quantos foram gastos de fato (limitado aos pontos livres). */
    public static int spend(ServerPlayer p, AttributeType type, int amount) {
        if (!Leveling.enabled() || amount <= 0) return 0;
        ProgressionData data = ProgressionData.get(p.server);
        ProgressionData.Entry e = data.entry(p.getUUID());
        int n = (int) Math.min(amount, Math.min(e.attributePoints, Integer.MAX_VALUE - (long) e.attributes[type.ordinal()]));
        if (n <= 0) return 0;
        e.attributePoints -= n;
        e.attributes[type.ordinal()] += n;
        data.setDirty();
        apply(p);
        Leveling.sync(p);
        return n;
    }

    /** Define o nível de um atributo direto (comando), sem mexer nos pontos livres. */
    public static void set(ServerPlayer p, AttributeType type, int level) {
        ProgressionData data = ProgressionData.get(p.server);
        data.entry(p.getUUID()).attributes[type.ordinal()] = Math.max(0, level);
        data.setDirty();
        apply(p);
        Leveling.sync(p);
    }

    /** Respec: zera os atributos e devolve os pontos gastos. Devolve quantos pontos voltaram. */
    public static long reset(ServerPlayer p) {
        ProgressionData data = ProgressionData.get(p.server);
        ProgressionData.Entry e = data.entry(p.getUUID());
        long refund = e.attributesSpent();
        e.attributePoints = e.attributePoints > Long.MAX_VALUE - refund ? Long.MAX_VALUE : e.attributePoints + refund;
        java.util.Arrays.fill(e.attributes, 0);
        data.setDirty();
        apply(p);
        Leveling.sync(p);
        return refund;
    }
}
