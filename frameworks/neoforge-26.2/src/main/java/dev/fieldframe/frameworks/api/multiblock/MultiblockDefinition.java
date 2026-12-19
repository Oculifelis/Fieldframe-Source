package dev.fieldframe.frameworks.api.multiblock;

import dev.fieldframe.api.id.FfId;

import java.util.Map;
import java.util.Set;

/**
 * A pattern multiblock machine: a Fundamentum pattern (the shape) plus what Frameworks adds on top of it.
 *
 * @param pattern    the Fundamentum pattern id ({@code data/<ns>/fundamentum/multiblocks/<name>.json})
 * @param controller the controller block that runs it; {@link #DEFAULT_CONTROLLER} unless a named one is wanted
 * @param sockets    pattern letters whose cells become module sockets linked to the shared storage
 * @param roles      minimum counts of frame component roles inside the shape (role name to count)
 * @param storage    base size of the shared storage, before frame components inside the shape add to it
 * @param behaviour  what the formed machine does: a {@link ProcessBehaviour}, a mod's own {@link MultiblockLogic},
 *                   or {@link Behaviour#NONE}
 */
public record MultiblockDefinition(FfId pattern, FfId controller, Set<Character> sockets, Map<String, Integer> roles,
                                   Storage storage, Behaviour behaviour) {
    public static final FfId DEFAULT_CONTROLLER = FfId.parse("fieldframe_frameworks:pattern_controller");

    public MultiblockDefinition {
        if (pattern == null) {
            throw new IllegalArgumentException("a multiblock needs a pattern");
        }
        controller = controller == null ? DEFAULT_CONTROLLER : controller;
        sockets = sockets == null ? Set.of() : Set.copyOf(sockets);
        roles = roles == null ? Map.of() : Map.copyOf(roles);
        storage = storage == null ? Storage.DEFAULT : storage;
        behaviour = behaviour == null ? Behaviour.NONE : behaviour;
    }

    /** Slots per storage (1..27), mB per tank and RF buffer. */
    public record Storage(int slots, long mb, long rf) {
        public static final Storage DEFAULT = new Storage(9, 8_000, 100_000);

        public Storage {
            if (slots < 1 || slots > 27 || mb < 0 || rf < 0) {
                throw new IllegalArgumentException("storage: slots 1..27, mb and rf not negative");
            }
        }
    }

    /** What a formed machine does. */
    public interface Behaviour {
        /** Nothing beyond the shared storage and sockets (modules on the sockets do the work). */
        Behaviour NONE = new Behaviour() {
        };
    }
}
