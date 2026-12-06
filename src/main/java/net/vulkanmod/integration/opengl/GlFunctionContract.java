package net.vulkanmod.integration.opengl;

/** Registry metadata is retained even when a function is deliberately absent. */
public record GlFunctionContract(
        String name,
        GlNativeSignature signature,
        GlContractStatus status,
        GlThreadPolicy threadPolicy,
        boolean advertised,
        GlFunctionHandler handler
) {
    public GlFunctionContract {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("name");
        if (signature == null || status == null || threadPolicy == null) throw new NullPointerException("contract metadata");
        if (advertised && (handler == null || !isAdvertisable(status))) {
            throw new IllegalArgumentException("Only implemented contracts may be advertised: " + name);
        }
    }

    private static boolean isAdvertisable(GlContractStatus status) {
        return status == GlContractStatus.EXACT || status == GlContractStatus.VULKAN_TRANSLATED
                || status == GlContractStatus.EMULATED;
    }
}
