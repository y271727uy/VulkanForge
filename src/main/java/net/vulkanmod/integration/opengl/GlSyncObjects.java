package net.vulkanmod.integration.opengl;

import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.system.MemoryUtil;

import java.nio.IntBuffer;
import java.util.HashMap;
import java.util.Map;

import static org.lwjgl.opengl.GL32.*;

/**
 * GL sync objects for the compatibility provider's single submission queue. A fence remembers the serial of the
 * command buffer being recorded when it was created: everything issued before it is submitted with that serial, so
 * the fence is signaled once that submission completes. Polling never blocks; only a client wait with a non-zero
 * timeout on an unsignaled fence completes the recorded work synchronously.
 */
public final class GlSyncObjects {
    /** Serial whose completion signals the fence; {@link #SIGNALED} for fences completed at creation. */
    private static final Map<Long, Long> LIVE = new HashMap<>();
    private static final long SIGNALED = Long.MIN_VALUE;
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
        long serial;
        Renderer renderer = Renderer.getInstance();
        if (renderer != null && Renderer.isRecording()) {
            serial = renderer.recordingSerial();
        } else {
            // Outside frame recording there is no serial covering earlier work: complete it now instead.
            try {
                GlFrameSync.finish();
            } catch (RuntimeException failure) {
                error(GL_INVALID_OPERATION);
                return 0L;
            }
            serial = SIGNALED;
        }
        long handle = nextHandle++;
        try { LIVE.put(handle, serial); }
        catch (OutOfMemoryError failure) { error(GL_OUT_OF_MEMORY); return 0L; }
        return handle;
    }

    /** Arbitrary values (including zero and deleted handles) are not errors for glIsSync. */
    public static synchronized boolean glIsSync(long sync) {
        return LIVE.containsKey(sync);
    }

    public static synchronized void glDeleteSync(long sync) {
        if (sync != 0L && LIVE.remove(sync) == null) error(GL_INVALID_VALUE);
    }

    public static synchronized int glClientWaitSync(long sync, int flags, long timeout) {
        if (!valid(sync)) return GL_WAIT_FAILED;
        if ((flags & ~GL_SYNC_FLUSH_COMMANDS_BIT) != 0) {
            error(GL_INVALID_VALUE);
            return GL_WAIT_FAILED;
        }
        if (signaled(sync)) return GL_ALREADY_SIGNALED;
        // timeout is GLuint64: negative Java longs are valid unsigned durations, NOT errors. A zero timeout only
        // polls. The flush bit needs no work: the recorded commands are submitted at the end of the frame anyway.
        if (timeout == 0L) return GL_TIMEOUT_EXPIRED;
        // Any non-zero wait: the work is still being recorded (or in flight), so complete it now.
        try {
            GlFrameSync.finish();
        } catch (RuntimeException failure) {
            error(GL_INVALID_OPERATION);
            return GL_WAIT_FAILED;
        }
        LIVE.put(sync, SIGNALED);
        return GL_CONDITION_SATISFIED;
    }

    public static synchronized void glWaitSync(long sync, int flags, long timeout) {
        if (!valid(sync)) return;
        if (flags != 0 || timeout != GL_TIMEOUT_IGNORED) {
            error(GL_INVALID_VALUE);
            return;
        }
        // No server-side barrier is required: all compatibility work is submitted to one queue in order.
    }

    public static synchronized int glGetSynci(long sync, int pname) {
        if (!validQuery(sync, pname)) return 0;
        return value(sync, pname);
    }

    public static synchronized int glGetSynci(long sync, int pname, IntBuffer length) {
        if (!validQuery(sync, pname)) return 0;
        if (length != null && (length.isReadOnly() || !length.hasRemaining())) {
            error(GL_INVALID_VALUE);
            return 0;
        }
        if (length != null) length.put(length.position(), 1);
        return value(sync, pname);
    }

    public static synchronized void glGetSynciv(long sync, int pname, int[] length, int[] values) {
        if (!validQuery(sync, pname)) return;
        if (values == null || length != null && length.length == 0) {
            error(GL_INVALID_VALUE);
            return;
        }
        int count = values.length == 0 ? 0 : 1;
        if (count != 0) values[0] = value(sync, pname);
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
        if (count != 0) values.put(values.position(), value(sync, pname));
        if (length != null) length.put(length.position(), count);
    }

    public static synchronized void nglGetSynciv(long sync, int pname, int bufSize, long length, long values) {
        if (!validQuery(sync, pname)) return;
        if (bufSize < 0 || bufSize > 0 && values == 0L) {
            error(GL_INVALID_VALUE);
            return;
        }
        int count = bufSize == 0 ? 0 : 1;
        if (count != 0) MemoryUtil.memPutInt(values, value(sync, pname));
        if (length != 0L) MemoryUtil.memPutInt(length, count);
    }

    private static boolean signaled(long sync) {
        long serial = LIVE.get(sync);
        if (serial == SIGNALED) return true;
        Renderer renderer = Renderer.getInstance();
        if (renderer == null || !renderer.isSubmissionComplete(serial)) return false;
        LIVE.put(sync, SIGNALED);
        return true;
    }

    private static boolean valid(long sync) {
        if (LIVE.containsKey(sync)) return true;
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

    private static int value(long sync, int pname) {
        return switch (pname) {
            case GL_OBJECT_TYPE -> GL_SYNC_FENCE;
            case GL_SYNC_CONDITION -> GL_SYNC_GPU_COMMANDS_COMPLETE;
            case GL_SYNC_STATUS -> signaled(sync) ? GL_SIGNALED : GL_UNSIGNALED;
            case GL_SYNC_FLAGS -> 0;
            default -> throw new AssertionError("Unvalidated sync query");
        };
    }

    private static void error(int error) {
        VRenderSystem.getCompatState().errors().record(error);
    }
}
