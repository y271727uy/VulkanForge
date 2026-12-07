package net.vulkanmod.vulkan;
public final class VRenderSystem {
    public static int logicOps, lastLogicOp;
    public static RuntimeException failure;
    public static LinkageError linkageFailure;
    public static void logicOp(int operation) {
        if (failure != null) throw failure;
        if (linkageFailure != null) throw linkageFailure;
        logicOps++; lastLogicOp = operation;
    }
    private static final State STATE = new State();
    public static State getCompatState() { return STATE; }
    public static final class State {
        private final Errors errors = new Errors();
        public Errors errors() { return errors; }
    }
    public static final class Errors {
        public int count;
        public void record(int code) { count++; }
    }
}
