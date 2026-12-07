package dev.fieldframe.transit.client;

import com.fundamentum.curve.Curve;
import dev.fieldframe.transit.TrContent;
import dev.fieldframe.transit.Transit;
import dev.fieldframe.transit.TubeEnd;
import dev.fieldframe.transit.TubeItem;
import dev.fieldframe.transit.TubePlan;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;

import java.util.List;
import java.util.Objects;

/**
 * Client side of Transit: the curve renderer, and the preview while laying: a glowing octagonal ghost of the tube the
 * next click would lay, green when it can be laid and red when not (the reason on the action bar), with chevrons
 * running along it, its corners drawn bright, and an octagonal collar at each end. With nothing aimed at, only the ring at the end being laid from shows.
 */
@Mod.EventBusSubscriber(modid = Transit.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class TransitClient {
    private static final int OK = 0x66E08A;
    private static final int NO = 0xE05555;
    static final ResourceLocation PREVIEW = new ResourceLocation(Transit.MOD_ID, "textures/block/transit_preview.png");
    private static String lastMessage;

    /** What the preview shows this frame: the planned curve's frames (world space) or none, and its ends. */
    private record Ghost(List<Curve.Frame> frames, Curve.Frame start, Curve.Frame end, boolean ok) {
    }

    private static volatile Ghost ghost;

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
            e.registerBlockEntityRenderer(TrContent.NODE_BE.get(), c -> new TubeRenderer<>());
            e.registerBlockEntityRenderer(TrContent.MOUTH_BE.get(), c -> new TubeRenderer<>());
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        MinecraftForge.EVENT_BUS.addListener(TransitClient::tick);
        MinecraftForge.EVENT_BUS.addListener(TransitClient::draw);
    }

    private static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        if (p == null || level == null) {
            ghost = null;
            return;
        }
        if (mc.isPaused()) {
            return;
        }
        TubeEnd from = null;
        for (InteractionHand h : InteractionHand.values()) {
            ItemStack s = p.getItemInHand(h);
            if (s.getItem() instanceof TubeItem && (from = TubeItem.from(s)) != null) {
                break;
            }
        }
        if (from == null) {
            lastMessage = null;
            ghost = null;
            return;
        }
        Curve.Frame start = endFrame(from);
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            // Nothing aimed at: mark where the curve starts.
            ghost = new Ghost(null, start, null, true);
            return;
        }
        TubePlan plan = TubePlan.toward(level, from, hit);
        List<Curve.Frame> fs = plan.curve() == null || plan.curve().length() < 1e-3 ? null : plan.curve().frames(0.2);
        ghost = new Ghost(fs, start, fs == null ? null : fs.get(fs.size() - 1), plan.ok());
        long time = level.getGameTime();
        String msg = plan.ok() ? "cost:" + (p.getAbilities().instabuild ? 0 : plan.cost()) : plan.problem();
        if (!Objects.equals(msg, lastMessage) || time % 20 == 0) {
            lastMessage = msg;
            Component c = plan.ok()
                    ? Component.translatable(Transit.MOD_ID + ".laying.cost", p.getAbilities().instabuild ? 0 : plan.cost(),
                    String.format("%.1f", plan.curve().length()))
                    : Component.translatable(Transit.MOD_ID + ".laying." + plan.problem());
            mc.gui.setOverlayMessage(c, false);
        }
    }

    /** A frame at a part's end, pointing out of it. */
    private static Curve.Frame endFrame(TubeEnd end) {
        Curve.Vec t = end.out().normalize();
        Curve.Vec up = Math.abs(t.y()) > 0.9 ? new Curve.Vec(1, 0, 0) : new Curve.Vec(0, 1, 0);
        Curve.Vec n = up.cross(t).normalize();
        return new Curve.Frame(end.face(), t, n, t.cross(n), 0);
    }

    private static void draw(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Ghost g = ghost;
        Minecraft mc = Minecraft.getInstance();
        if (g == null || mc.level == null) {
            return;
        }
        Vec3 cam = e.getCamera().getPosition();
        Curve.Vec c = new Curve.Vec(cam.x, cam.y, cam.z);
        float pt = e.getPartialTick();
        double time = mc.level.getGameTime() + pt;
        // A slow pulse, and chevrons that run along the curve.
        int alpha = (int) (150 + 50 * Math.sin(time * 0.25));
        int rgb = g.ok() ? OK : NO;
        int tint = (alpha << 24) | rgb;
        int solid = 0xE0000000 | rgb;
        double scroll = (time * 0.06) % 1.0;
        RenderType type = RenderType.entityTranslucentEmissive(PREVIEW);
        var buffers = mc.renderBuffers().bufferSource();
        var pose = e.getPoseStack().last();
        var vc = buffers.getBuffer(type);
        {
            if (g.frames() != null) {
                List<Curve.Frame> fs = g.frames().stream().map(f -> new Curve.Frame(f.pos().sub(c), f.tangent(), f.normal(), f.binormal(),
                        f.distance() - scroll)).toList();
                TubeRenderer.prism(pose, vc, fs, TubeRenderer.RADIUS * 1.04f, 1f, tint, null, true);
            }
            for (Curve.Frame f : new Curve.Frame[] {g.start(), g.end()}) {
                if (f != null) {
                    Curve.Frame at = new Curve.Frame(f.pos().sub(c), f.tangent(), f.normal(), f.binormal(), 0);
                    TubeRenderer.ring(pose, vc, at, 0xF000F0, solid, TubeRenderer.RADIUS * 1.05f, TubeRenderer.RADIUS * 1.35f, 0.12f);
                }
            }
        }
        buffers.endBatch(type);
    }
}
