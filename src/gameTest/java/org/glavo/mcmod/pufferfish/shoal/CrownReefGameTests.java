// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;

/// Checks the shared landmarks in the actual destination level, including their chunk seams.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class CrownReefGameTests {
    /// Only static tests are discovered.
    private CrownReefGameTests() {}

    /// A complete breath contains two six-second pauses and repeats at the minute boundary.
    @GameTest(template = "empty")
    public static void shoalTideReversesAfterSlackWater(GameTestHelper helper) {
        for (int time = 0; time < 1200; time++) {
            int expected = time % 600 >= 480 ? 0 : time < 600 ? -1 : 1;
            helper.assertTrue(PelagicShoal.tide(time) == expected && PelagicShoal.tide(time + 1200) == expected,
                    "Unexpected current at tick " + time);
        }
        helper.succeed();
    }

    /// The return circuit remains flooded, with a separate escape lift and dry diving bells.
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void crownReefHasContinuousShafts(GameTestHelper helper) {
        var sea = Objects.requireNonNull(helper.getLevel().getServer().getLevel(PelagicShoal.LEVEL));
        var well = new BlockPos(8, 64, 8);
        helper.assertTrue(sea.getBlockState(well).is(Blocks.DARK_PRISMARINE), "Incorrect well floor");
        for (int y = 65; y < 128; y++) {
            helper.assertTrue(sea.getBlockState(new BlockPos(8, y, 8)).is(Blocks.WATER), "Obstructed return well at " + y);
            helper.assertTrue(sea.getBlockState(new BlockPos(0, y, 8)).is(Blocks.BUBBLE_COLUMN), "Missing air lift at " + y);
            helper.assertTrue(sea.getBlockState(new BlockPos(8, y, -2)).is(Blocks.WATER), "Blocked descent at " + y);
        }
        for (int y = 68; y < 128; y += 12) {
            helper.assertTrue(sea.getBlockState(new BlockPos(10, y, -2)).is(Blocks.SEA_LANTERN), "Missing current rib");
            helper.assertTrue(sea.isEmptyBlock(new BlockPos(2, y + 2, -2)), "Flooded diving bell");
        }
        var first = sea.getBlockState(well.offset(-4, 1, -4));
        helper.assertTrue(first.is(TidalBlocks.RETURN_VANE.get()) && first.getValue(BlockStateProperties.LIT)
                && first.getValue(BlockStateProperties.FACING) == Direction.EAST, "Missing first vane");
        for (int x = -3; x <= 1; x++) helper.assertTrue(sea.isWaterAt(well.offset(x, 1, -4)), "First channel blocked");
        for (int z = -3; z <= -1; z++) helper.assertTrue(sea.isWaterAt(well.offset(2, 1, z)), "Second channel blocked");
        helper.assertTrue(sea.isWaterAt(well.offset(2, 2, 0)) && sea.isWaterAt(well.offset(2, 3, 0))
                && sea.getBlockState(well.offset(2, 5, 0)).is(TidalBlocks.RETURN_CORAL.get()), "Missing reward channel");
        helper.succeed();
    }

    /// All five peaks are exposed, both cheeks breathe, and the upper pool agrees with terrain samples.
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void shoalCrownAndSkyPoolAreReachable(GameTestHelper helper) {
        var sea = Objects.requireNonNull(helper.getLevel().getServer().getLevel(PelagicShoal.LEVEL));
        for (int i = -2; i <= 2; i++) {
            var peak = new BlockPos(8 + i * 8, 143 - Math.abs(i) * 5, 29);
            helper.assertTrue(sea.getBlockState(peak).is(Blocks.CALCITE) && sea.isEmptyBlock(peak.above()), "Buried peak " + i);
        }
        for (int side = -1; side <= 1; side += 2) {
            int x = 8 + side * 10;
            helper.assertTrue(sea.isWaterAt(new BlockPos(x, 108, 21)) && sea.isEmptyBlock(new BlockPos(x, 109, 21)),
                    "Flooded eye chamber");
            var tip = new BlockPos(8 + side * 44, 106, 33);
            helper.assertTrue(sea.getBlockState(tip).is(Blocks.WAXED_CUT_COPPER), "Missing outer fin ray");
        }
        for (int z = 24; z <= 40; z++) {
            helper.assertTrue(sea.isWaterAt(new BlockPos(8, 69, z)), "Blocked arcade under the crown");
        }
        helper.assertTrue(sea.getBlockState(new BlockPos(8, 142, 45)).is(Blocks.SEA_LANTERN), "Missing halo");
        var lift = new BlockPos(72, 207, 56);
        for (int y = 125; y <= 207; y++) {
            helper.assertTrue(sea.isWaterAt(lift.atY(y)) && sea.getBlockState(lift.atY(y).east(2)).is(Blocks.BUBBLE_COLUMN),
                    "Interrupted sky lift at " + y);
        }
        var generator = sea.getChunkSource().getGenerator();
        int surface = generator.getBaseHeight(72, 56, Heightmap.Types.WORLD_SURFACE_WG, sea, sea.getChunkSource().randomState());
        helper.assertTrue(surface == 208 && sea.isEmptyBlock(lift.above())
                && sea.getBiome(lift).is(PufferfishPlease.id("starlight_pelagia")), "Invalid upper pool");
        helper.succeed();
    }
}
