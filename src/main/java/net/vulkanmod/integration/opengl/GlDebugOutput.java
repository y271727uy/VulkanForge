package net.vulkanmod.integration.opengl;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import org.lwjgl.opengl.GLDebugMessageCallbackI;
import org.lwjgl.opengl.GLDebugMessageARBCallbackI;
import org.lwjgl.opengl.GLDebugMessageAMDCallbackI;
import org.lwjgl.system.MemoryStack;
import static org.lwjgl.system.MemoryUtil.memAddress;

/** Synchronous compatibility-layer API errors only. No driver, callback ownership or extension advertisement. */
final class GlDebugOutput {
    private static final int ANY = 0x1100, API = 0x8246, ERROR = 0x824C, HIGH = 0x9146, AMD_ERROR = 0x9149;
    private final GlCompatErrors errors;
    private final ArrayDeque<Filter> parents = new ArrayDeque<>();
    private Filter filter = new Filter();
    private Object callback;
    private long user;
    static final int DEBUG_OUTPUT = 0x92E0;
    private boolean enabled;
    private boolean delivering;

    boolean enabled() { return enabled; }
    void setEnabled(boolean enabled) { this.enabled = enabled; }

    // Only API errors are emitted. Store the effective filter for this source/type/severity.
    private static final class Filter {
        boolean enabled = true, amdEnabled = true;
        final Map<Integer, Boolean> ids = new HashMap<>(), amdIds = new HashMap<>();
        Filter copy() {
            Filter f = new Filter();
            f.enabled = enabled;
            f.amdEnabled = amdEnabled;
            f.ids.putAll(ids);
            f.amdIds.putAll(amdIds);
            return f;
        }
    }

    GlDebugOutput(GlCompatErrors errors) { this.errors = errors; }
    void push() { parents.push(filter); filter = filter.copy(); }
    void pop() { filter = parents.pop(); }
    void reset() { enabled = false; parents.clear(); filter = new Filter(); register(null, 0); }
    void register(Object value, long param) { callback = value; user = value == null ? 0 : param; }

    void control(int source, int type, int severity, int[] ids, boolean enable, boolean arb) {
        boolean extra = !arb && (type == 0x8268 || type == 0x8269 || type == 0x826A);
        if ((source != ANY && (source < API || source > 0x824B))
                || (type != ANY && !extra && (type < ERROR || type > 0x8251))
                || (severity != ANY && (severity < HIGH || severity > 0x9148) && (arb || severity != 0x826B))) {
            errors.record(GlCompatErrors.GL_INVALID_ENUM);
            return;
        }
        if (ids != null && ids.length > 0 && (source == ANY || type == ANY || severity != ANY)) {
            errors.record(GlCompatErrors.GL_INVALID_OPERATION);
            return;
        }
        if ((source == API || source == ANY) && (type == ERROR || type == ANY) && (severity == HIGH || severity == ANY))
            update(ids, enable, false);
    }

    void amd(int category, int severity, int[] ids, boolean enable) {
        if ((category != 0 && (category < AMD_ERROR || category > 0x9150))
                || (severity != 0 && (severity < HIGH || severity > 0x9148))) {
            errors.record(GlCompatErrors.GL_INVALID_ENUM);
            return;
        }
        if (ids != null && ids.length > 0 && (category == 0 || severity != 0)) {
            errors.record(GlCompatErrors.GL_INVALID_OPERATION);
            return;
        }
        if ((category == AMD_ERROR || category == 0) && (severity == HIGH || severity == 0)) update(ids, enable, true);
    }

    private void update(int[] ids, boolean enable, boolean amd) {
        Map<Integer, Boolean> map = amd ? filter.amdIds : filter.ids;
        if (ids == null || ids.length == 0) {
            map.clear();
            if (amd) filter.amdEnabled = enable;
            else filter.enabled = enable;
        } else {
            // Message IDs are the GL error tokens emitted by the compatibility layer.
            for (int id : ids) if (id >= 0x500 && id <= 0x507) map.put(id, enable);
        }
    }

    void report(int code) {
        Object sink = callback;
        if (!enabled || sink == null || delivering || code == 0) return;
        boolean amd = sink instanceof GLDebugMessageAMDCallbackI;
        if (!(amd ? filter.amdIds.getOrDefault(code, filter.amdEnabled) : filter.ids.getOrDefault(code, filter.enabled))) return;
        delivering = true;
        try (var stack = MemoryStack.stackPush()) {
            var text = stack.UTF8("VulkanForge GL error 0x" + Integer.toHexString(code));
            int length = text.remaining() - 1;
            if (sink instanceof GLDebugMessageCallbackI f) f.invoke(API, ERROR, code, HIGH, length, memAddress(text), user);
            else if (sink instanceof GLDebugMessageARBCallbackI f) f.invoke(API, ERROR, code, HIGH, length, memAddress(text), user);
            else if (sink instanceof GLDebugMessageAMDCallbackI f) f.invoke(code, AMD_ERROR, HIGH, length, memAddress(text), user);
        } finally { delivering = false; }
    }
}
