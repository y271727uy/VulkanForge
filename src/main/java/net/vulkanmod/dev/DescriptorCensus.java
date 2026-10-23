package net.vulkanmod.dev;

import net.vulkanmod.vulkan.shader.Pipeline;
import java.util.*;

/** Deliberately expensive, separate census cohort. Never enabled in FPS/allocation cohorts.
 * Keys contain descriptor values, not dynamic offsets or mutable buffer contents. */
public final class DescriptorCensus {
    public static final boolean ENABLED = Boolean.getBoolean("vulkanmod.devMode")
            && Boolean.getBoolean("vulkanmod.performance.descriptorCensus");
    private static final Map<Pipeline, Integer> pipelineIds = new IdentityHashMap<>();
    private static final Map<String, Entry> entries = new LinkedHashMap<>();
    public static final class Entry {
        public String program; public int pipelineId;
        public int frameSlot, uniformBindings, storageBindings, imageBindings, selections;
        public long[] values;
        public Set<Integer> frames = new TreeSet<>();
        public Set<String> stages = new TreeSet<>();
    }
    public static void clear() { entries.clear(); pipelineIds.clear(); }
    public static Collection<Entry> snapshot() { return entries.values(); }
    public static boolean observe(Pipeline pipeline, int frameSlot, int frame, String stage) {
        var buffers = pipeline.getBuffers();
        var storage = pipeline.getStorageBuffers();
        var images = pipeline.getImageDescriptors();
        long[] values = new long[buffers.size()*4 + storage.size()*4 + images.size()*6];
        int i=0;
        for (var buffer : buffers) {
            values[i++]=buffer.getBinding(); values[i++]=buffer.getType();
            values[i++]=buffer.getBufferSlice().getBuffer().getId(); values[i++]=buffer.getSize();
        }
        for (var buffer : storage) {
            values[i++]=buffer.getBinding(); values[i++]=buffer.getType();
            values[i++]=buffer.getBuffer().getId(); values[i++]=buffer.getBuffer().getBufferSize();
        }
        for (var descriptor : images) {
            var image=descriptor.getImage();
            values[i++]=image.getId(); values[i++]=descriptor.getBinding(); values[i++]=descriptor.getType();
            values[i++]=descriptor.getImageView(image);
            values[i++]=descriptor.useSampler ? descriptor.getSampler(image) : 0;
            values[i++]=descriptor.getLayout();
        }
        int pipelineId=pipelineIds.computeIfAbsent(pipeline, ignored -> pipelineIds.size());
        String key=pipelineId+":"+frameSlot+":"+Arrays.toString(values);
        Entry entry=entries.get(key);
        if(entry==null) {
            entry=new Entry(); entry.program=pipeline.name; entry.pipelineId=pipelineId; entry.frameSlot=frameSlot;
            entry.values=values; entry.uniformBindings=buffers.size();
            entry.storageBindings=storage.size(); entry.imageBindings=images.size();
            entries.put(key,entry);
        }
        entry.selections++; entry.stages.add(stage);
        return entry.frames.add(frame);
    }
}
