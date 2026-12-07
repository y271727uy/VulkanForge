package net.vulkanmod;
public final class Initializer {
    public static final Logger LOGGER=new Logger();
    public static final class Logger {
        public int warnings;
        public void warn(String message,Object... arguments){warnings++;}
    }
}
