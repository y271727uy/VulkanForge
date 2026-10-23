package net.vulkanmod.dev;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import java.nio.file.*;

/** Deterministic, transaction-owned benchmark fixture. */
public final class PerformanceScene {
    private static String last="";
    private static boolean prepared;
    private static long lastStepNs;
    public static boolean ready(){
        var wr=net.vulkanmod.render.chunk.WorldRenderer.getInstance();
        return System.nanoTime()-Math.max(lastStepNs,PerformanceChunks.lastBuildEndNs)>=5_000_000_000L && (wr==null || wr.getTaskDispatcher()==null || !wr.getTaskDispatcher().hasPendingWork());
    }
    private static final java.util.Set<java.util.UUID> fixtures=new java.util.HashSet<>();
    public static void settle() {
        var mc=Minecraft.getInstance();
        mc.getSingleplayerServer().submit(()->{for(var world:mc.getSingleplayerServer().getAllLevels())for(var e:com.google.common.collect.ImmutableList.copyOf(world.getAllEntities()))if(!(e instanceof net.minecraft.server.level.ServerPlayer) && !fixtures.contains(e.getUUID()))e.discard(); var p=mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());if(p!=null){p.setNoGravity(true);p.setDeltaMovement(0,0,0);}}).join();
    }
    private static void onEntityJoin(net.minecraftforge.event.entity.EntityJoinLevelEvent event) {
        if(!event.getLevel().isClientSide() && !(event.getEntity() instanceof net.minecraft.world.entity.player.Player) && !fixtures.contains(event.getEntity().getUUID()))event.setCanceled(true);
    }
    public static String scene() { return System.getProperty("vulkanmod.performance.scene","open"); }
    public static void step(String step) {
        if(!PerformanceProbe.ENABLED || last.equals(step))return;
        last=step;
        PerformanceChunks.scene=step;
        PerformanceProbe.beginRecording(step);
        if(!Files.isRegularFile(Path.of(System.getProperty("vulkanmod.devWorldSnapshot","missing"),"level.dat")))throw new IllegalStateException("Benchmark requires world transaction");
        var mc=Minecraft.getInstance();mc.player.setNoGravity(true);mc.player.setDeltaMovement(0,0,0);mc.options.framerateLimit().set(260);mc.options.enableVsync().set(false);
        if(!prepared){
            prepared=true;
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(PerformanceScene::onEntityJoin);
            mc.getSingleplayerServer().submit(()->{
                for(var world:mc.getSingleplayerServer().getAllLevels()){
                    world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,mc.getSingleplayerServer());
                    world.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false,mc.getSingleplayerServer());
                    world.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,mc.getSingleplayerServer());
                    for(var entity:com.google.common.collect.ImmutableList.copyOf(world.getAllEntities()))if(entity instanceof Mob)entity.discard();
                }
                var world=mc.getSingleplayerServer().overworld();
                if(scene().equals("entities") || scene().equals("water") || scene().equals("forest")){
                    int radius=scene().equals("water")?36:22;
                    for(int x=-400-radius;x<=-400+radius;x++)for(int z=155-radius;z<=155+radius;z++)for(int y=109;y<=116;y++)
                        world.setBlock(new BlockPos(x,y,z),y==109?Blocks.STONE.defaultBlockState():y==110&&scene().equals("water")?(Math.abs(x+400)==radius||Math.abs(z-155)==radius?Blocks.STONE.defaultBlockState():Blocks.WATER.defaultBlockState()):Blocks.AIR.defaultBlockState(),3);
                    if(scene().equals("forest"))for(int tx=-419;tx<=-381;tx+=5)for(int tz=146;tz<=174;tz+=5){for(int ty=110;ty<=115;ty++)world.setBlock(new BlockPos(tx,ty,tz),Blocks.OAK_LOG.defaultBlockState(),3);for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++)for(int ty=114;ty<=117;ty++)if(dx!=0||dz!=0||ty>115)world.setBlock(new BlockPos(tx+dx,ty,tz+dz),Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT,true),3);}
                    if(scene().equals("entities"))for(int i=0;i<160;i++){
                        var pig=EntityType.PIG.create(world);pig.setPos(-409.5+(i%20),110,151.5+i/20);pig.setNoAi(true);pig.setNoGravity(true);pig.setPersistenceRequired();fixtures.add(pig.getUUID());world.addFreshEntity(pig);
                    }
                }
            }).join();
        }
        lastStepNs=System.nanoTime();
    }
}
