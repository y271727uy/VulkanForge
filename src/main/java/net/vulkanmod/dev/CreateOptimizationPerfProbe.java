package net.vulkanmod.dev;

import java.util.LinkedHashMap;
import java.util.Map;

/** Low-overhead counters for the persistent/batched Create optimization path. */
public final class CreateOptimizationPerfProbe {
    private static long persistentMeshLookupNs;
    private static long geometryPackNs;
    private static long meshUploadNs;
    private static long enqueueNs;
    private static long instanceWriteNs;
    private static long batchGroupNs;
    private static long batchFlushNs;
    private static long drawSubmitNs;

    private CreateOptimizationPerfProbe() {
    }

    public static synchronized void reset() {
        persistentMeshLookupNs = 0L;
        geometryPackNs = 0L;
        meshUploadNs = 0L;
        enqueueNs = 0L;
        instanceWriteNs = 0L;
        batchGroupNs = 0L;
        batchFlushNs = 0L;
        drawSubmitNs = 0L;
    }

    public static synchronized void persistentMeshLookup(long nanos) { persistentMeshLookupNs += Math.max(0L, nanos); }
    public static synchronized void geometryPack(long nanos) { geometryPackNs += Math.max(0L, nanos); }
    public static synchronized void meshUpload(long nanos) { meshUploadNs += Math.max(0L, nanos); }
    public static synchronized void enqueue(long nanos) { enqueueNs += Math.max(0L, nanos); }
    public static synchronized void instanceWrite(long nanos) { instanceWriteNs += Math.max(0L, nanos); }
    public static synchronized void batchGroup(long nanos) { batchGroupNs += Math.max(0L, nanos); }
    public static synchronized void batchFlush(long nanos) { batchFlushNs += Math.max(0L, nanos); }
    public static synchronized void drawSubmit(long nanos) { drawSubmitNs += Math.max(0L, nanos); }

    public static synchronized Map<String, Long> snapshot() {
        Map<String, Long> result = new LinkedHashMap<>();
        result.put("persistentMeshLookupNs", persistentMeshLookupNs);
        result.put("geometryPackNs", geometryPackNs);
        result.put("meshUploadNs", meshUploadNs);
        result.put("enqueueNs", enqueueNs);
        result.put("instanceWriteNs", instanceWriteNs);
        result.put("batchGroupNs", batchGroupNs);
        result.put("batchFlushNs", batchFlushNs);
        result.put("drawSubmitNs", drawSubmitNs);
        return result;
    }

    public static synchronized String census() {
        return "persistentMeshLookupNs=" + persistentMeshLookupNs
                + " geometryPackNs=" + geometryPackNs
                + " meshUploadNs=" + meshUploadNs
                + " enqueueNs=" + enqueueNs
                + " instanceWriteNs=" + instanceWriteNs
                + " batchGroupNs=" + batchGroupNs
                + " batchFlushNs=" + batchFlushNs
                + " drawSubmitNs=" + drawSubmitNs;
    }
}
