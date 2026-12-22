package net.vulkanmod.integration.opengl;

import net.vulkanmod.gl.VkGlBuffer;
import net.vulkanmod.gl.VkGlTexture;
import net.vulkanmod.integration.opengl.shader.GlComputeProgram;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.device.DeviceManager;
import net.vulkanmod.vulkan.memory.MemoryTypes;
import net.vulkanmod.vulkan.memory.buffer.Buffer;
import net.vulkanmod.vulkan.queue.Queue;
import net.vulkanmod.vulkan.shader.Pipeline;
import net.vulkanmod.vulkan.shader.descriptor.ImageDescriptor;
import net.vulkanmod.vulkan.shader.descriptor.UBO;
import net.vulkanmod.vulkan.texture.VTextureSelector;
import net.vulkanmod.integration.opengl.shader.GlShaderProgramStore;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.*;
import java.util.*;

import static net.vulkanmod.integration.opengl.GlCompatErrors.*;
import static org.lwjgl.vulkan.VK10.*;

/**
 * Render-thread bridge for compute: explicitly bound SSBOs, single-level 2D storage image views, default-block
 * uniforms (one std140 block, see GlComputeProgram) and samplers read from their GL texture units.
 */
public final class GlCompute {
    private GlCompute() {}
    static final int IMAGES = 8;
    private record Image(int id, int level, int access, int format) {}
    private static final Image[] units = new Image[IMAGES];

    private static void error(int code) { VRenderSystem.getCompatState().errors().record(code); }

    public static void deleted(int id) {
        for (int i=0;i<IMAGES;i++) if (units[i]!=null && units[i].id==id) units[i]=null;
    }

    private static int imageFormat(int format) {
        return switch (format) {
            case VK_FORMAT_R8G8B8A8_UNORM -> 0x8058;
            case VK_FORMAT_R32_SFLOAT -> 0x822E;
            case VK_FORMAT_R16_SFLOAT -> 0x822D;
            default -> 0;
        };
    }

    public static int storageUsage(int format) {
        if (imageFormat(format)==0) return 0;
        if (format==VK_FORMAT_R16_SFLOAT &&
                !DeviceManager.device.availableFeatures.features().shaderStorageImageExtendedFormats()) return 0;
        try (var stack=MemoryStack.stackPush()) {
            var properties=VkFormatProperties.malloc(stack);
            vkGetPhysicalDeviceFormatProperties(DeviceManager.physicalDevice,format,properties);
            return (properties.optimalTilingFeatures() & VK_FORMAT_FEATURE_STORAGE_IMAGE_BIT)!=0
                    ? VK_IMAGE_USAGE_STORAGE_BIT : 0;
        }
    }

    static void bindImage(int unit,int id,int level,boolean layered,int layer,int access,int format) {
        if (unit<0 || unit>=IMAGES || level<0 || (!layered && layer<0)) { error(GL_INVALID_VALUE); return; }
        if (access<0x88B8 || access>0x88BA) { error(GL_INVALID_ENUM); return; }
        if (id==0) { units[unit]=null; return; }
        var texture=VkGlTexture.getTexture(id);
        if (texture==null) { error(GL_INVALID_VALUE); return; }
        var image=texture.getVulkanImage();
        if (image==null || level>=image.mipLevels || (image.usage & VK_IMAGE_USAGE_STORAGE_BIT)==0
                || format!=imageFormat(image.format)) {
            error(GL_INVALID_OPERATION); return;
        }
        units[unit]=new Image(id,level,access,format);
    }

    static int imageParameter(int unit,int pname) {
        if (unit<0 || unit>=IMAGES) { error(GL_INVALID_VALUE); return 0; }
        var image=units[unit];
        return switch(pname) {
            case 0x8F3A -> image==null ? 0 : image.id;
            case 0x8F3B -> image==null ? 0 : image.level;
            case 0x8F3E -> image==null ? 0x88B8 : image.access;
            case 0x906E -> image==null ? 0x8229 : image.format;
            default -> 0;
        };
    }

