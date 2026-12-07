package net.vulkanmod.dev;

import com.google.gson.GsonBuilder;
import guideme.Guide;
import guideme.PageAnchor;
import guideme.internal.MutableGuide;
import guideme.internal.GuideMEClient;
import guideme.internal.screen.GuideScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.vulkanmod.backend.BackendSelection;
import net.vulkanmod.integration.guideme.GuideMeConfigBridge;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.util.ScreenshotUtil;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/** Actual GuideME parser/layout/screen. Does not manufacture GL calls or replace the UI renderer. */
@Mod.EventBusSubscriber(modid="vulkanmod",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class GuideMeRuntime {
    private static final Logger LOG=LogManager.getLogger("GuideMeRuntime");
    private static final Map<String,Object> RESULT=new LinkedHashMap<>();
    private static GuideScreen screen;
    private static MutableGuide guide;
    private static int frames;
    private static boolean done;
    private GuideMeRuntime() { }

    @SubscribeEvent public static void tick(TickEvent.RenderTickEvent event) {
        if(event.phase!=TickEvent.Phase.END || done || !Boolean.getBoolean("vulkanmod.guideMeRuntime"))return;
        Minecraft mc=Minecraft.getInstance();
        if(mc.getOverlay()!=null || Renderer.getInstance()==null)return;
        try {
            if(screen==null) {
                if(!(mc.screen instanceof TitleScreen))return;
                require(BackendSelection.isVulkan(),"Vulkan backend was not selected");
                require(mc.level==null,"unexpected world loaded");
                Path root=mc.gameDirectory.toPath().toRealPath();
                require(root.equals(Path.of(System.getProperty("vulkanmod.guideMeRuntime.gameDir","missing")).toRealPath()),"gameDir mismatch");
                require(ModList.get().isLoaded("guideme"),"GuideME is absent");
                var info=ModList.get().getModContainerById("guideme").orElseThrow().getModInfo();
                RESULT.put("version",info.getVersion().toString());
                RESULT.put("modSource",ModList.get().getModFileById("guideme").getFile().getFilePath().toString());
                RESULT.put("backend","vulkan");RESULT.put("worldLoaded",false);
                Path sources=root.resolve("guide-test-pages");Files.createDirectories(sources);
                StringBuilder text=new StringBuilder("# GuideME Vulkan verification\n\nThis page is parsed and drawn by the original GuideME 20.1.15.\n\n**Configuration bridge:** on-demand coremod profile, not a replacement UI.\n\n[Second section](index.md#second-section)\n\n");
                for(int i=1;i<=35;i++)text.append("Paragraph ").append(i).append(": original text layout, scrolling, clipping and **bold** / *italic* formatting.\n\n");
                text.append("## Second section\n\nThe full document was loaded successfully.\n");
                Files.writeString(sources.resolve("index.md"),text);
                ResourceLocation id=ResourceLocation.tryBuild("vulkanmod","guideme_runtime");
                ResourceLocation page=ResourceLocation.tryBuild("vulkanmod","index.md");
                guide=(MutableGuide)Guide.builder(id).defaultNamespace("vulkanmod").developmentSources(sources,"vulkanmod").startPage(page).disableOpenHotkey().build();
                guide.setPages(Map.of());
                require(guide.pageExists(page),"GuideME did not load the real Markdown page");
                RESULT.put("page",page.toString());RESULT.put("pageExists",true);
                screen=GuideScreen.openNew(guide,PageAnchor.page(page));
                require(screen!=null,"original GuideScreen factory returned null");
                mc.setScreen(screen);
                require(mc.screen==screen,"original GuideScreen did not open");
                RESULT.put("screen",screen.getClass().getName());
                LOG.info("GUIDEME_RUNTIME_STAGE real GuideScreen opened page={}",page);
                return;
            }
            require(mc.screen==screen,"GuideME screen closed before completion");
            frames++;
            if(frames==100)screen.scaledMouseScrolled(screen.width/2.0,screen.height/2.0,-5);
            if(frames==180)screen.reloadPage();
            if(frames<300)return;
            var client=GuideMEClient.instance();
            // Exercise every original getter after startup, not direct calls to the bridge.
            RESULT.put("adaptiveScaling",client.isAdaptiveScalingEnabled());
            RESULT.put("fullWidthLayout",client.isFullWidthLayout());
            RESULT.put("ignoreTranslatedGuides",client.isIgnoreTranslatedGuides());
            RESULT.put("hideMissingRecipeErrors",client.isHideMissingRecipeErrors());
            RESULT.put("showDebugGuiOverlays",client.isShowDebugGuiOverlays());
            RESULT.put("configBridge",GuideMeConfigBridge.diagnostics());
            require(GuideMeConfigBridge.diagnostics().get("reads")>0,"coremod bridge was never executed");
            try(var image=ScreenshotUtil.takeScreenshot(Renderer.getInstance().getSwapChain())) {image.writeToFile(mc.gameDirectory.toPath().resolve("guideme-page.png"));}
            RESULT.put("frames",frames);RESULT.put("scrollRequests",1);RESULT.put("pageReloadRequests",1);
            RESULT.put("screenshot","guideme-page.png");RESULT.put("pass",true);done=true;save(mc);
            LOG.info("GUIDEME_RUNTIME_PASS evidence={}",RESULT);
        }catch(Throwable failure) {
            done=true;RESULT.put("frames",frames);RESULT.put("pass",false);RESULT.put("error",failure.toString());
            LOG.error("GUIDEME_RUNTIME_FAIL",failure);try{save(mc);}catch(Exception e){LOG.error("Evidence write failed",e);}
        }
    }
    private static void save(Minecraft mc)throws Exception {
        Path target=mc.gameDirectory.toPath().resolve("guideme-runtime.json"),temp=target.resolveSibling("guideme-runtime.json.tmp");
        Files.writeString(temp,new GsonBuilder().setPrettyPrinting().create().toJson(RESULT));
        Files.move(temp,target,StandardCopyOption.REPLACE_EXISTING);
    }
    private static void require(boolean value,String reason) {if(!value)throw new IllegalStateException(reason);}
}
