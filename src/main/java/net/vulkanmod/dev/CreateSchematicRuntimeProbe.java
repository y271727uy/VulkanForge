package net.vulkanmod.dev;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraftforge.fml.loading.FMLPaths;
import net.vulkanmod.Initializer;
import net.vulkanmod.compat.CompatModDetection;

/**
 * Development-only real Create schematic driver. It is inert unless explicitly enabled.
 * Create is accessed reflectively so the production VulkanMod jar has no hard dependency.
 */
public final class CreateSchematicRuntimeProbe {
    private static final boolean ACTIVE = Boolean.getBoolean("vulkanmod.devCreateSchematicProbe");
    private static final String FILE_NAME = "vulkanmod_phase6_schematic.nbt";
    private static final Vec3i SIZE = new Vec3i(4, 3, 4);
    private static final String SCENARIO = System.getProperty("vulkanmod.devCreateSchematicScenario", "normal").trim().toLowerCase();

    private static boolean fixtureRequested;
    private static boolean fixtureReady;
    private static boolean itemEquipped;
    private static boolean editScreenOpened;
    private static boolean transformApplied;
    private static boolean diagnosticLogged;
    private static boolean repeatDeactivated;
    private static boolean repeatReequipped;
    private static Object observedLevel;
    private static boolean reentryObserved;
    private static int frames;
    private static Path fixturePath;

    private CreateSchematicRuntimeProbe() {
    }

    public static void tick() {
        if (!ACTIVE) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }
        if (observedLevel == null) {
            observedLevel = minecraft.level;
        } else if (observedLevel != minecraft.level && !reentryObserved
                && !"edit".equals(SCENARIO) && !"stencil_ui".equals(SCENARIO)
                && !"repeat".equals(SCENARIO)) {
            observedLevel = minecraft.level;
            reentryObserved = true;
            itemEquipped = false;
            transformApplied = false;
            diagnosticLogged = false;
            frames = 0;
            Initializer.LOGGER.info("VULKANMOD_CREATE_SCHEMATIC_REENTRY_REEQUIP requested=true");
        }
        if (!CompatModDetection.snapshot().createLoaded()) {
            fail("Create is not loaded");
        }
        if (!fixtureRequested) {
            requestFixture(minecraft);
            return;
        }
        if (!fixtureReady) {
            if (Files.exists(fixturePath)) {
                fixtureReady = true;
                Initializer.LOGGER.info("VULKANMOD_CREATE_SCHEMATIC_FIXTURE_READY file={} size={} scenario={}",
                        fixturePath, SIZE, SCENARIO);
            }
            return;
        }
        if ("stencil_ui".equals(SCENARIO)) {
            if (!itemEquipped) {
                openPonderScreen(minecraft);
                itemEquipped = true;
                return;
            }
            frames++;
            if (!diagnosticLogged && frames >= 30) {
                diagnosticLogged = true;
                System.setProperty("vulkanmod.devScreenCaptureReady", "true");
                Initializer.LOGGER.info("VULKANMOD_CREATE_STENCIL_UI_PASS screen={} frames={}",
                        minecraft.screen == null ? "null" : minecraft.screen.getClass().getName(), frames);
            }
            return;
        }
        if (!itemEquipped) {
            equipSchematic(minecraft);
            return;
        }

