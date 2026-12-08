package net.vulkanmod.integration.opengl;

import org.lwjgl.system.Pointer;
import org.lwjgl.system.libffi.FFIType;
import org.lwjgl.system.libffi.LibFFI;

public enum GlNativeKind {
    VOID,
    SINT16,
    SINT32,
    UINT64,
    UINT8,
    FLOAT,
    DOUBLE,
    POINTER,
    POINTER_SIZED

    ;

    FFIType ffiType() {
        return switch (this) {
            case VOID -> LibFFI.ffi_type_void;
            case SINT16 -> LibFFI.ffi_type_sint16;
            case SINT32 -> LibFFI.ffi_type_sint32;
            case UINT64 -> LibFFI.ffi_type_uint64;
            case UINT8 -> LibFFI.ffi_type_uint8;
            case FLOAT -> LibFFI.ffi_type_float;
            case DOUBLE -> LibFFI.ffi_type_double;
            case POINTER -> LibFFI.ffi_type_pointer;
            case POINTER_SIZED -> Pointer.POINTER_SIZE == 8 ? LibFFI.ffi_type_sint64 : LibFFI.ffi_type_sint32;
        };
    }
}
