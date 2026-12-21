package net.vulkanmod.integration.embeddium;

import me.jellysquid.mods.sodium.client.gui.SodiumOptionsGUI;
import me.jellysquid.mods.sodium.client.gui.options.OptionFlag;
import me.jellysquid.mods.sodium.client.gui.options.OptionGroup;
import me.jellysquid.mods.sodium.client.gui.options.control.Control;
import me.jellysquid.mods.sodium.client.gui.options.control.ControlValueFormatter;
import me.jellysquid.mods.sodium.client.gui.options.control.CyclingControl;
import me.jellysquid.mods.sodium.client.gui.options.control.SliderControl;
import me.jellysquid.mods.sodium.client.gui.options.control.TickBoxControl;
import me.jellysquid.mods.sodium.client.gui.options.storage.OptionStorage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.fml.ModList;
import org.embeddedt.embeddium.render.ShaderModBridge;
import net.minecraft.network.chat.Component;
import net.vulkanmod.Initializer;
import net.vulkanmod.config.gui.ModLogos;
import net.vulkanmod.config.gui.ModSettingsEntry;
import net.vulkanmod.config.gui.OptionBlock;
import net.vulkanmod.config.option.CyclingOption;
import net.vulkanmod.config.option.Option;
import net.vulkanmod.config.option.OptionPage;
import net.vulkanmod.config.option.RangeOption;
import net.vulkanmod.config.option.ReadOnlyOption;
import net.vulkanmod.config.option.SwitchOption;
import org.embeddedt.embeddium.client.gui.options.OptionIdentifier;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Other mods' pages of Embeddium's video settings, as mod entries of VulkanMod's screen (Chloride's VulkanMod design).
 * Mods register them with Embeddium only; this collects them the way Embeddium's screen does, by constructing it,
 * and drives each option through Embeddium's own option object, so values, availability and saving stay Embeddium's.
 * Every mod with pages there gets an entry, Embeddium included; only VulkanMod's own pages are left out, being its
 * first entry already.
 */
final class EmbeddiumAddonPages {
    /** VulkanMod's own pages on Embeddium's screen: already VulkanMod's first entry. */
    private static final String VULKANMOD = "vulkanmod";
    /** Owners of Embeddium's built-in options; options of any other mod on Embeddium's pages go to that mod. */
    private static final Set<String> EMBEDDIUM_OWNERS = Set.of("minecraft", "embeddium", "sodium");

    private static final Field PAGES = field(SodiumOptionsGUI.class, "pages");
    private static final Field SLIDER_MIN = field(SliderControl.class, "min");
    private static final Field SLIDER_MAX = field(SliderControl.class, "max");
    private static final Field SLIDER_INTERVAL = field(SliderControl.class, "interval");
    private static final Field SLIDER_MODE = field(SliderControl.class, "mode");
    private static final Field CYCLING_VALUES = field(CyclingControl.class, "allowedValues");

    /** Applied since the last {@link #flush}: what Embeddium's screen does once per Apply. */
    private static final Set<OptionStorage<?>> DIRTY = new HashSet<>();
    private static final EnumSet<OptionFlag> FLAGS = EnumSet.noneOf(OptionFlag.class);

    private EmbeddiumAddonPages() {
    }

