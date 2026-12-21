package net.vulkanmod.integration.mixinrepair;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** Called from merged handlers. Maps old argument positions to the current invocation. */
public final class InvocationAdapters {
    private InvocationAdapters() {}

    public static int swapInterval(boolean enabled) { return enabled ? 1 : 0; }
    public static boolean vsyncEnabled(int interval) { return interval != 0; }

    public static Operation<?> operation(Operation<?> next, Object[] defaults, int[] positions) {
        return supplied -> {
            if (supplied.length != positions.length) throw new IllegalArgumentException("Wrong operation arity");
            Object[] actual = defaults.clone();
            for (int i = 0; i < supplied.length; i++) actual[positions[i]] = supplied[i];
            return next.call(actual);
        };
    }

    public static Args arguments(Args actual, int[] positions) {
        return new Args(new Object[positions.length]) {
            @Override public <T> T get(int index) { return actual.get(positions[index]); }

            @Override public <T> void set(int index, T value) { actual.set(positions[index], value); }

            @Override public void setAll(Object... supplied) {
                if (supplied.length != positions.length) throw new IllegalArgumentException("Wrong argument count");
                Object[] merged = new Object[actual.size()];
                for (int i = 0; i < merged.length; i++) merged[i] = actual.get(i);
                for (int i = 0; i < supplied.length; i++) merged[positions[i]] = supplied[i];
                actual.setAll(merged);
            }
        };
    }
}
