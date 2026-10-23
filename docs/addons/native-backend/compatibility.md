# VulkanMod-Native compatibility

The existing VulkanMod-Native project can adopt the contract without moving
its JNI or C++ implementation.

| Existing feature | Phase 2.5 representation | Current status |
| --- | --- | --- |
| BackendManager | NativeBackendAccess registration/lifecycle coordinator | Migration target |
| NativeBackend | NativeBackend descriptor plus NativeBackendLifecycle | Direct conceptual mapping |
| JavaBackend fallback | UNAVAILABLE or managed backend status | Safe optional-backend path |
| JniNativeBackend | Private NativeBackend implementation | Keep inside addon |
| BackendCapabilities bitmask | NativeBackendCapabilities identifiers | Map SIMD bits |
| JAVA_NATIVE_ABI = 1 | NativeBackendMetadata.nativeAbiVersion | Descriptive ABI metadata |
| Platform.detect() | Metadata platform/architecture and initialization context | Keep addon-owned |
| NativeLibraryLoader | Private addon implementation | Not public API |
| NativeBridge and C++ | Private addon implementation | Not public API |
| Direct-buffer terrain packing | Future Native Terrain service | Not exposed in Phase 2.5 |
| profiler and telemetry | Future profiling service | Not exposed in Phase 2.5 |

The public contract does not require a rewrite of BackendManager,
JniNativeBackend, NativeBridge, or the native C++ code.
