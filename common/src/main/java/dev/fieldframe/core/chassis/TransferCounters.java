package dev.fieldframe.core.chassis;

/**
 * A module that counts what passed through it this tick. The counts roll back with the chassis contents when a
 * platform transaction is aborted, so a trial transfer never uses up the module's limit.
 */
public interface TransferCounters {
    long[] snapshotCounters();

    void restoreCounters(long[] snapshot);
}
