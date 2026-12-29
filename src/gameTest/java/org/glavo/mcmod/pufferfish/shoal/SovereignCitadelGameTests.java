// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import java.util.List;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;

/// Verifies the approaches, cover and control lanes across actual chunk boundaries.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class SovereignCitadelGameTests {
    /// Static test entry points only.
    private SovereignCitadelGameTests() {}

    /// Centers repeat consistently across negative coordinates, well clear of the sky pool shafts.
    @GameTest(template = "empty")
    public static void citadelsAvoidExistingWells(GameTestHelper helper) {
        for (int i = -4; i <= 4; i++) for (int j = -4; j <= 4; j++) {
            int x = 328 + i * 1024, z = 56 + j * 1024;
            var origin = new BlockPos(x, 45, z);
            helper.assertTrue(SovereignCitadel.center(x - 32, z + 32).equals(origin), "Misaligned court at " + origin);
            helper.assertTrue(SovereignCitadel.floor(x, z, 125) == 39
                    && SovereignCitadel.floor(x, z - 64, 125) == 125, "Discontinuous basin at " + origin);
            for (int dx = -64; dx <= 64; dx += 8) for (int dz = -64; dz <= 64; dz += 8) {
                var site = ShoalTerrain.site(x + dx, z + dz);
                helper.assertTrue(Math.abs(x + dx - site.x()) > 20 && !site.nearPool(x + dx, z + dz),
                        "Overlapping well or pool at " + origin);
            }
        }
        helper.succeed();
    }

    /// The alternating lights lead to a clear diving lane with air stops and a separate return lift.
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void citadelBeaconsReachTheWestGate(GameTestHelper helper) {
        var sea = Objects.requireNonNull(helper.getLevel().getServer().getLevel(PelagicShoal.LEVEL));
        for (var light : List.of(new BlockPos(104, 124, 56), new BlockPos(134, 121, 66),
                new BlockPos(164, 124, 68), new BlockPos(194, 124, 58), new BlockPos(224, 121, 45),
                new BlockPos(254, 124, 44), new BlockPos(284, 121, 53))) {
            var state = sea.getBlockState(light);
            helper.assertTrue(state.is(Blocks.WAXED_COPPER_BULB) && state.getValue(BlockStateProperties.LIT),
                    "Dark navigation light at " + light);
            var pointer = sea.getBlockState(light.east(3));
            helper.assertTrue(pointer.is(Blocks.LIGHTNING_ROD) && pointer.getValue(BlockStateProperties.FACING) == Direction.EAST,
                    "Missing eastward pointer at " + light);
            for (int y = 110; y <= 127; y++) {
                var bubble = light.south(4).atY(y);
                helper.assertTrue(sea.getBlockState(bubble).is(Blocks.BUBBLE_COLUMN), "Blocked beacon lift at " + bubble);
            }
        }
        for (int y = 50; y <= 127; y++) {
            var lane = new BlockPos(296, y, 56);
            helper.assertTrue(sea.getBlockState(lane).is(Blocks.WATER)
                    && sea.getBlockState(lane.west(6)).is(Blocks.BUBBLE_COLUMN), "Blocked descent at " + lane);
        }
        for (int y = 54; y <= 120; y += 11) {
            var stop = new BlockPos(296, y, 50);
            helper.assertTrue(sea.isWaterAt(stop) && sea.isEmptyBlock(stop.above())
                    && sea.getBlockState(stop.above(4)).is(Blocks.SEA_LANTERN), "Flooded air stop at " + stop);
        }
        for (int x = 296; x <= 328; x++) {
            var pos = new BlockPos(x, 50, 56);
            helper.assertTrue(sea.getBlockState(pos).is(Blocks.WATER), "Blocked western arch at " + pos);
        }
        helper.succeed();
    }

    /// A separate court tests the initial vane orientations without interfering with a live bell encounter.
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void citadelHasCoverAndOpenVanes(GameTestHelper helper) {
        var sea = Objects.requireNonNull(helper.getLevel().getServer().getLevel(PelagicShoal.LEVEL));
        var center = new BlockPos(-696, 45, -968);
        var observer = helper.makeMockPlayer(GameType.SURVIVAL);
        var mouth = center.above(8).getCenter();
        helper.assertTrue(sea.getBiome(center).is(PufferfishPlease.id("silent_trench"))
                && sea.getBlockState(center.north(18).above()).is(SovereignBlocks.BELL.get()), "Missing submerged bell");
        for (var side : Direction.Plane.HORIZONTAL) {
            var spire = center.relative(side, 18).relative(side.getClockWise(), 18).above(50);
            helper.assertTrue(sea.getBlockState(spire).is(Blocks.LIGHTNING_ROD), "Incomplete tower at " + spire);
            var vane = center.relative(side, 13).above();
            var state = sea.getBlockState(vane);
            helper.assertTrue(state.is(SovereignBlocks.VANE.get())
                    && state.getValue(BlockStateProperties.HORIZONTAL_FACING) == side.getClockWise(), "Missing vane at " + vane);
            var channel = center.relative(side, 16).above(5);
            var sight = sea.clip(new ClipContext(mouth, channel.getCenter(), ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, observer));
            helper.assertTrue(sight.getType() == HitResult.Type.MISS, "Obstructed blast lane at " + channel);
            for (int i = 1; i <= 12; i++) {
                var pos = center.relative(side, i).above();
                helper.assertTrue(sea.getBlockState(pos).is(Blocks.WATER), "Blocked vane lane at " + pos);
            }
            for (int sign = -1; sign <= 1; sign += 2) {
                var rib = center.relative(side, 12).relative(side.getClockWise(), sign * 6).above(5);
                var pocket = center.relative(side, 19).relative(side.getClockWise(), sign * 7).above(4);
                helper.assertTrue(sea.getBlockState(rib).isCollisionShapeFullBlock(sea, rib), "Missing cover at " + rib);
                var refuge = center.relative(side, 15).relative(side.getClockWise(), sign * 7).above(5);
                helper.assertTrue(sea.isWaterAt(refuge), "Blocked lee of the rib at " + refuge);
                var ray = sea.clip(new ClipContext(mouth, refuge.getCenter(), ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, observer));
                helper.assertTrue(ray.getType() == HitResult.Type.BLOCK && ray.getBlockPos().closerThan(rib, 4),
                        "Rib does not protect " + refuge);
                helper.assertTrue(sea.isWaterAt(pocket.below()) && sea.isEmptyBlock(pocket)
                        && sea.isEmptyBlock(pocket.above(2)), "Flooded refuge at " + pocket);
            }
        }
        for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++) {
            if (x * x + z * z > 81) continue;
            for (int y = 0; y < 16; y++) {
                var pos = center.offset(x, y, z);
                helper.assertTrue(sea.getBlockState(pos).is(Blocks.WATER), "Obstructed boss chamber at " + pos);
            }
        }
        helper.succeed();
    }
}
