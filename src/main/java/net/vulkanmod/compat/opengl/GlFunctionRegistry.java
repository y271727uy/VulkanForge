package net.vulkanmod.compat.opengl;

import org.lwjgl.system.MemoryUtil;
import net.vulkanmod.Initializer;

import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Explicit whitelist and lazy address cache for the semantic provider. */
public final class GlFunctionRegistry {
    private final Map<String, GlFunctionContract> contracts = new LinkedHashMap<>();
    private final Map<String, Long> addresses = new LinkedHashMap<>();
    private final GlProviderDiagnostics diagnostics;
    private final GlNativeTrampolineManager trampolines;
    private final GlProviderStrings strings;
    private boolean shutdown;

    public GlFunctionRegistry(GlProviderDiagnostics diagnostics) {
        this(diagnostics, GlProviderStrings.EMPTY);
    }

    public GlFunctionRegistry(GlProviderDiagnostics diagnostics, GlProviderStrings strings) {
        this.diagnostics = diagnostics;
        this.strings = strings;
        this.trampolines = new GlNativeTrampolineManager(diagnostics);
        registerDefaults();
    }

    public void register(GlFunctionContract contract) {
        if (contracts.putIfAbsent(contract.name(), contract) != null) {
            throw new IllegalArgumentException("Duplicate GL contract: " + contract.name());
        }
    }

    public long getFunctionAddress(CharSequence functionName) {
        return resolve(functionName == null ? "" : functionName.toString());
    }

    public long getFunctionAddress(ByteBuffer functionName) {
        if (functionName == null) return 0L;
        ByteBuffer copy = functionName.duplicate();
        StringBuilder name = new StringBuilder(copy.remaining());
        while (copy.hasRemaining()) {
            byte value = copy.get();
            if (value == 0) break;
            name.append((char) (value & 0xFF));
        }
        return resolve(name.toString());
    }

    public GlFunctionContract contract(String name) {
        return contracts.get(name);
    }

    public Map<String, GlFunctionContract> contracts() {
        return Collections.unmodifiableMap(contracts);
    }

    public long advertisedCount() {
        return contracts.values().stream().filter(GlFunctionContract::advertised).count();
    }

    public int liveTrampolineCount() {
        return trampolines.liveCount();
    }

    public void shutdown() {
        if (shutdown) return;
        shutdown = true;
        trampolines.free();
        addresses.clear();
    }

    private long resolve(String name) {
        diagnostics.addressRequest();
        if (shutdown) return 0L;
        Long cached = addresses.get(name);
        if (cached != null) return cached;

        GlFunctionContract contract = contracts.get(name);
        if (contract == null || !contract.advertised()) {
            if (diagnostics.missingRequest(name)) {
                Initializer.LOGGER.debug("VulkanMod semantic GL provider did not advertise {}", name);
            }
            addresses.put(name, 0L);
            return 0L;
        }

        long address = trampolines.resolve(contract);
        diagnostics.advertisedHit();
        addresses.put(name, address);
        return address;
    }

