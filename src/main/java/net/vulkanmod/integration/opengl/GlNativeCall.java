package net.vulkanmod.integration.opengl;

import org.lwjgl.PointerBuffer;
import org.lwjgl.system.APIUtil;
import org.lwjgl.system.MemoryUtil;

final class GlNativeCall {
    private GlNativeCall() {
    }

    static long argumentAddress(long args, int index) {
        return MemoryUtil.memGetAddress(args + (long) index * PointerBuffer.POINTER_SIZE);
    }

    static short shortArg(long args, int index) {
        return MemoryUtil.memGetShort(argumentAddress(args, index));
    }

    static int unsignedByteArg(long args, int index) {
        return Byte.toUnsignedInt(MemoryUtil.memGetByte(argumentAddress(args, index)));
    }

    static int intArg(long args, int index) {
        return MemoryUtil.memGetInt(argumentAddress(args, index));
    }

    static long longArg(long args, int index) {
        return MemoryUtil.memGetLong(argumentAddress(args, index));
    }

    static boolean booleanArg(long args, int index) {
        return MemoryUtil.memGetByte(argumentAddress(args, index)) != 0;
    }

    static float floatArg(long args, int index) {
        return MemoryUtil.memGetFloat(argumentAddress(args, index));
    }

    static double doubleArg(long args, int index) {
        return MemoryUtil.memGetDouble(argumentAddress(args, index));
    }

    static long pointerArg(long args, int index) {
        return MemoryUtil.memGetAddress(argumentAddress(args, index));
    }

    static long pointerSizedArg(long args, int index) {
        long address = argumentAddress(args, index);
        return PointerBuffer.POINTER_SIZE == Long.BYTES ? MemoryUtil.memGetLong(address) : MemoryUtil.memGetInt(address);
    }

    static void returnInt(long ret, int value) { APIUtil.apiClosureRet(ret, value); }
    static void returnBoolean(long ret, boolean value) { APIUtil.apiClosureRet(ret, value); }
    static void returnPointer(long ret, long value) { APIUtil.apiClosureRetP(ret, value); }
    static void returnFloat(long ret, float value) { APIUtil.apiClosureRet(ret, value); }
    static void returnDouble(long ret, double value) { APIUtil.apiClosureRet(ret, value); }
}
