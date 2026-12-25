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
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Blocks, items, block entities and the creative tab of Fieldframe Transit. */
public final class TrContent {
    private TrContent() {
    }

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Transit.MOD_ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Transit.MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Transit.MOD_ID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Transit.MOD_ID);

    public static final DeferredBlock<TubeBlock> TUBE = BLOCKS.registerBlock("transit_tube", TubeBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.NONE).strength(0.6f).sound(SoundType.GLASS).noOcclusion()
                    .isSuffocating((s, l, pos) -> false).isViewBlocking((s, l, pos) -> false).isRedstoneConductor((s, l, pos) -> false).pushReaction(PushReaction.BLOCK));
    public static final DeferredBlock<TubeBodyBlock> BODY = BLOCKS.registerBlock("tube_body", TubeBodyBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.NONE).strength(0.6f).sound(SoundType.GLASS).noOcclusion().noLootTable().pushReaction(PushReaction.BLOCK)
                    .isSuffocating((s, l, pos) -> false).isViewBlocking((s, l, pos) -> false).isRedstoneConductor((s, l, pos) -> false));
    public static final DeferredBlock<TubeMouthBlock> MOUTH = BLOCKS.registerBlock("tube_mouth", TubeMouthBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2.5f, 6f).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion().pushReaction(PushReaction.BLOCK));

    public static final DeferredItem<TubeItem> TUBE_ITEM = ITEMS.registerItem("transit_tube", p -> new TubeItem(TUBE.get(), p));
    public static final DeferredItem<BlockItem> MOUTH_ITEM = ITEMS.registerSimpleBlockItem("tube_mouth", MOUTH);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TubeMouthEntity>> MOUTH_BE = BLOCK_ENTITIES.register("tube_mouth",
            () -> BlockEntityType.Builder.of(TubeMouthEntity::new, MOUTH.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TubeNodeEntity>> NODE_BE = BLOCK_ENTITIES.register("transit_tube",
            () -> BlockEntityType.Builder.of(TubeNodeEntity::new, TUBE.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TubeBodyEntity>> BODY_BE = BLOCK_ENTITIES.register("tube_body",
            () -> BlockEntityType.Builder.of(TubeBodyEntity::new, BODY.get()).build(null));

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.fieldframe_transit"))
            .icon(() -> new ItemStack(MOUTH_ITEM.get()))
            .displayItems((params, out) -> {
                out.accept(TUBE_ITEM.get());
                out.accept(MOUTH_ITEM.get());
                Item drive = dev.fieldframe.neoforge.api.FieldframeForgeApi.moduleItem(TubeDrive.ID);
                if (drive != null) {
                    out.accept(drive);
                }
                Item panel = dev.fieldframe.neoforge.api.FieldframeForgeApi.moduleItem(StopPanel.ID);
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
