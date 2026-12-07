package net.vulkanmod.render.texture;

import net.vulkanmod.vulkan.Synchronization;
import net.vulkanmod.vulkan.device.DeviceManager;
import net.vulkanmod.vulkan.queue.CommandPool;
import net.vulkanmod.vulkan.queue.Queue;
import net.vulkanmod.vulkan.texture.VulkanImage;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.lwjgl.system.MemoryStack;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import static org.lwjgl.vulkan.VK10.VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;

public class ImageUploadHelper {

    public static final ImageUploadHelper INSTANCE = new ImageUploadHelper();

    final Queue queue;
    private CommandPool.CommandBuffer currentCmdBuffer;
    private final ObjectArrayList<Runnable> completionCallbacks = new ObjectArrayList<>();
    private final Set<VulkanImage> pendingSampledUploads =
            Collections.newSetFromMap(new IdentityHashMap<>());
    private long submissionSerial;

    public ImageUploadHelper() {
        queue = DeviceManager.getGraphicsQueue();
    }

    public void submitCommands() {
        if (this.currentCmdBuffer == null) {
            return;
        }

        SpriteUpdateUtil.transitionLayouts();
        transitionUploadedSampledImages();

        queue.submitCommands(this.currentCmdBuffer, true);
        long submittedSerial = ++this.submissionSerial;
        int commandBufferIdentity = System.identityHashCode(this.currentCmdBuffer.getHandle());
        for (VulkanImage image : this.pendingSampledUploads) {
            image.markUploadSubmitted(submittedSerial, commandBufferIdentity);
        }
        this.pendingSampledUploads.clear();
        Synchronization.INSTANCE.addCommandBuffer(this.currentCmdBuffer, true);
        // The semaphore orders GPU draws but does not make waitFences() wait before staging reuse.
        // Every upload needs its fence registered, even when nobody requested a completion callback.
        Runnable[] callbacks = completionCallbacks.toArray(new Runnable[0]);
        completionCallbacks.clear();
        Synchronization.INSTANCE.addFenceCompletion(this.currentCmdBuffer, callbacks.length == 0 ? null : () -> {
            for (Runnable callback : callbacks) callback.run();
        });

        this.currentCmdBuffer = null;
    }

    /**
     * Records an image upload against the command buffer that owns it.  Only
     * sampled-only images are finalized here; storage-capable images keep the
     * caller's GENERAL/storage lifecycle.
     */
    public void recordUpload(VulkanImage image) {
        if (image == null || this.currentCmdBuffer == null) {
            throw new IllegalStateException("Image upload must be recorded on an active upload command buffer");
        }
        int commandBufferIdentity = System.identityHashCode(this.currentCmdBuffer.getHandle());
        image.markUploadRecorded(commandBufferIdentity);
        if (image.isSampledOnly()) {
            this.pendingSampledUploads.add(image);
        }
    }

    private void transitionUploadedSampledImages() {
        if (this.pendingSampledUploads.isEmpty()) {
            return;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var commandBuffer = this.currentCmdBuffer.getHandle();
            for (VulkanImage image : this.pendingSampledUploads) {
                image.transitionImageLayout(stack, commandBuffer, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
            }
        }
    }

    public CommandPool.CommandBuffer getOrStartCommandBuffer() {
        if (this.currentCmdBuffer == null) {
            this.currentCmdBuffer = this.queue.beginCommands();
        }

        return this.currentCmdBuffer;
    }

    public CommandPool.CommandBuffer getCommandBuffer() {
        return this.currentCmdBuffer;
    }

    public void addCompletionCallback(Runnable callback) {
        if (callback == null) {
            throw new IllegalArgumentException("Image upload completion callback cannot be null");
        }
        completionCallbacks.add(callback);
    }

    /** Low-cost debug visibility into work queued for the next upload submit. */
    public int pendingWorkCount() {
        return currentCmdBuffer == null ? 0 : 1 + completionCallbacks.size();
    }

    public long queueHandle() {
        return this.queue.vkQueue().address();
    }
}