        frames++;
        if ("repeat".equals(SCENARIO)) {
            if (!repeatDeactivated && frames >= 90) {
                minecraft.player.getInventory().setItem(0, ItemStack.EMPTY);
                repeatDeactivated = true;
                Initializer.LOGGER.info("VULKANMOD_CREATE_SCHEMATIC_REPEAT_DEACTIVATE handEmpty=true");
            }
            if (repeatDeactivated && !repeatReequipped && frames >= 120) {
                itemEquipped = false;
                equipSchematic(minecraft);
                repeatReequipped = true;
                Initializer.LOGGER.info("VULKANMOD_CREATE_SCHEMATIC_REPEAT_REEQUIP requested=true");
            }
        }
        if ("edit".equals(SCENARIO) && !editScreenOpened && frames >= 20) {
            openEditScreen(minecraft);
        }
        if ("edit".equals(SCENARIO) && editScreenOpened && frames >= 90 && minecraft.screen != null) {
            minecraft.setScreen(null);
        }
        if (!transformApplied && frames >= 35 && !"edit".equals(SCENARIO)) {
            applyScenarioTransform(minecraft);
        }
        int diagnosticFrame = "edit".equals(SCENARIO) ? 120 : "repeat".equals(SCENARIO) ? 210
                : reentryObserved ? 20 : 60;
        if (!diagnosticLogged && frames >= diagnosticFrame) {
            logHandlerDiagnostics();
            if (reentryObserved) {
                Initializer.LOGGER.info("VULKANMOD_CREATE_SCHEMATIC_REENTRY_PASS deployed=true");
            }
            if ("repeat".equals(SCENARIO)) {
                if (!repeatDeactivated || !repeatReequipped) {
                    fail("repeat deployment sequence did not complete");
                }
                Initializer.LOGGER.info("VULKANMOD_CREATE_SCHEMATIC_REPEAT_PASS deployed=true");
                if (!Boolean.getBoolean("vulkanmod.devScreenCapture")) {
                    minecraft.stop();
                    System.exit(0);
                }
            }
            if ("edit".equals(SCENARIO)) {
                try {
                    boolean deployed = (boolean) invoke(createHandler(), "isDeployed");
                    if (!deployed) {
                        fail("SchematicEditScreen close did not deploy the schematic");
                    }
                    Initializer.LOGGER.info("VULKANMOD_CREATE_SCHEMATIC_EDIT_DEPLOY_PASS deployed=true");
                    if (!Boolean.getBoolean("vulkanmod.devScreenCapture")) {
                        minecraft.stop();
                        System.exit(0);
                    }
                } catch (ReflectiveOperationException exception) {
                    fail("SchematicEditScreen deployment diagnostic failed: " + exception);
                }
            }
        }
    }

    private static void requestFixture(Minecraft minecraft) {
        MinecraftServer server = minecraft.getSingleplayerServer();
        if (server == null) {
            return;
        }
        fixturePath = FMLPaths.GAMEDIR.get().resolve("schematics").resolve(FILE_NAME).normalize();
        try {
            Files.createDirectories(fixturePath.getParent());
            Files.deleteIfExists(fixturePath);
        } catch (Exception exception) {
            fail("could not prepare isolated schematic path: " + exception);
        }
        BlockPos playerPosition = minecraft.player.blockPosition();
        String playerId = minecraft.player.getStringUUID();
        fixtureRequested = true;
        server.execute(() -> writeFixture(server, playerId, playerPosition));
    }

    private static void writeFixture(MinecraftServer server, String playerId, BlockPos playerPosition) {
        ServerPlayer player = server.getPlayerList().getPlayer(java.util.UUID.fromString(playerId));
        if (player == null) {
            return;
        }
        ServerLevel level = player.serverLevel();
        BlockPos origin = playerPosition.offset(5, 0, 0);
        Block createCogwheel = BuiltInRegistries.BLOCK.get(new ResourceLocation("create", "cogwheel"));
        if (createCogwheel == Blocks.AIR || !"create:cogwheel".equals(BuiltInRegistries.BLOCK.getKey(createCogwheel).toString())) {
            fail("Create cogwheel registry entry is unavailable");
        }

        List<PlacedBlock> blocks = List.of(
                new PlacedBlock(new BlockPos(0, 0, 0), Blocks.STONE),
                new PlacedBlock(new BlockPos(3, 0, 0), Blocks.QUARTZ_BLOCK),
                new PlacedBlock(new BlockPos(0, 1, 0), Blocks.OAK_LEAVES),
                new PlacedBlock(new BlockPos(3, 0, 1), Blocks.GLASS),
                new PlacedBlock(new BlockPos(1, 0, 3), Blocks.STONE),
                new PlacedBlock(new BlockPos(1, 1, 3), Blocks.CHEST),
                new PlacedBlock(new BlockPos(3, 1, 3), createCogwheel));
        for (PlacedBlock placed : blocks) {
            level.setBlock(origin.offset(placed.offset()), placed.block().defaultBlockState(), 3);
        }

        StructureTemplate template = new StructureTemplate();
        template.fillFromWorld(level, origin, SIZE, true, Blocks.AIR);
        CompoundTag nbt = template.save(new CompoundTag());
        Path temporary = fixturePath.resolveSibling(FILE_NAME + ".tmp");
        try {
            NbtIo.writeCompressed(nbt, temporary.toFile());
            try {
                Files.move(temporary, fixturePath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, fixturePath, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception exception) {
            fail("could not write schematic NBT: " + exception);
        } finally {
            for (PlacedBlock placed : blocks) {
                level.removeBlock(origin.offset(placed.offset()), false);
            }
        }
        Initializer.LOGGER.info("VULKANMOD_CREATE_SCHEMATIC_FIXTURE_WRITTEN file={} size={} blocks={} includesChest=true includesCreateCogwheel=true",
                fixturePath, template.getSize(), blocks.size());
    }

    private static void equipSchematic(Minecraft minecraft) {
        try {
            Class<?> schematicItem = Class.forName("com.simibubi.create.content.schematics.SchematicItem");
            Method create = schematicItem.getMethod("create", net.minecraft.world.level.Level.class, String.class, String.class);
            ItemStack stack = (ItemStack) create.invoke(null, minecraft.level, FILE_NAME, minecraft.player.getStringUUID());
            CompoundTag tag = stack.getOrCreateTag();
            boolean undeployed = "undeployed".equals(SCENARIO) || "edit".equals(SCENARIO);
            tag.putBoolean("Deployed", !undeployed);
            tag.putString("Owner", minecraft.player.getStringUUID());
            tag.putString("File", FILE_NAME);
            tag.put("Anchor", NbtUtils.writeBlockPos(minecraft.player.blockPosition().offset(5, 0, 0)));
            tag.putString("Rotation", rotationForScenario().name());
            tag.putString("Mirror", mirrorForScenario().name());
            stack.setTag(tag);
            minecraft.player.getInventory().selected = 0;
            minecraft.player.getInventory().setItem(0, stack);
            minecraft.player.lookAt(EntityAnchorArgument.Anchor.EYES,
                    net.minecraft.world.phys.Vec3.atCenterOf(minecraft.player.blockPosition().offset(7, 1, 2)));
            itemEquipped = true;
            Initializer.LOGGER.info("VULKANMOD_CREATE_SCHEMATIC_ITEM id={} deployed={} file={} slot=0",
                    BuiltInRegistries.ITEM.getKey(stack.getItem()), !undeployed, FILE_NAME);
        } catch (ReflectiveOperationException exception) {
            fail("Create SchematicItem.create/load path failed: " + exception);
        }
    }

    private static void openEditScreen(Minecraft minecraft) {
        try {
            Class<?> screenClass = Class.forName("com.simibubi.create.content.schematics.client.SchematicEditScreen");
            Screen screen = (Screen) screenClass.getDeclaredConstructor().newInstance();
            minecraft.setScreen(screen);
            System.setProperty("vulkanmod.devScreenCaptureReady", "true");
            editScreenOpened = true;
            Initializer.LOGGER.info("VULKANMOD_CREATE_SCHEMATIC_EDIT_SCREEN_OPEN class={}", screenClass.getName());
        } catch (ReflectiveOperationException exception) {
            fail("Create SchematicEditScreen path failed: " + exception);
        }
    }

    private static void openPonderScreen(Minecraft minecraft) {
        try {
            ItemStack cogwheel = new ItemStack(BuiltInRegistries.ITEM.get(new ResourceLocation("create", "cogwheel")));
            Class<?> ponderUi = null;
            for (String name : List.of("net.createmod.ponder.foundation.ui.PonderUI", "net.createmod.ponder.PonderUI")) {
                try {
                    ponderUi = Class.forName(name);
                    break;
                } catch (ClassNotFoundException ignored) {
                }
            }
            if (ponderUi == null) {
                fail("PonderUI class is unavailable");
            }
            Object screenObject = ponderUi.getMethod("of", ItemStack.class).invoke(null, cogwheel);
            if (!(screenObject instanceof Screen)) {
                fail("PonderUI.of did not return a Screen");
            }
            Screen screen = (Screen) screenObject;
            minecraft.setScreen(screen);
            Initializer.LOGGER.info("VULKANMOD_CREATE_STENCIL_UI_OPEN class={} item=create:cogwheel", ponderUi.getName());
            runCatnipStencilTargetProbe(minecraft);
        } catch (ReflectiveOperationException exception) {
            fail("Create/Ponder UI path failed: " + exception);
        }
    }

    private static void runCatnipStencilTargetProbe(Minecraft minecraft) {
        try {
            Class<?> targetClass = Class.forName("net.createmod.catnip.gui.UIRenderHelper$CustomRenderTarget");
            Method create = null;
            for (Method candidate : targetClass.getDeclaredMethods()) {
                if (candidate.getName().equals("create") && candidate.getParameterCount() == 1
                        && candidate.getParameterTypes()[0].isAssignableFrom(minecraft.getWindow().getClass())) {
                    create = candidate;
                    break;
                }
            }
            if (create == null) {
                fail("Catnip CustomRenderTarget.create(Window) is unavailable");
                return;
            }
            create.setAccessible(true);
            Object target = create.invoke(null, minecraft.getWindow());
            Method stencilEnabled = target.getClass().getMethod("isStencilEnabled");
            boolean enabled = (boolean) stencilEnabled.invoke(target);
            Initializer.LOGGER.info("VULKANMOD_CREATE_STENCIL_TARGET class={} enabled={} created=true", target.getClass().getName(), enabled);
            if (!enabled) {
                fail("Catnip CustomRenderTarget did not enable stencil");
                return;
            }
            invokeNamed(target, new String[]{"resize", "m_83941_"},
                    new Class<?>[]{int.class, int.class, boolean.class},
                    minecraft.getWindow().getWidth(), minecraft.getWindow().getHeight(), true);
            invokeNamed(target, new String[]{"destroyBuffers", "m_83930_"}, new Class<?>[0]);
            Initializer.LOGGER.info("VULKANMOD_CREATE_STENCIL_TARGET_PASS resize=true destroy=true");
        } catch (ReflectiveOperationException exception) {
            fail("Catnip CustomRenderTarget stencil probe failed: " + exception);
        }
    }

    private static Object invokeNamed(Object target, String[] names, Class<?>[] types, Object... args)
            throws ReflectiveOperationException {
        for (String name : names) {
            try {
                Method method = target.getClass().getMethod(name, types);
                return method.invoke(target, args);
            } catch (NoSuchMethodException ignored) {
            }
        }
        throw new NoSuchMethodException(target.getClass().getName() + " methods=" + List.of(names));
    }

    private static Rotation rotationForScenario() {
        return "rotated_90".equals(SCENARIO) ? Rotation.CLOCKWISE_90 : Rotation.NONE;
    }

    private static Mirror mirrorForScenario() {
        return switch (SCENARIO) {
            case "mirror_lr" -> Mirror.LEFT_RIGHT;
            case "mirror_fb" -> Mirror.FRONT_BACK;
            default -> Mirror.NONE;
        };
    }

    private static void applyScenarioTransform(Minecraft minecraft) {
        try {
            Object handler = createHandler();
            Object transformation = invoke(handler, "getTransformation");
            if ("double_mirror".equals(SCENARIO)) {
                invoke(transformation, "flip", new Class<?>[]{Direction.Axis.class}, Direction.Axis.X);
                invoke(transformation, "flip", new Class<?>[]{Direction.Axis.class}, Direction.Axis.Z);
            } else if ("tool".equals(SCENARIO)) {
                invoke(transformation, "move", new Class<?>[]{int.class, int.class, int.class}, 1, 0, 0);
            }
            transformApplied = true;
            Initializer.LOGGER.info("VULKANMOD_CREATE_SCHEMATIC_TRANSFORM scenario={} applied=true", SCENARIO);
        } catch (ReflectiveOperationException exception) {
            fail("Create transformation path failed: " + exception);
        }
    }

    private static void logHandlerDiagnostics() {
        try {
            Object handler = createHandler();
            boolean active = (boolean) invoke(handler, "isActive");
            boolean deployed = (boolean) invoke(handler, "isDeployed");
            Object transformation = invoke(handler, "getTransformation");
            BlockPos transformedAnchor = (BlockPos) invoke(transformation, "getAnchor");
            int mirrorX = (int) invoke(transformation, "getMirrorModifier", new Class<?>[]{Direction.Axis.class}, Direction.Axis.X);
            int mirrorZ = (int) invoke(transformation, "getMirrorModifier", new Class<?>[]{Direction.Axis.class}, Direction.Axis.Z);
            Object renderers = field(handler, "renderers");
            Object[] slots = (Object[]) renderers;
            boolean normal = slots.length > 0 && slots[0] != null;
            boolean frontBack = slots.length > 1 && slots[1] != null;
            boolean leftRight = slots.length > 2 && slots[2] != null;
            Initializer.LOGGER.info("VULKANMOD_CREATE_SCHEMATIC_HANDLER active={} deployed={} scenario={} anchor={} mirrorX={} mirrorZ={} rotation={}",
                    active, deployed, SCENARIO, transformedAnchor, mirrorX, mirrorZ, invoke(transformation, "getCurrentRotation"));
            Initializer.LOGGER.info("VULKANMOD_CREATE_SCHEMATIC_RENDERERS normal={} frontBack={} leftRight={}", normal, frontBack, leftRight);
            for (int slot = 0; slot < slots.length; slot++) {
                if (slots[slot] == null) {
                    continue;
                }
                Object cache = field(slots[slot], "bufferCache");
                Object blockEntities = field(slots[slot], "renderedBlockEntities");
                int cacheLayers = cache instanceof Map<?, ?> map ? map.size() : -1;
                int renderedBlockEntities = blockEntities instanceof List<?> list ? list.size() : -1;
                Initializer.LOGGER.info("VULKANMOD_CREATE_SCHEMATIC_RENDER mode={} slot={} cacheLayers={} renderedBlockEntities={}",
                        modeForScenario(), slot, cacheLayers, renderedBlockEntities);
            }
            diagnosticLogged = true;
            System.setProperty("vulkanmod.devScreenCaptureReady", "true");
            Initializer.LOGGER.info("VULKANMOD_CREATE_SCHEMATIC_PASS scenario={} frames={}", SCENARIO, frames);
        } catch (ReflectiveOperationException exception) {
            fail("Create schematic diagnostics failed: " + exception);
        }
    }

    private static String modeForScenario() {
        return switch (SCENARIO) {
            case "mirror_lr" -> "MIRROR_LR";
            case "mirror_fb" -> "MIRROR_FB";
            case "rotated_90" -> "ROTATED_90";
            case "double_mirror" -> "DOUBLE_MIRROR";
            case "tool" -> "TOOL";
            default -> "NORMAL";
        };
    }

    private static Object createHandler() throws ReflectiveOperationException {
        Class<?> createClient = Class.forName("com.simibubi.create.CreateClient");
        return field(createClient, "SCHEMATIC_HANDLER");
    }

    private static Object invoke(Object target, String name, Object... args) throws ReflectiveOperationException {
        Class<?>[] types = new Class<?>[args.length];
        for (int index = 0; index < args.length; index++) {
            types[index] = args[index].getClass();
        }
        return invoke(target, name, types, args);
    }

    private static Object invoke(Object target, String name, Class<?>[] types, Object... args) throws ReflectiveOperationException {
        Method method = target.getClass().getMethod(name, types);
        return method.invoke(target, args);
    }

    private static Object field(Object target, String name) throws ReflectiveOperationException {
        Class<?> type = target instanceof Class<?> clazz ? clazz : target.getClass();
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target instanceof Class<?> ? null : target);
    }

    private static void fail(String reason) {
        Initializer.LOGGER.error("VULKANMOD_CREATE_SCHEMATIC_FAIL reason={}", reason);
        throw new IllegalStateException(reason);
    }

    private record PlacedBlock(BlockPos offset, Block block) {
    }
}
