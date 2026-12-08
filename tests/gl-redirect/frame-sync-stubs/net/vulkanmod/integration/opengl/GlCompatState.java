package net.vulkanmod.integration.opengl;
/** Environment state fixture only; state semantics have their own production regressions. */
public final class GlCompatState {
 public int read=12,draw=34,vx=1,vy=2,vw=300,vh=400,sx=5,sy=6,sw=70,sh=80;
 public boolean scissor=true,cull=true;
 public int readFramebuffer(){return read;}public int drawFramebuffer(){return draw;}
 public int viewportX(){return vx;}public int viewportY(){return vy;}public int viewportWidth(){return vw;}public int viewportHeight(){return vh;}
 public int scissorX(){return sx;}public int scissorY(){return sy;}public int scissorWidth(){return sw;}public int scissorHeight(){return sh;}
 public boolean scissorEnabled(){return scissor;}public boolean cullEnabled(){return cull;}
}
