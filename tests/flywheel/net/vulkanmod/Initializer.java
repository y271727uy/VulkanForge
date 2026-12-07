package net.vulkanmod;

/** Test-only logging and optional-class initialization counters. */
public final class Initializer {
    public static final TestLogger LOGGER = new TestLogger();
    public static int optionalLoads;

    public static final class TestLogger {
        public int warnings;
        public void info(String message, Object... args) {}
        public void warn(String message, Object... args) { warnings++; }
    }
}
