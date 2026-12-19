package dev.fieldframe.frameworks.multiblock;

import dev.fieldframe.api.frame.MachineHub;
import dev.fieldframe.api.id.FfId;
import dev.fieldframe.api.process.ProcessRecipe;
import dev.fieldframe.api.resource.FluidStore;
import dev.fieldframe.api.resource.FluidVariant;
import dev.fieldframe.api.resource.ItemStore;
import dev.fieldframe.api.resource.ItemVariant;
import dev.fieldframe.api.resource.TagLookup;
import dev.fieldframe.frameworks.api.multiblock.ProcessBehaviour;
import dev.fieldframe.neoforge.api.FieldframeForgeApi;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;

/**
 * Runs a process family's recipes for a pattern machine: Orange storage and tank in, Green out, RF from the hub. Looks for
 * a new recipe only when the hub's contents changed or an operation finished, never on a timer. Inputs are taken only when
 * the results look like they fit; results that still don't fit at the end wait in the operation, so nothing is lost.
 */
public final class ProcessRunner {
    private static final int ORANGE = 0;
    private static final int GREEN = 1;

    private static final class Op {
        FfId recipeId;
        ProcessRecipe recipe;
        double progress;
        int[] results;
        boolean fluid;
        boolean done;
    }

    private final List<Op> ops = new ArrayList<>();
    private boolean look = true;
    private long nextRetry;

    public void inputsChanged() {
        look = true;
    }

    public int running() {
        return ops.size();
    }

    /** One server tick. Returns true when something changed that should be saved. */
    public boolean tick(ServerLevel level, MachineHub hub, ProcessBehaviour p, double speed) {
        if (ops.isEmpty() && !look) {
            return false;
        }
        boolean changed = false;
        long now = level.getGameTime();
        boolean retry = now >= nextRetry;
        for (int i = 0; i < ops.size(); i++) {
            Op op = ops.get(i);
            if (op.recipe == null) {
                op.recipe = find(level, p.family(), op.recipeId);
                if (op.recipe == null) {
                    // The recipe went away on a data reload; its inputs were already taken.
                    ops.remove(i--);
                    changed = true;
                    continue;
                }
                if (op.results.length != op.recipe.itemResults().size()) {
                    op.results = java.util.Arrays.copyOf(op.results, op.recipe.itemResults().size());
                }
            }
            if (!op.done) {
                long rf = (long) Math.ceil(op.recipe.energyPerTick() * speed);
                if (rf > 0 && hub.energy().extract(rf, true) < rf) {
                    continue;
                }
                if (rf > 0) {
                    hub.energy().extract(rf, false);
                }
                op.progress += speed;
                changed = true;
                if (op.progress < op.recipe.durationTicks()) {
                    continue;
                }
                op.done = true;
                retry = true;
            }
            if (retry && deliver(hub, op)) {
                ops.remove(i--);
                look = true;
                changed = true;
            }
        }
        if (retry) {
            nextRetry = now + 20;
        }
        if (look) {
            look = false;
            List<ProcessRecipe> recipes = null;
            while (ops.size() < p.parallel()) {
                if (recipes == null) {
                    recipes = FieldframeForgeApi.processRecipes(level, p.family());
                }
                Op op = start(level, hub, recipes);
                if (op == null) {
                    break;
                }
                ops.add(op);
                changed = true;
            }
        }
        return changed;
    }

    private static ProcessRecipe find(ServerLevel level, FfId family, FfId id) {
        for (ProcessRecipe r : FieldframeForgeApi.processRecipes(level, family)) {
            if (r.id().equals(id)) {
                return r;
            }
        }
        return null;
    }

