# GuideME early configuration / coremod regressions

From the repository root, offline and without Gradle or a game:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File tests/guideme-config/run.ps1
```

The execution policy applies only to this child process; no user or machine setting is changed. The runner uses existing JDK 17, ASM 9.8 and Nashorn 15.4 jars in the established D-drive Gradle cache. Missing/ambiguous dependencies fail instead of downloading. Fresh class output stays under `build/guideme-config-tests`.

## Real inputs

- Compiles the real `GuideMeConfigBridge.java` against strict isolated Forge boundary stubs. An unloaded stub `BooleanValue.get()` throws: only `getDefault()` can legitimately satisfy an early read.
- Runs the real production coremod JS and shipped profiles/mappings through Nashorn with the ClassFilter allowlists extracted from cached Forge coremods 5.2.4 source. No copied/reimplemented transformer.
- Uses the existing test-only ASMAPI boundary without modifying it or putting actual Forge ASMAPI on the test classpath.
- Constructs the five real-shaped `GuideMEClient` getters, then verifies and loads the transformed bytecode with ASM and JVM `-Xverify:all`.

## Coverage

- All five audited getter names/descriptors and their declared defaults: false, false, true, true, false.
- Unloaded defaults, loaded opposite user values, changes after a previous read and unload/reload branch changes; no caching/writeback or early `get()`.
- Null value, absent/wrong mod or side, multiple distinct GuideME CLIENT specs and unsupported spec type fail explicitly. Duplicate file entries pointing to the same spec are not ambiguous.
- A loaded getter failure propagates the original exception; failed reads do not inflate successful read counters.
- The virtual receiver becomes the explicit static parameter exactly once. Post-call Boolean cast/unbox remains valid; output is bytecode-idempotent on a second transform.
- Non-GuideME classes (including other admitted mod profiles), unrelated methods, getter descriptor mismatches, wrong owner/name/return descriptor/opcode/interface flags are not rewritten.
- Real unresolved/client/OpenGL gates and manual disabled switch remain in effect. MUI native bridge does not globally exclude GuideME.

## Limits

This does not run the real Forge config loader, page reload, GuideME rendering, OpenGL/Vulkan or a client. It proves the production bridge and bytecode boundary under deterministic stubs, not full mod compatibility. SDM Core and its Vulkan renderer are not modified by these tests. Actual page acceptance must use a real loaded GuideME guide/document and original GuideScreen; no player is inherently required by that screen path.
