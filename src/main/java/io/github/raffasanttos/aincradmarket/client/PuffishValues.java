package io.github.raffasanttos.aincradmarket.client;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;

import java.lang.reflect.Method;

/**
 * Os atributos "dinâmicos" do Pufferfish's Attributes (dano/resistência mágica, mineração, fortuna, custo de reparo)
 * devolvem NaN em getValue() de propósito: o valor real sai da API DynamicModification aplicada a um valor base.
 * Sem o mod (ou se ele mudar), {@link #dynamic} diz false e tudo segue pelo caminho normal.
 */
final class PuffishValues {
    private static boolean tried;
    private static Class<?> dynamicAttr;
    private static Method create, withPositive, withNegative, applyTo;

    private PuffishValues() {}

    private static boolean init() {
        if (tried) return applyTo != null;
        tried = true;
        try {
            dynamicAttr = Class.forName("net.puffish.attributesmod.api.DynamicEntityAttribute");
            Class<?> mod = Class.forName("net.puffish.attributesmod.api.DynamicModification");
            create = mod.getMethod("create");
            withPositive = mod.getMethod("withPositive", Attribute.class, LivingEntity.class);
            withNegative = mod.getMethod("withNegative", Attribute.class, LivingEntity.class);
            applyTo = mod.getMethod("applyTo", double.class);
        } catch (ReflectiveOperationException | LinkageError e) {
            applyTo = null;
        }
        return applyTo != null;
    }

    static boolean dynamic(Attribute attr) {
        return init() && dynamicAttr.isInstance(attr);
    }

    /** O valor {@code base} depois dos modificadores do atributo no jogador; NaN se a API falhar. */
    static double apply(Attribute attr, LivingEntity entity, double base) {
        try {
            Object m = create.invoke(null);
            m = withPositive.invoke(m, attr, entity);
            m = withNegative.invoke(m, attr, entity);
            return (double) applyTo.invoke(m, base);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return Double.NaN;
        }
    }
}
