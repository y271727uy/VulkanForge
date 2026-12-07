package net.vulkanmod.integration.opengl;

import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.system.MemoryUtil;

import java.nio.IntBuffer;
import java.util.HashSet;
import java.util.Set;

import static org.lwjgl.opengl.GL32.*;

/** GL sync objects for the compatibility provider's single submission queue. */
public final class GlSyncObjects {
    private static final Set<Long> LIVE = new HashSet<>();
    private static long nextHandle = 1;

    private GlSyncObjects() { }

    public static synchronized long glFenceSync(int condition, int flags) {
        if (condition != GL_SYNC_GPU_COMMANDS_COMPLETE) {
            error(GL_INVALID_ENUM);
            return 0L;
        }
        if (flags != 0) {
            error(GL_INVALID_VALUE);
            return 0L;
        }
        if (nextHandle == 0L) {
            error(GL_OUT_OF_MEMORY);
            return 0L;
        }
        // Performance limitation: this conservative implementation blocks the CPU and completes ALL
        // preceding GPU work at fence creation instead of inserting an asynchronous Vulkan fence.
        // Never publish a signaled handle until the actual submission/completion boundary succeeds.
        try {
            GlFrameSync.finish();
        } catch (RuntimeException failure) {
            error(GL_INVALID_OPERATION);
            return 0L;
        }
        long handle = nextHandle++;
        try { LIVE.add(handle); }
        catch (OutOfMemoryError failure) { error(GL_OUT_OF_MEMORY); return 0L; }
        return handle;
    }

    /** Arbitrary values (including zero and deleted handles) are not errors for glIsSync. */
    public static synchronized boolean glIsSync(long sync) {
        return LIVE.contains(sync);
    }

    public static synchronized void glDeleteSync(long sync) {
        if (sync != 0L && !LIVE.remove(sync)) error(GL_INVALID_VALUE);
    }

    public static synchronized int glClientWaitSync(long sync, int flags, long timeout) {
        if (!valid(sync)) return GL_WAIT_FAILED;
        if ((flags & ~GL_SYNC_FLUSH_COMMANDS_BIT) != 0) {
            error(GL_INVALID_VALUE);
            return GL_WAIT_FAILED;
        }
        // timeout is GLuint64: negative Java longs are valid unsigned durations, NOT errors.
        // Zero, finite durations, and GL_TIMEOUT_IGNORED all observe the already-completed fence.
        // The optional flush bit needs no extra work: fence creation has already submitted it.
        return GL_ALREADY_SIGNALED;
    }

    public static synchronized void glWaitSync(long sync, int flags, long timeout) {
        if (!valid(sync)) return;
        if (flags != 0 || timeout != GL_TIMEOUT_IGNORED) {
            error(GL_INVALID_VALUE);
            return;
        }
        // No server-side queue barrier is required: all compatibility work uses one queue,
        // and this fence's preceding work was synchronously completed before its handle existed.
    }

    public static synchronized int glGetSynci(long sync, int pname) {
        if (!validQuery(sync, pname)) return 0;
        return value(pname);
    }

    public static synchronized int glGetSynci(long sync, int pname, IntBuffer length) {
        if (!validQuery(sync, pname)) return 0;
        if (length != null && (length.isReadOnly() || !length.hasRemaining())) {
            error(GL_INVALID_VALUE);
            return 0;
        }
        if (length != null) length.put(length.position(), 1);
        return value(pname);
    }

    public static synchronized void glGetSynciv(long sync, int pname, int[] length, int[] values) {
        if (!validQuery(sync, pname)) return;
        if (values == null || length != null && length.length == 0) {
            error(GL_INVALID_VALUE);
            return;
        }
        int count = values.length == 0 ? 0 : 1;
        if (count != 0) values[0] = value(pname);
        if (length != null) length[0] = count;
    }

    public static synchronized void glGetSynciv(long sync, int pname, IntBuffer length, IntBuffer values) {
        if (!validQuery(sync, pname)) return;
        if (values == null || values.isReadOnly()
                || length != null && (length.isReadOnly() || !length.hasRemaining())) {
            error(GL_INVALID_VALUE);
            return;
        }
        int count = values.hasRemaining() ? 1 : 0;
        if (count != 0) values.put(values.position(), value(pname));
        if (length != null) length.put(length.position(), count);
    }

    public static synchronized void nglGetSynciv(long sync, int pname, int bufSize, long length, long values) {
        if (!validQuery(sync, pname)) return;
        if (bufSize < 0 || bufSize > 0 && values == 0L) {
            error(GL_INVALID_VALUE);
            return;
        }
        int count = bufSize == 0 ? 0 : 1;
        if (count != 0) MemoryUtil.memPutInt(values, value(pname));
        if (length != 0L) MemoryUtil.memPutInt(length, count);
    }

    private static boolean valid(long sync) {
        if (LIVE.contains(sync)) return true;
        error(GL_INVALID_VALUE);
        return false;
    }

    private static boolean validQuery(long sync, int pname) {
        if (!valid(sync)) return false;
        if (pname == GL_OBJECT_TYPE || pname == GL_SYNC_CONDITION
                || pname == GL_SYNC_STATUS || pname == GL_SYNC_FLAGS) return true;
        error(GL_INVALID_ENUM);
        return false;
    }

    private static int value(int pname) {
        return switch (pname) {
            case GL_OBJECT_TYPE -> GL_SYNC_FENCE;
            case GL_SYNC_CONDITION -> GL_SYNC_GPU_COMMANDS_COMPLETE;
            case GL_SYNC_STATUS -> GL_SIGNALED;
            case GL_SYNC_FLAGS -> 0;
            default -> throw new AssertionError("Unvalidated sync query");
        };
    }

    private static void error(int error) {
        VRenderSystem.getCompatState().errors().record(error);
    }
}