    private static Field field(Class<?> owner, String name) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException | RuntimeException e) {
            Initializer.LOGGER.warn("Embeddium's {}.{} is missing; other mods' settings may not show on VulkanMod's screen",
                    owner.getSimpleName(), name, e);
            return null;
        }
    }

    /**
     * One settings entry per mod with pages (or groups) on Embeddium's screen, for VulkanMod's screen; worked out each
     * time it opens. Each entry builds fresh VulkanMod pages on every call (the screen rebuilds its widgets on resize).
     */
    @SuppressWarnings("unchecked")
    static List<ModSettingsEntry> entries() {
        if (PAGES == null) return List.of();
        List<me.jellysquid.mods.sodium.client.gui.options.OptionPage> pages;
        try {
            pages = List.copyOf((List<me.jellysquid.mods.sodium.client.gui.options.OptionPage>)
                    PAGES.get(new SodiumOptionsGUI(Minecraft.getInstance().screen)));
        } catch (Exception | LinkageError e) {
            Initializer.LOGGER.warn("Could not collect other mods' Embeddium settings pages", e);
            return List.of();
        }

        // mod id -> page name -> groups (each a list of Embeddium options), in Embeddium's order
        Map<String, Map<String, List<List<me.jellysquid.mods.sodium.client.gui.options.Option<?>>>>> byMod = new LinkedHashMap<>();
        for (var page : pages) {
            String pageMod = page.getId().getModId();
            if (VULKANMOD.equals(pageMod)) continue;
            boolean embeddiumPage = EMBEDDIUM_OWNERS.contains(pageMod);
            String pageName = page.getName().getString();
            for (OptionGroup group : page.getGroups()) {
                // Embeddium's pages also carry groups other mods added to them: those go to the adding mod.
                Map<String, List<me.jellysquid.mods.sodium.client.gui.options.Option<?>>> groupByMod = new LinkedHashMap<>();
                for (var option : group.getOptions()) {
                    String owner = embeddiumPage ? owner(option, pageMod) : pageMod;
                    if (VULKANMOD.equals(owner)) continue;
                    groupByMod.computeIfAbsent(owner, k -> new ArrayList<>()).add(option);
                }
                groupByMod.forEach((mod, options) -> byMod
                        .computeIfAbsent(mod, k -> new LinkedHashMap<>())
                        .computeIfAbsent(pageName, k -> new ArrayList<>())
                        .add(options));
            }
        }

        List<ModSettingsEntry> entries = new ArrayList<>();
        // Embeddium adds the shader pack screen as a tab of its own, not a page: here an entry with one page that
        // opens it (under Vulkan, ClientScreenHooks replaces that screen with the notice that shaders are off).
        ModSettingsEntry shaderEntry = null;
        if (ShaderModBridge.isShaderModPresent()) {
            String shaderMod = ModList.get().isLoaded("oculus") ? "oculus" : "iris";
            Map<String, List<List<me.jellysquid.mods.sodium.client.gui.options.Option<?>>>> modPages =
                    byMod.remove(shaderMod);
            shaderEntry = new ModSettingsEntry(
                    Component.literal(ModList.get().getModContainerById(shaderMod)
                            .map(c -> c.getModInfo().getDisplayName()).orElse(shaderMod)),
                    () -> ModLogos.logo(shaderMod),
                    () -> {
                        List<OptionPage> shaderPages = new ArrayList<>();
                        shaderPages.add(OptionPage.external(
                                Component.translatable("options.iris.shaderPackSelection").getString(),
                                parent -> ShaderModBridge.openShaderScreen(parent) instanceof Screen screen ? screen : null));
                        if (modPages != null) shaderPages.addAll(convert(modPages));
                        return shaderPages;
                    },
                    EmbeddiumAddonPages::flush);
        }
        byMod.forEach((mod, modPages) -> entries.add(new ModSettingsEntry(
                Component.literal(ModList.get().getModContainerById(mod)
                        .map(c -> c.getModInfo().getDisplayName()).orElse(mod)),
                () -> ModLogos.logo(mod),
                () -> convert(modPages),
                EmbeddiumAddonPages::flush)));
        if (shaderEntry != null) entries.add(shaderEntry); // last, as on Embeddium's screen
        return entries;
    }

    private static List<OptionPage> convert(
            Map<String, List<List<me.jellysquid.mods.sodium.client.gui.options.Option<?>>>> pages) {
        List<OptionPage> result = new ArrayList<>();
        pages.forEach((name, groups) -> {
            List<OptionBlock> blocks = new ArrayList<>();
            for (var group : groups) {
                List<Option<?>> options = new ArrayList<>();
                for (var option : group) {
                    Option<?> converted = convert(option);
                    if (converted != null) options.add(converted);
                }
                if (!options.isEmpty()) blocks.add(new OptionBlock("", options.toArray(Option<?>[]::new)));
            }
            if (!blocks.isEmpty()) result.add(new OptionPage(name, blocks.toArray(OptionBlock[]::new)));
        });
        return result;
    }

    /** The mod an option on one of Embeddium's pages belongs to: the mod that added it, else Embeddium. */
    private static String owner(me.jellysquid.mods.sodium.client.gui.options.Option<?> option, String pageMod) {
        OptionIdentifier<?> id = option.getId();
        if (id == null || !OptionIdentifier.isPresent(id) || EMBEDDIUM_OWNERS.contains(id.getModId())) {
            return pageMod;
        }
        return id.getModId();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Option<?> convert(me.jellysquid.mods.sodium.client.gui.options.Option<?> source) {
        try {
            Control<?> control = source.getControl();
            Option<?> option;
            if (control instanceof TickBoxControl) {
                var typed = (me.jellysquid.mods.sodium.client.gui.options.Option<Boolean>) source;
                option = new SwitchOption(source.getName(), value -> set(typed, value), () -> read(typed));
            } else if (control instanceof SliderControl && SLIDER_MODE != null) {
                var typed = (me.jellysquid.mods.sodium.client.gui.options.Option<Integer>) source;
                ControlValueFormatter mode = (ControlValueFormatter) SLIDER_MODE.get(control);
                option = new RangeOption(source.getName(), SLIDER_MIN.getInt(control), SLIDER_MAX.getInt(control),
                        SLIDER_INTERVAL.getInt(control), mode::format, value -> set(typed, value), () -> read(typed));
            } else if (control instanceof CyclingControl<?> cycling && CYCLING_VALUES != null) {
                var typed = (me.jellysquid.mods.sodium.client.gui.options.Option) source;
                Enum[] values = (Enum[]) CYCLING_VALUES.get(control);
                Component[] names = cycling.getNames();
                option = new CyclingOption(source.getName(), values, value -> set(typed, value), () -> read(typed))
                        .setTranslator(value -> {
                            int ordinal = ((Enum<?>) value).ordinal();
                            return ordinal < names.length ? names[ordinal] : Component.literal(String.valueOf(value));
                        });
            } else {
                // A control type of the mod's own: shown, but changed on Embeddium's (or Chloride's) screens.
                option = new ReadOnlyOption(source.getName(), () -> Component.literal(String.valueOf(read(source))));
            }
            Component tooltip = source.getTooltip();
            if (tooltip != null) option.setTooltip(tooltip);
            option.setActivationFn(source::isAvailable);
            return option;
        } catch (Exception | LinkageError e) {
            Initializer.LOGGER.warn("Could not show Embeddium option {} on VulkanMod's screen", source.getId(), e);
            return null;
        }
    }

    /** The stored value: Embeddium's option keeps a pending one, which VulkanMod's option holds instead. */
    private static <T> T read(me.jellysquid.mods.sodium.client.gui.options.Option<T> option) {
        option.reset();
        return option.getValue();
    }

    private static <T> void set(me.jellysquid.mods.sodium.client.gui.options.Option<T> option, T value) {
        option.setValue(value);
        if (option.hasChanged()) {
            option.applyChanges();
            FLAGS.addAll(option.getFlags());
            DIRTY.add(option.getStorage());
        }
    }

    /** After VulkanMod's screen applied its options: reloads and saves as Embeddium's Apply does. */
    static void flush() {
        if (DIRTY.isEmpty() && FLAGS.isEmpty()) return;
        Minecraft client = Minecraft.getInstance();
        if (client.level != null) {
            if (FLAGS.contains(OptionFlag.REQUIRES_RENDERER_RELOAD)) {
                client.levelRenderer.allChanged();
            } else if (FLAGS.contains(OptionFlag.REQUIRES_RENDERER_UPDATE)) {
                client.levelRenderer.needsUpdate();
            }
        }
        if (FLAGS.contains(OptionFlag.REQUIRES_ASSET_RELOAD)) {
            client.updateMaxMipLevel(client.options.mipmapLevels().get());
            client.delayTextureReload();
        }
        for (OptionStorage<?> storage : DIRTY) {
            try {
                storage.save();
            } catch (Exception e) {
                Initializer.LOGGER.warn("Could not save {}", storage, e);
            }
        }
        DIRTY.clear();
        FLAGS.clear();
    }
}
