package net.vulkanmod.gpu;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import java.io.IOException;
import java.io.Reader;

/** Resource I/O boundary only; import expansion is exercised by tests/glsl-converter. */
public final class ShaderSources {
    public static String loadSource(ResourceProvider resources, ResourceLocation file) throws IOException {
        try (Reader reader = resources.openAsReader(file)) {
            StringBuilder source = new StringBuilder();
            char[] buffer = new char[4096];
            int count;
            while ((count = reader.read(buffer)) >= 0) source.append(buffer, 0, count);
            return source.toString();
        }
    }
}