    private Op start(ServerLevel level, MachineHub hub, List<ProcessRecipe> recipes) {
        ItemStore in = hub.items(ORANGE);
        ItemStore out = hub.items(GREEN);
        FluidStore tankIn = hub.tank(ORANGE);
        FluidStore tankOut = hub.tank(GREEN);
        TagLookup tags = FieldframeForgeApi.tags();
        for (ProcessRecipe r : recipes) {
            int[] take = plan(in, r, tags);
            if (take == null) {
                continue;
            }
            FluidVariant fin = null;
            if (r.fluidInput() != null) {
                fin = tankIn.drainableFluid();
                if (fin == null || !r.fluidInput().matcher().test(fin, tags) || tankIn.amountOf(fin) < r.fluidInput().amount()) {
                    continue;
                }
            }
            boolean fits = true;
            for (ProcessRecipe.ItemResult res : r.itemResults()) {
                if (out.insert(res.item(), res.count(), true) < res.count()) {
                    fits = false;
                    break;
                }
            }
            if (fits && r.fluidResult() != null && tankOut.fill(r.fluidResult().fluid(), r.fluidResult().amount(), true) < r.fluidResult().amount()) {
                fits = false;
            }
            if (!fits) {
                continue;
            }
            for (int s = 0; s < take.length; s++) {
                if (take[s] > 0) {
                    in.extractSlot(s, take[s], false);
                }
            }
            if (fin != null) {
                tankIn.drain(fin, r.fluidInput().amount(), false);
            }
            Op op = new Op();
            op.recipeId = r.id();
            op.recipe = r;
            op.results = new int[r.itemResults().size()];
            for (int i = 0; i < op.results.length; i++) {
                ProcessRecipe.ItemResult res = r.itemResults().get(i);
                op.results[i] = res.chance() >= 1 || level.getRandom().nextDouble() < res.chance() ? res.count() : 0;
            }
            op.fluid = r.fluidResult() != null;
            return op;
        }
        return null;
    }

    /** How many to take from each Orange slot for the recipe's consumed inputs, or null when something is short. */
    private static int[] plan(ItemStore in, ProcessRecipe r, TagLookup tags) {
        int n = in.slots();
        int[] left = new int[n];
        for (int s = 0; s < n; s++) {
            left[s] = in.variant(s) == null ? 0 : in.count(s);
        }
        int[] take = new int[n];
        for (ProcessRecipe.ItemInput input : r.itemInputs()) {
            int need = input.count();
            for (int s = 0; s < n && need > 0; s++) {
                ItemVariant v = in.variant(s);
                if (v == null || left[s] <= 0 || !input.matcher().test(v, tags)) {
                    continue;
                }
                int t = Math.min(need, left[s]);
                left[s] -= t;
                need -= t;
                if (input.consumed()) {
                    take[s] += t;
                }
            }
            if (need > 0) {
                return null;
            }
        }
        return take;
    }

    /** Puts what fits into Green; returns true once everything is out. */
    private static boolean deliver(MachineHub hub, Op op) {
        ItemStore out = hub.items(GREEN);
        boolean all = true;
        for (int i = 0; i < op.results.length; i++) {
            if (op.results[i] > 0) {
                op.results[i] -= out.insert(op.recipe.itemResults().get(i).item(), op.results[i], false);
                all &= op.results[i] == 0;
            }
        }
        if (op.fluid) {
            ProcessRecipe.FluidResult fr = op.recipe.fluidResult();
            FluidStore tank = hub.tank(GREEN);
            if (tank.fill(fr.fluid(), fr.amount(), true) >= fr.amount()) {
                tank.fill(fr.fluid(), fr.amount(), false);
                op.fluid = false;
            } else {
                all = false;
            }
        }
        return all;
    }

    /** Results of finished operations still waiting for room, as spills (the controller is breaking). */
    public List<MachineHub.Spill> drainPending() {
        List<MachineHub.Spill> out = new ArrayList<>();
        for (Op op : ops) {
            if (op.done && op.recipe != null) {
                for (int i = 0; i < op.results.length; i++) {
                    if (op.results[i] > 0) {
                        out.add(new MachineHub.Spill(op.recipe.itemResults().get(i).item(), op.results[i]));
                    }
                }
            }
        }
        ops.clear();
        return out;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("n", ops.size());
        for (int i = 0; i < ops.size(); i++) {
            Op op = ops.get(i);
            CompoundTag t = new CompoundTag();
            t.putString("recipe", op.recipeId.toString());
            t.putDouble("progress", op.progress);
            t.putIntArray("results", op.results);
            t.putBoolean("fluid", op.fluid);
            t.putBoolean("done", op.done);
            tag.put("op" + i, t);
        }
        return tag;
    }

    public void load(CompoundTag tag) {
        ops.clear();
        int n = tag.getIntOr("n", 0);
        for (int i = 0; i < n; i++) {
            CompoundTag t = tag.getCompoundOrEmpty("op" + i);
            FfId id = FfId.tryParse(t.getStringOr("recipe", ""));
            if (id == null) {
                continue;
            }
            Op op = new Op();
            op.recipeId = id;
            op.progress = t.getDoubleOr("progress", 0);
            op.results = t.getIntArray("results").orElse(new int[0]);
            op.fluid = t.getBooleanOr("fluid", false);
            op.done = t.getBooleanOr("done", false);
            ops.add(op);
        }
        look = true;
    }
}
