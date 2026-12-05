package dev.fieldframe.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.fieldframe.api.face.WorldDir;
import dev.fieldframe.core.endertech.ExchangeJob;
import dev.fieldframe.neoforge.adapter.Dirs;
import dev.fieldframe.neoforge.feature.endertech.ExchangerItem;
import dev.fieldframe.neoforge.feature.endertech.ExchangerService;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.ShapeRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;

/** While an Exchanger is held: its size beside the crosshair and an outline of the blocks a use would swap. */
public final class ExchangerHud {
    private ExchangerHud() {
    }

    /** Outline cache: recomputed only when the target, tool settings or the looked-at block change. */
    private static String lastKey = "";
    private static List<int[]> lastOffsets = List.of();
    private static final net.minecraft.world.phys.shapes.VoxelShape BOX = Shapes.create(-0.002, -0.002, -0.002, 1.002, 1.002, 1.002);

    public static void init(IEventBus modBus) {
        modBus.addListener(ExchangerHud::layers);
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.AfterTranslucentBlocks.class, ExchangerHud::outline);
    }

    private static ItemStack held() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return ItemStack.EMPTY;
        }
        ItemStack s = mc.player.getMainHandItem();
        return s.getItem() instanceof ExchangerItem ? s : ItemStack.EMPTY;
    }

    private static void layers(RegisterGuiLayersEvent e) {
        e.registerAbove(VanillaGuiLayers.CROSSHAIR, Identifier.fromNamespaceAndPath("fieldframe", "exchanger_size"), ExchangerHud::size);
    }

    private static void size(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        ItemStack s = held();
        if (s.isEmpty() || mc.options.hideGui || mc.screen != null) {
            return;
        }
        String text = ExchangerItem.sizeText(ExchangerItem.radius(s));
        g.text(mc.font, text, g.guiWidth() / 2 + 8, g.guiHeight() / 2 + 4, 0xFFE0E0E0, true);
    }

    private static void outline(RenderLevelStageEvent.AfterTranslucentBlocks e) {
        Minecraft mc = Minecraft.getInstance();
        ItemStack s = held();
        if (s.isEmpty() || mc.level == null || mc.player == null || mc.player.isShiftKeyDown()
                || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return;
        }
        BlockPos origin = hit.getBlockPos();
        BlockState match = mc.level.getBlockState(origin);
        WorldDir normal = Dirs.toWorld(hit.getDirection());
        WorldDir facing = Dirs.toWorld(mc.player.getDirection());
        int radius = ExchangerItem.radius(s);
        var mode = ExchangerItem.mode(s);
        String key = origin.asLong() + "|" + normal + "|" + facing + "|" + radius + "|" + mode + "|" + match + "|" + (mc.level.getGameTime() / 10);
        if (!key.equals(lastKey)) {
            lastKey = key;
            lastOffsets = ExchangeJob.preview(normal, radius, mode, facing, o -> {
                BlockPos p = origin.offset(o[0], o[1], o[2]);
                if (!mc.level.isLoaded(p)) {
                    return false;
                }
                BlockState st = mc.level.getBlockState(p);
                return st.equals(match) && !st.hasBlockEntity()
                        && (o[0] == 0 && o[1] == 0 && o[2] == 0 || ExchangerService.exposed(mc.level, p));
            });
        }
        if (lastOffsets.isEmpty()) {
            return;
        }
        PoseStack pose = e.getPoseStack();
        Vec3 cam = e.getLevelRenderState().cameraRenderState.pos;
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buf.getBuffer(RenderTypes.lines());
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        for (int[] o : lastOffsets) {
            BlockPos p = origin.offset(o[0], o[1], o[2]);
            ShapeRenderer.renderShape(pose, lines, BOX, p.getX(), p.getY(), p.getZ(), 0xCC59E68C, 2.0F);
        }
        pose.popPose();
        buf.endBatch(RenderTypes.lines());
    }
}
