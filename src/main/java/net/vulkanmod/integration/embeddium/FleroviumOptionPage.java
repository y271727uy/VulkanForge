package net.vulkanmod.integration.embeddium;

import com.google.common.collect.ImmutableList;
import com.moepus.flerovium.Config;
import com.moepus.flerovium.Flerovium;
import me.jellysquid.mods.sodium.client.gui.options.OptionGroup;
import me.jellysquid.mods.sodium.client.gui.options.OptionImpl;
import me.jellysquid.mods.sodium.client.gui.options.OptionPage;
import me.jellysquid.mods.sodium.client.gui.options.control.TickBoxControl;
import me.jellysquid.mods.sodium.client.gui.options.storage.OptionStorage;
import net.minecraft.network.chat.Component;
import org.embeddedt.embeddium.api.OptionGUIConstructionEvent;
import org.embeddedt.embeddium.client.gui.options.OptionIdentifier;

import java.util.function.Predicate;

/** Flerovium 1.2.19 ships a config file but no settings screen. Vulkan exposes a read-only view. */
final class FleroviumOptionPage {
    private FleroviumOptionPage() {
    }

    static void add(OptionGUIConstructionEvent event) {
        var group = OptionGroup.createBuilder().setId(OptionIdentifier.create("flerovium", "settings"));
        group.add(option("entity_back_face_culling", config -> config.entityBackFaceCulling));
        group.add(option("item_back_face_culling", config -> config.itemBackFaceCulling));
        group.add(option("reduce_terrain_particles", config -> config.reduceTerrainParticles));
        group.add(option("disable_sound_distance_cull", config -> config.disableSoundDistanceCull));
        event.addPage(new OptionPage(OptionIdentifier.create("flerovium", "settings"),
                Component.literal("Flerovium"), ImmutableList.of(group.build())));
    }

    private static OptionImpl<Config, Boolean> option(String id, Predicate<Config> getter) {
        return OptionImpl.<Config, Boolean>createBuilder(Boolean.class, Storage.INSTANCE)
                .setId(OptionIdentifier.create("flerovium", id, Boolean.class))
                .setName(Component.translatable("vulkanmod.flerovium." + id))
                .setTooltip(Component.translatable("vulkanmod.options.unavailable.vulkan"))
                .setBinding((config, value) -> {}, getter::test)
                .setControl(TickBoxControl::new)
                .setEnabled(false)
                .build();
    }

    private enum Storage implements OptionStorage<Config> {
        INSTANCE;

        @Override
        public Config getData() {
            return Flerovium.config;
        }

        @Override
        public void save() {
            // Read-only on Vulkan. Preserve the configuration for OpenGL launches.
        }
    }
}
