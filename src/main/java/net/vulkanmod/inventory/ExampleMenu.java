package net.vulkanmod.inventory;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.vulkanmod.registry.VulkanModMenus;

public class ExampleMenu extends AbstractContainerMenu {
    private final SimpleContainer exampleContainer;

    public ExampleMenu(int containerId, Inventory playerInventory, FriendlyByteBuf ignored) {
        this(containerId, playerInventory);
    }

    public ExampleMenu(int containerId, Inventory playerInventory) {
        super(VulkanModMenus.EXAMPLE_MENU.get(), containerId);
        this.exampleContainer = new SimpleContainer(1);

        this.addSlot(new Slot(this.exampleContainer, 0, 80, 20));

        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                this.addSlot(new Slot(playerInventory, column + row * 9 + 9, 8 + column * 18, 51 + row * 18));
            }
        }

        for (int column = 0; column < 9; column++) {
            this.addSlot(new Slot(playerInventory, column, 8 + column * 18, 109));
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }
}
