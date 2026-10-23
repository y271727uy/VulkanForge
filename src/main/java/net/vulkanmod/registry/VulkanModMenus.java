package net.vulkanmod.registry;

import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.vulkanmod.VulkanModForge;
import net.vulkanmod.inventory.ExampleMenu;

public final class VulkanModMenus {
    public static final DeferredRegister<MenuType<?>> REGISTRY =
            DeferredRegister.create(ForgeRegistries.MENU_TYPES, VulkanModForge.MOD_ID);

    public static final RegistryObject<MenuType<ExampleMenu>> EXAMPLE_MENU =
            REGISTRY.register("example_menu", () -> IForgeMenuType.create(ExampleMenu::new));

    private VulkanModMenus() {
    }
}
