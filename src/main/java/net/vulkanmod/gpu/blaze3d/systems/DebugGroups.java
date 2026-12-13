package net.vulkanmod.gpu.blaze3d.systems;

import net.vulkanmod.gpu.blaze3d.backend.GpuDeviceBackend;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.function.Supplier;

/** Encoder groups are replayed for each operation, so labels stay inside a native command buffer. */
final class DebugGroups {
    private final Deque<String> labels = new ArrayDeque<>();

    @org.jetbrains.annotations.ApiStatus.Internal
    public void push(Supplier<String> label) {
        this.labels.addLast(label(label));
    }

    @org.jetbrains.annotations.ApiStatus.Internal
    public void pop() {
        if (this.labels.isEmpty()) {
            throw new IllegalStateException("No encoder debug group to pop");
        }
        this.labels.removeLast();
    }

    @org.jetbrains.annotations.ApiStatus.Internal
    public void checkBalanced() {
        if (!this.labels.isEmpty()) {
            throw new IllegalStateException("Pop all encoder debug groups before closing");
        }
    }

    @org.jetbrains.annotations.ApiStatus.Internal
    public Scope open(GpuDeviceBackend backend) {
        Scope scope = new Scope();
        try {
            for (String label : this.labels) {
                scope.push(backend, label);
            }
            return scope;
        } catch (RuntimeException | Error failure) {
            scope.close();
            throw failure;
        }
    }

    @org.jetbrains.annotations.ApiStatus.Internal
    public static String label(Supplier<String> label) {
        String name = Objects.requireNonNull(label.get(), "Debug group label");
        if (name.indexOf(0) >= 0) {
            throw new IllegalArgumentException("Debug group label contains a null character");
        }
        return name;
    }

    @org.jetbrains.annotations.ApiStatus.Internal
    public static final class Scope implements AutoCloseable {
        private final Deque<Runnable> ends = new ArrayDeque<>();

        void push(GpuDeviceBackend backend, String label) {
            this.ends.push(backend.beginDebugGroup(label));
        }

        void pop() {
            if (this.ends.isEmpty()) {
                throw new IllegalStateException("No render pass debug group to pop");
            }
            this.ends.pop().run();
        }

        boolean isEmpty() {
            return this.ends.isEmpty();
        }

        @Override
        public void close() {
            while (!this.ends.isEmpty()) {
                this.pop();
            }
        }
    }
}
