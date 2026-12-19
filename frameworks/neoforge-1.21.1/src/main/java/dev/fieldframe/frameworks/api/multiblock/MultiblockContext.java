package dev.fieldframe.frameworks.api.multiblock;

import dev.fieldframe.api.frame.MachineHub;
import dev.fieldframe.api.id.FfId;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.Map;

/** A formed pattern machine, as its behaviour sees it. */
public interface MultiblockContext {
    ServerLevel level();

    BlockPos controller();

    /** The machine's id (its Frameworks definition id). */
    FfId id();

    MultiblockDefinition definition();

    /** The way the shape was built (its pattern turned to face this way), and whether it is mirrored. */
    Direction facing();

    boolean mirrored();

    MachineHub hub();

    /** Every checked cell of the shape, by its pattern letter. */
    Map<Character, List<BlockPos>> cells();

    List<BlockPos> sockets();

    /** Frame component roles inside the shape, counted. */
    Map<String, Integer> roles();

    /** The speed bonus the frame components inside add up to (0 when none). */
    double componentSpeed();
}
