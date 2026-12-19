package dev.fieldframe.frameworks.compat.bees;

import dev.fieldframe.frameworks.Frameworks;
import dev.fieldframe.frameworks.FwContent;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

import java.util.List;

/**
 * The alveary: a 3x3x3 beehive of Alveary Casing with one Alveary Core in the middle of a wall. Loaded only when
 * Complicated Bees is installed, so every species it knows (its own, Magic Bees, Career Bees) lives in it. Its shape,
 * recipes and modules come from a built-in data pack added only then, so packs can change all three.
 */
public final class Alveary {
    private Alveary() {
    }

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Frameworks.MOD_ID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Frameworks.MOD_ID);
    static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Frameworks.MOD_ID);
    static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, Frameworks.MOD_ID);

    public static final DeferredBlock<AlvearyCasingBlock> CASING = BLOCKS.registerBlock("alveary_casing", AlvearyCasingBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW).strength(2.5f, 6f).sound(SoundType.WOOD));
    public static final DeferredBlock<AlvearyCoreBlock> CORE = BLOCKS.registerBlock("alveary_core", AlvearyCoreBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW).strength(3f, 6f).sound(SoundType.WOOD));
    public static final DeferredItem<BlockItem> CASING_ITEM = ITEMS.registerSimpleBlockItem("alveary_casing", CASING);
    public static final DeferredItem<BlockItem> CORE_ITEM = ITEMS.registerSimpleBlockItem("alveary_core", CORE);
    public static final DeferredItem<Item> HEATER = module("alveary_heater");
    public static final DeferredItem<Item> COOLER = module("alveary_cooler");
    public static final DeferredItem<Item> HUMIDIFIER = module("alveary_humidifier");
    public static final DeferredItem<Item> LIGHT = module("alveary_light");
    public static final DeferredItem<Item> MUTATOR = module("alveary_mutator");

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AlvearyCoreEntity>> CORE_BE = BLOCK_ENTITIES.register("alveary_core",
            () -> BlockEntityType.Builder.of(AlvearyCoreEntity::new, CORE.get()).build(null));
    public static final DeferredHolder<MenuType<?>, MenuType<AlvearyMenu>> MENU = MENUS.register("alveary",
            () -> IMenuTypeExtension.create((id, inv, buf) -> new AlvearyMenu(id, inv.player, buf.readBlockPos())));

    /** What each item does in a module slot; items without a value don't fit there. */
    public static final DataMapType<Item, AlvearyModule> MODULE = DataMapType.<AlvearyModule, Item>builder(
            id("alveary_module"), Registries.ITEM, AlvearyModule.CODEC).synced(AlvearyModule.CODEC, false).build();

    private static DeferredItem<Item> module(String name) {
        return ITEMS.registerItem(name, Item::new, new Item.Properties().stacksTo(16));
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Frameworks.MOD_ID, path);
    }

    /** The module an item makes, or null when it isn't one. */
    public static AlvearyModule module(ItemStack stack) {
        return stack.isEmpty() ? null : stack.getItemHolder().getData(MODULE);
    }

    static List<DeferredItem<?>> tabItems() {
        return List.of(CASING_ITEM, CORE_ITEM, HEATER, COOLER, HUMIDIFIER, LIGHT, MUTATOR);
    }

    /** From Frameworks' constructor, only when Complicated Bees is loaded. */
    public static void init(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        MENUS.register(bus);
        bus.addListener((RegisterDataMapTypesEvent e) -> e.register(MODULE));
        bus.addListener((RegisterCapabilitiesEvent e) -> e.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK, CORE_BE.get(), (be, side) -> be.getItemHandler()));
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey().equals(FwContent.TAB.getKey())) {
                tabItems().forEach(i -> e.accept(i.get()));
            }
        });
        bus.addListener((AddPackFindersEvent e) -> {
            if (e.getPackType() == PackType.SERVER_DATA) {
                e.addPackFinders(id("packs/alveary"), PackType.SERVER_DATA, Component.literal("Fieldframe Frameworks: Alveary"),
                        PackSource.BUILT_IN, true, Pack.Position.TOP);
            }
        });
    }
}
