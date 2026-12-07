package net.vulkanmod.integration.opengl;

import org.lwjgl.PointerBuffer;
import org.lwjgl.system.Callback;
import org.lwjgl.system.CallbackI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.libffi.FFICIF;
import org.lwjgl.system.libffi.LibFFI;
import java.nio.ByteBuffer;
import static org.lwjgl.opengl.GL32.*;

/** Real libffi closure, native argument memory and GL sync semantics; no GL context or renderer. */
public final class NativeAbiRegressionTest {
    private static int assertions;
    private static long expectedTimeout, expectedHandle;
    private static int expectedFlags;
    private static void check(boolean value, String message) {
        assertions++; if (!value) throw new AssertionError(message);
    }
    private static final class WaitCallback extends Callback implements CallbackI {
        private final FFICIF cif;
        WaitCallback(FFICIF cif) { super(cif); this.cif=cif; }
        @Override public FFICIF getCallInterface() { return cif; }
        @Override public void callback(long ret, long args) {
            long handle=GlNativeCall.pointerArg(args,0);
            int flags=GlNativeCall.intArg(args,1);
            long timeout=GlNativeCall.longArg(args,2);
            check(handle==expectedHandle,"GLsync pointer argument preserved");
            check(flags==expectedFlags,"flags argument preserved");
            check(timeout==expectedTimeout,"fixed uint64 timeout preserves all bits");
            GlNativeCall.returnInt(ret,GlSyncObjects.glClientWaitSync(handle,flags,timeout));
        }
    }
    public static void main(String[] args) {
        check(GlNativeKind.UINT64.ffiType().size()==8,"uint64 FFI size is fixed eight bytes");
        check(GlNativeKind.POINTER.ffiType().size()==PointerBuffer.POINTER_SIZE,"GLsync is pointer shaped");
        var signature=GlNativeSignature.of(GlNativeKind.SINT32,GlNativeKind.POINTER,GlNativeKind.SINT32,GlNativeKind.UINT64);
        var copy=signature.argumentKinds(); copy[2]=GlNativeKind.SINT32;
        check(signature.argumentKinds()[2]==GlNativeKind.UINT64,"signature metadata is immutable");
        long handle=GlSyncObjects.glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE,0);
        check(handle!=0,"real sync object created after completion boundary");
        try (FFICIF cif=signature.createCif(); WaitCallback callback=new WaitCallback(cif); MemoryStack stack=MemoryStack.stackPush()) {
            check(cif.nargs()==3,"native wait signature has exactly three arguments");
            var handleMemory=stack.pointers(handle);
            var flagMemory=stack.ints(0);
            var timeoutMemory=stack.longs(0);
            PointerBuffer nativeArgs=stack.pointers(org.lwjgl.system.MemoryUtil.memAddress(handleMemory),
                    org.lwjgl.system.MemoryUtil.memAddress(flagMemory),org.lwjgl.system.MemoryUtil.memAddress(timeoutMemory));
            ByteBuffer result=stack.malloc(8);
            expectedHandle=handle;
            for(long timeout:new long[]{0,1,0x123456789abcdefL,Long.MAX_VALUE,Long.MIN_VALUE,-1L}) {
                expectedTimeout=timeout;timeoutMemory.put(0,timeout);
                for(int flags:new int[]{0,GL_SYNC_FLUSH_COMMANDS_BIT}) {
                    expectedFlags=flags;flagMemory.put(0,flags);
                    LibFFI.ffi_call(cif,callback.address(),result,nativeArgs);
                    check(result.getInt(0)==GL_ALREADY_SIGNALED,"real native wait returns actual completed status");
                }
            }
        }
        GlSyncObjects.glDeleteSync(handle);
        check(net.vulkanmod.vulkan.VRenderSystem.getCompatState().errors().getAndClear()==GL_NO_ERROR,"ABI calls have no GL errors");
        System.out.println("PASS real native sync ABI assertions="+assertions);
    }
}
