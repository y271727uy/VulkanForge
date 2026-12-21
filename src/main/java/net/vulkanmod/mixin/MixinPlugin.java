package net.vulkanmod.mixin;

import net.vulkanmod.backend.BackendSelection;

import net.vulkanmod.integration.CompatEnvironment;
import net.vulkanmod.integration.CompatModDetection;
import net.vulkanmod.integration.mixingate.OpenGlOnlyMixinGate;
import net.vulkanmod.integration.mixinrepair.MixinCompat;
import net.vulkanmod.integration.embeddium.EmbeddiumCompat;
import net.vulkanmod.integration.flywheel.FlywheelCompatAdapter;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.LoadingModList;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Set;

public class MixinPlugin implements IMixinConfigPlugin {
    private static final String INDIGO_MOD_ID = "fabric_renderer_indigo";
    private static final String CONNECTOR_MOD_ID = "connector";
    private static final String FABRIC_REGISTRY_SYNC_MOD_ID = "fabric_registry_sync_v0";
    private static final String FRAPI_ITEM_RENDERER_MIXIN = "net.vulkanmod.mixin.render.frapi.ItemRendererM";
    private static final String RESOURCE_KEY_LOCATION_ALIAS_MIXIN = "net.vulkanmod.mixin.compatibility.sinytra.ResourceKeyLocationAliasMixin";
    private static final String RESOURCE_KEY_CLASS = "net/minecraft/resources/ResourceKey";
    private static final String RESOURCE_LOCATION_DESCRIPTOR = "()Lnet/minecraft/resources/ResourceLocation;";

    private boolean indigoLoaded;
    private boolean needsResourceKeyLocationAlias;
    private boolean openGlBackend;

    @Override
    public void onLoad(String mixinPackage) {
        // This plugin belongs to the renderer config (vulkanmod.mixins.json). With the OpenGL backend selected
        // none of its mixins are applied this session; backend-neutral mixins live in vulkanmod.common.mixins.json.
        // Publish the complete cold-switch decision, not a partially resolved one.
        // Early target visits remain unmodified and are reported by the coremod; there is no retry.
        net.vulkanmod.integration.opengl.GlRedirectLaunchState.beginResolution();
        this.openGlBackend = BackendSelection.isOpenGl();
        boolean client = FMLLoader.getDist() == Dist.CLIENT;
        if (!this.openGlBackend && client) {
            OpenGlOnlyMixinGate.register();
            MixinCompat.register(this::shouldApplyMixin);
            if (fabricRendererBridge()) {
                OpenGlOnlyMixinGate.registerFabricRendererBridge();
            }
        }
        boolean vulkanClient = !this.openGlBackend && client;
        net.vulkanmod.integration.opengl.GlRedirectLaunchState.publish(client, vulkanClient);
        org.apache.logging.log4j.LogManager.getLogger("VulkanModGLRedirect").info(
                "VULKANMOD_GL_REDIRECT state=resolved client={} vulkanBackend={}", client, vulkanClient);
        if (this.openGlBackend) {
            return;
        }
        this.indigoLoaded = isModLoaded(INDIGO_MOD_ID)
                || (Boolean.getBoolean("vulkanmod.devMode") && Boolean.getBoolean("vulkanmod.devIndigoPresent"));
        CompatEnvironment environment = CompatModDetection.snapshot();
        FlywheelCompatAdapter.observeEnvironment(environment);
        this.needsResourceKeyLocationAlias = isModLoaded(CONNECTOR_MOD_ID)
                && isModLoaded(FABRIC_REGISTRY_SYNC_MOD_ID)
                && classNeedsMethodAlias(RESOURCE_KEY_CLASS, "m_135782_", RESOURCE_LOCATION_DESCRIPTOR);
    }

