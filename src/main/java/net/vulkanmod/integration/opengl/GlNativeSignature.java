package net.vulkanmod.integration.opengl;

import org.lwjgl.system.libffi.FFICIF;
import org.lwjgl.system.libffi.LibFFI;

import java.util.Arrays;

/** Exact C-facing signature metadata for one generated LWJGL entry point. */
public record GlNativeSignature(GlNativeKind returnKind, GlNativeKind[] argumentKinds) {
    public GlNativeSignature {
        argumentKinds = argumentKinds.clone();
    }

    public static GlNativeSignature of(GlNativeKind returnKind, GlNativeKind... arguments) {
        return new GlNativeSignature(returnKind, arguments);
    }

    public FFICIF createCif() {
        return org.lwjgl.system.APIUtil.apiCreateCIF(
                LibFFI.FFI_DEFAULT_ABI,
                returnKind.ffiType(),
                Arrays.stream(argumentKinds).map(GlNativeKind::ffiType).toArray(org.lwjgl.system.libffi.FFIType[]::new)
        );
    }

    @Override
    public GlNativeKind[] argumentKinds() {
        return argumentKinds.clone();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof GlNativeSignature that)) return false;
        return returnKind == that.returnKind && Arrays.equals(argumentKinds, that.argumentKinds);
    }

    @Override
    public int hashCode() {
        return 31 * returnKind.hashCode() + Arrays.hashCode(argumentKinds);
    }
}
