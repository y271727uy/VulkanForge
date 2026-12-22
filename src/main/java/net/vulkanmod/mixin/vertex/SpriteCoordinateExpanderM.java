package net.vulkanmod.mixin.vertex;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SpriteCoordinateExpander;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.vulkanmod.interfaces.ExtendedVertexBuilder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// NOTE: candidate for relocation
@Mixin(SpriteCoordinateExpander.class)
public class SpriteCoordinateExpanderM implements ExtendedVertexBuilder {
    @Unique
    private static final float VULKANMOD_SPRITE_UV_SCALE = 16.0F;

    @Shadow @Final private TextureAtlasSprite sprite;

    @Unique
    private ExtendedVertexBuilder extDelegate;
    @Unique
    private boolean canUseFastVertex = false;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void getExtBuilder(VertexConsumer vertexConsumer, TextureAtlasSprite textureAtlasSprite, CallbackInfo ci) {
        if (vertexConsumer instanceof ExtendedVertexBuilder) {
            this.extDelegate = (ExtendedVertexBuilder) vertexConsumer;
            this.canUseFastVertex = this.extDelegate.canUseFastVertex();
        }
    }

    @Override
    public boolean canUseFastVertex() {
        return this.canUseFastVertex;
    }

    @Override
    public void vertex(float x, float y, float z, int packedColor, float u, float v, int overlay, int light, int packedNormal) {
        this.extDelegate.vertex(x, y, z, packedColor, this.sprite.getU(u * VULKANMOD_SPRITE_UV_SCALE), this.sprite.getV(v * VULKANMOD_SPRITE_UV_SCALE), overlay, light, packedNormal);
    }

    @Override
    public void vertex(float x, float y, float z, float u, float v, int packedColor, int light) {
        this.extDelegate.vertex(x, y, z, this.sprite.getU(u * VULKANMOD_SPRITE_UV_SCALE), this.sprite.getV(v * VULKANMOD_SPRITE_UV_SCALE), packedColor, light);
    }
}
