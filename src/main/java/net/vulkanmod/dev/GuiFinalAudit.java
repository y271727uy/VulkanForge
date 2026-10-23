package net.vulkanmod.dev;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantments;
import net.vulkanmod.Initializer;
import net.vulkanmod.vulkan.Renderer;

/** Real-screen DEV acceptance driver. World mutations belong to the launcher transaction. */
public final class GuiFinalAudit {
    private static String last="";
    private static long lastWorldWriterFrame, lastWorldWriterGeneration;
    private static String lastWorldWriterDimension = "";
    private static final java.util.Set<String> drawTraces = new java.util.HashSet<>();
    public static void draw(String shader, net.vulkanmod.vulkan.shader.Pipeline pipeline) {
        if (!active() || !Boolean.getBoolean("vulkanmod.devDimensionGui") || !last.contains("_gui_")) return;
        var mc = Minecraft.getInstance();
        boolean orthographic = com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix().m33() != 0;
        String key = last + ":" + shader + ":" + pipeline.name + ":" + net.vulkanmod.vulkan.VRenderSystem.isGuiRenderPass() + ":" + orthographic;
        if (!drawTraces.add(key)) return;
        Initializer.LOGGER.info("DIMENSION_GUI_DRAW step={} dimension={} shader={} pipeline={} gui={} skyScope={} worldState={} orthographic={}",
                last, mc.level.dimension().location(), shader, pipeline.name,
                net.vulkanmod.vulkan.VRenderSystem.isGuiRenderPass(), false,
                "STOCK", orthographic);
    }
    public static void capture(java.nio.file.Path directory, String step) throws java.io.IOException {
        if (!active() || !Boolean.getBoolean("vulkanmod.devDimensionGui")) return;
        var root = new com.google.gson.JsonObject();
        var mc = Minecraft.getInstance();
        root.addProperty("dimension", mc.level.dimension().location().toString());
        root.addProperty("generation", 0L);
        root.addProperty("frame", Renderer.getInstance().getFrameSerial());
        root.addProperty("screen", mc.screen == null ? "world" : mc.screen.getClass().getName());
        root.addProperty("lastWorldWriter", "shader_final_presented");
        root.addProperty("lastWorldWriterFrame", lastWorldWriterFrame);
        root.addProperty("lastWorldWriterGeneration", lastWorldWriterGeneration);
        root.addProperty("lastWorldWriterDimension", lastWorldWriterDimension);
        var pass = Renderer.getInstance().getMainPass();
        for (String field : new String[]{"stableDisplayFramebuffer", "shaderFramebuffer"}) {
            try {
                var reflected = pass.getClass().getDeclaredField(field);
                reflected.setAccessible(true);
                root.add(field, describe((net.vulkanmod.vulkan.framebuffer.Framebuffer) reflected.get(pass)));
            } catch (ReflectiveOperationException e) {
                root.addProperty(field + "Error", e.toString());
            }
        }
        root.add("presentTarget", describe(Renderer.getInstance().getSwapChain()));
        java.nio.file.Files.writeString(directory.resolve(step + "_ownership.json"),
                new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(root));
    }
    private static com.google.gson.JsonObject describe(net.vulkanmod.vulkan.framebuffer.Framebuffer fb) {
        var result = new com.google.gson.JsonObject();
        if (fb == null) return result;
        var image = fb.getColorAttachment();
        result.addProperty("image", image.getId());
        result.addProperty("view", image.getImageView());
        result.addProperty("name", image.name);
        result.addProperty("width", image.width);
        result.addProperty("height", image.height);
        return result;
    }
    public static void consecutivePause(int tick){
        if(!active() || !Boolean.getBoolean("vulkanmod.devGuiPauseFrames") || !last.equals("04_pause") || tick<20 || tick>22)return;
        var directory=java.nio.file.Path.of(System.getProperty("vulkanmod.devCaptureDir", "run/vulkanmod/captures"));
        try{
            java.nio.file.Files.createDirectories(directory);
            try(var image=net.vulkanmod.vulkan.util.ScreenshotUtil.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())){
                image.writeToFile(directory.resolve("consecutive_"+tick+".png"));
            }
            java.nio.file.Files.writeString(directory.resolve("consecutive_"+tick+".json"),"{\"frame\":"+Renderer.getInstance().getFrameSerial()+"}");
        }catch(java.io.IOException e){throw new RuntimeException(e);}
    }
    public static void trace(String point){
        if(!active())return;
        long frame=Renderer.getInstance().getFrameSerial();
        if (point.equals("stock_final_presented")) {
            lastWorldWriterFrame = frame;
            lastWorldWriterGeneration = 0L;
            var level = Minecraft.getInstance().level;
            lastWorldWriterDimension = level == null ? "none" : level.dimension().location().toString();
        }
        if(frame%60!=0)return;
        var fb=Renderer.getInstance().getBoundFramebuffer();var image=fb==null?null:fb.getColorAttachment();
        var mc=Minecraft.getInstance();
        Initializer.LOGGER.info("GUI_FINAL_TRACE step={} frame={} generation={} point={} screen={} gui={} image={} view={} target={}",last,frame,
            0L,point,mc.screen==null?"world":mc.screen.getClass().getSimpleName(),
            net.vulkanmod.vulkan.VRenderSystem.isGuiRenderPass(),image==null?0:image.getId(),image==null?0:image.getImageView(),image==null?"null":image.name);
    }
    public static boolean active(){return Boolean.getBoolean("vulkanmod.devMode") && "gui_final".equals(System.getProperty("vulkanmod.devCameraSequenceKind"));}
    public static void step(String name){
        if(!active() || name.equals(last))return;
        if(!java.nio.file.Files.isRegularFile(java.nio.file.Path.of(System.getProperty("vulkanmod.devWorldSnapshot","missing"),"level.dat")))throw new IllegalStateException("GUI audit requires world transaction");
        last=name;
        var mc=Minecraft.getInstance();
        mc.setScreen(null);
        if(name.startsWith("resize_")){
            boolean small=name.endsWith("small");
            mc.getWindow().setWindowed(small?768:854,small?432:480);Renderer.scheduleSwapChainUpdate();
            if(!(mc.screen instanceof PauseScreen))mc.setScreen(new PauseScreen(true));
            return;
        }
        if(name.startsWith("paused_"))return;
        mc.setScreen(null);
        if(name.contains("creative") || name.contains("_gui_")){
            mc.getSingleplayerServer().submit(()->mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID()).setGameMode(net.minecraft.world.level.GameType.CREATIVE)).join();
            mc.gameMode.setLocalMode(net.minecraft.world.level.GameType.CREATIVE);
            mc.player.getInventory().setItem(0,new ItemStack(Items.STONE,64));
            var sword=new ItemStack(Items.DIAMOND_SWORD);sword.enchant(Enchantments.SHARPNESS,3);
            mc.player.getInventory().setItem(1,sword);
            mc.setScreen(new CreativeModeInventoryScreen(mc.player,mc.player.connection.enabledFeatures(),mc.options.operatorItemsTab().get()));
            if (Boolean.getBoolean("vulkanmod.devDimensionGui")) {
                mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_T, 0, 0);
                mc.screen.keyReleased(org.lwjgl.glfw.GLFW.GLFW_KEY_T, 0, 0);
                for (char letter : "stone".toCharArray()) mc.screen.charTyped(letter, 0);
            }
            if(Boolean.getBoolean("vulkanmod.devGuiTooltip")){
                double x=(mc.screen.width-195)/2.0+35,y=(mc.screen.height-136)/2.0+120;
                org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(),x*mc.getWindow().getWidth()/mc.screen.width,y*mc.getWindow().getHeight()/mc.screen.height);
            }
        }else if(name.contains("chat")){
            mc.gui.getChat().addMessage(Component.literal("GUI audit: world behind chat / text / translucent background"));
            mc.setScreen(new ChatScreen("GUI audit input cursor"));
        }else if(name.contains("options"))mc.setScreen(new OptionsScreen(new PauseScreen(true),mc.options));
        else if(name.contains("pause"))mc.setScreen(new PauseScreen(true));
        else if(name.contains("container")){
            mc.getSingleplayerServer().submit(()->{
                var player=mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                var world=player.serverLevel();var pos=BlockPos.containing(player.position()).offset(2,0,0);
                world.setBlock(pos,Blocks.CHEST.defaultBlockState(),3);
                var chest=(ChestBlockEntity)world.getBlockEntity(pos);
                chest.setItem(0,new ItemStack(Items.DIAMOND,32));chest.setItem(1,new ItemStack(Items.APPLE,64));
                player.openMenu(chest);
            }).join();
        }
        Initializer.LOGGER.info("GUI_FINAL_STEP name={} screen={} stockRenderer=true",name,mc.screen==null?"world":mc.screen.getClass().getName());
    }
}
