package org.apache.logging.log4j;
public final class Logger {
    public int errors;
    public int infos;
    public int warnings;
    public void error(String message, Object... args) { errors++; }
    public void info(String message, Object... args) { infos++; }
    public void warn(String message, Object... args) { warnings++; }
    public void debug(String message, Object... args) {}
}
