package dev.fieldframe.frameworks;

import dev.fieldframe.frameworks.api.multiblock.MultiblockHost;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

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
        if (level != null && !level.isClientSide()) {
            host.chunkUnloaded();
        }
        super.onChunkUnloaded();
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level != null && !level.isClientSide()) {
            host.removed();
        }
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        host.save(output);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        host.load(input);
    }
}
