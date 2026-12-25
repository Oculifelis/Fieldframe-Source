package dev.fieldframe.transit;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.DeferredRegister;

/** Blocks, items, block entities and the creative tab of Fieldframe Transit. */
public final class TrContent {
    private TrContent() {
    }

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, Transit.MOD_ID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, Transit.MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Transit.MOD_ID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Transit.MOD_ID);

    public static final RegistryObject<TubeBlock> TUBE = BLOCKS.register("transit_tube", () -> new TubeBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.NONE).strength(0.6f).sound(SoundType.GLASS).noOcclusion()
                    .isSuffocating((s, l, pos) -> false).isViewBlocking((s, l, pos) -> false).isRedstoneConductor((s, l, pos) -> false).pushReaction(PushReaction.BLOCK)));
    public static final RegistryObject<TubeBodyBlock> BODY = BLOCKS.register("tube_body", () -> new TubeBodyBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.NONE).strength(0.6f).sound(SoundType.GLASS).noOcclusion().noLootTable().pushReaction(PushReaction.BLOCK)
                    .isSuffocating((s, l, pos) -> false).isViewBlocking((s, l, pos) -> false).isRedstoneConductor((s, l, pos) -> false)));
    public static final RegistryObject<TubeMouthBlock> MOUTH = BLOCKS.register("tube_mouth", () -> new TubeMouthBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2.5f, 6f).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion().pushReaction(PushReaction.BLOCK)));

    public static final RegistryObject<TubeItem> TUBE_ITEM = ITEMS.register("transit_tube", () -> new TubeItem(TUBE.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> MOUTH_ITEM = ITEMS.register("tube_mouth", () -> new BlockItem(MOUTH.get(), new Item.Properties()));

    public static final RegistryObject<BlockEntityType<TubeMouthEntity>> MOUTH_BE = BLOCK_ENTITIES.register("tube_mouth",
            () -> BlockEntityType.Builder.of(TubeMouthEntity::new, MOUTH.get()).build(null));
    public static final RegistryObject<BlockEntityType<TubeNodeEntity>> NODE_BE = BLOCK_ENTITIES.register("transit_tube",
            () -> BlockEntityType.Builder.of(TubeNodeEntity::new, TUBE.get()).build(null));
    public static final RegistryObject<BlockEntityType<TubeBodyEntity>> BODY_BE = BLOCK_ENTITIES.register("tube_body",
            () -> BlockEntityType.Builder.of(TubeBodyEntity::new, BODY.get()).build(null));

    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.fieldframe_transit"))
            .icon(() -> new ItemStack(MOUTH_ITEM.get()))
            .displayItems((params, out) -> {
                out.accept(TUBE_ITEM.get());
                out.accept(MOUTH_ITEM.get());
                Item drive = dev.fieldframe.forge.api.FieldframeForgeApi.moduleItem(TubeDrive.ID);
                if (drive != null) {
                    out.accept(drive);
                }
                Item panel = dev.fieldframe.forge.api.FieldframeForgeApi.moduleItem(StopPanel.ID);
                if (panel != null) {
                    out.accept(panel);
                }
            })
            .build());

    static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        TABS.register(bus);
    }
}
