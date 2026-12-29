// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Checks actual generated scenery away from the protected arrival and boss routes.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class ShoalLandmarkGameTests {
    /// Static tests only.
    private ShoalLandmarkGameTests() {}

    /// Selects the live destination level from this test run.
    private static ServerLevel sea(GameTestHelper helper) {
        return Objects.requireNonNull(helper.getLevel().getServer().getLevel(PelagicShoal.LEVEL));
    }

    /// Finds a suitable natural colony without generating any rejected chunks.
    private static BlockPos colony(ServerLevel sea, boolean thermal) {
        var terrain = sea.getChunkSource().randomState();
        var region = thermal ? "obsidian_vents" : "luminous_shoals";
        for (int cx = 40; cx <= 120; cx++) for (int cz = -80; cz <= 80; cz++) {
            var chunk = new ChunkPos(cx, cz);
            int x = chunk.getMiddleBlockX(), z = chunk.getMiddleBlockZ();
            if (thermal ? !ShoalEcology.activeVents(sea.getSeed(), chunk) : !ShoalEcology.grove(sea.getSeed(), chunk)) continue;
            if (!ShoalTerrain.region(terrain, x, z).equals(region) || !ShoalEcology.clear(x, z)
                    || ShoalFeatures.vault(terrain, sea.getSeed(), chunk) != null) continue;
            int bed = ShoalTerrain.floor(terrain, x, z);
            if (bed > (thermal ? 90 : 115)) continue;
            boolean level = true;
            for (int dx = -6; dx <= 6; dx += 2) for (int dz = -6; dz <= 6; dz += 2) {
                if (ShoalTerrain.floor(terrain, x + dx, z + dz) > bed + 5) level = false;
            }
            if (level) return new BlockPos(x, bed + 1, z);
        }
        throw new AssertionError("Missing colony in " + region);
    }

    /// A living tree must branch above its trunk and sustain an underwater canopy.
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void branchingCoralGarden(GameTestHelper helper) {
        var sea = sea(helper);
        var base = colony(sea, false);
        int spread = 0;
        for (int h = 0; h <= 10; h++) {
            helper.assertTrue(sea.getBlockState(base.above(h)).is(BlockTags.CORAL_BLOCKS), "Broken giant coral trunk");
        }
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
            if (Math.abs(x) + Math.abs(z) < 3) continue;
            for (int y = 5; y <= 18; y++) {
                if (sea.getBlockState(base.offset(x, y, z)).is(BlockTags.CORAL_BLOCKS)) spread++;
            }
        }
        helper.assertTrue(spread >= 4, "Missing coral branches above the garden");
        helper.succeed();
    }

    /// Separate chimneys must each carry a swimmer to open water.
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void thermalColonyHasSeveralOutlets(GameTestHelper helper) {
        var sea = sea(helper);
        var base = colony(sea, true);
        int plumes = 0;
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
            var surface = sea.getBlockState(base.atY(127).offset(x, 0, z));
            if (surface.is(Blocks.BUBBLE_COLUMN) && !surface.getValue(BlockStateProperties.DRAG)) plumes++;
        }
        helper.assertTrue(plumes >= 3, "Missing the secondary thermal outlets");
        helper.succeed();
    }

    /// Supply barrels remain accessible at water level in the wreck, with the vanilla salvage table.
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void wreckSupplies(GameTestHelper helper) {
        var sea = sea(helper);
        var terrain = sea.getChunkSource().randomState();
        for (int x = 40; x < 120; x++) for (int z = -96; z <= 96; z++) {
            var chunk = new ChunkPos(x, z);
            @Nullable var base = ShoalFeatures.wreck(terrain, sea.getSeed(), chunk);
            if (base == null || ShoalFeatures.shelter(terrain, sea.getSeed(), chunk) != null
                    || ShoalFeatures.vault(terrain, sea.getSeed(), chunk) != null) continue;
            helper.assertTrue(sea.getBlockEntity(base.above()) instanceof BarrelBlockEntity barrel
                    && barrel.getLootTable() != null && barrel.getLootTable().location().equals(ResourceLocation.withDefaultNamespace("chests/shipwreck_supply"))
                    && barrel.getLootTableSeed() != 0 && sea.isWaterAt(base.above(2)), "Wreck supplies missing or inaccessible");
            helper.succeed();
            return;
        }
        throw new AssertionError("No submerged wreck in the sampled forest");
    }

    /// A colonnade is a tall copper-bound ruin with hanging lights on the beam.
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void pressurePillarsHaveHangingLights(GameTestHelper helper) {
        var sea = sea(helper);
        var terrain = sea.getChunkSource().randomState();
        for (int x = 20; x <= 48; x++) for (int z = -48; z <= 48; z++) {
            @Nullable var vault = ShoalFeatures.vault(terrain, sea.getSeed(), new ChunkPos(2 * x, 2 * z));
            if (vault == null || vault.bone()) continue;
            int lights = 0, chains = 0, masonry = 0;
            for (int dx = -10; dx <= 5; dx++) for (int y = 12; y <= 26; y++) {
                var state = sea.getBlockState(vault.at(dx, y, 0));
                if (state.is(Blocks.WAXED_COPPER_BULB) && state.getValue(BlockStateProperties.LIT)) lights++;
                if (state.is(Blocks.CHAIN)) chains++;
                if (y >= 20 && !state.is(Blocks.WATER) && !state.isAir()) masonry++;
            }
            helper.assertTrue(lights > 0 && chains >= 3 && masonry >= 12, "Missing suspended lighting or upper beam");
            helper.succeed();
            return;
        }
        throw new AssertionError("No colonnade in the sampled abyss");
    }
}
