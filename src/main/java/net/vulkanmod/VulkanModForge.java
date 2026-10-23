package net.vulkanmod;

import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.vulkanmod.client.gui.ExampleContainerScreen;
import net.vulkanmod.internal.extension.ExtensionBootstrap;
import net.vulkanmod.registry.VulkanModMenus;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLPaths;

@Mod(VulkanModForge.MOD_ID)
public class VulkanModForge {
    public static final String MOD_ID = "vulkanmod";

    @SuppressWarnings("removal")
    public VulkanModForge() {
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();
        VulkanModMenus.REGISTRY.register(modEventBus);
        ExtensionBootstrap.registerModBusListeners(modEventBus);
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            Initializer.ensureEarlyConfig(
                    FMLPaths.CONFIGDIR.get(),
                    ModList.get().getModContainerById(MOD_ID)
                            .map(container -> container.getModInfo().getVersion().toString())
                            .orElse("unknown")
            );
            modEventBus.addListener(this::onClientSetup);
        });
    }

    private void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            Initializer.initClient(
                    FMLPaths.CONFIGDIR.get(),
                    ModList.get().getModContainerById(MOD_ID)
                            .map(container -> container.getModInfo().getVersion().toString())
                            .orElse("unknown")
            );
            ExtensionBootstrap.initialize(FMLPaths.CONFIGDIR.get());
            MenuScreens.register(VulkanModMenus.EXAMPLE_MENU.get(), new MenuScreens.ScreenConstructor<net.vulkanmod.inventory.ExampleMenu, ExampleContainerScreen>() {
                @Override
                public ExampleContainerScreen create(net.vulkanmod.inventory.ExampleMenu menu, Inventory inventory, Component title) {
                    return new ExampleContainerScreen(menu, inventory, title);
                }
            });
        });
    }
}
