package dev.fieldframe.transit.client;

import com.fundamentum.curve.Curve;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.fieldframe.transit.Transit;
import dev.fieldframe.transit.TubePartEntity;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws the curves a node or mouth owns: an octagonal glass tube of flat panes swept along each curve, lit block by
 * block along its length, framed by a strut along each of its eight corners and an octagonal collar about
 * every block (solid, with a lit outer face, an inner face seen from inside, and two edges). The straight node itself
 * is an ordinary block model with the same section.
 */
public final class TubeRenderer<T extends TubePartEntity> implements BlockEntityRenderer<T, TubeRenderer.State> {
    static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(Transit.MOD_ID, "textures/block/transit_tube_curve.png");
    static final Identifier RIB_TEXTURE = Identifier.fromNamespaceAndPath(Transit.MOD_ID, "textures/block/transit_tube_flange.png");
    /** Eight flat panes; flats face the frame's normal and binormal (up, down and the sides on a level run). */
    static final int SIDES = 8;
    /** Half the distance across the flats: 12 pixels across, like the node's glass. */
    static final float RADIUS = 6 / 16f;
    static final float RIB_OUT = RADIUS + 1.5f / 16;
    static final float RIB_IN = RADIUS - 0.5f / 16;
    static final float RIB_WIDTH = 2 / 16f;
    /** Corner struts: square bars this many blocks across, centred just outside each corner of the glass. */
    static final float STRUT = 1.25f / 16;
    private static final double PHASE = Math.PI / SIDES;
    private static final float CORNER = (float) (1 / Math.cos(Math.PI / SIDES));
    private static final int FULL_BRIGHT = 0xF000F0;

    public static final class State extends BlockEntityRenderState {
        final List<List<Curve.Frame>> curves = new ArrayList<>();
        final List<int[]> lights = new ArrayList<>();
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(T be, State state, float partialTicks, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay breakProgress) {
        BlockEntityRenderState.extractBase(be, state, breakProgress);
        state.curves.clear();
        state.lights.clear();
        BlockPos origin = be.getBlockPos();
        for (List<Curve.Frame> fs : be.ownedFrames().values()) {
            int[] light = new int[fs.size()];
            BlockPos last = null;
            int l = state.lightCoords;
            for (int i = 0; i < fs.size(); i++) {
                Curve.Vec p = fs.get(i).pos();
                BlockPos at = BlockPos.containing(origin.getX() + p.x(), origin.getY() + p.y(), origin.getZ() + p.z());
                if (!at.equals(last) && be.getLevel() != null) {
                    l = LevelRenderer.getLightCoords(be.getLevel(), at);
                    last = at;
                }
                light[i] = l;
            }
            state.curves.add(fs);
            state.lights.add(light);
        }
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.curves.isEmpty()) {
            return;
        }
        RenderType glass = RenderTypes.entityTranslucent(TEXTURE);
        RenderType frame = RenderTypes.entityCutout(RIB_TEXTURE);
        for (int i = 0; i < state.curves.size(); i++) {
            List<Curve.Frame> fs = state.curves.get(i);
            int[] light = state.lights.get(i);
            collector.submitCustomGeometry(poseStack, frame, (pose, vc) -> {
                ribs(pose, vc, fs, light);
                for (int k = 0; k < SIDES; k++) {
                    strut(pose, vc, fs, light, k);
                }
            });
            collector.submitCustomGeometry(poseStack, glass, (pose, vc) -> prism(pose, vc, fs, RADIUS, 2f, 0xFFFFFFFF, light, true));
        }
    }

