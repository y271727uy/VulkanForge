package net.vulkanmod.api.nativebackend;

import java.util.Objects;

/**
 * Semantic version of the public Native Backend API contract.
 *
 * <p>This version is independent from a backend's native ABI version and
 * implementation version.</p>
 */
public record NativeBackendApiVersion(int major, int minor, int patch)
        implements Comparable<NativeBackendApiVersion> {
    public static final NativeBackendApiVersion CURRENT = new NativeBackendApiVersion(1, 0, 0);

    public NativeBackendApiVersion {
        if (major < 0 || minor < 0 || patch < 0) {
            throw new IllegalArgumentException("API version components cannot be negative");
        }
    }

    public static NativeBackendApiVersion parse(String value) {
        Objects.requireNonNull(value, "version cannot be null");
        String[] components = value.trim().split("\\.", -1);
        if (components.length != 3) {
            throw new IllegalArgumentException("Native Backend API version must be major.minor.patch: " + value);
        }
        try {
            return new NativeBackendApiVersion(
                    Integer.parseInt(components[0]),
                    Integer.parseInt(components[1]),
                    Integer.parseInt(components[2]));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(
                    "Native Backend API version must be numeric: " + value, exception);
        }
    }

    /**
     * Returns whether this backend-targeted version can run on the installed
     * API version. Compatible versions share a major version and the backend
     * contract is not newer than the installed contract.
     */
    public boolean isCompatibleWith(NativeBackendApiVersion installed) {
        Objects.requireNonNull(installed, "installed version cannot be null");
        return major == installed.major && compareTo(installed) <= 0;
    }

    @Override
    public int compareTo(NativeBackendApiVersion other) {
        int majorComparison = Integer.compare(major, other.major);
        if (majorComparison != 0) {
            return majorComparison;
        }
        int minorComparison = Integer.compare(minor, other.minor);
        return minorComparison != 0 ? minorComparison : Integer.compare(patch, other.patch);
    }

    @Override
    public String toString() {
        return major + "." + minor + "." + patch;
    }
}
