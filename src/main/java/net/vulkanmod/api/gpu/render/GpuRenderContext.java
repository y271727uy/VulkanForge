package net.vulkanmod.api.gpu.render;

import net.vulkanmod.api.gpu.command.CommandEncoder;
import net.vulkanmod.api.gpu.texture.GpuTextureView;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4fc;
import org.joml.Vector3dc;

/**
 * What a {@link GpuRenderEvents} listener draws with. Valid only during the callback: do not keep the context, the
 * encoder or the target views, and do not close the targets.
 *
 * <p>Draw by opening a pass on the targets without clearing them, e.g.
 * {@code encoder().createRenderPass(label, colorTarget(), OptionalInt.empty(), depthTarget(), OptionalDouble.empty())},
 * and close it before returning. A pass left open is closed for you. The renderer's own state is restored after
 * the callback.</p>
 */
@ApiStatus.Experimental
public interface GpuRenderContext {
    GpuRenderStage stage();

    /** A fresh encoder for this callback. */
    CommandEncoder encoder();

    /** The main image being rendered. Usable as a render attachment only, not for sampling or copies. */
    GpuTextureView colorTarget();

    /** The main depth buffer, same size as {@link #colorTarget()}; {@code null} if it cannot be attached. */
    @Nullable
    GpuTextureView depthTarget();

    /** Projection matrix of this stage: the camera's for world stages, the GUI's for {@link GpuRenderStage#HUD}. */
    Matrix4fc projection();

    /**
     * Model-view matrix of this stage. For world stages it holds the camera rotation only: translate world positions
     * by {@code -cameraPosition()} first.
     */
    Matrix4fc modelView();

    /** Camera position in world space; zero for {@link GpuRenderStage#HUD}. */
    Vector3dc cameraPosition();

    float partialTick();
}