    private void registerDefaults() {
        GlNativeSignature voidInt = GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.SINT32);
        GlNativeSignature voidTwoInt = GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.SINT32, GlNativeKind.SINT32);
        GlNativeSignature voidThreeInt = GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.SINT32, GlNativeKind.SINT32, GlNativeKind.SINT32);
        GlNativeSignature voidFourInt = GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.SINT32, GlNativeKind.SINT32,
                GlNativeKind.SINT32, GlNativeKind.SINT32);
        GlNativeSignature voidFiveInt = GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.SINT32, GlNativeKind.SINT32,
                GlNativeKind.SINT32, GlNativeKind.SINT32, GlNativeKind.SINT32);
        GlNativeSignature voidFourFloat = GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.FLOAT, GlNativeKind.FLOAT,
                GlNativeKind.FLOAT, GlNativeKind.FLOAT);
        GlNativeSignature voidTwoFloat = GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.FLOAT, GlNativeKind.FLOAT);
        GlNativeSignature voidDouble = GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.DOUBLE);
        GlNativeSignature voidIntPointer = GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.SINT32, GlNativeKind.POINTER);
        GlNativeSignature voidTwoIntPointer = GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.SINT32,
                GlNativeKind.SINT32, GlNativeKind.POINTER);
        GlNativeSignature voidThreeIntPointer = GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.SINT32,
                GlNativeKind.SINT32, GlNativeKind.SINT32, GlNativeKind.POINTER);
        GlNativeSignature voidEightIntPointer = GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.SINT32,
                GlNativeKind.SINT32, GlNativeKind.SINT32, GlNativeKind.SINT32, GlNativeKind.SINT32,
                GlNativeKind.SINT32, GlNativeKind.SINT32, GlNativeKind.SINT32, GlNativeKind.POINTER);
        GlNativeSignature voidPointerSized = GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.SINT32,
                GlNativeKind.POINTER_SIZED, GlNativeKind.POINTER, GlNativeKind.SINT32);
        GlNativeSignature pointerInt = GlNativeSignature.of(GlNativeKind.POINTER, GlNativeKind.SINT32);
        GlNativeSignature pointerTwoInt = GlNativeSignature.of(GlNativeKind.POINTER, GlNativeKind.SINT32, GlNativeKind.SINT32);
        GlNativeSignature intNoArgs = GlNativeSignature.of(GlNativeKind.SINT32);
        GlNativeSignature intInt = GlNativeSignature.of(GlNativeKind.SINT32, GlNativeKind.SINT32);
        GlNativeSignature booleanInt = GlNativeSignature.of(GlNativeKind.UINT8, GlNativeKind.SINT32);

        add("glGetError", intNoArgs, GlContractStatus.EXACT, GlThreadPolicy.ANY_THREAD,
                (context, args, ret) -> GlNativeCall.returnInt(ret, context.getError()));
        add("glGetIntegerv", voidIntPointer, GlContractStatus.EXACT, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatQueries.writeInteger(GlNativeCall.intArg(args, 0), GlNativeCall.pointerArg(args, 1)));
        add("glGetString", pointerInt, GlContractStatus.EMULATED, GlThreadPolicy.ANY_THREAD,
                (context, args, ret) -> GlNativeCall.returnPointer(ret, strings.getString(GlNativeCall.intArg(args, 0), context)));
        add("glGetStringi", pointerTwoInt, GlContractStatus.EMULATED, GlThreadPolicy.ANY_THREAD,
                (context, args, ret) -> GlNativeCall.returnPointer(ret, strings.getStringi(
                        GlNativeCall.intArg(args, 0), GlNativeCall.intArg(args, 1), context)));

        add("glEnable", voidInt, GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.enable(GlNativeCall.intArg(args, 0)));
        add("glDisable", voidInt, GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.disable(GlNativeCall.intArg(args, 0)));
        add("glIsEnabled", booleanInt, GlContractStatus.EXACT, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlNativeCall.returnBoolean(ret, GlCompatFunctions.isEnabled(GlNativeCall.intArg(args, 0))));
        add("glViewport", voidFourInt, GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.viewport(GlNativeCall.intArg(args, 0), GlNativeCall.intArg(args, 1),
                        GlNativeCall.intArg(args, 2), GlNativeCall.intArg(args, 3)));
        add("glScissor", voidFourInt, GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.scissor(GlNativeCall.intArg(args, 0), GlNativeCall.intArg(args, 1),
                        GlNativeCall.intArg(args, 2), GlNativeCall.intArg(args, 3)));
        add("glDepthMask", GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.UINT8), GlContractStatus.VULKAN_TRANSLATED,
                GlThreadPolicy.RENDER_THREAD_ONLY, (context, args, ret) -> GlCompatFunctions.depthMask(GlNativeCall.booleanArg(args, 0)));
        add("glDepthFunc", voidInt, GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.depthFunc(GlNativeCall.intArg(args, 0)));
        add("glColorMask", GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.UINT8, GlNativeKind.UINT8,
                        GlNativeKind.UINT8, GlNativeKind.UINT8), GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.colorMask(GlNativeCall.booleanArg(args, 0), GlNativeCall.booleanArg(args, 1),
                        GlNativeCall.booleanArg(args, 2), GlNativeCall.booleanArg(args, 3)));
        add("glCullFace", voidInt, GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.cullFace(GlNativeCall.intArg(args, 0)));
        add("glFrontFace", voidInt, GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.frontFace(GlNativeCall.intArg(args, 0)));
        add("glPolygonOffset", voidTwoFloat, GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.polygonOffset(GlNativeCall.floatArg(args, 0), GlNativeCall.floatArg(args, 1)));
        add("glClearColor", voidFourFloat, GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.clearColor(GlNativeCall.floatArg(args, 0), GlNativeCall.floatArg(args, 1),
                        GlNativeCall.floatArg(args, 2), GlNativeCall.floatArg(args, 3)));
        add("glClearDepth", voidDouble, GlContractStatus.EXACT, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.clearDepth(GlNativeCall.doubleArg(args, 0)));
        add("glClearStencil", voidInt, GlContractStatus.EXACT, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.clearStencil(GlNativeCall.intArg(args, 0)));
        add("glClear", voidInt, GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.clear(GlNativeCall.intArg(args, 0)));
        add("glBlendFunc", voidTwoInt, GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.blendFunc(GlNativeCall.intArg(args, 0), GlNativeCall.intArg(args, 1)));
        add("glBlendFuncSeparate", GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.SINT32, GlNativeKind.SINT32,
                        GlNativeKind.SINT32, GlNativeKind.SINT32), GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.blendFuncSeparate(GlNativeCall.intArg(args, 0), GlNativeCall.intArg(args, 1),
                        GlNativeCall.intArg(args, 2), GlNativeCall.intArg(args, 3)));
        add("glBlendEquation", voidInt, GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.blendEquation(GlNativeCall.intArg(args, 0)));
        add("glBlendEquationSeparate", voidTwoInt, GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.blendEquationSeparate(GlNativeCall.intArg(args, 0), GlNativeCall.intArg(args, 1)));
        add("glStencilFunc", GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.SINT32, GlNativeKind.SINT32,
                        GlNativeKind.SINT32), GlContractStatus.EXACT, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.stencilFunc(GlNativeCall.intArg(args, 0), GlNativeCall.intArg(args, 1), GlNativeCall.intArg(args, 2)));
        add("glStencilMask", voidInt, GlContractStatus.EXACT, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.stencilMask(GlNativeCall.intArg(args, 0)));
        add("glStencilOp", GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.SINT32, GlNativeKind.SINT32,
                        GlNativeKind.SINT32), GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.stencilOp(GlNativeCall.intArg(args, 0), GlNativeCall.intArg(args, 1), GlNativeCall.intArg(args, 2)));

        add("glActiveTexture", voidInt, GlContractStatus.EXACT, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.activeTexture(GlNativeCall.intArg(args, 0)));
        add("glBindTexture", voidTwoInt, GlContractStatus.EMULATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.bindTexture(GlNativeCall.intArg(args, 0), GlNativeCall.intArg(args, 1)));
        add("glPixelStorei", voidTwoInt, GlContractStatus.EXACT, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.pixelStore(GlNativeCall.intArg(args, 0), GlNativeCall.intArg(args, 1)));
        add("glTexParameteri", voidThreeInt, GlContractStatus.EMULATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.texParameter(GlNativeCall.intArg(args, 0), GlNativeCall.intArg(args, 1), GlNativeCall.intArg(args, 2)));
        add("glTexParameterf", GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.SINT32, GlNativeKind.SINT32,
                        GlNativeKind.FLOAT), GlContractStatus.EMULATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.texParameterf(GlNativeCall.intArg(args, 0), GlNativeCall.intArg(args, 1), GlNativeCall.floatArg(args, 2)));
        add("glGenTextures", voidIntPointer, GlContractStatus.EMULATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.genTextures(GlNativeCall.intArg(args, 0), GlNativeCall.pointerArg(args, 1)));
        add("glDeleteTextures", voidIntPointer, GlContractStatus.EMULATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.deleteTextures(GlNativeCall.intArg(args, 0), GlNativeCall.pointerArg(args, 1)));
        add("glTexImage2D", voidEightIntPointer, GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.texImage2D(GlNativeCall.intArg(args, 0), GlNativeCall.intArg(args, 1),
                        GlNativeCall.intArg(args, 2), GlNativeCall.intArg(args, 3), GlNativeCall.intArg(args, 4), GlNativeCall.intArg(args, 5),
                        GlNativeCall.intArg(args, 6), GlNativeCall.intArg(args, 7), GlNativeCall.pointerArg(args, 8)));
        add("glTexSubImage2D", voidEightIntPointer, GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.texSubImage2D(GlNativeCall.intArg(args, 0), GlNativeCall.intArg(args, 1),
                        GlNativeCall.intArg(args, 2), GlNativeCall.intArg(args, 3), GlNativeCall.intArg(args, 4), GlNativeCall.intArg(args, 5),
                        GlNativeCall.intArg(args, 6), GlNativeCall.intArg(args, 7), GlNativeCall.pointerArg(args, 8)));
        add("glGetTexParameteriv", voidTwoIntPointer, GlContractStatus.EXACT, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.getTexParameteriv(GlNativeCall.intArg(args, 0), GlNativeCall.intArg(args, 1), GlNativeCall.pointerArg(args, 2)));
        add("glGetTexLevelParameteriv", voidThreeIntPointer, GlContractStatus.EXACT, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.getTexLevelParameteriv(GlNativeCall.intArg(args, 0), GlNativeCall.intArg(args, 1),
                        GlNativeCall.intArg(args, 2), GlNativeCall.pointerArg(args, 3)));
        add("glGenerateMipmap", voidInt, GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.generateMipmap(GlNativeCall.intArg(args, 0)));

        add("glGenBuffers", voidIntPointer, GlContractStatus.EMULATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.genBuffers(GlNativeCall.intArg(args, 0), GlNativeCall.pointerArg(args, 1)));
        add("glDeleteBuffers", voidIntPointer, GlContractStatus.EMULATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.deleteBuffers(GlNativeCall.intArg(args, 0), GlNativeCall.pointerArg(args, 1)));
        add("glBindBuffer", voidTwoInt, GlContractStatus.EMULATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.bindBuffer(GlNativeCall.intArg(args, 0), GlNativeCall.intArg(args, 1)));
        add("glBufferData", voidPointerSized, GlContractStatus.EMULATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.bufferData(GlNativeCall.intArg(args, 0), GlNativeCall.pointerSizedArg(args, 1),
                        GlNativeCall.pointerArg(args, 2), GlNativeCall.intArg(args, 3)));

        add("glGenFramebuffers", voidIntPointer, GlContractStatus.EMULATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.genFramebuffers(GlNativeCall.intArg(args, 0), GlNativeCall.pointerArg(args, 1)));
        add("glDeleteFramebuffers", voidIntPointer, GlContractStatus.EMULATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.deleteFramebuffers(GlNativeCall.intArg(args, 0), GlNativeCall.pointerArg(args, 1)));
        add("glBindFramebuffer", voidTwoInt, GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.bindFramebuffer(GlNativeCall.intArg(args, 0), GlNativeCall.intArg(args, 1)));
        add("glFramebufferTexture2D", voidFiveInt, GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.framebufferTexture2D(GlNativeCall.intArg(args, 0), GlNativeCall.intArg(args, 1),
                        GlNativeCall.intArg(args, 2), GlNativeCall.intArg(args, 3), GlNativeCall.intArg(args, 4)));
        add("glFramebufferRenderbuffer", voidFourInt, GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.framebufferRenderbuffer(GlNativeCall.intArg(args, 0), GlNativeCall.intArg(args, 1),
                        GlNativeCall.intArg(args, 2), GlNativeCall.intArg(args, 3)));
        add("glCheckFramebufferStatus", intInt, GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlNativeCall.returnInt(ret, GlCompatFunctions.checkFramebufferStatus(GlNativeCall.intArg(args, 0))));
        add("glGenRenderbuffers", voidIntPointer, GlContractStatus.EMULATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.genRenderbuffers(GlNativeCall.intArg(args, 0), GlNativeCall.pointerArg(args, 1)));
        add("glDeleteRenderbuffers", voidIntPointer, GlContractStatus.EMULATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.deleteRenderbuffers(GlNativeCall.intArg(args, 0), GlNativeCall.pointerArg(args, 1)));
        add("glBindRenderbuffer", voidTwoInt, GlContractStatus.EMULATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.bindRenderbuffer(GlNativeCall.intArg(args, 0), GlNativeCall.intArg(args, 1)));
        add("glRenderbufferStorage", voidFourInt, GlContractStatus.VULKAN_TRANSLATED, GlThreadPolicy.RENDER_THREAD_ONLY,
                (context, args, ret) -> GlCompatFunctions.renderbufferStorage(GlNativeCall.intArg(args, 0), GlNativeCall.intArg(args, 1),
                        GlNativeCall.intArg(args, 2), GlNativeCall.intArg(args, 3)));

        registerUnsupported("glCreateShader", intInt);
        registerUnsupported("glShaderSource", voidThreeIntPointer);
        registerUnsupported("glCompileShader", voidInt);
        registerUnsupported("glCreateProgram", intNoArgs);
        registerUnsupported("glAttachShader", voidTwoInt);
        registerUnsupported("glLinkProgram", voidInt);
        registerUnsupported("glUseProgram", voidInt);
        registerUnsupported("glGetShaderiv", voidThreeIntPointer);
        registerUnsupported("glGetProgramiv", voidThreeIntPointer);
        registerUnsupported("glDrawArrays", GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.SINT32, GlNativeKind.SINT32, GlNativeKind.SINT32));
        registerUnsupported("glDrawElements", GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.SINT32, GlNativeKind.SINT32,
                GlNativeKind.SINT32, GlNativeKind.POINTER));
        registerUnsupported("glDrawArraysInstanced", GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.SINT32, GlNativeKind.SINT32,
                GlNativeKind.SINT32, GlNativeKind.SINT32));
        registerUnsupported("glDrawElementsInstanced", GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.SINT32, GlNativeKind.SINT32,
                GlNativeKind.SINT32, GlNativeKind.POINTER, GlNativeKind.SINT32));
        registerUnsupported("glMultiDrawElementsIndirect", GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.SINT32, GlNativeKind.SINT32,
                GlNativeKind.POINTER, GlNativeKind.SINT32, GlNativeKind.SINT32));
        registerUnsupported("glVertexAttribPointer", GlNativeSignature.of(GlNativeKind.VOID, GlNativeKind.SINT32, GlNativeKind.SINT32,
                GlNativeKind.SINT32, GlNativeKind.UINT8, GlNativeKind.SINT32, GlNativeKind.SINT32, GlNativeKind.POINTER));
        registerUnsupported("glMapBuffer", GlNativeSignature.of(GlNativeKind.POINTER, GlNativeKind.SINT32, GlNativeKind.SINT32));
        registerUnsupported("glFinish", GlNativeSignature.of(GlNativeKind.VOID));
        registerUnsupported("glHint", voidTwoInt);
    }

    private void registerUnsupported(String name, GlNativeSignature signature) {
        register(new GlFunctionContract(name, signature, GlContractStatus.UNSUPPORTED, GlThreadPolicy.RENDER_THREAD_ONLY, false, null));
    }

    private void add(String name, GlNativeSignature signature, GlContractStatus status, GlThreadPolicy threadPolicy,
                     GlFunctionHandler handler) {
        register(new GlFunctionContract(name, signature, status, threadPolicy, true, handler));
    }
}
