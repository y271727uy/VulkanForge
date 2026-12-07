package org.apache.logging.log4j;

public final class LogManager {
    public static int messages;

    public static Logger getLogger(String name) {
        return new Logger();
    }

    public static final class Logger {
        public void info(String message) {
            messages++;
            System.out.println(message);
        }
    }
}
