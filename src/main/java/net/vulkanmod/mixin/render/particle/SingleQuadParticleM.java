package net.vulkanmod.mixin.render.particle;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(SingleQuadParticle.class)
public abstract class SingleQuadParticleM extends Particle {

    @Shadow protected float quadSize;
    @Shadow protected abstract float getU0();
    @Shadow protected abstract float getU1();
    @Shadow protected abstract float getV0();
    @Shadow protected abstract float getV1();

    protected SingleQuadParticleM(net.minecraft.client.multiplayer.ClientLevel level, double x, double y, double z) {
        super(level, x, y, z);
    }

    /**
     * @author
     * @reason Use the packed fast-vertex path for billboard particles on 1.20.1 when available.
     */
    @Overwrite
    public void render(VertexConsumer vertexConsumer, Camera camera, float partialTick) {
        Vec3 cameraPos = camera.getPosition();
        float x = (float) (Mth.lerp((double) partialTick, this.xo, this.x) - cameraPos.x());
        float y = (float) (Mth.lerp((double) partialTick, this.yo, this.y) - cameraPos.y());
        float z = (float) (Mth.lerp((double) partialTick, this.zo, this.z) - cameraPos.z());

        Quaternionf rotation;
        if (this.roll == 0.0F) {
            rotation = camera.rotation();
        } else {
            rotation = new Quaternionf(camera.rotation());
            rotation.rotateZ(Mth.lerp(partialTick, this.oRoll, this.roll));
        }

        float size = this.quadSize;
        Vector3f corner0 = new Vector3f(-1.0F, -1.0F, 0.0F).rotate(rotation).mul(size).add(x, y, z);
        Vector3f corner1 = new Vector3f(-1.0F, 1.0F, 0.0F).rotate(rotation).mul(size).add(x, y, z);
        Vector3f corner2 = new Vector3f(1.0F, 1.0F, 0.0F).rotate(rotation).mul(size).add(x, y, z);
        Vector3f corner3 = new Vector3f(1.0F, -1.0F, 0.0F).rotate(rotation).mul(size).add(x, y, z);

        float u0 = this.getU0();
        float u1 = this.getU1();
        float v0 = this.getV0();
        float v1 = this.getV1();
        int light = this.getLightColor(partialTick);

        vertexConsumer.vertex((double) corner0.x(), (double) corner0.y(), (double) corner0.z()).uv(u1, v1).color(this.rCol, this.gCol, this.bCol, this.alpha).uv2(light).endVertex();
        vertexConsumer.vertex((double) corner1.x(), (double) corner1.y(), (double) corner1.z()).uv(u1, v0).color(this.rCol, this.gCol, this.bCol, this.alpha).uv2(light).endVertex();
        vertexConsumer.vertex((double) corner2.x(), (double) corner2.y(), (double) corner2.z()).uv(u0, v0).color(this.rCol, this.gCol, this.bCol, this.alpha).uv2(light).endVertex();
        vertexConsumer.vertex((double) corner3.x(), (double) corner3.y(), (double) corner3.z()).uv(u0, v1).color(this.rCol, this.gCol, this.bCol, this.alpha).uv2(light).endVertex();
    }
}
