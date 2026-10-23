package net.vulkanmod.api.raytracing;

/** Immutable SPIR-V bytes and entry point; full module validation occurs at pipeline creation. */
public record RayTracingShaderCode(byte[] spirv, String entryPoint) {
    public RayTracingShaderCode {
        if (spirv == null || spirv.length < 20 || spirv.length % 4 != 0) {
            throw invalid("SPIR-V must contain a complete header and whole 4-byte words");
        }
        spirv = spirv.clone();
        boolean littleEndian = spirv[0] == 0x03 && spirv[1] == 0x02
                && spirv[2] == 0x23 && spirv[3] == 0x07;
        boolean bigEndian = spirv[0] == 0x07 && spirv[1] == 0x23
                && spirv[2] == 0x02 && spirv[3] == 0x03;
        if (!littleEndian && !bigEndian) {
            throw invalid("SPIR-V magic is invalid");
        }
        if (entryPoint == null || entryPoint.isBlank() || entryPoint.indexOf('\0') >= 0) {
            throw invalid("Shader entry point must be nonblank and contain no NUL characters");
        }
    }

    public RayTracingShaderCode(byte[] spirv) {
        this(spirv, "main");
    }

    @Override
    public byte[] spirv() {
        return spirv.clone();
    }

    private static RayTracingException invalid(String diagnostic) {
        return new RayTracingException(RayTracingFailure.INVALID_SHADER, diagnostic);
    }
}
