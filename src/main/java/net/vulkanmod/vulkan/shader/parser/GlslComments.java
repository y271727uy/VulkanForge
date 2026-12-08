package net.vulkanmod.vulkan.shader.parser;

/** Removes comments before declaration parsing, preserving source lines and token boundaries. */
public final class GlslComments {
    private GlslComments() {}

    public static String strip(String source) {
        StringBuilder out = new StringBuilder(source.length());
        boolean lineComment = false;
        boolean blockComment = false;
        char quote = 0;
        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);
            char next = i + 1 < source.length() ? source.charAt(i + 1) : 0;
            if (lineComment) {
                if (c == '\n' || c == '\r') lineComment = false;
                out.append(c == '\n' || c == '\r' ? c : ' ');
            } else if (blockComment) {
                if (c == '*' && next == '/') {
                    out.append("  ");
                    i++;
                    blockComment = false;
                } else {
                    out.append(c == '\n' || c == '\r' ? c : ' ');
                }
            } else if (quote != 0) {
                out.append(c);
                if (c == '\\' && next != 0) {
                    out.append(next);
                    i++;
                } else if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
                out.append(c);
            } else if (c == '/' && (next == '/' || next == '*')) {
                lineComment = next == '/';
                blockComment = next == '*';
                out.append("  ");
                i++;
            } else {
                out.append(c);
            }
        }
        if (blockComment) throw new IllegalArgumentException("Unterminated GLSL block comment");
        return out.toString();
    }
}
