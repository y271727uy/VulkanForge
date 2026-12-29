package net.vulkanmod.render.chunk.buffer;

import java.util.ArrayList;
import java.util.List;

public final class UploadManager {
    public static final UploadManager INSTANCE = new UploadManager();
    public final List<Runnable> completions = new ArrayList<>();
    private boolean recorded;
    public Runnable onCopy;

    void record() {
        recorded = true;
        if (onCopy != null) onCopy.run();
    }

    public boolean hasPendingUploads() { return recorded; }
    public void addCompletionCallback(Runnable callback) {
        recorded = false;
        completions.add(callback);
    }
}
