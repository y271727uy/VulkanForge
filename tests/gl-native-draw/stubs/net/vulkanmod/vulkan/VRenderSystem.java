package net.vulkanmod.vulkan;
import net.vulkanmod.integration.opengl.GlCompatErrors;
/** Environment state only; validation and vertex preparation remain real production code. */
public final class VRenderSystem {
    private static final CompatState STATE=new CompatState();
    public static int topology;
    public static CompatState getCompatState(){return STATE;}
    public static void restorePrimitiveTopology(int value){topology=value;}
    public static void setPrimitiveTopologyGL(int mode){topology=mode;}
    public static final class CompatState {
        private final GlCompatErrors errors=new GlCompatErrors();
        private int arrayBuffer,elementArrayBuffer,vertexArray,program;
        public GlCompatErrors errors(){return errors;}
        public void bindArrayBuffer(int value){arrayBuffer=value;}
        public int arrayBuffer(){return arrayBuffer;}
        public void bindElementArrayBuffer(int value){elementArrayBuffer=value;}
        public int elementArrayBuffer(){return elementArrayBuffer;}
        public void bindVertexArray(int value){vertexArray=value;}
        public int vertexArray(){return vertexArray;}
        public void useProgram(int value){program=value;}
        public int program(){return program;}
        public int viewportX(){return 0;} public int viewportY(){return 0;}
        public int viewportWidth(){return 1;} public int viewportHeight(){return 1;}
        public int scissorX(){return 0;} public int scissorY(){return 0;}
        public int scissorWidth(){return 1;} public int scissorHeight(){return 1;}
    }
}
