package net.vulkanmod.integration.opengl.shader;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;
import java.util.jar.JarFile;

/** Offline DH 3.4.1 GL shader fixtures, using the same compiler as GlShaderProgramStore. */
public final class DhShaderCheck {
    private static final String ROOT = "assets/distanthorizons/shaders/";

    public static void verify(String path) throws Exception {
        try (var jar = new JarFile(path); var compiler = new GlProgramCompiler()) {
            var stages = new TreeMap<String, String>();
            for (var entry : jar.stream().toList()) {
                String name = entry.getName();
                if (!name.startsWith(ROOT) || !name.contains("/gl/")) continue;
                if (!name.endsWith(".vert") && !name.endsWith(".frag")) continue;
                try (var in = jar.getInputStream(entry)) {
                    String source = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                    int type = name.endsWith(".vert") ? 0x8B31 : 0x8B30;
                    stages.put(name.substring(ROOT.length()), compiler.validate(type, source).source());
                } catch (RuntimeException failure) {
                    throw new AssertionError("DH shader validation failed for " + name, failure);
                }
            }
            int linked = 0;
            for (String fragment : stages.keySet()) {
                if (!fragment.endsWith(".frag")) continue;
                String vertex = fragment.endsWith("/frag.frag")
                        ? fragment.substring(0, fragment.lastIndexOf('/') + 1) + "vert.vert"
                        : "shared/gl/quad_apply.vert";
                if (!stages.containsKey(vertex)) throw new AssertionError("Missing " + vertex);
                try {
                    compiler.link(stages.get(vertex), stages.get(fragment), Map.of(), Map.of());
                    linked++;
                } catch (RuntimeException failure) {
                    throw new AssertionError("DH shader link failed for " + vertex + " + " + fragment, failure);
                }
            }
            if (linked != 16 || !stages.containsKey("terrain/gl/frag.frag") || !stages.containsKey("ssao/gl/ao.frag"))
                throw new AssertionError("Unexpected DH shader set: " + stages.keySet());
            System.out.println("DH GL shaders: " + stages.size() + " stages validated, " + linked + " programs linked");
        }
    }
}
