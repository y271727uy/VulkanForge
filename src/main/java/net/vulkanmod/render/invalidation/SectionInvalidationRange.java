package net.vulkanmod.render.invalidation;

import java.util.LinkedHashSet;
import java.util.Set;

/** Pure section-coordinate math shared by external invalidation and its contract tests. */
public final class SectionInvalidationRange {
    private SectionInvalidationRange() {
    }

    public record SectionCoordinate(int x, int y, int z) {
    }

    public record Bounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        public long size() {
            return ((long) maxX - minX + 1L)
                    * ((long) maxY - minY + 1L)
                    * ((long) maxZ - minZ + 1L);
        }
    }

    public static Bounds forBlock(int x, int y, int z) {
        return forBlockRange(x - 1, y - 1, z - 1, x + 1, y + 1, z + 1);
    }

    public static Bounds forBlockRange(int minX, int minY, int minZ,
                                      int maxX, int maxY, int maxZ) {
        return new Bounds(
                Math.floorDiv(minX, 16),
                Math.floorDiv(minY, 16),
                Math.floorDiv(minZ, 16),
                Math.floorDiv(maxX, 16),
                Math.floorDiv(maxY, 16),
                Math.floorDiv(maxZ, 16));
    }

    public static Set<SectionCoordinate> enumerate(Bounds bounds) {
        Set<SectionCoordinate> sections = new LinkedHashSet<>();
        for (int x = bounds.minX; x <= bounds.maxX; x++) {
            for (int y = bounds.minY; y <= bounds.maxY; y++) {
                for (int z = bounds.minZ; z <= bounds.maxZ; z++) {
                    sections.add(new SectionCoordinate(x, y, z));
                }
            }
        }
        return sections;
    }
}
