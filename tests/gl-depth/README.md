# One-pixel depth readback

## CPU-only validation

From the repository root:

```powershell
python -B tests/gl-depth/run.py
```

This compiles the **real** `GlDepthReadback.java` with GPU boundaries that throw if invoked. It tests D32/D32S8 float-plane decoding, D24 low-24 UNORM and D16 unsigned UNORM, buffer positions/ranges, exact 1x1 DEPTH_COMPONENT/FLOAT contract, and GL-bottom-left to Vulkan-row conversion. It never runs Gradle, native Vulkan, a game, or downloads dependencies. A passing CPU test does **not** count as GPU readsCompleted.

## Real GPU integration (lead's single client only)

Compile `probe/DepthReadbackGpuProbe.java` only into the independent development sourceSet. Its `assertKnownDepth(glX, glY, expected, tolerance)` calls the actual public API, checks completion metadata and destination sentinels. First render/clear a real bound read-FBO to independently known nontrivial depth. Exercise at least 0.125 and 0.875 in distinguishable top/bottom regions, default main depth plus an offscreen FBO, and restore/next-draw behavior. Do not feed a fabricated readback or replace shader geometry with a fixed return value.

Public production API:

- `GlDepthReadback.readPixels(x,y,1,1,0x1902,0x1406,FloatBuffer)` writes absolutely at the buffer's current position, without changing its position/limit.
- `GlDepthReadback.diagnostics()` exposes `readsCompleted`, `failed`, `outOfBounds`.
- `GlDepthReadback.lastRead()` is null before completion, otherwise actual image/FBO/format/coordinates/value/frame metadata. Failure does not overwrite the last successful GPU result.

Unsupported size/format/type, pack-buffer or nonzero pack skips, missing depth, undefined contents, missing transfer usage and wrong thread throw Java errors. Out-of-image coordinates have GL-undefined pixel values: the public API increments only `outOfBounds` and returns before flush/copy, leaving destination, latest result, `failed`, and completion counters unchanged. It never clamps coordinates or writes fixed 1.0. The pure `vulkanY` validator still throws for out-of-range coordinates. D32S8/D24S8 copy only the DEPTH aspect, not the combined stencil bytes. The renderer must provide `flushForReadback()` which submits/waits recorded draws and starts fresh recording **without** beginning/clearing a pass; the readback restores the original draw/read binding, viewport, scissor and pipeline using LOAD continuation.