    static void barrier(int bits) {
        // Conservative completion also covers CPU-backed persistent maps and pending uploads.
        if (bits!=0) GlFrameSync.finish();
    }

    private record Transfer(int binding, long address, int size, Buffer gpu) {}
    private static boolean computeQueue(MemoryStack stack) {
        var n=stack.mallocInt(1);
        vkGetPhysicalDeviceQueueFamilyProperties(DeviceManager.physicalDevice,n,null);
        var families=VkQueueFamilyProperties.malloc(n.get(0),stack);
        vkGetPhysicalDeviceQueueFamilyProperties(DeviceManager.physicalDevice,n,families);
        int family=Queue.getQueueFamilies().graphicsFamily;
        return (families.get(family).queueFlags() & VK_QUEUE_COMPUTE_BIT)!=0;
    }

    static boolean fitsDevice(GlComputeProgram shader) {
        var limits=DeviceManager.deviceProperties.limits();
        return shader.x()<=limits.maxComputeWorkGroupSize(0) && shader.y()<=limits.maxComputeWorkGroupSize(1)
                && shader.z()<=limits.maxComputeWorkGroupSize(2)
                && (long)shader.x()*shader.y()*shader.z()<=limits.maxComputeWorkGroupInvocations()
                && shader.blocks().size()<=limits.maxPerStageDescriptorStorageBuffers()
                && shader.images().size()<=limits.maxPerStageDescriptorStorageImages()
                && shader.samplerCount()<=limits.maxPerStageDescriptorSamplers()
                && shader.samplerCount()<=limits.maxPerStageDescriptorSampledImages()
                && shader.uniformSize()<=limits.maxUniformBufferRange()
                && shader.blocks().size()+shader.images().size()+shader.samplerCount()
                        +(shader.uniformSize()>0?1:0)<=limits.maxPerStageResources();
    }

    static void dispatch(int x,int y,int z) {
        var store=GlProgramRuntime.store();
        int id=store.currentProgram();
        var shader=id==0 ? null : store.computeProgram(id);
        var executable=shader==null ? null : store.computeExecutable(id);
        if (!GlProgramRuntime.customProgramActive() || shader==null || executable==null || !Renderer.isRecording()) {
            error(GL_INVALID_OPERATION); return;
        }
        var limits=DeviceManager.deviceProperties.limits();
        if (x<0 || y<0 || z<0 || x>limits.maxComputeWorkGroupCount(0)
                || y>limits.maxComputeWorkGroupCount(1) || z>limits.maxComputeWorkGroupCount(2)) {
            error(GL_INVALID_VALUE); return;
        }
        if (x==0 || y==0 || z==0) return;
        try (var stack=MemoryStack.stackPush()) {
            if (!computeQueue(stack) || !fitsDevice(shader)) {
                error(GL_INVALID_OPERATION); return;
            }
        }
        List<ImageDescriptor> images=new ArrayList<>();
        for (var resource:shader.images()) {
            Image unit=units[resource.binding()];
            var texture=unit==null ? null : VkGlTexture.getTexture(unit.id);
            var image=texture==null ? null : texture.getVulkanImage();
            if (image==null || unit.format!=resource.format() || unit.level>=image.mipLevels
                    || (image.usage & VK_IMAGE_USAGE_STORAGE_BIT)==0
                    || imageFormat(image.format)!=unit.format) {
                error(GL_INVALID_OPERATION); return;
            }
            var descriptor=new ImageDescriptor(resource.binding(),"image2D",resource.name(),resource.binding(),true) {
                @Override public VulkanImage getImage() { return image; }
                @Override public int getStages() { return VK_SHADER_STAGE_COMPUTE_BIT; }
            };
            descriptor.setMipLevel(unit.level);
            images.add(descriptor);
        }
        List<Transfer> transfers=new ArrayList<>();
        for (var resource:shader.blocks()) {
            var range=VkGlBuffer.getStorageBindingInfo(resource.binding());
            var buffer=VkGlBuffer.getBuffer(range.buffer());
            if (buffer==null || buffer.isMapped() || range.size()<=0 || range.offset()+range.size()>buffer.byteSize()
                    || range.size()>Integer.toUnsignedLong(limits.maxStorageBufferRange())) {
                error(GL_INVALID_OPERATION); return;
            }
            long ptr=MemoryUtil.memAddress0(buffer.getData())+range.offset();
            for (var t:transfers) {
                if (ptr<t.address+t.size && t.address<ptr+range.size()) { error(GL_INVALID_OPERATION); return; }
            }
            transfers.add(new Transfer(resource.binding(),ptr,(int)range.size(),
                    new Buffer(VK_BUFFER_USAGE_STORAGE_BUFFER_BIT, MemoryTypes.HOST_MEM)));
        }
        List<Sampled> sampled=sampledTextures(executable,images);
        if (sampled==null) return; // error recorded
        GlFrameSync.submitAndWait(() -> {
            execute(shader,executable,transfers,images,sampled,x,y,z);
            return null;
        });
    }

