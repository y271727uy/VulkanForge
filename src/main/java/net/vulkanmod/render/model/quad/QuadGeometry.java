/*
 * Copyright (c) 2016, 2017, 2018, 2019 FabricMC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package net.vulkanmod.render.model.quad;

import net.fabricmc.fabric.impl.client.indigo.renderer.helper.GeometryHelper;
import net.fabricmc.fabric.impl.client.indigo.renderer.helper.NormalHelper;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.util.Mth;
import net.vulkanmod.render.chunk.cull.QuadFacing;
import net.vulkanmod.render.vertex.format.I32_SNorm;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** Geometry for Forge vertex data, including models that replace their vertices after baking. */
public final class QuadGeometry {
    private QuadGeometry() {}

    public static Direction lightFace(Vector3f normal) {
        return switch (GeometryHelper.longestAxis(normal.x, normal.y, normal.z)) {
            case X -> normal.x > 0 ? Direction.EAST : Direction.WEST;
            case Y -> normal.y > 0 ? Direction.UP : Direction.DOWN;
            case Z -> normal.z > 0 ? Direction.SOUTH : Direction.NORTH;
        };
    }

    private static float coordinate(ModelQuadView q, int vertex, Direction.Axis axis) {
        return switch (axis) {
            case X -> q.getX(vertex);
            case Y -> q.getY(vertex);
            case Z -> q.getZ(vertex);
        };
    }

    private static boolean parallel(ModelQuadView q, Direction.Axis axis) {
        float first = coordinate(q, 0, axis);
        return Mth.equal(first, coordinate(q, 1, axis))
                && Mth.equal(first, coordinate(q, 2, axis))
                && Mth.equal(first, coordinate(q, 3, axis));
    }

    /** Preserve the model's nominal direction only when the actual vertices are parallel to it. */
    public static int packedNormal(ModelQuadView q, @Nullable Direction nominalFace, @Nullable Vector3f target) {
        if (nominalFace != null && parallel(q, nominalFace.getAxis())) {
            Vec3i vec = nominalFace.getNormal();
            return pack(vec.getX(), vec.getY(), vec.getZ(), target);
        }

        final float x0 = q.getX(0);
        final float y0 = q.getY(0);
        final float z0 = q.getZ(0);
        final float x1 = q.getX(1);
        final float y1 = q.getY(1);
        final float z1 = q.getZ(1);
        final float x2 = q.getX(2);
        final float y2 = q.getY(2);
        final float z2 = q.getZ(2);
        final float x3 = q.getX(3);
        final float y3 = q.getY(3);
        final float z3 = q.getZ(3);

        final float dx0 = x2 - x0;
        final float dy0 = y2 - y0;
        final float dz0 = z2 - z0;
        final float dx1 = x3 - x1;
        final float dy1 = y3 - y1;
        final float dz1 = z3 - z1;

        float normX = dy0 * dz1 - dz0 * dy1;
        float normY = dz0 * dx1 - dx0 * dz1;
        float normZ = dx0 * dy1 - dy0 * dx1;

        float l = (float) Math.sqrt(normX * normX + normY * normY + normZ * normZ);

        if (l != 0) {
            normX /= l;
            normY /= l;
            normZ /= l;
        }

        return pack(normX, normY, normZ, target);
    }

    /**
     * The bucket whose section-wide culling never hides a face the rasterizer would show. The nominal direction is not
     * enough: models may wind a quad against it, and a quad may lie outside its section's bounds.
     * Offsets place the quad in the section.
     */
    public static QuadFacing cullFacing(ModelQuadView q, float offsetX, float offsetY, float offsetZ) {
        if (parallel(q, Direction.Axis.X))
            return cullFacing(q, Direction.Axis.Y, Direction.Axis.Z, Direction.Axis.X, offsetX, QuadFacing.X_POS, QuadFacing.X_NEG);
        if (parallel(q, Direction.Axis.Y))
            return cullFacing(q, Direction.Axis.Z, Direction.Axis.X, Direction.Axis.Y, offsetY, QuadFacing.Y_POS, QuadFacing.Y_NEG);
        if (parallel(q, Direction.Axis.Z))
            return cullFacing(q, Direction.Axis.X, Direction.Axis.Y, Direction.Axis.Z, offsetZ, QuadFacing.Z_POS, QuadFacing.Z_NEG);
        return QuadFacing.UNDEFINED;
    }

    private static QuadFacing cullFacing(ModelQuadView q, Direction.Axis u, Direction.Axis v, Direction.Axis plane,
                                         float offset, QuadFacing positive, QuadFacing negative) {
        // The triangles the index buffer draws; a folded quad can show both of its sides.
        float first = winding(q, 0, 1, 2, u, v);
        float second = winding(q, 2, 3, 0, u, v);
        float min = Float.POSITIVE_INFINITY, max = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < 4; i++) {
            float position = offset + coordinate(q, i, plane);
            min = Math.min(min, position);
            max = Math.max(max, position);
        }
        if (first >= 0 && second >= 0 && first + second > 0 && min >= 0) return positive;
        if (first <= 0 && second <= 0 && first + second < 0 && max <= 16) return negative;
        return QuadFacing.UNDEFINED;
    }

    private static float winding(ModelQuadView q, int a, int b, int c, Direction.Axis u, Direction.Axis v) {
        float au = coordinate(q, a, u), av = coordinate(q, a, v);
        return (coordinate(q, b, u) - au) * (coordinate(q, c, v) - av)
                - (coordinate(q, b, v) - av) * (coordinate(q, c, u) - au);
    }

    private static int pack(float x, float y, float z, @Nullable Vector3f target) {
        if (target == null) return I32_SNorm.packNormal(x, y, z);
        target.set(x, y, z);
        return NormalHelper.packNormal(target);
    }
}
