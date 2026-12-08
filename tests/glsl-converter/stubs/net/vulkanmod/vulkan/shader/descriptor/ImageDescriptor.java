package net.vulkanmod.vulkan.shader.descriptor;
public final class ImageDescriptor {public final String qualifier,name;public final int imageIdx;private final int binding;public ImageDescriptor(int b,String q,String n,int i){binding=b;qualifier=q;name=n;imageIdx=i;}public int getBinding(){return binding;}}