    /** A sampler's texture, resolved from its GL unit with the same rules as a draw (GlProgramPipelines). Null parameters: placeholder. */
    private record Sampled(GlShaderProgramStore.Sampler sampler,int unit,VulkanImage image,VTextureSelector.SampledView view,
                           GlSamplerParameters parameters,boolean identitySwizzle) {}

    private static List<Sampled> sampledTextures(GlShaderProgramStore.Executable executable,List<ImageDescriptor> storage) {
        var state=VRenderSystem.getCompatState();
        List<Sampled> result=new ArrayList<>();
        for (var sampler:executable.samplers()) {
            int unit=executable.samplerUnit(sampler.name());
            if (unit<0 || unit>=state.samplers().unitCount()) { error(GL_INVALID_OPERATION); return null; }
            var texture=VkGlTexture.getTexture(state.textureBinding(unit,sampler.target()));
            var image=texture==null ? null : texture.getVulkanImage();
            if (image!=null && (texture.getTarget()!=sampler.target() || image.viewType!=sampler.typeInfo().viewType()
                    || !sampler.typeInfo().acceptsSamples(image.samples))) {
                error(GL_INVALID_OPERATION); return null;
            }
            var effective=image==null ? null : state.samplers().effectiveParameters(unit,texture.samplerParameters());
            if (image!=null && effective==null) { error(GL_INVALID_OPERATION); return null; }
            if (image==null || !texture.samplingComplete(effective)) {
                var placeholder=GlIncompleteTexture.get(sampler.typeInfo());
                if (placeholder==null) { error(GL_INVALID_OPERATION); return null; }
                GlIncompleteTexture.report(executable.program(),sampler.name(),unit);
                result.add(new Sampled(sampler,unit,placeholder.image(),placeholder.view(),null,true));
                continue;
            }
            int base=texture.baseLevel(), last=Math.min(texture.maxLevel(),image.mipLevels-1);
            if (base<0 || last<base) { error(GL_INVALID_OPERATION); return null; }
            // A level both sampled and stored in one dispatch needs two layouts at once: a feedback loop.
            for (var written:storage) {
                if (written.getImage()==image && written.getMipLevel()>=base && written.getMipLevel()<=last) {
                    error(GL_INVALID_OPERATION); return null;
                }
            }
            long view;
            try { view=texture.getSampledView(); }
            catch (IllegalArgumentException|IllegalStateException failure) { error(GL_INVALID_OPERATION); return null; }
            if (view==0L) { error(GL_INVALID_OPERATION); return null; }
            int[] swizzle=texture.swizzle();
            boolean identity=swizzle[0]==0x1903 && swizzle[1]==0x1904 && swizzle[2]==0x1905 && swizzle[3]==0x1906;
            result.add(new Sampled(sampler,unit,image,new VTextureSelector.SampledView(view,image.getSampler(),base,last-base+1),
                    texture.samplerParameters(),identity));
        }
        return result;
    }

