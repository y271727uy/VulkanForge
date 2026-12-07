package net.vulkanmod.vulkan;

import net.vulkanmod.integration.opengl.GlCompatErrors;

/** No renderer or GL context: only the environment state touched by production VkGlBuffer. */
public final class VRenderSystem {
    private static final CompatState STATE = new CompatState();
    public static CompatState getCompatState() { return STATE; }
    public static final class CompatState {
        private final GlCompatErrors errors = new GlCompatErrors();
        private int arrayBuffer, elementArrayBuffer, vertexArray;
        public void bindVertexArray(int id) { vertexArray = id; }
        public int vertexArray() { return vertexArray; }
        public GlCompatErrors errors() { return errors; }
        public void bindArrayBuffer(int id) { arrayBuffer = id; }
        public void bindElementArrayBuffer(int id) { elementArrayBuffer = id; }
        public int arrayBuffer() { return arrayBuffer; }
        public int elementArrayBuffer() { return elementArrayBuffer; }
    }
}
