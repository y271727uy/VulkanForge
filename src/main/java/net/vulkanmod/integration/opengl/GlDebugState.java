package net.vulkanmod.integration.opengl;

import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.system.MemoryUtil;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import static org.lwjgl.opengl.GL11.*;

/** Render-thread metadata only. A GL group can outlive a command buffer or a render pass. */
public final class GlDebugState {
    static final int MAX_DEPTH = 64, MAX_LABEL = 256, MAX_MESSAGE = 1024;
    static final int APPLICATION = 0x824A, THIRD_PARTY = 0x8249;
    private static final int MAX_LABELS = 65536;
    record Group(int source, int id, String message) {}
    private record Key(int type, int name) {}
    private final ArrayDeque<Group> groups = new ArrayDeque<>();
    private final Map<Key, String> labels = new HashMap<>();
    private final GlCompatErrors errors;
    final GlDebugOutput output;

    GlDebugState(GlCompatErrors errors) {
        this.errors = errors;
        output = new GlDebugOutput(errors);
        errors.debugSink(output::report);
        reset();
    }

    void reset() {
        output.reset();
        groups.clear();
        groups.push(new Group(APPLICATION, 0, ""));
        labels.clear();
    }

    int depth() { return groups.size(); }
    Group current() { return groups.peek(); }
    String label(int type, int name) { return labels.get(new Key(type, name)); }

    /** Called when a name actually leaves its namespace, including deferred shader/program deletion. */
    public static void deleted(int type, int name) {
        var state = VRenderSystem.getCompatState().debug();
        if (!state.labels.isEmpty()) state.labels.remove(new Key(type, name));
    }

    private boolean validObject(int type, int name) {
        boolean valid;
        switch (type) {
            case 0x82E0 -> valid = GlCoreFunctions.glIsBuffer(name);
            case 0x82E1 -> valid = GlCoreFunctions.glIsShader(name);
            case 0x82E2 -> valid = GlCoreFunctions.glIsProgram(name);
            case 0x8074 -> valid = GlCoreFunctions.glIsVertexArray(name);
            case 0x82E3 -> valid = GlCoreFunctions.glIsQuery(name);
            case 0x82E6 -> valid = GlCoreFunctions.glIsSampler(name);
            case 0x1702 -> valid = GlCoreFunctions.glIsTexture(name);
            case 0x8D41 -> valid = GlCoreFunctions.glIsRenderbuffer(name);
            case 0x8D40 -> valid = GlCoreFunctions.glIsFramebuffer(name);
            case 0x82E4, 0x8E22 -> valid = false; // No program-pipeline or transform-feedback namespace.
            default -> { errors.record(GL_INVALID_ENUM); return false; }
        }
        if (!valid || name == 0) errors.record(GL_INVALID_VALUE);
        return valid && name != 0;
    }

    private void set(int type, int name, String value) {
        Key key = new Key(type, name);
        if (value.isEmpty()) labels.remove(key);
        else if (labels.size() >= MAX_LABELS && !labels.containsKey(key)) errors.record(GL_OUT_OF_MEMORY);
        else labels.put(key, value);
    }

    void objectLabel(int type, int name, CharSequence label) {
        if (!validObject(type, name)) return;
        String text = label == null ? "" : label.toString();
        if (fits(text, MAX_LABEL)) set(type, name, text);
    }

    void objectLabel(int type, int name, int length, long ptr) {
        if (!validObject(type, name)) return;
        String text = ptr == 0 ? "" : decode(length, ptr, MAX_LABEL);
        if (text != null) set(type, name, text);
    }

    private boolean canPush(int source) {
        if (source != APPLICATION && source != THIRD_PARTY) errors.record(GL_INVALID_ENUM);
        else if (depth() >= MAX_DEPTH) errors.record(GL_STACK_OVERFLOW);
        else return true;
        return false;
    }

    void push(int source, int id, CharSequence message) {
        if (!canPush(source)) return;
        String text = message == null ? null : message.toString();
        if (fits(text, MAX_MESSAGE)) enter(new Group(source, id, text));
    }

    void push(int source, int id, ByteBuffer message) {
        if (!canPush(source)) return;
        if (message == null || message.remaining() >= MAX_MESSAGE) { errors.record(GL_INVALID_VALUE); return; }
        enter(new Group(source, id, StandardCharsets.UTF_8.decode(message.duplicate()).toString()));
    }

    void push(int source, int id, int length, long ptr) {
        if (!canPush(source)) return;
        String text = decode(length, ptr, MAX_MESSAGE);
        if (text != null) enter(new Group(source, id, text));
    }

    private void enter(Group group) { output.push(); groups.push(group); }

    void pop() {
        if (depth() == 1) errors.record(GL_STACK_UNDERFLOW);
        else { groups.pop(); output.pop(); }
    }

    private boolean fits(String text, int limit) {
        if (text != null && text.length() < limit && text.getBytes(StandardCharsets.UTF_8).length < limit) return true;
        errors.record(GL_INVALID_VALUE);
        return false;
    }

    // Limits include the terminator. Negative lengths use bounded NUL scanning; explicit lengths preserve NULs.
    private String decode(int length, long ptr, int limit) {
        if (length == 0) return "";
        if (ptr == 0) { errors.record(GL_INVALID_VALUE); return null; }
        if (length < 0) {
            length = 0;
            while (length < limit && MemoryUtil.memGetByte(ptr + length) != 0) length++;
        }
        if (length >= limit) { errors.record(GL_INVALID_VALUE); return null; }
        return MemoryUtil.memUTF8(ptr, length);
    }
}
