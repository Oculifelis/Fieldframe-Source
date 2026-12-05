package dev.fieldframe.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.fieldframe.api.face.LocalFace;
import dev.fieldframe.core.modules.power.FieldCoil;
import dev.fieldframe.forge.chassis.ChassisBlockEntity;
import dev.fieldframe.forge.registry.FfContent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;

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
        MinecraftForge.EVENT_BUS.addListener(FieldOutline::render);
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

    private static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !mc.player.getMainHandItem().is(FfContent.CONFIGURATOR.get())) {
            return;
        }
        List<int[]> list = scan(mc);
        if (list.isEmpty()) {
            return;
        }
        PoseStack pose = e.getPoseStack();
        Vec3 cam = e.getCamera().getPosition();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buf.getBuffer(RenderType.lines());
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        for (int[] f : list) {
            int r = f[3];
            LevelRenderer.renderLineBox(pose, lines, new AABB(f[0] - r - 0.01, f[1] - r - 0.01, f[2] - r - 0.01,
                    f[0] + r + 1.01, f[1] + r + 1.01, f[2] + r + 1.01), 0.37F, 0.82F, 0.75F, 0.8F);
        }
        pose.popPose();
        buf.endBatch(RenderType.lines());
    }
}
