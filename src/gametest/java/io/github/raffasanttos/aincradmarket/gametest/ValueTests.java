package io.github.raffasanttos.aincradmarket.gametest;

import io.github.raffasanttos.aincradmarket.AincradMarket;
import io.github.raffasanttos.aincradmarket.value.Values;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Confere se os valores calculados batem com a escala do ProjectE. */
@GameTestHolder(AincradMarket.MOD_ID)
@PrefixGameTestTemplate(false)
public class ValueTests {
    private static final String PLATFORM = "gametest/platform";

    private static void expect(GameTestHelper h, Item item, long expected) {
        long v = Values.of(item);
        AincradMarket.LOG.info("[market-test] {} = {}", item, v);
        if (v != expected) h.fail(item + " vale " + v + ", esperado " + expected);
    }

    private static void positive(GameTestHelper h, Item item) {
        long v = Values.of(item);
        AincradMarket.LOG.info("[market-test] {} = {}", item, v);
        if (v <= 0) h.fail(item + " ficou sem valor");
    }

    @GameTest(template = PLATFORM)
    public static void seedsAndRecipes(GameTestHelper h) {
        if (Values.table().isEmpty()) Values.recompute(h.getLevel().getServer());
        expect(h, Items.COBBLESTONE, 1);
        expect(h, Items.OAK_PLANKS, 8);
        expect(h, Items.STICK, 4);
        expect(h, Items.IRON_INGOT, 256);
        expect(h, Items.GOLD_INGOT, 2048);
        expect(h, Items.DIAMOND, 8192);
        expect(h, Items.IRON_BLOCK, 2304);              // 9 barras
        expect(h, Items.IRON_PICKAXE, 3 * 256 + 2 * 4);  // receita
        expect(h, Items.STONE, 1);                       // fornalha
        expect(h, Items.CHAINMAIL_CHESTPLATE, 8 * 256);  // conversão especial do ProjectE
        positive(h, Items.NETHERITE_INGOT);
        positive(h, Items.NETHERITE_SWORD);              // mesa de ferraria
        positive(h, Items.TORCH);
        positive(h, Items.CAKE);                         // baldes voltam na grade
        h.succeed();
    }

    @GameTest(template = PLATFORM)
    public static void wearLowersValue(GameTestHelper h) {
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        long full = Values.unit(sword);
        sword.setDamageValue(sword.getMaxDamage() / 2);
        long half = Values.unit(sword);
        if (full <= 0 || half >= full || half <= 0) h.fail("desgaste: cheio " + full + ", metade " + half);
        h.succeed();
    }
}
