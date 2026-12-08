# FancyMenu diagnostic

Isolated client probe for the local FancyMenu 3.9.12 Forge 1.20.1 jar. Production rendering code is not changed by this probe.

Dependencies in `run/fancymenu-diagnostic/deps`:

- `fancymenu-3.9.12.jar`: copy of the provided local jar.
- `konkrete-1.8.0.jar`: Modrinth version skYziQQL, SHA-1 `2019d821bed9071daabed43979433a5473ceee49`.
- `melody-1.0.3.jar`: Modrinth version lJlW5r8R, SHA-1 `e0942d396a70c09038e6c2e5e1da6505178249b8`.

Run with the already installed D-drive Gradle distribution:

```powershell
$env:GRADLE_USER_HOME = 'D:\document\dev\gradle\.gradle'
.\gradlew.bat --no-daemon --offline --init-script tests/fancymenu-diagnostic/probe.init.gradle runClient
# OpenGL control, separate game directory:
.\gradlew.bat --no-daemon --offline '-Dvulkanmod.fancyBackend=opengl' --init-script tests/fancymenu-diagnostic/probe.init.gradle runClient
# Original short/scrolling ContextMenu only, separate menus-vulkan directory:
.\gradlew.bat --no-daemon --offline '-Dvulkanmod.fancyMenusOnly=true' --init-script tests/fancymenu-diagnostic/probe.init.gradle runClient
```

The menus-only mode instantiates FancyMenu's original ContextMenu with 5 and 40 entries and captures `context-menu.png` / `context-menu-scroll.png`. It records whether the original smooth rectangle shader has a Vulkan pipeline. Successful return alone is not a visual pass; inspect both screenshots.

The init script limits developmentMods to FancyMenu and its two required dependencies. It attaches the probe as a separate source set and selects `run/fancymenu-diagnostic/{vulkan,opengl}`. The game exits itself when all stages finish.

The probe captures the initial modded screen, then checks screen rendering with FancyMenu mixins active, GuiBlurRenderer, Noto Sans smooth text, PNG, animated GIF, Image-only GLSL, and GLSL with Buffer A enabled. A screen rendering without a user customization layout is not evidence that every custom menu works. The two-pass smoke uses a constant output for both shaders and does not validate feedback-channel routing.

Image fixtures are `run/fancymenu-diagnostic/assets/test.png` and `test.gif` (two frames). Outcomes and screenshots are saved to each backend game directory. Rendering calls returning successfully require visual screenshot inspection; a return value alone is not a visual pass.

Static issue identified before running:

`GlslShaderRuntime.createRenderTexture` requests `GL_RGBA16F / GL_RGBA / GL_FLOAT` with a null ByteBuffer. `GlCoreFunctions.glTexImage2D` routes to `VkGlTexture.texImage`, whose `genericFormat` lacks `0x881A` and records GL_INVALID_ENUM before allocating storage. `render` calls `ensureBufferTargets` before testing enabled buffer passes, so Image-only GLSL requests this format too. FancyMenu then checks its FBO and throws if incomplete.

The probe itself does not replace FancyMenu rendering. Production fixes for the white-menu issue are in the legacy GLSL comment/import handling and the opt-in lower-left fragment-coordinate conversion used by ShaderInstanceM.

White-menu acceptance: the menus-only Vulkan run completed with `smoothRectPipeline=true` for both original ContextMenus and Vulkan validation warnings/errors equal to zero. The screenshots were inspected: the 5-entry menu has its rounded background behind all text; the 40-entry scrolling menu has a correctly positioned background through the visible item area. This verifies these original menu renderers in the isolated mod set, not every editor page or all-mod interaction. The separate RGBA16F custom GLSL issue above is outside this repair.
