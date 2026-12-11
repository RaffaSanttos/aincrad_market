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
        modBus.addListener(ModRegistry::creativeTabs);
    }

    private static void creativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) event.accept(MARKET_COUNTER_ITEM);
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(HIRING_LETTER);
            event.accept(STORAGE_CRYSTAL);
        }
    }
}
