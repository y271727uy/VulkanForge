package net.vulkanmod.dev;

import com.google.gson.GsonBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import java.lang.reflect.*;
import java.nio.file.Files;
import java.util.*;

/** Diagnostic only: invokes the installed FancyMenu classes, without replacing their rendering. */
@Mod.EventBusSubscriber(modid="vulkanmod",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class FancyDiagnostic {
    private static final Map<String,Object> results=new LinkedHashMap<>();
    private static final Map<String,Object> cache=new HashMap<>();
    private static final Set<String> failed=new HashSet<>();
    private static final String BASE="de.keksuccino.fancymenu.util.rendering.";
    private static int wait,frames,stage;
    private static boolean done;
    private static ProbeScreen screen;
    private static final String[] NAMES={"screen","blur","smooth-text","png","gif","glsl-image","glsl-buffer","context-menu","context-menu-scroll"};
    private static final String SHADER="void mainImage(out vec4 fragColor, in vec2 fragCoord) { fragColor=vec4(0.15,0.75,0.35,1.0); }";
    @SubscribeEvent public static void tick(TickEvent.RenderTickEvent event) {
        if(event.phase!=TickEvent.Phase.END||done||!Boolean.getBoolean("vulkanmod.fancyDiagnostic"))return;
        Minecraft mc=Minecraft.getInstance();
        if(mc.getOverlay()!=null||mc.screen==null)return;
        try {
            if(screen==null){
                if(++wait<80)return;
                results.put("backend",System.getProperty("vulkanmod.backend"));
                results.put("initialScreen",mc.screen.getClass().getName());
                for(String mod:List.of("fancymenu","konkrete","melody"))results.put(mod,ModList.get().getModContainerById(mod).orElseThrow().getModInfo().getVersion().toString());
                capture(mc,"initial");
                if(Boolean.getBoolean("vulkanmod.fancyMenusOnly"))stage=7;
                screen=new ProbeScreen();mc.setScreen(screen);save(mc);return;
            }
            if(++frames<120)return;
            capture(mc,NAMES[stage]);
            LogManager.getLogger("FancyDiagnostic").info("FANCY_DIAGNOSTIC_STAGE {} {}",NAMES[stage],results.get(NAMES[stage]));
            stage++;frames=0;save(mc);
            if(stage==NAMES.length){done=true;results.put("complete",true);save(mc);LogManager.getLogger("FancyDiagnostic").info("FANCY_DIAGNOSTIC_DONE {}",results);mc.stop();}
        }catch(Throwable e){done=true;results.put("fatal",e.toString());LogManager.getLogger("FancyDiagnostic").error("FANCY_DIAGNOSTIC_FATAL",e);try{save(mc);}catch(Exception ignored){}mc.stop();}
    }
    private static void capture(Minecraft mc,String name)throws Exception {
        try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())){image.writeToFile(mc.gameDirectory.toPath().resolve(name+".png"));}
    }
    private static void save(Minecraft mc)throws Exception{Files.writeString(mc.gameDirectory.toPath().resolve("diagnostic.json"),new GsonBuilder().setPrettyPrinting().create().toJson(results));}
    private static Class<?> cls(String name)throws Exception{return Class.forName(BASE+name);}
    private static Object settings(boolean buffer)throws Exception {
        Class<?> type=cls("glsl.GlslShaderRuntime$RenderSettings");
        var components=type.getRecordComponents();Object[] args=new Object[components.length];
        for(int i=0;i<args.length;i++){
            var c=components[i];Class<?> t=c.getType();String n=c.getName();
            if(t==boolean.class)args[i]=n.equals("forceShadertoyCompatibility");
            else if(t==float.class)args[i]=1f;
            else if(t.isEnum())args[i]=t.getField("SHADERTOY").get(null);
            else if(t==String.class)args[i]=buffer&&n.equals("bufferASource")?SHADER:"";
            else if(n.endsWith("Routing"))args[i]=t.getMethod("defaultNone").invoke(null);
        }
        return type.getConstructors()[0].newInstance(args);
    }
    private static final class ProbeScreen extends Screen {
        ProbeScreen(){super(Component.literal("FancyMenu diagnostic"));}
        @Override public void render(GuiGraphics g,int x,int y,float dt){
            for(int i=0;i<12;i++)g.fill(i*width/12,0,(i+1)*width/12,height,0xff000000|((i*21)<<16)|((255-i*18)<<8)|100);
            if(stage>=NAMES.length)return;
            String name=NAMES[stage];
            g.drawString(font,"FancyMenu / "+System.getProperty("vulkanmod.backend")+" / "+name,10,10,0xffffffff);
            if(failed.contains(name)){g.drawString(font,"Failed: see diagnostic.json",10,25,0xffffffff);return;}
            try {
                g.flush();
                if(stage==0){results.put(name,"screen rendered with FancyMenu mixins active; no custom layout imported");}
                else if(stage>=7){
                    Class<?> menuType=cls("ui.contextmenu.v2.ContextMenu");
                    if(!cache.containsKey(name)){
                        Object menu=menuType.getConstructor().newInstance();
                        Class<?> action=cls("ui.contextmenu.v2.ContextMenu$ClickableContextMenuEntry$ClickAction");
                        Object click=Proxy.newProxyInstance(action.getClassLoader(),new Class<?>[]{action},(proxy,method,args)->null);
                        Method add=menuType.getMethod("addClickableEntry",String.class,Component.class,action);
                        for(int i=0;i<(stage==7?5:40);i++)add.invoke(menu,"entry_"+i,Component.literal("Menu item "+(i+1)+" / test"),click);
                        menuType.getMethod("setOpenAnimationEnabled",boolean.class).invoke(menu,false);
                        menuType.getMethod("openMenuAt",float.class,float.class).invoke(menu,35f,45f);
                        cache.put(name,menu);
                    }
                    menuType.getMethod("render",GuiGraphics.class,int.class,int.class,float.class).invoke(cache.get(name),g,x,y,dt);
                    var shaderField=cls("SmoothRectangleRenderer").getDeclaredField("smoothRectLocalShader_FancyMenu");
                    shaderField.setAccessible(true);
                    Object shader=shaderField.get(null);
                    boolean pipeline=shader instanceof net.vulkanmod.interfaces.ShaderMixed mixed && mixed.getPipeline()!=null;
                    results.put(name,"original ContextMenu rendered; smoothRectPipeline="+pipeline);
                }
                else if(stage==1){
                    Class<?> color=cls("DrawableColor");
                    cls("GuiBlurRenderer").getMethod("renderBlurArea",GuiGraphics.class,float.class,float.class,float.class,float.class,float.class,float.class,color,float.class)
                        .invoke(null,g,40f,40f,180f,100f,8f,8f,color.getField("WHITE").get(null),dt);
                    var failure=cls("GuiBlurRenderer").getDeclaredField("blurPostChainFailed");failure.setAccessible(true);
                    boolean bad=failure.getBoolean(null);results.put(name,"returned; postChainFailed="+bad);if(bad)failed.add(name);
                } else if(stage==2){
                    if(!cache.containsKey("font"))cache.put("font",((java.util.function.Supplier<?>)cls("text.smooth.SmoothFonts").getField("NOTO_SANS").get(null)).get());
                    float scale=(float)Minecraft.getInstance().getWindow().getGuiScale();
                    Object dimensions=cls("text.smooth.SmoothTextRenderer").getMethod("renderTextScreenSpace",GuiGraphics.class,cls("text.smooth.SmoothFont"),String.class,float.class,float.class,int.class,float.class,boolean.class)
                        .invoke(null,g,cache.get("font"),"FancyMenu Aa 012",12f*scale,70f*scale,0xffffffff,20f*scale,false);
                    results.put(name,"returned: "+dimensions);
                } else if(stage==3||stage==4){
                    Class<?> supplier=Class.forName("de.keksuccino.fancymenu.util.resource.ResourceSupplier");
                    if(!cache.containsKey(name)){
                        Class<?> source=Class.forName("de.keksuccino.fancymenu.util.resource.ResourceSourceType");
                        Object local=source.getField("LOCAL").get(null);
                        String prefix=(String)source.getMethod("getSourcePrefix").invoke(local);
                        String path=Minecraft.getInstance().gameDirectory.toPath().resolve("../assets/test."+name).normalize().toAbsolutePath().toString().replace('\\','/');
                        cache.put(name,supplier.getMethod("image",String.class).invoke(null,prefix+path));
                    }
                    Object resource=supplier.getMethod("get").invoke(cache.get(name));
                    if(resource==null){results.put(name,"resource pending");return;}
                    Class<?> renderable=Class.forName("de.keksuccino.fancymenu.util.resource.RenderableResource");
                    Object ok=cls("GuiTextureCoverRenderer").getMethod("render",GuiGraphics.class,renderable,int.class,int.class,int.class,int.class).invoke(null,g,resource,40,40,120,120);
                    results.put(name,"resource="+resource.getClass().getName()+", rendered="+ok+", width="+renderable.getMethod("getWidth").invoke(resource));
                } else {
                    Class<?> runtime=cls("glsl.GlslShaderRuntime");
                    if(!cache.containsKey(name)){cache.put(name,runtime.getConstructor().newInstance());cache.put(name+"settings",settings(stage==6));}
                    Object settings=cache.get(name+"settings");
                    if(net.vulkanmod.backend.BackendSelection.isVulkan())net.vulkanmod.vulkan.VRenderSystem.getCompatState().errors().getAndClear();
                    Object ok=runtime.getMethod("render",GuiGraphics.class,int.class,int.class,int.class,int.class,float.class,String.class,settings.getClass())
                        .invoke(cache.get(name),g,40,40,180,100,dt,SHADER,settings);
                    var record=new LinkedHashMap<String,Object>();record.put("returned",ok);record.put("error",runtime.getMethod("getLastCompileError").invoke(cache.get(name)));
                    if(net.vulkanmod.backend.BackendSelection.isVulkan())record.put("glError",net.vulkanmod.vulkan.VRenderSystem.getCompatState().errors().getAndClear());
                    results.put(name,record);if(Boolean.FALSE.equals(ok))failed.add(name);
                }
                g.flush();
            }catch(Throwable e){Throwable cause=e instanceof InvocationTargetException?e.getCause():e;results.put(name,"EXCEPTION: "+cause);failed.add(name);LogManager.getLogger("FancyDiagnostic").error("FANCY_DIAGNOSTIC_STAGE "+name,cause);}
        }
    }
}
