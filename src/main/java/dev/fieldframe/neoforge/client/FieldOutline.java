package dev.fieldframe.neoforge.client;

import dev.fieldframe.api.face.LocalFace;
import dev.fieldframe.core.modules.power.FieldCoil;
import dev.fieldframe.neoforge.chassis.ChassisBlockEntity;
import dev.fieldframe.neoforge.registry.FfContent;
import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.List;

/** Draws the edges of nearby Field Coil fields while the Configurator is in the main hand. */
public final class FieldOutline {
    private FieldOutline() {
    }

    private static final int CHUNKS = 3;
    private static final GizmoStyle STYLE = GizmoStyle.stroke(0xCC5FD0C0, 2.0F);
    private static List<int[]> fields = List.of();
    private static long lastScan = Long.MIN_VALUE;

    public static void init(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, FieldOutline::render);
    }

    /** {x, y, z, radius} for every chassis with coils within a few chunks of the player; rescanned twice a second. */
    private static List<int[]> scan(Minecraft mc) {
        long now = mc.level.getGameTime();
        if (lastScan != Long.MIN_VALUE && now >= lastScan && now - lastScan < 10) {
            return fields;
        }
        lastScan = now;
        List<int[]> out = new ArrayList<>();
        int pcx = mc.player.blockPosition().getX() >> 4;
        int pcz = mc.player.blockPosition().getZ() >> 4;
        for (int cx = pcx - CHUNKS; cx <= pcx + CHUNKS; cx++) {
            for (int cz = pcz - CHUNKS; cz <= pcz + CHUNKS; cz++) {
                if (!mc.level.hasChunk(cx, cz)) {
                    continue;
                }
                LevelChunk chunk = mc.level.getChunk(cx, cz);
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be instanceof ChassisBlockEntity c) {
                        int n = 0;
                        for (LocalFace f : LocalFace.ALL) {
                            if (FieldCoil.FIELD_COIL.equals(c.clientModule(f))) {
                                n++;
                            }
                        }
                        int r = FieldCoil.radiusFor(n);
                        if (r > 0) {
                            BlockPos p = be.getBlockPos();
                            out.add(new int[]{p.getX(), p.getY(), p.getZ(), r});
                        }
                    }
                }
            }
        }
        fields = out;
        return out;
    }

    private static void render(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !mc.player.getMainHandItem().is(FfContent.CONFIGURATOR.get())) {
            return;
        }
        List<int[]> list = scan(mc);
        if (list.isEmpty()) {
            return;
        }
        for (int[] f : list) {
            int r = f[3];
            Gizmos.cuboid(new AABB(f[0] - r - 0.01, f[1] - r - 0.01, f[2] - r - 0.01, f[0] + r + 1.01, f[1] + r + 1.01, f[2] + r + 1.01), STYLE);
        }
    }
}
