package net.vulkanmod.dev;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.vulkanmod.Initializer;

import static org.lwjgl.glfw.GLFW.glfwSetCursorPos;

/** Development-only survival inventory fixture; never used by normal gameplay. */
public final class InventoryVisualFixture {
    private InventoryVisualFixture() {
    }

    public static void prepare(Minecraft minecraft) {
        if (!Boolean.getBoolean("vulkanmod.devMode")
                || !Boolean.getBoolean("vulkanmod.devScreenCapture")
                || minecraft.player == null) {
            return;
        }

        ItemStack foilSword = new ItemStack(Items.DIAMOND_SWORD);
        foilSword.enchant(Enchantments.SHARPNESS, 3);

        ItemStack[] fixture = {
                new ItemStack(Items.DIAMOND, 2),
                new ItemStack(Items.APPLE, 3),
                new ItemStack(Items.STONE),
                new ItemStack(Items.GLASS),
                foilSword,
                new ItemStack(Items.COMPASS),
                new ItemStack(Items.TRIDENT),
                new ItemStack(Items.SPYGLASS)
        };

        for (int i = 0; i < fixture.length; i++) {
            int slot = 9 + i;
            minecraft.player.getInventory().setItem(slot, fixture[i]);
            Initializer.LOGGER.info("VISUAL_FIXTURE slot={} item={} count={}", slot,
                    BuiltInRegistries.ITEM.getKey(fixture[i].getItem()), fixture[i].getCount());
        }

        if (minecraft.screen instanceof InventoryScreen
                && Boolean.getBoolean("vulkanmod.devScreenCaptureTooltip")) {
            // InventoryScreen's first main-inventory row starts at (left+8, top+84).
            // The foil sword is slot 13, column 4; place the real OS cursor over it.
            double logicalX = (minecraft.screen.width - 176) / 2.0 + 8 + 18 * 4 + 8;
            double logicalY = (minecraft.screen.height - 166) / 2.0 + 84 + 8;
            glfwSetCursorPos(minecraft.getWindow().getWindow(),
                    logicalX * minecraft.getWindow().getWidth() / minecraft.screen.width,
                    logicalY * minecraft.getWindow().getHeight() / minecraft.screen.height);
            Initializer.LOGGER.info("VISUAL_FIXTURE_TOOLTIP slot=13 item=minecraft:diamond_sword");
        }
    }
}
