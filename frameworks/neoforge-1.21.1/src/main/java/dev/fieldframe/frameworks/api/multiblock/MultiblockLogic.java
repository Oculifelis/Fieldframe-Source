package dev.fieldframe.frameworks.api.multiblock;

/** A mod's own behaviour for a formed machine. Every method runs on the server thread. */
public interface MultiblockLogic extends MultiblockDefinition.Behaviour {
    default void onFormed(MultiblockContext ctx) {
    }

    default void onUnformed(MultiblockContext ctx) {
    }

    /** Every server tick while formed. Keep it cheap and return early when nothing changed. */
    default void tick(MultiblockContext ctx) {
    }
}
