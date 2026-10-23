package net.vulkanmod.internal.extension;

final class ApiVersion {
    private ApiVersion() {
    }

    static boolean isCompatible(String requiredText, String installedText) {
        try {
            Version required = Version.parse(requiredText);
            Version installed = Version.parse(installedText);
            return required.major == installed.major && required.compareTo(installed) <= 0;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private record Version(int major, int minor, int patch) implements Comparable<Version> {
        private static Version parse(String value) {
            String[] parts = value.trim().split("\\.");
            if (parts.length < 1 || parts.length > 3) {
                throw new IllegalArgumentException("Invalid API version: " + value);
            }
            int major = parsePart(parts[0], value);
            int minor = parts.length > 1 ? parsePart(parts[1], value) : 0;
            int patch = parts.length > 2 ? parsePart(parts[2], value) : 0;
            return new Version(major, minor, patch);
        }

        private static int parsePart(String value, String original) {
            try {
                int parsed = Integer.parseInt(value);
                if (parsed < 0) {
                    throw new NumberFormatException();
                }
                return parsed;
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException("Invalid API version: " + original, exception);
            }
        }

        @Override
        public int compareTo(Version other) {
            int majorResult = Integer.compare(major, other.major);
            if (majorResult != 0) return majorResult;
            int minorResult = Integer.compare(minor, other.minor);
            return minorResult != 0 ? minorResult : Integer.compare(patch, other.patch);
        }
    }
}
