package net.vulkanmod.mixin.vertex;

import com.mojang.blaze3d.vertex.SheetedDecalTextureGenerator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.core.Direction;
import net.vulkanmod.interfaces.ExtendedVertexBuilder;
import net.vulkanmod.render.vertex.format.I32_SNorm;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

public class VertexMultiConsumersM {

    @Mixin(targets = "com/mojang/blaze3d/vertex/VertexMultiConsumer$Double")
    public static class DoubleM implements ExtendedVertexBuilder {
        @Shadow @Final private VertexConsumer first;
        @Shadow @Final private VertexConsumer second;

        @Unique
        private ExtendedVertexBuilder firstExt;
        @Unique
        private ExtendedVertexBuilder secondExt;

        @Unique
        private boolean canUseFastVertex = false;

        @Override
        public boolean canUseFastVertex() {
            return this.canUseFastVertex;
        }

        @Inject(method = "<init>", at = @At("RETURN"))
        private void checkDelegates(VertexConsumer vertexConsumer, VertexConsumer vertexConsumer2, CallbackInfo ci) {
            this.firstExt = ExtendedVertexBuilder.of(this.first);
            this.secondExt = ExtendedVertexBuilder.of(this.second);
            this.canUseFastVertex = this.firstExt != null && this.firstExt.canUseFastVertex()
                    && this.secondExt != null && this.secondExt.canUseFastVertex();
        }

        @Override
        public void vertex(float x, float y, float z, int packedColor, float u, float v, int overlay, int light, int packedNormal) {
            this.firstExt.vertex(x, y, z, packedColor, u, v, overlay, light, packedNormal);
            this.secondExt.vertex(x, y, z, packedColor, u, v, overlay, light, packedNormal);
        }

        @Override
        public void vertex(float x, float y, float z, float u, float v, int packedColor, int light) {
            this.firstExt.vertex(x, y, z, u, v, packedColor, light);
            this.secondExt.vertex(x, y, z, u, v, packedColor, light);
        }
    }

    @Mixin(targets = "com/mojang/blaze3d/vertex/VertexMultiConsumer$Multiple")
    public static class MultipleM implements ExtendedVertexBuilder {
        @Shadow @Final private VertexConsumer[] delegates;

        @Unique
        private boolean canUseFastVertex = false;

        @Override
        public boolean canUseFastVertex() {
            return this.canUseFastVertex;
        }

        @Inject(method = "<init>", at = @At("RETURN"))
        private void checkDelegates(VertexConsumer[] vertexConsumers, CallbackInfo ci) {
            for (VertexConsumer delegate : this.delegates) {
                ExtendedVertexBuilder extended = ExtendedVertexBuilder.of(delegate);
                if (extended == null || !extended.canUseFastVertex()) {
                    this.canUseFastVertex = false;
                    return;
                }
            }

            this.canUseFastVertex = true;
        }

        @Override
        public void vertex(float x, float y, float z, int packedColor, float u, float v, int overlay, int light, int packedNormal) {
            for (VertexConsumer vertexConsumer : this.delegates) {
                ExtendedVertexBuilder extendedVertexBuilder = (ExtendedVertexBuilder) vertexConsumer;

                extendedVertexBuilder.vertex(x, y, z, packedColor, u, v, overlay, light, packedNormal);
            }
        }

        @Override
        public void vertex(float x, float y, float z, float u, float v, int packedColor, int light) {
            for (VertexConsumer vertexConsumer : this.delegates) {
                ExtendedVertexBuilder extendedVertexBuilder = (ExtendedVertexBuilder) vertexConsumer;
                extendedVertexBuilder.vertex(x, y, z, u, v, packedColor, light);
            }
        }
    }

    @Mixin(SheetedDecalTextureGenerator.class)
    public static abstract class SheetDecalM implements ExtendedVertexBuilder {
        @Shadow @Final private VertexConsumer delegate;
        @Shadow @Final private Matrix3f normalInversePose;
        @Shadow @Final private Matrix4f cameraInversePose;
        @Shadow @Final private float textureScale;

        @Unique
        private boolean canUseFastVertex = false;

        private Vector3f normal = new Vector3f();
        private Vector4f position = new Vector4f();

        @Override
        public boolean canUseFastVertex() {
            return this.canUseFastVertex;
        }

        @Inject(method = "<init>", at = @At("RETURN"))
        private void checkDelegates(VertexConsumer vertexConsumer, Matrix4f cameraInversePose, Matrix3f normalInversePose, float textureScale, CallbackInfo ci) {
            this.canUseFastVertex = false;
        }

        @Override
        public void vertex(float x, float y, float z, int packedColor, float u, float v, int overlay, int light, int packedNormal) {
            float nx = I32_SNorm.unpackX(packedNormal);
            float ny = I32_SNorm.unpackY(packedNormal);
            float nz = I32_SNorm.unpackZ(packedNormal);

            normal.set(nx, ny, nz);
            position.set(x, y , z, 1.0f);

            this.normalInversePose.transform(normal);
            Direction direction = Direction.getNearest(normal.x(), normal.y(), normal.z());
            this.cameraInversePose.transform(position);
            position.rotateY(3.1415927F);
            position.rotateX(-1.5707964F);
            position.rotate(direction.getRotation());
            float f = -position.x() * this.textureScale;
            float g = -position.y() * this.textureScale;

            final int color = 0xFFFFFFFF;
            this.delegate.vertex(x, y, z)
                    .color(color)
                    .uv(f, g)
                    .overlayCoords(overlay)
                    .uv2(light)
                    .normal(nx, ny, nz)
                    .endVertex();
        }
    }
}
