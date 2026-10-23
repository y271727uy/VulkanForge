package net.vulkanmod.internal.extension;

import net.vulkanmod.api.extension.ExtensionLogger;
import org.apache.logging.log4j.Logger;

import java.util.Arrays;

final class Log4jExtensionLogger implements ExtensionLogger {
    private final Logger logger;

    Log4jExtensionLogger(Logger logger) {
        this.logger = logger;
    }

    @Override
    public void info(String message, Object... arguments) {
        logger.info(message, arguments);
    }

    @Override
    public void warn(String message, Object... arguments) {
        logger.warn(message, arguments);
    }

    @Override
    public void error(String message, Throwable cause, Object... arguments) {
        Object[] parameters = Arrays.copyOf(arguments, arguments.length + 1);
        parameters[parameters.length - 1] = cause;
        logger.error(message, parameters);
    }
}
