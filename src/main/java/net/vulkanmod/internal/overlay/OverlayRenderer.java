package net.vulkanmod.internal.overlay;

import net.vulkanmod.api.overlay.OverlayRenderContext;
import net.vulkanmod.api.overlay.OverlayScissor;
import net.vulkanmod.vulkan.Renderer;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Core-owned renderer for the public logical overlay batches: resolves each dispatch's payloads and draws them
 * through the GPU API ({@link OverlayApiRenderer}).
 */
public final class OverlayRenderer {
    public static final OverlayRenderer INSTANCE = new OverlayRenderer();

    private OverlayRenderer() {
    }

    public void render(OverlayRenderContext context, List<OverlayDrawListImpl.Command> commands,
                       OverlayMetricsCollector metrics) {
        if (commands.isEmpty() || !Renderer.isRecording()) {
            return;
        }
        List<Prepared> prepared = prepare(commands);
        if (prepared.isEmpty()) {
            return;
        }
        try {
            OverlayApiRenderer.INSTANCE.render(context, prepared, metrics);
        } finally {
            releasePayloads(prepared);
        }
    }

    private static void releasePayloads(List<Prepared> prepared) {
        Map<OverlayBatchImpl.Payload, Boolean> released = new IdentityHashMap<>();
        for (Prepared command : prepared) {
            if (released.put(command.payload(), Boolean.TRUE) == null) {
                command.batch().releasePayload(command.payload());
            }
        }
    }

    /** Before the memory manager is rebuilt: release the GPU objects; the next dispatch recreates them. */
    public synchronized void invalidateForDeviceReset() {
        OverlayApiRenderer.INSTANCE.invalidateForDeviceReset();
    }

    public synchronized void shutdown() {
        OverlayApiRenderer.INSTANCE.shutdown();
    }

    private static List<Prepared> prepare(List<OverlayDrawListImpl.Command> commands) {
        Map<OverlayBatchImpl, Integer> required = new IdentityHashMap<>();
        Map<OverlayBatchImpl, OverlayBatchImpl.Payload> payloads = new IdentityHashMap<>();
        for (OverlayDrawListImpl.Command command : commands) {
            OverlayBatchImpl.Payload payload = payloads.computeIfAbsent(command.batch(), OverlayBatchImpl::acquirePayload);
            if (payload == null) {
                continue;
            }
            int count = Math.min(command.instanceCount(), payload.instanceCount());
            if (count <= 0 && payloads.remove(command.batch(), payload)) {
                command.batch().releasePayload(payload);
            }
        }
        for (Map.Entry<OverlayBatchImpl, OverlayBatchImpl.Payload> entry : payloads.entrySet()) {
            int count = Math.min(maximumRequestedInstances(commands, entry.getKey()),
                    entry.getValue().instanceCount());
            if (count > 0) {
                required.put(entry.getKey(), count);
            }
        }
        List<Prepared> prepared = new ArrayList<>();
        for (OverlayDrawListImpl.Command command : commands) {
            int count = Math.min(command.instanceCount(), required.getOrDefault(command.batch(), 0));
            if (count > 0) {
                prepared.add(new Prepared(command.batch(), count,
                        required.getOrDefault(command.batch(), 0), command.scissor(), payloads.get(command.batch())));
            }
        }
        return prepared;
    }

    /**
     * Returns the largest draw request for one batch in this dispatch.  Keeping
     * this calculation separate makes the upload contract easy to test without
     * requiring a live Vulkan device.
     */
    static int maximumRequestedInstances(List<OverlayDrawListImpl.Command> commands, OverlayBatchImpl batch) {
        int maximum = 0;
        for (OverlayDrawListImpl.Command command : commands) {
            if (command.batch() == batch) {
                maximum = Math.max(maximum, command.instanceCount());
            }
        }
        return maximum;
    }

    record Prepared(OverlayBatchImpl batch, int instanceCount, int requiredUploadCount,
                            OverlayScissor scissor,
                            OverlayBatchImpl.Payload payload) {
    }
}
