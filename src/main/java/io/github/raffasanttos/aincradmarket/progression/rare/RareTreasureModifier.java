package io.github.raffasanttos.aincradmarket.progression.rare;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.common.loot.LootModifier;

/** Põe livros de habilidades raras (com chance pequena) nos baús de estrutura listados em rare_skills. */
public class RareTreasureModifier extends LootModifier {
    public static final Codec<RareTreasureModifier> CODEC = RecordCodecBuilder.create(i -> codecStart(i).apply(i, RareTreasureModifier::new));

    public RareTreasureModifier(LootItemCondition[] conditions) {
        super(conditions);
    }

    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext ctx) {
        String table = ctx.getQueriedLootTableId().toString();
        if (table.contains("chests/") || table.startsWith("dungeoncrawl:")) RareSkillEvents.addTreasure(table, loot, ctx.getRandom());
        return loot;
    }

    @Override
    public Codec<? extends IGlobalLootModifier> codec() {
        return CODEC;
    }
}
