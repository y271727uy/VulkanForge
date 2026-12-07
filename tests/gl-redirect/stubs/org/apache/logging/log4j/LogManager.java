package org.apache.logging.log4j;
public final class LogManager {
    public static final Logger LOGGER = new Logger();
    public static Logger getLogger(String name) { return LOGGER; }
}
