package net.vulkanmod.integration.opengl;
import java.util.ArrayList;
import java.util.List;
/** External boundary event recorder; contains no completion or restore algorithm. */
public final class FrameSyncProbe {
 public static final List<String> events=new ArrayList<>();
 public static String failAt;
 public static RuntimeException failure;
 public static int idleResult;
 public static void event(String name){events.add(name);if(name.equals(failAt))throw failure;}
 public static void reset(){events.clear();failAt=null;failure=null;idleResult=0;}
}
