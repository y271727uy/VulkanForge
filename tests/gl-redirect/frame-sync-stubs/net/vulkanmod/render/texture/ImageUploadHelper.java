package net.vulkanmod.render.texture;
public final class ImageUploadHelper {
 public static final ImageUploadHelper INSTANCE=new ImageUploadHelper();
 public void submitCommands(){net.vulkanmod.integration.opengl.FrameSyncProbe.event("upload.submit");}
}
