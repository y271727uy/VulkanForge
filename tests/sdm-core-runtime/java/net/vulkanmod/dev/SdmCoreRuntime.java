package net.vulkanmod.dev;

import com.google.gson.GsonBuilder;
import imgui.ImGui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.sixik.sdm_core.modules.imgui.ImGuiScreenWrapper;
import net.sixik.sdm_core.modules.imgui.init.ImGuiHandler;
import net.sixik.sdm_core.modules.imgui.screen.ImGuiNodeEditorScreen;
import net.vulkanmod.integration.sdmcore.SdmCoreBridge;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.util.ScreenshotUtil;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/** Real SDM NodeEditor/ImGui binding and the ordinary mod set. No replacement controls or fake draw calls. */
@Mod.EventBusSubscriber(modid="vulkanmod", value=Dist.CLIENT, bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class SdmCoreRuntime {
    private static final Logger LOG=LogManager.getLogger("SdmCoreRuntime");
    private static final Map<String,Object> RESULT=new LinkedHashMap<>();
    private static ImGuiScreenWrapper screen;
    private static int frames, renders, clicks, width, height;
    private static boolean done, started;
    private static long first;
    private SdmCoreRuntime() {}
    @SubscribeEvent public static void tick(TickEvent.RenderTickEvent event) {
        if(event.phase!=TickEvent.Phase.END || done || !Boolean.getBoolean("vulkanmod.sdmCoreRuntime")) return;
        Minecraft mc=Minecraft.getInstance();
        if(mc.getOverlay()!=null || Renderer.getInstance()==null) return;
        try {
            if(!started) {
                if(!(mc.screen instanceof TitleScreen)) return;
                require(mc.level==null,"unexpected world loaded");
                require(net.vulkanmod.backend.BackendSelection.isVulkan(),"Vulkan acceptance cannot run after backend safety fallback to OpenGL");
                Path dir=mc.gameDirectory.toPath().toRealPath();
                require(dir.equals(Path.of(System.getProperty("vulkanmod.sdmCoreRuntime.gameDir", "missing")).toRealPath()),"dedicated gameDir mismatch");
                Map<String,Object> mods=new LinkedHashMap<>();
                for(String id:new String[]{"sdmcore","sdm_ui_lib","ldlib","guideme","architectury"}) {
                    require(ModList.get().isLoaded(id),"required mod missing: "+id);
                    var info=ModList.get().getModContainerById(id).orElseThrow().getModInfo();
                    mods.put(id,Map.of("version",info.getVersion().toString(),"source",ModList.get().getModFileById(id).getFile().getFilePath().toString()));
                }
                RESULT.put("mods",mods);
                RESULT.put("scope","real_SDM_Core_NodeEditor_with_Vulkan_ImDrawData_backend_single_viewport");
                ImGuiHandler.INSTANCE.onGlfwInit(mc.getWindow().getWindow());
                width=mc.getWindow().getScreenWidth(); height=mc.getWindow().getScreenHeight();
                screen=new ImGuiScreenWrapper(new Page());
                started=true; first=System.nanoTime();
                mc.setScreen(screen);
                LOG.info("SDM_CORE_RUNTIME_STAGE original NodeEditor opened");
                return;
            }
            require(System.nanoTime()-first<180_000_000_000L,"SDM UI frame timeout");
            require(mc.screen==screen,"original SDM screen closed during test");
            frames++;
            if(frames==90) GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),width+80,height+40);
            if(frames==180) GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),width,height);
            if(frames<300) return;
            var stats=SdmCoreBridge.diagnostics();
            RESULT.put("renderer",stats);RESULT.put("frames",frames);RESULT.put("originalPageRenders",renders);
            RESULT.put("buttonClicks",clicks);RESULT.put("resizeRequests",2);RESULT.put("screen",mc.screen.getClass().getName());
            require(renders>=300,"original NodeEditor page did not render");
            require(stats.getOrDefault("draws",0L)>0,"no actual Vulkan ImGui draws");
            require(stats.getOrDefault("fontUploads",0L)>0,"no real font atlas upload");
            try(var image=ScreenshotUtil.takeScreenshot(Renderer.getInstance().getSwapChain())) {image.writeToFile(mc.gameDirectory.toPath().resolve("sdm-core-imgui.png"));}
            RESULT.put("screenshot","sdm-core-imgui.png"); RESULT.put("pass",true); done=true; save(mc);
            LOG.info("SDM_CORE_RUNTIME_PASS evidence={}",RESULT);
        } catch(Throwable failure) {
            done=true;RESULT.put("pass",false);RESULT.put("error",failure.toString());
            LOG.error("SDM_CORE_RUNTIME_FAIL",failure);
            try {save(mc);}catch(Exception write){LOG.error("SDM evidence write failed",write);}
        }
    }
    private static void save(Minecraft mc)throws Exception {
        Path target=mc.gameDirectory.toPath().resolve("sdm-core-runtime.json"),temp=target.resolveSibling("sdm-core-runtime.json.tmp");
        Files.writeString(temp,new GsonBuilder().setPrettyPrinting().create().toJson(RESULT));
        Files.move(temp,target,StandardCopyOption.REPLACE_EXISTING);
    }
    private static void require(boolean value,String reason) {if(!value)throw new IllegalStateException(reason);}
    private static final class Page extends ImGuiNodeEditorScreen {
        Page(){super("SDM Core Vulkan NodeEditor");setScreenSize(560,320);}
        @Override public void render(int id,GuiGraphics graphics,int mouseX,int mouseY,float delta) {
            super.render(id,graphics,mouseX,mouseY,delta);
            renders++;
            ImGui.text("SDM Core 2001.3.0 - actual ImGui Vulkan backend");
            ImGui.text("Frames: "+renders+" / clicks: "+clicks);
            if(ImGui.button("Click: real SDM ImGui input")) clicks++;
            long fontTextureId = SdmCoreBridge.diagnostics().getOrDefault("fontTextureId",0L);
            if(fontTextureId != 0) ImGui.image(fontTextureId,128,64);
        }
    }
}