    /**
     * Flat panes swept along the frames: {@code apothem} from the axis to each flat, the texture across each pane and
     * {@code vPerBlock} repeats per block along it. Lights per frame, or full bright when {@code light} is null.
     */
    static void prism(PoseStack.Pose pose, VertexConsumer vc, List<Curve.Frame> fs, float apothem, float vPerBlock, int argb, int[] light,
                      boolean inside) {
        float r = apothem * CORNER;
        for (int i = 0; i + 1 < fs.size(); i++) {
            Curve.Frame a = fs.get(i);
            Curve.Frame b = fs.get(i + 1);
            float va = (float) (a.distance() * vPerBlock);
            float vb = (float) (b.distance() * vPerBlock);
            int la = light == null ? FULL_BRIGHT : light[i];
            int lb = light == null ? FULL_BRIGHT : light[i + 1];
            for (int k = 0; k < SIDES; k++) {
                double a0 = corner(k);
                double a1 = corner(k + 1);
                Curve.Vec pa0 = a.pos().add(radial(a, a0).scale(r));
                Curve.Vec pa1 = a.pos().add(radial(a, a1).scale(r));
                Curve.Vec pb0 = b.pos().add(radial(b, a0).scale(r));
                Curve.Vec pb1 = b.pos().add(radial(b, a1).scale(r));
                Curve.Vec na = radial(a, (a0 + a1) / 2);
                Curve.Vec nb = radial(b, (a0 + a1) / 2);
                vertex(pose, vc, pa0, 0, va, na, 1, la, argb);
                vertex(pose, vc, pb0, 0, vb, nb, 1, lb, argb);
                vertex(pose, vc, pb1, 1, vb, nb, 1, lb, argb);
                vertex(pose, vc, pa1, 1, va, na, 1, la, argb);
                if (inside) {
                    vertex(pose, vc, pa1, 1, va, na, -1, la, argb);
                    vertex(pose, vc, pb1, 1, vb, nb, -1, lb, argb);
                    vertex(pose, vc, pb0, 0, vb, nb, -1, lb, argb);
                    vertex(pose, vc, pa0, 0, va, na, -1, la, argb);
                }
            }
        }
    }

    /** A square bar along corner {@code k}, the length of the curve. */
    static void strut(PoseStack.Pose pose, VertexConsumer vc, List<Curve.Frame> fs, int[] light, int k) {
        double angle = corner(k);
        float h = STRUT / 2;
        float at = RADIUS * CORNER + h * 0.4f;
        for (int i = 0; i + 1 < fs.size(); i++) {
            Curve.Frame a = fs.get(i);
            Curve.Frame b = fs.get(i + 1);
            float va = (float) a.distance();
            float vb = (float) b.distance();
            Curve.Vec ua = radial(a, angle);
            Curve.Vec wa = radial(a, angle + Math.PI / 2);
            Curve.Vec ub = radial(b, angle);
            Curve.Vec wb = radial(b, angle + Math.PI / 2);
            Curve.Vec ca = a.pos().add(ua.scale(at));
            Curve.Vec cb = b.pos().add(ub.scale(at));
            // Each side: its outward normal n and the direction p a quarter turn on from it, at both frames.
            Curve.Vec[][] sides = {{ua, wa, ub, wb}, {wa, ua.scale(-1), wb, ub.scale(-1)}, {ua.scale(-1), wa.scale(-1), ub.scale(-1), wb.scale(-1)},
                    {wa.scale(-1), ua, wb.scale(-1), ub}};
            for (Curve.Vec[] s : sides) {
                Curve.Vec n0 = s[0];
                Curve.Vec p0 = s[1];
                Curve.Vec n1 = s[2];
                Curve.Vec p1 = s[3];
                vertex(pose, vc, ca.add(n0.scale(h)).sub(p0.scale(h)), 0, va, n0, 1, light[i], 0xFFFFFFFF);
                vertex(pose, vc, cb.add(n1.scale(h)).sub(p1.scale(h)), 0, vb, n1, 1, light[i + 1], 0xFFFFFFFF);
                vertex(pose, vc, cb.add(n1.scale(h)).add(p1.scale(h)), 0.125f, vb, n1, 1, light[i + 1], 0xFFFFFFFF);
                vertex(pose, vc, ca.add(n0.scale(h)).add(p0.scale(h)), 0.125f, va, n0, 1, light[i], 0xFFFFFFFF);
            }
        }
    }

    /** A collar every block or so, evenly spaced, none closer than half a block to the ends (the flanges are there). */
    static void ribs(PoseStack.Pose pose, VertexConsumer vc, List<Curve.Frame> fs, int[] light) {
        if (fs.size() < 2) {
            return;
        }
        double length = fs.get(fs.size() - 1).distance();
        int n = Math.max(1, (int) Math.round(length - 1));
        double step = length / (n + 1);
        int at = 0;
        for (int k = 1; k <= n; k++) {
            double d = step * k;
            while (at + 1 < fs.size() && fs.get(at + 1).distance() <= d) {
                at++;
            }
            ring(pose, vc, fs.get(at), light[at], 0xFFFFFFFF, RIB_IN, RIB_OUT, RIB_WIDTH);
        }
    }

