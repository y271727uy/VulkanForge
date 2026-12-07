# ImmediatelyFast Vulkan compatibility regression

Run from the repository root:

```powershell
.\tests\immediatelyfast\run.ps1
```

Uses the existing JDK 17 on D: and the local `libs/ImmediatelyFast-Forge-1.5.5+1.20.4.jar`. Does not download dependencies, run Gradle, copy mods into a client, launch Minecraft, or create a graphics context. Test classes are emitted into a unique directory below `build/immediatelyfast-tests/`.

## Coverage

- Runs the production `OpenGlOnlyMixinGate` with a signature-compatible MixinSquared registrar fixture. Verifies cancellation of all 39 common/Forge mixins declared in the real JAR, existing rules, exact package boundaries, and exclusion of the mod entrypoint, plugin and API classes.
- Runs production `ImmediatelyFastApiBridge.install()` against the real JAR's one-shot API registry. The original API has a batching getter that throws: every wrapped batching call must remain independent of the original rendering code.
- Checks both configuration views, forced feature states, delegation of other types/keys, unchanged original views, idempotence and one-time logging.
- **Static source checks only:** optional-mod/OpenGL guards, client registration, constructor-tail hook, no constructor cancellation and compile-only dependency.

## Limits

The gate fixture does not run the MixinSquared transformer. Static wiring checks do not prove actual Mixin transformation order or Forge module reflective access. The registry test runs on the JVM classpath, not Forge's module layer. No real OpenGL/Vulkan launch, menu, world or third-party mod API consumer is exercised. Cached references acquired before the constructor-tail hook cannot be replaced by the wrapper. A real client launch with an explicitly installed ImmediatelyFast is needed to validate those integration paths.
