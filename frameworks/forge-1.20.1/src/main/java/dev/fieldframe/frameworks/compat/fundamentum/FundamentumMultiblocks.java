package dev.fieldframe.frameworks.compat.fundamentum;

import com.fundamentum.data.DataTable;
import com.fundamentum.data.DataTables;
import com.fundamentum.event.Events;
import com.fundamentum.event.FEvents;
import com.fundamentum.multiblock.MultiblockPattern;
import com.fundamentum.multiblock.Multiblocks;
import com.fundamentum.port.FId;
import com.google.gson.JsonObject;
import dev.fieldframe.api.frame.FrameComponents;
import dev.fieldframe.api.id.FfId;
import dev.fieldframe.frameworks.FrameCasingBlock;
import dev.fieldframe.frameworks.Frameworks;
import dev.fieldframe.frameworks.api.multiblock.MultiblockDefinition;
import dev.fieldframe.frameworks.api.multiblock.MultiblockHost;
import dev.fieldframe.frameworks.multiblock.MultiblockJson;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pattern machines over Fundamentum's multiblocks: the definition files, forming through its events, and the
 * controller's outline preview. A pattern can mark its own socket letters with {@code "socket": true} on the key entry;
 * those are added to the definition's {@code sockets}.
 */
public final class FundamentumMultiblocks {
    private FundamentumMultiblocks() {
    }

    public static final String PATH = "fieldframe_frameworks/multiblocks";
    private static DataTable<JsonObject> table;
    private static volatile boolean dirty;
    private static volatile Map<FfId, String> skipped = Map.of();