    /**
     * Fabric renderer API models (any mod: Constancy, Connector/FFAPI ports) are served by our
     * chunk/block/item renderers in place of Indigo's vanilla hooks. Must match FabricRendererCompat.
     */
    private static boolean fabricRendererBridge() {
        return isModLoaded("fabric_renderer_api_v1") && isModLoaded(INDIGO_MOD_ID);
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (this.openGlBackend) {
            return false;
        }
        if (mixinClassName.startsWith("net.vulkanmod.mixin.compatibility.fabricrenderer.")) {
            return fabricRendererBridge();
        }
        if ("net.vulkanmod.mixin.compatibility.oculus.OculusMixin".equals(mixinClassName)) {
            return isModLoaded("oculus");
        }
        if ("net.vulkanmod.mixin.compatibility.oculus.OculusFlywheelMixin".equals(mixinClassName)) {
            return isModLoaded("irisflw");
        }
        if ("net.vulkanmod.mixin.compatibility.ImmediatelyFastForgeMixin".equals(mixinClassName)) {
            return isModLoaded("immediatelyfast");
        }
        if (mixinClassName.startsWith("net.vulkanmod.mixin.compatibility.acceleratedrendering.")) {
            return isModLoaded("acceleratedrendering");
        }
        if (mixinClassName.startsWith("net.vulkanmod.mixin.compatibility.asyncparticles.")) {
            return isModLoaded("asyncparticles");
        }
        if (mixinClassName.startsWith("net.vulkanmod.mixin.compatibility.superresolution.")) {
            return isModLoaded("super_resolution");
        }
        if ("net.vulkanmod.mixin.compatibility.ChlorideEventsMixin".equals(mixinClassName)
                || "net.vulkanmod.mixin.compatibility.ChlorideForgeEventsMixin".equals(mixinClassName)
                || "net.vulkanmod.mixin.compatibility.ChlorideIrisShadersMixin".equals(mixinClassName)) {
            return isModLoaded("chloride");
        }
        if ("net.vulkanmod.mixin.compatibility.ChlorideOptionLifecycleMixin".equals(mixinClassName)) {
            return isModLoaded("chloride")
                    && classExists("me/srrapero720/chloride/forge/sodium/client/config/ConfigManager");
        }
        if ("net.vulkanmod.mixin.compatibility.SodiumExtraEventsMixin".equals(mixinClassName)) {
            return isModLoaded("embeddium_extra")
                    || isModLoaded("rubidium_extra")
                    || isModLoaded("sodium_extra")
                    || isModLoaded("sodiumextra");
        }
        if ("net.vulkanmod.mixin.compatibility.EmbeddiumVideoOptionsMixin".equals(mixinClassName)
                || "net.vulkanmod.mixin.compatibility.EmbeddiumAddonOptionsMixin".equals(mixinClassName)) {
            return isModLoaded(EmbeddiumCompat.MOD_ID);
        }
        if (mixinClassName.startsWith("net.vulkanmod.mixin.compatibility.shimmer.")) {
            return isModLoaded("shimmer");
        }
        if (mixinClassName.startsWith("net.vulkanmod.mixin.compatibility.sdmcore.")) {
            return isModLoaded("sdmcore");
        }
        if ("net.vulkanmod.mixin.screen.ForgeGuiAuditM".equals(mixinClassName)) {
            return Boolean.getBoolean("vulkanmod.devMode")
                    && "gui_final".equals(System.getProperty("vulkanmod.devCameraSequenceKind"));
        }
        if (this.indigoLoaded && !fabricRendererBridge() && FRAPI_ITEM_RENDERER_MIXIN.equals(mixinClassName)) {
            return false;
        }

        if (RESOURCE_KEY_LOCATION_ALIAS_MIXIN.equals(mixinClassName)) {
            return this.needsResourceKeyLocationAlias;
        }

        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {

    }

    @Override
    public List<String> getMixins() {
        return openGlBackend ? List.of() : MixinCompat.companions(this);
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        if (!mixinClassName.equals("net.vulkanmod.mixin.fix.ForgeLoadingOverlayM")) return;
        // Also cover close calls in merged overlay methods. Only EarlyDisplayBridge.retire may
        // close the display: it runs on Forge's scheduler with the early GL context current.
        for (var method : targetClass.methods) {
            for (var insn : method.instructions.toArray()) {
                if (insn instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKEVIRTUAL
                        && call.owner.equals("net/minecraftforge/fml/earlydisplay/DisplayWindow")
                        && call.name.equals("close") && call.desc.equals("()V")) {
                    method.instructions.set(call, new InsnNode(Opcodes.POP));
                }
            }
        }
    }

    private static boolean isModLoaded(String modId) {
        try {
            LoadingModList loadingModList = FMLLoader.getLoadingModList();
            if (loadingModList == null) {
                loadingModList = LoadingModList.get();
            }

            if (loadingModList == null) {
                return false;
            }

            if (loadingModList.getModFileById(modId) != null) {
                return true;
            }

            return loadingModList.getMods().stream().anyMatch(modInfo -> modId.equals(modInfo.getModId()));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean classExists(String internalClassName) {
        String resourceName = internalClassName + ".class";
        ClassLoader classLoader = MixinPlugin.class.getClassLoader();
        if (classLoader != null && classLoader.getResource(resourceName) != null) {
            return true;
        }
        try (InputStream inputStream = org.spongepowered.asm.service.MixinService.getService().getResourceAsStream(resourceName)) {
            return inputStream != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean classNeedsMethodAlias(String internalClassName, String methodName, String descriptor) {
        String resourceName = internalClassName + ".class";
        ClassLoader classLoader = MixinPlugin.class.getClassLoader();

        try (InputStream inputStream = classLoader.getResourceAsStream(resourceName)) {
            if (inputStream == null) {
                return false;
            }

            ClassNode classNode = new ClassNode();
            new ClassReader(inputStream).accept(classNode, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            boolean hasMethod = classNode.methods.stream()
                    .anyMatch(method -> method.name.equals(methodName) && method.desc.equals(descriptor));
            return !hasMethod;
        } catch (IOException ignored) {
            return false;
        }
    }
}
