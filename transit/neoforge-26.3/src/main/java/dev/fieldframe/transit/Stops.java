package dev.fieldframe.transit;

import dev.fieldframe.api.world.WorldPos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;

import java.util.ArrayList;
import java.util.List;

/**
 * Feeds a Stop Panel the stops an entrance's line reaches. Each entrance with a drive on a chassis that has a panel
 * re-offers its list every {@link #REFRESH} ticks, and at once when the panel has none from it. A sign within one
 * block of a stop names it: the first line that is not blank and not a colour code. A {@code #RRGGBB} line on that sign
 * colours the stop's button.
 */
final class Stops {
    static final int REFRESH = 40;

    private Stops() {
    }

    /** Offers the panel this entrance's stops when it is due. */
    static void refresh(ServerLevel level, BlockPos pos, Direction facing, TubeDrive drive, long now) {
        StopPanel panel = StopPanel.at(drive.chassis(), now);
        if (panel == null) {
            return;
        }
        WorldPos here = TubeMouthBlock.at(level, pos);
        if (!panel.needsOffer(here) && Math.floorMod(now + pos.asLong(), REFRESH) != 0) {
            return;
        }
        panel.offer(here, list(level, pos, facing, drive.maxLength()), now);
    }

    /** The stops the entrance at {@code pos} reaches, nearest first, with their sign names and colours. */
    static List<StopPanel.Stop> list(ServerLevel level, BlockPos pos, Direction facing, int maxLength) {
        List<StopPanel.Stop> out = new ArrayList<>();
        for (TubeRoute.Stop s : TubeRoute.stops(level, pos, facing, maxLength)) {
            String name = "";
            int color = -1;
            for (BlockPos p : BlockPos.betweenClosed(s.pos().offset(-1, -1, -1), s.pos().offset(1, 1, 1))) {
                BlockEntity be = level.getBlockEntity(p);
                if (!(be instanceof SignBlockEntity sign)) {
                    continue;
                }
                for (SignText t : new SignText[]{sign.getText(net.minecraft.world.level.block.entity.SignTextSlot.FRONT),
                        sign.getText(net.minecraft.world.level.block.entity.SignTextSlot.BACK)}) {
                    for (Component m : t.getMessages(false)) {
                        String line = m.getString().trim();
                        int c = StopPanel.color(line);
                        if (c >= 0) {
                            color = color < 0 ? c : color;
                        } else if (name.isEmpty() && !line.isEmpty()) {
                            name = line;
                        }
                    }
                }
                if (!name.isEmpty()) {
                    break;
                }
            }
            BlockPos d = s.pos().subtract(pos);
            out.add(new StopPanel.Stop(s.pos().getX(), s.pos().getY(), s.pos().getZ(), (int) Math.round(s.length()), name, color,
                    StopPanel.where(d.getX(), d.getY(), d.getZ())));
        }
        return out;
    }

    /** The departure line a player sees. */
    static Component ridingTo(StopPanel.Stop s) {
        return Component.translatable(Transit.MOD_ID + ".mouth.to", s.label());
    }
}
