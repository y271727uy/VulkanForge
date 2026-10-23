package net.vulkanmod.dev;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Complete-file, no-replace publication on the validation volume. */
public final class EvidenceFiles {
    private EvidenceFiles() {}
    public static void writeString(Path target, String content) throws IOException {
        Path temporary = Files.createTempFile(target.getParent(), ".pending-", ".json");
        try {
            Files.writeString(temporary, content);
            publish(temporary, target);
        } finally { Files.deleteIfExists(temporary); }
    }
    public static void publish(Path temporary, Path target) throws IOException {
        // ATOMIC_MOVE may replace a target on some providers. createLink never does.
        Files.createLink(target, temporary);
    }
}
