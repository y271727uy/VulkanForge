package net.vulkanmod.dev;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.vulkanmod.Initializer;
import net.vulkanmod.integration.CompatEnvironment;
import net.vulkanmod.integration.CompatModDetection;
import net.vulkanmod.integration.flywheel.FlywheelCompatAdapter;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Development-only, guarded Create fallback fixture. It does not touch schematics. */
public final class CreateFallbackSmokeProbe {
    private static final boolean ACTIVE = Boolean.getBoolean("vulkanmod.devCreateFallbackSmoke");
    private static final String[] CANDIDATES = {"shaft", "cogwheel", "large_cogwheel", "water_wheel"};
    private static boolean placementRequested;
    private static boolean complete;
    private static int attempts;
    private static List<PlacedBlock> placed = List.of();

    private CreateFallbackSmokeProbe() {
    }

    public static void tick() {
        if (!ACTIVE || complete) {
            return;
        }
        attempts++;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }
        CompatEnvironment environment = CompatModDetection.snapshot();
        if (!environment.createLoaded() || !environment.flywheelLoaded()) {
            fail("Create/Flywheel was not loaded for fallback smoke");
        }
        MinecraftServer server = minecraft.getSingleplayerServer();
        if (server == null) {
            return;
        }
        if (!placementRequested) {
            requestPlacement(server, minecraft.player.getUUID(), minecraft.player.blockPosition());
            return;
        }
        if (attempts < 20) {
            return;
        }
        for (PlacedBlock block : placed) {
            BlockState state = minecraft.level.getBlockState(block.position());
            if (state.getBlock() != block.block()) {
                return;
            }
        }
        complete = true;
        Initializer.LOGGER.info("VULKANMOD_CREATE_FALLBACK_SMOKE_PASS objects={} backend={} visualizationExpected=false",
                placed.stream().map(PlacedBlock::id).toList(), FlywheelCompatAdapter.currentBackendId());
    }

    private static void requestPlacement(MinecraftServer server, UUID playerId, BlockPos playerPosition) {
        BlockPos origin = playerPosition.offset(3, 0, 0);
        List<PlacedBlock> selection = new ArrayList<>();
        for (int index = 0; index < CANDIDATES.length; index++) {
            ResourceLocation id = new ResourceLocation("create", CANDIDATES[index]);
            Block block = BuiltInRegistries.BLOCK.get(id);
            if (block != Blocks.AIR && BuiltInRegistries.BLOCK.getKey(block).equals(id)) {
                selection.add(new PlacedBlock(id.toString(), block, origin.offset(index, 0, 0)));
            }
        }
        if (selection.size() < 3) {
            fail("Create fallback fixture found fewer than three audited blocks: " + selection.size());
        }
        placed = List.copyOf(selection);
        placementRequested = true;
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player == null) {
                return;
            }
            ServerLevel level = player.serverLevel();
            for (PlacedBlock block : placed) {
                level.setBlock(block.position(), block.block().defaultBlockState(), 3);
            }
            Initializer.LOGGER.info("VULKANMOD_CREATE_FALLBACK_FIXTURE_PLACED ids={} origin={}",
                    placed.stream().map(PlacedBlock::id).toList(), origin);
        });
    }

    private static void fail(String reason) {
        Initializer.LOGGER.error("VULKANMOD_CREATE_FALLBACK_SMOKE_FAIL reason={}", reason);
        throw new IllegalStateException(reason);
    }

    private record PlacedBlock(String id, Block block, BlockPos position) {
    }
}