    public static void init() {
        table = DataTables.registerJson(new ResourceLocation(Frameworks.MOD_ID, "multiblocks"), PATH);
        // Both tables reload together in no fixed order, so rebuild once on the next server tick, after both.
        table.onLoad(t -> dirty = true);
        Multiblocks.TABLE.onLoad(t -> dirty = true);
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent e) -> {
            if(e.phase != TickEvent.Phase.START)return;
            if (dirty) {
                dirty = false;
                rebuild();
            }
        });
        FEvents.listen(Events.MultiblockFormed.class, FundamentumMultiblocks::formed);
        FEvents.listen(Events.MultiblockUnformed.class, FundamentumMultiblocks::unformed);
        MultiblockHost.bridge(new Bridge());
    }

    /** Definition files skipped at the last rebuild, by id, with the reason. */
    public static Map<FfId, String> skipped() {
        return skipped;
    }

    /** Reads every definition file, checks it against the loaded patterns and hands the result to the API. */
    public static void rebuild() {
        Map<FfId, MultiblockDefinition> data = new LinkedHashMap<>();
        Map<FfId, String> bad = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, JsonObject> e : table.rawEntries().entrySet()) {
            FfId id = FfId.of(e.getKey().getNamespace(), e.getKey().getPath());
            try {
                if (MultiblockJson.isRemove(e.getValue())) {
                    data.put(id, null);
                    continue;
                }
                MultiblockDefinition d = MultiblockJson.parse(e.getValue());
                check(d);
                data.put(id, d);
            } catch (RuntimeException ex) {
                bad.put(id, String.valueOf(ex.getMessage()));
                Frameworks.LOG.warn("Skipping multiblock {}: {}", id, ex.getMessage());
            }
        }
        skipped = Map.copyOf(bad);
        dev.fieldframe.frameworks.api.multiblock.Multiblocks.rebuild(data, Frameworks.LOG::warn);
    }

    /** Throws IllegalArgumentException naming why the definition does not fit the loaded patterns. */
    static void check(MultiblockDefinition d) {
        MultiblockPattern p = Multiblocks.pattern(FId.of(d.pattern().toString()));
        if (p == null) {
            throw new IllegalArgumentException("no Fundamentum pattern " + d.pattern());
        }
        Block controller = BuiltInRegistries.BLOCK.get(new ResourceLocation(d.controller().toString()));
        if (controller == null || controller == Blocks.AIR || !accepts(p.controllerPart(), controller)) {
            throw new IllegalArgumentException("the pattern's controller letter does not take " + d.controller());
        }
        for (char c : withPatternSockets(d, p).sockets()) {
            MultiblockPattern.Part part = p.parts().get(c);
            if (part == null) {
                throw new IllegalArgumentException("socket letter " + c + " is not in the pattern");
            }
            if (part.options().isEmpty()) {
                throw new IllegalArgumentException("socket letter " + c + " takes no block");
            }
            for (MultiblockPattern.Option o : part.options()) {
                if (o.tag() != null || !(o.block() instanceof FrameCasingBlock)) {
                    throw new IllegalArgumentException("socket letter " + c + " must take only Frame Casing");
                }
            }
        }
        Set<String> known = new HashSet<>();
        FrameComponents.effective().values().forEach(c -> known.add(c.role()));
        for (String role : d.roles().keySet()) {
            if (!known.contains(role)) {
                throw new IllegalArgumentException("unknown role " + role);
            }
        }
    }

    /** The definition with every letter the pattern marks {@code "socket": true} added to its sockets. */
    static MultiblockDefinition withPatternSockets(MultiblockDefinition d, MultiblockPattern p) {
        Set<Character> sockets = new java.util.LinkedHashSet<>(d.sockets());
        for (char c : p.parts().keySet()) {
            JsonObject extras = p.extras(c);
            if (extras != null && extras.has("socket") && extras.get("socket").isJsonPrimitive()
                    && extras.get("socket").getAsBoolean()) {
                sockets.add(c);
            }
        }
        if (sockets.size() == d.sockets().size()) {
            return d;
        }
        return new MultiblockDefinition(d.pattern(), d.controller(), sockets, d.roles(), d.storage(), d.behaviour());
    }

    private static boolean accepts(MultiblockPattern.Part part, Block block) {
        if (part == null) {
            return false;
        }
        for (MultiblockPattern.Option o : part.options()) {
            if (o.block() == block || o.tag() != null && block.builtInRegistryHolder().is(o.tag())) {
                return true;
            }
        }
        return false;
    }

    private static Map.Entry<FfId, MultiblockDefinition> definition(FId pattern) {
        FfId id = FfId.tryParse(pattern.toString());
        return id == null ? null : dev.fieldframe.frameworks.api.multiblock.Multiblocks.forPattern(id);
    }

    private static Map<Character, List<BlockPos>> cells(MultiblockPattern p, BlockPos controller, Direction facing, boolean mirrored) {
        Map<Character, List<BlockPos>> cells = new LinkedHashMap<>();
        p.forEach(controller, facing, mirrored, (pos, part) -> {
            if (!part.air()) {
                cells.computeIfAbsent(part.symbol(), k -> new ArrayList<>()).add(pos.immutable());
            }
        });
        return cells;
    }

    private static void formed(Events.MultiblockFormed e, FEvents.Call call) {
        Map.Entry<FfId, MultiblockDefinition> def = definition(e.structure());
        if (def == null) {
            return;
        }
        MultiblockPattern p = Multiblocks.pattern(e.structure());
        if (p == null || !(e.level().getBlockEntity(e.controller()) instanceof MultiblockHost.Holder holder)
                || !holder.multiblockHost().form(def.getKey(), withPatternSockets(def.getValue(), p), e.facing(), e.mirrored(),
                cells(p, e.controller(), e.facing(), e.mirrored()))) {
            call.cancel();
        }
    }

    private static void unformed(Events.MultiblockUnformed e) {
        if (e.level().getBlockEntity(e.controller()) instanceof MultiblockHost.Holder holder && holder.multiblockHost().formed()) {
            holder.multiblockHost().unform();
        }
    }

    private static final class Bridge implements MultiblockHost.Bridge {
        @Override
        public void check(ServerLevel level, BlockPos controller) {
            Multiblocks.check(level, controller);
        }

        @Override
        public void forget(ServerLevel level, BlockPos controller) {
            Multiblocks.forget(level, controller);
        }

        @Override
        public Component diagnose(ServerPlayer player, MultiblockHost host) {
            ServerLevel level = host.level();
            BlockPos at = host.controller();
            FfId block = host.controllerBlock();
            FId bestId = null;
            MultiblockDefinition bestDef = null;
            Direction bestFacing = null;
            boolean bestMirror = false;
            List<Multiblocks.Missing> best = null;
            for (MultiblockDefinition d : dev.fieldframe.frameworks.api.multiblock.Multiblocks.all().values()) {
                if (!d.controller().equals(block)) {
                    continue;
                }
                FId id = FId.of(d.pattern().toString());
                MultiblockPattern p = Multiblocks.pattern(id);
                if (p == null) {
                    continue;
                }
                for (boolean m : p.mirrors() ? new boolean[]{false, true} : new boolean[]{false}) {
                    for (Direction f : p.facings()) {
                        List<Multiblocks.Missing> miss = Multiblocks.missing(level, id, at, f, m);
                        if (best == null || miss.size() < best.size()) {
                            best = miss;
                            bestId = id;
                            bestDef = d;
                            bestFacing = f;
                            bestMirror = m;
                        }
                    }
                }
            }
            if (best == null) {
                return Component.translatable("fieldframe_frameworks.pattern.no_machine");
            }
            Multiblocks.preview(player, bestId, at, bestFacing, bestMirror);
            if (best.isEmpty()) {
                List<String> need = new ArrayList<>();
                bestDef.roles().forEach((role, min) -> need.add(min + " " + role));
                return Component.translatable("fieldframe_frameworks.pattern.roles_short", bestId.toString(), String.join(", ", need));
            }
            Multiblocks.Missing first = best.get(0);
            Component what = first.expected() == null || first.expected().isAir()
                    ? Component.translatable("fieldframe_frameworks.pattern.air")
                    : first.expected().getBlock().getName();
            BlockPos q = first.pos();
            return Component.translatable("fieldframe_frameworks.pattern.missing", best.size(), what, q.getX(), q.getY(), q.getZ());
        }

        @Override
        public void clearPreview(ServerPlayer player) {
            Multiblocks.clearPreview(player);
        }
    }
}
