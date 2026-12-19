package dev.fieldframe.frameworks.api.multiblock;

import dev.fieldframe.api.id.FfId;

/**
 * Runs a process family's ordinary recipes: inputs from the Orange storage and tank, results into the Green ones, power
 * from the shared RF buffer. {@code parallel} operations run at once, each at {@code speed} times the recipe's pace
 * (frame components inside the shape add their speed bonus on top). Inputs are taken only once the results fit.
 */
public record ProcessBehaviour(FfId family, double speed, int parallel) implements MultiblockDefinition.Behaviour {
    public ProcessBehaviour {
        if (family == null) {
            throw new IllegalArgumentException("process needs a family");
        }
        if (!(speed > 0) || speed > 64) {
            throw new IllegalArgumentException("process speed must be above 0 and at most 64");
        }
        if (parallel < 1 || parallel > 16) {
            throw new IllegalArgumentException("process parallel must be 1..16");
        }
    }
}
