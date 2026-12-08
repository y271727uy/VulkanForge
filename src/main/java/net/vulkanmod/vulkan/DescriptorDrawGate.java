package net.vulkanmod.vulkan;

import java.util.Objects;
import java.util.function.Supplier;

/** Render-thread-owned descriptor validity. Rejection blocks the complete batch,
 * until a completed descriptor bind succeeds. Existing prepared/batched draws
 * keep their behavior until an actual bind fails; a state restore is not a bind.
 */
public final class DescriptorDrawGate {
    private boolean ready = true;
    private Object snapshot;
    private Object owner;
    private boolean scoped;
    private long preparedVersion;
    private boolean versionKnown;

    public void invalidate() { ready = false; }
    public boolean ready() { return ready; }

    /** Invalidate first: a partial bind or snapshot failure must not revive old
     * descriptors. Renderer alone catches the dedicated sampler rejection type.
     */
    public void bind(Object owner, boolean scoped, Runnable descriptors, Supplier<?> captureState) {
        invalidate();
        versionKnown = false;
        descriptors.run();
        snapshot = Objects.requireNonNull(captureState.get());
        this.owner = owner;
        this.scoped = scoped;
        ready = true;
    }

    /** Successful bindings own their current monotonic context version. */
    public void bindVersioned(Object owner, boolean scoped, Runnable descriptors, Supplier<?> captureState,
            java.util.function.LongSupplier version) {
        bind(owner, scoped, descriptors, captureState);
        try {
            preparedVersion = version.getAsLong();
            versionKnown = true;
        } catch (RuntimeException | Error failure) {
            invalidate();
            throw failure;
        }
    }

    /** No snapshot work on unchanged state. A changed context/resource version
     * forces real preparation even when sampler parameters happen to be equal:
     * buffer contents, image retirement and program sampler units can also change.
     */
    public boolean prepareVersioned(Object owner, long version, Supplier<?> captureState,
            Runnable refreshDescriptors, Runnable rejectedRefresh) {
        if (!ready) return false;
        if (versionKnown && preparedVersion == version) return true;
        if (!versionKnown) return prepare(owner, captureState.get(), refreshDescriptors, rejectedRefresh);
        invalidate();
        if (this.owner != owner || scoped) {
            rejectedRefresh.run();
            return false;
        }
        refreshDescriptors.run();
        // bindVersioned records the final version after actual descriptor work.
        // Do not replace it with the older version supplied before the refresh.
        if (ready && !versionKnown) { preparedVersion = version; versionKnown = true; }
        return ready;
    }

    /** Every draw uses this, including subsequent draws in the same batch.
     * A rejected batch never automatically retries on mutation. The caller must
     * explicitly complete a successful bind before it can submit again.
     */
    public boolean prepare(Object currentOwner, Object currentState, Runnable refreshDescriptors, Runnable rejectedRefresh) {
        if (!ready) return false;
        if (snapshot != null && !snapshot.equals(currentState)) {
            invalidate();
            // Restoring/selecting a pipeline does not prove that its descriptor
            // layout matches the prepared batch. Its caller must bind explicitly.
            if (owner != currentOwner || scoped) {
                rejectedRefresh.run();
                return false;
            }
            refreshDescriptors.run();
        }
        return ready;
    }
}
