package net.vulkanmod.vulkan.shader;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.zip.CRC32;

/**
 * On-disk container for the driver's pipeline cache blob. Drivers are only required to check the blob's own header,
 * so the device, driver version and a checksum are verified here before any bytes reach the driver.
 */
final class PipelineCacheFile {
    private static final int MAGIC = 0x43504D56; // "VMPC"
    private static final int VERSION = 1;
    private static final int UUID_SIZE = 16;
    private static final int HEADER_SIZE = 7 * Integer.BYTES + UUID_SIZE;
    private static final long MAX_SIZE = 256L << 20;

    /** The device and driver a blob belongs to. */
    record Identity(int vendorId, int deviceId, int driverVersion, byte[] cacheUuid) {
        Identity {
            if (cacheUuid.length != UUID_SIZE) {
                throw new IllegalArgumentException("Pipeline cache UUID must have " + UUID_SIZE + " bytes");
            }
        }
    }

    private PipelineCacheFile() {
    }

    static byte[] encode(Identity identity, byte[] blob) {
        return ByteBuffer.allocate(HEADER_SIZE + blob.length).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(MAGIC).putInt(VERSION)
                .putInt(identity.vendorId).putInt(identity.deviceId).putInt(identity.driverVersion)
                .put(identity.cacheUuid)
                .putInt(blob.length).putInt(checksum(blob))
                .put(blob)
                .array();
    }

    /** Returns the blob, or null when the file is damaged or was written by another device or driver. */
    static byte[] decode(Identity identity, byte[] file) {
        if (file.length <= HEADER_SIZE) {
            return null;
        }

        ByteBuffer buffer = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        if (buffer.getInt() != MAGIC || buffer.getInt() != VERSION
                || buffer.getInt() != identity.vendorId || buffer.getInt() != identity.deviceId
                || buffer.getInt() != identity.driverVersion) {
            return null;
        }

        byte[] uuid = new byte[UUID_SIZE];
        buffer.get(uuid);
        int length = buffer.getInt();
        int checksum = buffer.getInt();
        if (!java.util.Arrays.equals(uuid, identity.cacheUuid) || length != buffer.remaining()) {
            return null;
        }

        byte[] blob = new byte[length];
        buffer.get(blob);
        return checksum(blob) == checksum ? blob : null;
    }

    static byte[] read(Path path, Identity identity) throws IOException {
        if (!Files.isRegularFile(path) || Files.size(path) > MAX_SIZE) {
            return null;
        }
        return decode(identity, Files.readAllBytes(path));
    }

    /** Replaces the file as a whole, so an interrupted write never leaves a truncated cache behind. */
    static void write(Path path, Identity identity, byte[] blob) throws IOException {
        if (blob.length > MAX_SIZE - HEADER_SIZE) {
            throw new IOException("Pipeline cache is too large to store: " + blob.length + " bytes");
        }

        Files.createDirectories(path.getParent());
        Path temporary = Files.createTempFile(path.getParent(), "pipeline_cache", ".tmp");
        try {
            Files.write(temporary, encode(identity, blob));
            try {
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static int checksum(byte[] blob) {
        CRC32 crc = new CRC32();
        crc.update(blob);
        return (int) crc.getValue();
    }
}
