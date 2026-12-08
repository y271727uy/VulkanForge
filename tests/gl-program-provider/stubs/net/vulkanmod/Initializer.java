package net.vulkanmod;
/** External logging boundary only; no program/provider semantics. */
public final class Initializer {
 public static final Logger LOGGER=new Logger();
 public static final class Logger {
  public void debug(String m,Object... a){}
  public void warn(String m,Object... a){}
  public void error(String m,Object... a){}
 }
}
