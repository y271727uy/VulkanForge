package net.vulkanmod.integration.opengl.shader;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Legacy desktop GLSL spellings shared by the GL and Minecraft shader front ends.
 * Input must already be preprocessed or comment-stripped. */
public final class LegacyGlsl {
    private LegacyGlsl() {}

    private static final Pattern TOKEN = Pattern.compile(
            "\"[^\"\\r\\n]*\"|\\b(?:attribute|varying|gl_FragColor|"
            + "texture(?:[123]D|Cube)(?:Proj)?(?:Lod|Grad(?:ARB)?)?(?=\\s*\\())\\b");
    private static final Pattern FIRST_CODE = Pattern.compile("(?m)^\\h*(?![#\\s])(?=\\S)");

    public static String translate(String source, boolean vertex) {
        Matcher tokens = TOKEN.matcher(source);
        StringBuilder result = new StringBuilder();
        String color = null;
        while (tokens.find()) {
            String token = tokens.group();
            if (token.startsWith("\"")) continue;
            String replacement;
            switch (token) {
                case "attribute" -> {
                    if (!vertex) continue;
                    replacement = "in";
                }
                case "varying" -> replacement = vertex ? "out" : "in";
                case "gl_FragColor" -> {
                    if (vertex) continue;
                    if (color == null) {
                        color = "vulkanmod_LegacyColor";
                        while (source.contains(color)) color += "_";
                    }
                    replacement = color;
                }
                default -> {
                    replacement = token.contains("Proj") ? "textureProj" : "texture";
                    if (token.endsWith("Lod")) replacement += "Lod";
                    if (token.contains("Grad")) replacement += "Grad";
                }
            }
            tokens.appendReplacement(result, replacement);
        }
        if (result.isEmpty()) return source;
        tokens.appendTail(result);
        if (color != null) {
            // Keep the version and extension directives ahead of the output declaration.
            Matcher first = FIRST_CODE.matcher(result);
            if (first.find()) result.insert(first.start(), "out vec4 " + color + ";\n");
        }
        return result.toString();
    }
}
