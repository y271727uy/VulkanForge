package net.vulkanmod.config.gui;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.vulkanmod.Initializer;
import net.vulkanmod.config.api.VkModSettingsEntryBuilder;
import net.vulkanmod.config.api.VkModSettingsFactory;
import net.vulkanmod.config.option.Options;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

/**
 * The mods whose settings VulkanMod's screen shows, VulkanMod first. Upstream VulkanMod reads these from a Fabric
 * entrypoint; on Forge, mods call {@link #register} (for example during client setup). Providers add entries worked out
 * each time the screen opens, such as other mods' pages of Embeddium's settings screen.
 */
public class ModSettingsRegistry {
    public static final ModSettingsRegistry INSTANCE = new ModSettingsRegistry();

    private final List<ModSettingsEntry> modEntries = new CopyOnWriteArrayList<>();
    private final List<Supplier<List<ModSettingsEntry>>> providers = new CopyOnWriteArrayList<>();

    ModSettingsRegistry() {
        ModSettingsEntry vulkanModSettings = new ModSettingsEntry(Component.literal("VulkanMod").withStyle(ChatFormatting.DARK_RED),
                                                                  () -> ResourceLocation.fromNamespaceAndPath("vulkanmod", "vlogo_transparent.png"),
                                                                  Options::getOptionPages,
                                                                  () -> Initializer.CONFIG.write());
        this.addModEntry(vulkanModSettings);
    }

    /** Registers a mod's settings, built with the same builder upstream's entrypoint receives. */
    public void register(VkModSettingsFactory factory) {
        this.addModEntry(factory.build(new VkModSettingsEntryBuilder()));
    }

    public void addModEntry(ModSettingsEntry entry) {
        if (!this.modEntries.contains(entry)) {
            this.modEntries.add(entry);
        }
    }

    /** Entries computed when the screen opens, listed after the registered ones. */
    public void addEntryProvider(Supplier<List<ModSettingsEntry>> provider) {
        this.providers.add(provider);
    }

    /** Registered entries, then those of the providers, as of now. */
    public List<ModSettingsEntry> getModEntries() {
        List<ModSettingsEntry> entries = new ArrayList<>(this.modEntries);
        for (var provider : this.providers) {
            try {
                entries.addAll(provider.get());
            } catch (RuntimeException | LinkageError e) {
                Initializer.LOGGER.warn("A settings page provider failed; its pages are left out", e);
            }
        }
        return entries;
    }
}
