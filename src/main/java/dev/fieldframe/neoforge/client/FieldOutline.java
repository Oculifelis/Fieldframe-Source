package dev.fieldframe.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.fieldframe.api.face.LocalFace;
import dev.fieldframe.core.modules.power.FieldCoil;
import dev.fieldframe.neoforge.chassis.ChassisBlockEntity;
import dev.fieldframe.neoforge.registry.FfContent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShapeRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.List;

/** Draws the edges of nearby Field Coil fields while the Configurator is in the main hand. */
public final class FieldOutline {
    private FieldOutline() {
    }

    private static final int CHUNKS = 3;
    private static List<int[]> fields = List.of();
    private static long lastScan = Long.MIN_VALUE;

    public static void init(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.AfterTranslucentBlocks.class, FieldOutline::render);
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

    private static void render(RenderLevelStageEvent.AfterTranslucentBlocks e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !mc.player.getMainHandItem().is(FfContent.CONFIGURATOR.get())) {
            return;
        }
        List<int[]> list = scan(mc);
        if (list.isEmpty()) {
            return;
        }
        PoseStack pose = e.getPoseStack();
        Vec3 cam = e.getLevelRenderState().cameraRenderState.pos;
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buf.getBuffer(RenderTypes.lines());
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        for (int[] f : list) {
            int r = f[3];
            ShapeRenderer.renderShape(pose, lines, Shapes.create(-r - 0.01, -r - 0.01, -r - 0.01, r + 1.01, r + 1.01, r + 1.01),
                    f[0], f[1], f[2], 0xCC5FD0C0, 2.0F);
        }
        pose.popPose();
        buf.endBatch(RenderTypes.lines());
    }
}
