package net.vulkanmod.dev;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.ResourceLocation;
import net.vulkanmod.Initializer;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Fixed, opt-in Create fallback fixture used by the Phase 8 profiler. */
public final class CreateKineticPerformanceProbe {
    private static final boolean ACTIVE = Boolean.getBoolean("vulkanmod.devCreatePerformance");
    private static final String SCENE = System.getProperty("vulkanmod.devCreatePerformanceScene", "vanilla")
            .trim().toLowerCase(Locale.ROOT);
    private static final float SPEED = Float.parseFloat(
            System.getProperty("vulkanmod.devCreatePerformanceSpeed", "0"));
    private static final boolean NIGHT = Boolean.getBoolean("vulkanmod.devCreatePerformanceNight");
    private static final String[] SUPPORTED = {
            "vanilla", "shafts64", "cogs64", "water16", "large16", "water64", "water100", "large32", "mixed",
            "material16", "dark16", "phases4"
    };

    private static boolean requested;
    private static boolean placed;
    private static int ticks;
    private static List<BlockPos> kineticPositions = List.of();

    private CreateKineticPerformanceProbe() {
    }

    public static void tick() {
        if (!ACTIVE || !CreateFallbackPerfProbe.active() || placed) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) return;
        MinecraftServer server = minecraft.getSingleplayerServer();
        if (server == null) return;
        if (!requested) {
            validateScene();
            requested = true;
            UUID playerId = minecraft.player.getUUID();
            BlockPos anchor = minecraft.player.blockPosition().offset(0, 2, 16);
            server.execute(() -> placeFixture(server, playerId, anchor));
            return;
        }
        if (++ticks < 20) return;
        if (!hasFixture(minecraft)) return;
        placed = true;
        Initializer.LOGGER.info("CREATE_KINETIC_PERF_FIXTURE_PASS scene={} count={} speed={} camera=fixed",
                SCENE, kineticPositions.size(), SPEED);
    }

    private static void validateScene() {
        for (String candidate : SUPPORTED) if (candidate.equals(SCENE)) return;
        throw new IllegalArgumentException("Unsupported Create Phase 8 scene: " + SCENE);
    }

    private static void placeFixture(MinecraftServer server, UUID playerId, BlockPos anchor) {
        ServerPlayer player = server.getPlayerList().getPlayer(playerId);
        if (player == null) return;
        ServerLevel level = player.serverLevel();
        clearVolume(level, anchor);
        ArrayList<BlockPos> positions = new ArrayList<>();
        List<Placement> placements = placements(anchor);
        for (Placement placement : placements) {
            Block block = BuiltInRegistries.BLOCK.get(new ResourceLocation("create", placement.id));
            if (block == Blocks.AIR) {
                throw new IllegalStateException("Missing Create benchmark block: " + placement.id);
            }
            BlockPos position = anchor.offset(placement.dx, placement.dy, placement.dz);
            level.setBlock(position, block.defaultBlockState(), 3);
            if (placement.kinetic) positions.add(position);
        }
        kineticPositions = List.copyOf(positions);
        setSpeed(level, positions);
        if (SCENE.equals("material16")) {
            applyAlternateMaterial(level, positions);
        }
        if (SCENE.equals("dark16")) {
            placeDarkRoof(level, anchor);
        }
        if (NIGHT) {
            level.setDayTime(18000L);
            level.setWeatherParameters(0, 0, false, false);
            Initializer.LOGGER.info("CREATE_KINETIC_PERF_NIGHT_FIXTURE_PASS dayTime=18000 clear=true");
        }
        setFixedCamera(player, anchor);
        writeFixtureMetadata(anchor, positions.size());
        Initializer.LOGGER.info("CREATE_KINETIC_PERF_FIXTURE_PLACED scene={} count={} anchor={} speed={}",
                SCENE, positions.size(), anchor, SPEED);
    }

    private static void clearVolume(ServerLevel level, BlockPos anchor) {
        for (int x = -30; x <= 30; x++) {
            for (int y = -2; y <= 16; y++) {
                for (int z = -30; z <= 30; z++) {
                    level.setBlock(anchor.offset(x, y, z), y == -1 ? Blocks.STONE.defaultBlockState()
                            : Blocks.AIR.defaultBlockState(), 3);
                }
            }
        }
    }

    private static List<Placement> placements(BlockPos anchor) {
        ArrayList<Placement> result = new ArrayList<>();
        switch (SCENE) {
            case "vanilla" -> { }
            case "shafts64" -> addGrid(result, "shaft", 64, false, 3);
            case "cogs64" -> addGrid(result, "cogwheel", 64, false, 3);
            case "water16" -> addGrid(result, "water_wheel", 16, true, 4);
            case "large16" -> addGrid(result, "large_water_wheel", 16, true, 5);
            case "material16", "dark16" -> addGrid(result, "water_wheel", 16, true, 4);
            case "water64" -> addGrid(result, "water_wheel", 64, true, 4);
            case "water100" -> addGrid(result, "water_wheel", 100, true, 4);
            case "large32" -> addGrid(result, "large_water_wheel", 32, true, 5);
            case "phases4" -> addGrid(result, "water_wheel", 4, true, 6);
            case "mixed" -> {
                addGrid(result, "shaft", 12, true, 3);
                addGrid(result, "cogwheel", 12, true, 3);
                addGrid(result, "water_wheel", 4, true, 4);
                addGrid(result, "large_water_wheel", 4, true, 5);
                addGrid(result, "mechanical_press", 2, true, 4);
                addGrid(result, "mechanical_mixer", 2, true, 4);
                addGrid(result, "belt", 2, true, 4);
            }
            default -> throw new AssertionError(SCENE);
        }
        return result;
    }

    private static void addGrid(List<Placement> result, String id, int count, boolean kinetic, int spacing) {
        int columns = Math.max(1, (int) Math.ceil(Math.sqrt(count)));
        for (int i = 0; i < count; i++) {
            int x = (i % columns) * spacing - ((columns - 1) * spacing) / 2;
            int z = (i / columns) * spacing - ((int) Math.ceil((double) count / columns) - 1) * spacing / 2;
            result.add(new Placement(id, x, 0, z, kinetic));
        }
    }

    private static void setSpeed(ServerLevel level, List<BlockPos> positions) {
        if (SCENE.equals("phases4")) {
            float[] phaseSpeeds = {0.0f, 0.25f, -0.25f, 0.5f};
            for (int index = 0; index < positions.size(); index++) {
                setSpeed(level, positions.get(index), phaseSpeeds[Math.min(index, phaseSpeeds.length - 1)]);
            }
            return;
        }
        if (SPEED == 0) return;
        for (BlockPos position : positions) {
            setSpeed(level, position, SPEED);
        }
    }

    private static void setSpeed(ServerLevel level, BlockPos position, float speed) {
        BlockEntity blockEntity = level.getBlockEntity(position);
        if (blockEntity == null) return;
        try {
            Method method = blockEntity.getClass().getMethod("setSpeed", float.class);
            method.invoke(blockEntity, speed);
        } catch (ReflectiveOperationException exception) {
            Initializer.LOGGER.warn("CREATE_KINETIC_PERF_SPEED_UNSET class={} position={} speed={}",
                    blockEntity.getClass().getName(), position, speed);
        }
    }

    private static void applyAlternateMaterial(ServerLevel level, List<BlockPos> positions) {
        int applied = 0;
        ItemStack material = new ItemStack(Blocks.BIRCH_PLANKS.asItem());
        for (BlockPos position : positions) {
            BlockEntity blockEntity = level.getBlockEntity(position);
            if (blockEntity == null) continue;
            try {
                Method method = blockEntity.getClass().getMethod("applyMaterialIfValid", ItemStack.class);
                Object result = method.invoke(blockEntity, material.copy());
                if (String.valueOf(result).contains("SUCCESS")) applied++;
            } catch (ReflectiveOperationException exception) {
                Initializer.LOGGER.warn("CREATE_KINETIC_PERF_MATERIAL_UNSET class={} position={}",
                        blockEntity.getClass().getName(), position);
            }
        }
        Initializer.LOGGER.info("CREATE_KINETIC_PERF_MATERIAL_PASS material=birch_planks applied={} total={}",
                applied, positions.size());
    }

    private static void placeDarkRoof(ServerLevel level, BlockPos anchor) {
        for (int x = -12; x <= 12; x++) {
            for (int z = -12; z <= 12; z++) {
                level.setBlock(anchor.offset(x, 4, z), Blocks.STONE.defaultBlockState(), 3);
            }
        }
        Initializer.LOGGER.info("CREATE_KINETIC_PERF_DARK_ROOF_PASS anchor={}", anchor);
    }

    private static void setFixedCamera(ServerPlayer player, BlockPos anchor) {
        double x = anchor.getX() + 24.5;
        double y = anchor.getY() + 12.5;
        double z = anchor.getZ() - 28.5;
        double targetX = anchor.getX();
        double targetY = anchor.getY() + 2.0;
        double targetZ = anchor.getZ();
        double dx = targetX - x;
        double dy = targetY - y;
        double dz = targetZ - z;
        float yaw = (float) (Math.atan2(-dx, dz) * 180.0 / Math.PI);
        float pitch = (float) (Math.atan2(-dy, Math.sqrt(dx * dx + dz * dz)) * 180.0 / Math.PI);
        player.teleportTo(player.serverLevel(), x, y, z, yaw, pitch);
    }

    private static boolean hasFixture(Minecraft minecraft) {
        if (SCENE.equals("vanilla")) return true;
        for (BlockPos position : kineticPositions) {
            if (minecraft.level.getBlockState(position).isAir()) return false;
        }
        return true;
    }

    private static void writeFixtureMetadata(BlockPos anchor, int count) {
        try {
            Path directory = Path.of(System.getProperty("vulkanmod.createPerf.output",
                    "run/validation-artifacts/phase8-create"));
            Files.createDirectories(directory);
            Files.writeString(directory.resolve("fixture.txt"),
                    "scene=" + SCENE + "\ncount=" + count + "\nspeed=" + SPEED
                            + "\nanchor=" + anchor + "\nresolution=captured-from-runtime\n");
        } catch (Exception exception) {
            Initializer.LOGGER.warn("CREATE_KINETIC_PERF_FIXTURE_METADATA_FAIL", exception);
        }
    }

    private record Placement(String id, int dx, int dy, int dz, boolean kinetic) {
    }
}