    /** The program's default-block uniform values, as they are at dispatch. */
    private static final class Uniforms extends UBO {
        private final GlShaderProgramStore.Executable executable;
        Uniforms(GlShaderProgramStore.Executable executable) {
            super("GL compute program " + executable.program(), GlComputeProgram.UNIFORM_BINDING, VK_SHADER_STAGE_COMPUTE_BIT,
                    executable.uniformSize(), List.of());
            this.executable=executable;
        }
        @Override public void update(long ptr) {
            var data=executable.uniformData();
            if (!data.isDirect() || data.remaining()!=getSize()) throw new IllegalStateException("Invalid compute uniform block");
            MemoryUtil.memCopy(MemoryUtil.memAddress(data),ptr,getSize());
        }
    }

    private static void execute(GlComputeProgram shader,GlShaderProgramStore.Executable executable,List<Transfer> transfers,
                                List<ImageDescriptor> images,List<Sampled> sampled,int x,int y,int z) {
        var builder=new Pipeline.Builder(null,"gl_compute");
        List<UBO> uniforms=new ArrayList<>();
        if (executable.uniformSize()>0) uniforms.add(new Uniforms(executable));
        List<ImageDescriptor> descriptors=new ArrayList<>(images);
        for (var s:sampled) {
            var descriptor=new ImageDescriptor(s.sampler.binding(),s.sampler.type(),s.sampler.name(),s.sampler.slot());
            descriptor.setCompatibilityTextureParameters(s.parameters,s.identitySwizzle);
            descriptors.add(descriptor);
        }
        builder.setUniforms(uniforms,descriptors);
        Map<Integer,VTextureSelector.TextureBinding> previous=new HashMap<>();
        try (var stack=MemoryStack.stackPush()) {
            for (var t:transfers) {
                t.gpu.createBuffer(t.size);
                MemoryUtil.memCopy(t.address,t.gpu.getDataPtr(),t.size);
                builder.addStorageBuffer(t.binding,VK_SHADER_STAGE_COMPUTE_BIT,t.gpu);
            }
            builder.compileComputeShader("gl_compute",shader.source());
            var pipeline=builder.createComputePipeline();
            try {
                for (var s:sampled) {
                    previous.computeIfAbsent(s.sampler.slot(),VTextureSelector::captureBinding);
                    if (s.parameters==null) VTextureSelector.bindStandaloneView(s.sampler.slot(),s.image,s.view);
                    else VTextureSelector.bindSampledViewFromUnit(s.sampler.slot(),s.unit,s.image,s.view);
                }
                for (var descriptor:pipeline.getImageDescriptors()) {
                    if (descriptor.useSampler && descriptor.tryResolveSampler(descriptor.getImage())==0L) {
                        error(GL_INVALID_OPERATION); return;
                    }
                }
                var cmd=Renderer.getCommandBuffer();
                for (var image:images)
                    image.getImage().transitionImageLayout(stack,cmd,image.getMipLevel(),VK_IMAGE_LAYOUT_GENERAL);
                pipeline.dispatch(cmd,Renderer.getCurrentFrame(),x,y,z);
                var memory=VkMemoryBarrier.calloc(1,stack);
                memory.get(0).sType$Default().srcAccessMask(VK_ACCESS_SHADER_WRITE_BIT)
                        .dstAccessMask(VK_ACCESS_HOST_READ_BIT | VK_ACCESS_MEMORY_READ_BIT | VK_ACCESS_MEMORY_WRITE_BIT);
                vkCmdPipelineBarrier(cmd,VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,
                        VK_PIPELINE_STAGE_HOST_BIT | VK_PIPELINE_STAGE_ALL_COMMANDS_BIT,0,memory,null,null);
                Renderer.getInstance().flushForReadback();
                for (var t:transfers) MemoryUtil.memCopy(t.gpu.getDataPtr(),t.address,t.size);
            } finally {
                previous.forEach((slot,binding) -> binding.restore(slot));
                pipeline.cleanUp();
            }
        } finally {
            for (var t:transfers) if (t.gpu.getId()!=0) t.gpu.scheduleFree();
        }
    }
}
