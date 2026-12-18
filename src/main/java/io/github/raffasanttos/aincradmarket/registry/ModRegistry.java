package io.github.raffasanttos.aincradmarket.registry;

import io.github.raffasanttos.aincradmarket.AincradMarket;
import io.github.raffasanttos.aincradmarket.block.MarketCounterBlock;
import io.github.raffasanttos.aincradmarket.block.MarketCounterBlockEntity;
import io.github.raffasanttos.aincradmarket.item.HiringLetterItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModRegistry {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, AincradMarket.MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, AincradMarket.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, AincradMarket.MOD_ID);
    private static final DeferredRegister<com.mojang.serialization.Codec<? extends net.minecraftforge.common.loot.IGlobalLootModifier>> LOOT_MODIFIERS =
            DeferredRegister.create(ForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, AincradMarket.MOD_ID);
    static {
        LOOT_MODIFIERS.register("rare_treasure", () -> io.github.raffasanttos.aincradmarket.progression.rare.RareTreasureModifier.CODEC);
    }
    private static final DeferredRegister<net.minecraft.world.inventory.MenuType<?>> MENUS =
            DeferredRegister.create(ForgeRegistries.MENU_TYPES, AincradMarket.MOD_ID);

    public static final RegistryObject<net.minecraft.world.inventory.MenuType<io.github.raffasanttos.aincradmarket.storage.StorageMenu>> STORAGE_MENU =
            MENUS.register("storage", () -> net.minecraftforge.common.extensions.IForgeMenuType.create(
                    io.github.raffasanttos.aincradmarket.storage.StorageMenu::client));

    public static final RegistryObject<Block> MARKET_COUNTER = BLOCKS.register("market_counter",
            () -> new MarketCounterBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
                    .strength(2.5F).sound(SoundType.WOOD).noOcclusion()));
    public static final RegistryObject<Item> MARKET_COUNTER_ITEM = ITEMS.register("market_counter",
            () -> new BlockItem(MARKET_COUNTER.get(), new Item.Properties()));
    public static final RegistryObject<Item> HIRING_LETTER = ITEMS.register("hiring_letter",
            () -> new HiringLetterItem(new Item.Properties().stacksTo(16)));

    public static final RegistryObject<Item> STORAGE_CRYSTAL = ITEMS.register("storage_crystal",
            () -> new io.github.raffasanttos.aincradmarket.storage.StorageCrystalItem(new Item.Properties().stacksTo(1)
                    .rarity(net.minecraft.world.item.Rarity.RARE)));

    // Moedas de Col: 1, 100, 1.000 e 10.000 (ver economy.ColCoins).
    public static final RegistryObject<Item> COL_COIN_BRONZE = coin("col_coin_bronze", net.minecraft.world.item.Rarity.COMMON);
    public static final RegistryObject<Item> COL_COIN_SILVER = coin("col_coin_silver", net.minecraft.world.item.Rarity.COMMON);
    public static final RegistryObject<Item> COL_COIN_GOLD = coin("col_coin_gold", net.minecraft.world.item.Rarity.UNCOMMON);
    public static final RegistryObject<Item> COL_COIN_PLATINUM = coin("col_coin_platinum", net.minecraft.world.item.Rarity.RARE);

    private static RegistryObject<Item> coin(String id, net.minecraft.world.item.Rarity rarity) {
        return ITEMS.register(id, () -> new io.github.raffasanttos.aincradmarket.item.ColCoinItem(new Item.Properties().rarity(rarity)));
    }

    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<MarketCounterBlockEntity>> MARKET_COUNTER_BE =
            BLOCK_ENTITIES.register("market_counter",
                    () -> BlockEntityType.Builder.of(MarketCounterBlockEntity::new, MARKET_COUNTER.get()).build(null));

    private ModRegistry() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        MENUS.register(modBus);
        LOOT_MODIFIERS.register(modBus);
        modBus.addListener(ModRegistry::creativeTabs);
    }

    private static void creativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) event.accept(MARKET_COUNTER_ITEM);
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(HIRING_LETTER);
            event.accept(STORAGE_CRYSTAL);
        }
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
            event.accept(COL_COIN_BRONZE);
            event.accept(COL_COIN_SILVER);
            event.accept(COL_COIN_GOLD);
            event.accept(COL_COIN_PLATINUM);
        }
    }
}
