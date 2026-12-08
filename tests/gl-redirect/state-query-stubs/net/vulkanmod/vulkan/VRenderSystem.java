package net.vulkanmod.vulkan;
import net.vulkanmod.integration.opengl.GlCompatState;
/** No query or GL state algorithm here: production state and buffer stores own semantics. */
public final class VRenderSystem {private static final GlCompatState S=new GlCompatState();public static GlCompatState getCompatState(){return S;}public static int maxSupportedTextureSize(){return 8192;}public static float slope,units;public static float polygonOffsetSlope(){return slope;}public static float polygonOffsetConstant(){return units;}}
