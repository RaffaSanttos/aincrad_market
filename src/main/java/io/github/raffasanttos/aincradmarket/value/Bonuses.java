package io.github.raffasanttos.aincradmarket.value;

import io.github.raffasanttos.aincradmarket.Config;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

import java.util.Map;

/** Valor extra de um item: encantamentos (como no ProjectE) e raridade do Apotheosis (afixos e gemas). */
public final class Bonuses {
    private Bonuses() {}

    /** Soma dos encantamentos (livros encantados incluídos). */
    public static long enchantments(ItemStack stack) {
        if (!stack.isEnchanted() && !stack.is(net.minecraft.world.item.Items.ENCHANTED_BOOK)) return 0;
        long base = Config.ENCHANT_BONUS.get();
        long total = 0;
        for (Map.Entry<Enchantment, Integer> e : EnchantmentHelper.getEnchantments(stack).entrySet()) {
            Enchantment ench = e.getKey();
            if (ench.isCurse()) continue;
            int weight = Math.max(1, ench.getRarity().getWeight());
            total += base / weight * Math.max(1, e.getValue());
        }
        return total;
    }

    /** Raridade do Apotheosis guardada em affix_data.rarity, mais as gemas encaixadas (affix_data.gems). */
    public static long rarity(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains("affix_data", Tag.TAG_COMPOUND)) return 0;
        return rarity(tag.getCompound("affix_data"), 0);
    }

    private static long rarity(CompoundTag affix, int depth) {
        long total = rarityValue(affix.getString("rarity"));
        if (depth < 2 && affix.contains("gems", Tag.TAG_LIST)) {
            for (Tag t : affix.getList("gems", Tag.TAG_COMPOUND)) {
                CompoundTag gem = (CompoundTag) t;
                CompoundTag gemTag = gem.getCompound("tag");
                if (gemTag.contains("affix_data", Tag.TAG_COMPOUND)) total += rarity(gemTag.getCompound("affix_data"), depth + 1);
            }
        }
        return total;
    }

    static long rarityValue(String id) {
        if (id == null || id.isEmpty()) return 0;
        String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        for (String entry : Config.RARITY_BONUS.get()) {
            int eq = entry.indexOf('=');
            if (eq < 0) continue;
            String key = entry.substring(0, eq);
            if (key.equals(id) || key.equals(path)) {
                try {
                    return Long.parseLong(entry.substring(eq + 1));
                } catch (NumberFormatException ignored) {
                    return 0;
                }
            }
        }
        return 0;
    }
}
