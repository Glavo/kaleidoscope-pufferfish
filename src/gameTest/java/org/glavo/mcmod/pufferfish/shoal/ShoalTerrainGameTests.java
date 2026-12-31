// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import java.util.HashSet;
import java.util.Objects;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.RandomState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;

/// Samples the active generation settings without loading the surrounding ocean.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class ShoalTerrainGameTests {
    /// Only static tests are discovered.
    private ShoalTerrainGameTests() {}

    /// Uses the real world seed, normal noise registry and dimension bindings.
    private static RandomState terrain(GameTestHelper helper) {
        return Objects.requireNonNull(helper.getLevel().getServer().getLevel(PelagicShoal.LEVEL)).getChunkSource().randomState();
    }

    /// Shallow salt beds have a mineral mosaic and leave enough water to paddle across the shelf.
    @GameTest(template = "empty")
    public static void mirrorSeaHasNavigableSaltBeds(GameTestHelper helper) {
        var state = terrain(helper);
        var points = RandomSource.create(142857L);
        var minerals = new HashSet<Block>();
        int beds = 0;
        for (int i = 0; i < 4096 && beds < 96; i++) {
            int x = points.nextInt(8192) - 4096, z = points.nextInt(8192) - 4096;
            var site = ShoalTerrain.site(x, z);
            if (Math.hypot(x - site.x(), z - site.z()) < 128 || ShoalTerrain.reserved(x, z)
                    || !ShoalTerrain.region(state, x, z).equals("mirror_sea")) continue;
            int bed = ShoalTerrain.floor(state, x, z);
            var column = ShoalTerrain.column(state, x, z);
            var surface = column.getBlock(bed);
            helper.assertTrue(bed >= 122 && bed <= 128 && !surface.is(Blocks.LIGHT_BLUE_STAINED_GLASS)
                    && !surface.is(Blocks.CYAN_STAINED_GLASS), "Incorrect mirror sea surface at " + x + ", " + z);
            minerals.add(surface.getBlock());
            if (bed <= 126 && column.getBlock(127).is(Blocks.WATER)) beds++;
        }
        helper.assertTrue(beds >= 24 && minerals.size() >= 3, "No navigable mineral shelf in the terrain sample");
        helper.succeed();
    }

    /// Exposed islands coexist with submerged arches above a continuous bedrock floor.
    @GameTest(template = "empty")
    public static void reefsAndFloodedCaves(GameTestHelper helper) {
        var state = terrain(helper);
        var points = RandomSource.create(7654321L);
        int reefs = 0, tunnels = 0;
        for (int i = 0; i < 4096 && (reefs < 4 || tunnels < 20); i++) {
            int x = points.nextInt(8192) - 4096, z = points.nextInt(8192) - 4096;
            if (ShoalTerrain.reserved(x, z) || ShoalTerrain.site(x, z).nearPool(x, z)) continue;
            int bed = ShoalTerrain.floor(state, x, z);
            if (bed >= 129) {
                var column = ShoalTerrain.column(state, x, z);
                helper.assertTrue(!column.getBlock(128).isAir() && !column.getBlock(bed).is(Blocks.WATER)
                        && column.getBlock(bed + 1).isAir(), "Island height disagrees with the actual column");
                reefs++;
            }
            if (bed < 28 || bed >= 92 || tunnels >= 20) continue;
            var column = ShoalTerrain.column(state, x, z);
            helper.assertTrue(column.getBlock(0).is(Blocks.BEDROCK) && !column.getBlock(bed - 1).is(Blocks.WATER),
                    "Cavity breaches the roof or bedrock");
            int open = 0;
            for (int y = 1; y < bed; y++) {
                var block = column.getBlock(y);
                helper.assertTrue(!block.isAir() && (y >= 14 || !block.is(Blocks.WATER)), "Unsealed cave at depth " + y);
                open = block.is(Blocks.WATER) ? open + 1 : 0;
                if (open == 3) tunnels++;
            }
        }
        helper.assertTrue(reefs > 0 && tunnels > 0, "Missing emerged reefs or traversable flooded tunnels");
        helper.succeed();
    }

    /// The arrival bay is framed by tall sea-stack mountains while keeping ocean gateways open.
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void arrivalBayMountainsAndCitadelSkyRing(GameTestHelper helper) {
        var sea = Objects.requireNonNull(helper.getLevel().getServer().getLevel(PelagicShoal.LEVEL));
        var state = sea.getChunkSource().randomState();
        int highest = 0;
        for (int angleDeg = 0; angleDeg < 360; angleDeg += 5) {
            double rad = Math.toRadians(angleDeg);
            for (int dist = 140; dist <= 220; dist += 10) {
                int x = 8 + (int) Math.round(Math.cos(rad) * dist);
                int z = 8 + (int) Math.round(Math.sin(rad) * dist);
                highest = Math.max(highest, ShoalTerrain.floor(state, x, z));
            }
        }
        helper.assertTrue(highest >= 175, "Arrival bay mountains are too low: " + highest);
        var citadel = SovereignCitadel.center(328, 56);
        int ringBlocks = 0;
        for (int x = citadel.getX() - 40; x <= citadel.getX() + 40; x += 2) {
            for (int y = 130; y <= 146; y++) {
                if (!sea.isEmptyBlock(new net.minecraft.core.BlockPos(x, y, citadel.getZ() + 38))) ringBlocks++;
            }
        }
        helper.assertTrue(ringBlocks > 0, "Missing floating abyssal ring above Sovereign Citadel");
        helper.succeed();
    }
}