    /** A solid octagonal collar round the frame: flats {@code in..out} from the axis, {@code width} blocks long. */
    static void ring(PoseStack.Pose pose, VertexConsumer vc, Curve.Frame f, int light, int argb, float in, float out, float width) {
        Curve.Vec t = f.tangent();
        Curve.Vec back = f.pos().sub(t.scale(width / 2));
        Curve.Vec front = f.pos().add(t.scale(width / 2));
        float ri = in * CORNER;
        float ro = out * CORNER;
        for (int j = 0; j < SIDES; j++) {
            double a0 = corner(j);
            double a1 = corner(j + 1);
            Curve.Vec r0 = radial(f, a0);
            Curve.Vec r1 = radial(f, a1);
            Curve.Vec n = radial(f, (a0 + a1) / 2);
            // Outer face: the band's lit top half, half its width (two rivets) per flat.
            quad(pose, vc, back, r0, ro, front, r0, ro, front, r1, ro, back, r1, ro, 0, 0.5f, 0, 0.5f, n, n, 1, light, argb);
            // Inner face, seen from inside the tube: the lower half.
            quad(pose, vc, back, r1, ri, front, r1, ri, front, r0, ri, back, r0, ri, 0.5f, 0, 0.5f, 1, n, n, -1, light, argb);
            // The two edges, facing along the tube.
            edge(pose, vc, front, r0, r1, t, 0, 0.5f, light, argb, ri, ro);
            edge(pose, vc, back, r1, r0, t.scale(-1), 0.5f, 0, light, argb, ri, ro);
        }
    }

    private static double corner(int k) {
        return PHASE + Math.PI * 2 * k / SIDES;
    }

    private static void quad(PoseStack.Pose pose, VertexConsumer vc, Curve.Vec c0, Curve.Vec d0, float rad0, Curve.Vec c1, Curve.Vec d1, float rad1,
                             Curve.Vec c2, Curve.Vec d2, float rad2, Curve.Vec c3, Curve.Vec d3, float rad3, float u0, float u1, float v0, float v1,
                             Curve.Vec na, Curve.Vec nb, int side, int light, int argb) {
        vertex(pose, vc, c0.add(d0.scale(rad0)), u0, v0, na, side, light, argb);
        vertex(pose, vc, c1.add(d1.scale(rad1)), u0, v1, na, side, light, argb);
        vertex(pose, vc, c2.add(d2.scale(rad2)), u1, v1, nb, side, light, argb);
        vertex(pose, vc, c3.add(d3.scale(rad3)), u1, v0, nb, side, light, argb);
    }

    /** An edge of a collar: the band between its inner and outer faces, facing {@code n}. */
    private static void edge(PoseStack.Pose pose, VertexConsumer vc, Curve.Vec c, Curve.Vec r0, Curve.Vec r1, Curve.Vec n, float u0, float u1,
                             int light, int argb, float in, float out) {
        vertex(pose, vc, c.add(r0.scale(in)), u0, 0.5f, n, 1, light, argb);
        vertex(pose, vc, c.add(r0.scale(out)), u0, 0.375f, n, 1, light, argb);
        vertex(pose, vc, c.add(r1.scale(out)), u1, 0.375f, n, 1, light, argb);
        vertex(pose, vc, c.add(r1.scale(in)), u1, 0.5f, n, 1, light, argb);
    }

    private static Curve.Vec radial(Curve.Frame f, double angle) {
        return f.normal().scale(Math.cos(angle)).add(f.binormal().scale(Math.sin(angle)));
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer vc, Curve.Vec p, float u, float v, Curve.Vec n, int side, int light, int argb) {
        vc.addVertex(pose, (float) p.x(), (float) p.y(), (float) p.z())
                .setColor(argb)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose, (float) n.x() * side, (float) n.y() * side, (float) n.z() * side);
    }

    @Override
    public AABB getRenderBoundingBox(T be) {
        return be.renderBox();
    }

    @Override
    public int getViewDistance() {
        return 96;
    }
}
