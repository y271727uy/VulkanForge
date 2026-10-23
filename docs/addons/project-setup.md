# Project setup

VulkanMod currently ships this API in the Forge 1.20.1 mod JAR. During addon
development, put the matching VulkanMod JAR in `libs/` and use it as a
compile-only dependency so the addon does not bundle a second VulkanMod copy.

```groovy
repositories {
    mavenCentral()
}

dependencies {
    compileOnly files('libs/VulkanMod_Forge_1.20.1-0.8-forge-1.20.1-all.jar')
}
```

Declare the runtime dependency in the addon's `src/main/resources/META-INF/
mods.toml`:

```toml
[[dependencies.example_addon]]
modId="vulkanmod"
mandatory=true
versionRange="[0.8,)"
ordering="AFTER"
side="CLIENT"
```

The Forge dependency check identifies the installed mod. The API metadata
check separately verifies that the extension's `apiVersion` is compatible.
Build the addon with `gradlew build`, then place both the addon JAR and the
matching VulkanMod JAR in a normal Forge `mods/` directory. Do not use a
`runClient` development classpath as release proof; test the packaged addon in
the same layout users will run.
