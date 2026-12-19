package dev.fieldframe.frameworks;

import dev.fieldframe.frameworks.api.multiblock.MultiblockHost;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** The Pattern Controller's block entity: everything is in its {@link MultiblockHost}. */
public final class PatternControllerEntity extends BlockEntity implements MultiblockHost.Holder {
    private final MultiblockHost host = new MultiblockHost(this);

    public PatternControllerEntity(BlockPos pos, BlockState state) {
        super(FwContent.PATTERN_BE.get(), pos, state);
    }

    @Override
    public MultiblockHost multiblockHost() {
        return host;
    }

    @Override
    public void onChunkUnloaded() {
        if (level != null && !level.isClientSide) {
            host.chunkUnloaded();
        }
        super.onChunkUnloaded();
    }

    public void broken(BlockPos pos, BlockState state) {
        if (level != null && !level.isClientSide) {
            host.removed();
        }
    }

    @Override
    protected void saveAdditional(net.minecraft.nbt.CompoundTag nbt, net.minecraft.core.HolderLookup.Provider registries) {
        super.saveAdditional(nbt, registries);
        host.save(nbt);
    }

    @Override
    protected void loadAdditional(net.minecraft.nbt.CompoundTag nbt, net.minecraft.core.HolderLookup.Provider registries) {
        super.loadAdditional(nbt, registries);
        host.load(nbt, registries);
    }
}
