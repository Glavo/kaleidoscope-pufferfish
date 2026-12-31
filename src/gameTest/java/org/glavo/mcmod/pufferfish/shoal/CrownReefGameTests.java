// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.PufferfishLamps;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.test.TestPlayers;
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

    /// The elevated cliff quay puts the player on a dry floor in front of an unobstructed return aperture.
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void crownQuayHasDryArrivalAndGate(GameTestHelper helper) {
        var sea = Objects.requireNonNull(helper.getLevel().getServer().getLevel(PelagicShoal.LEVEL));
        var landing = ShoalGate.LANDING;
        var floor = landing.below();
        helper.assertTrue(sea.getBlockState(floor).isFaceSturdy(sea, floor, Direction.UP)
                && sea.isEmptyBlock(landing) && sea.isEmptyBlock(landing.above()), "Unsafe landing");
        var gate = ShoalGate.RETURN;
        for (var pos : BlockPos.betweenClosed(gate.offset(-2, -2, -2), gate.offset(2, 2, 2))) {
            helper.assertTrue(sea.isEmptyBlock(pos), "Obstructed return aperture at " + pos);
        }
        helper.assertTrue(sea.getBlockState(gate.above(8).south()).is(Blocks.WAXED_COPPER_BULB), "Missing bronze arch");
        for (int side = -1; side <= 1; side += 2) {
            var arrival = new BlockPos(5 * side, landing.getY() + 1, -46);
            helper.assertTrue(PufferfishLamps.isLamp(sea.getBlockState(arrival).getBlock()), "Missing harbor lamp");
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
        for (int x = -3; x <= 1; x++) {
            var pos = well.offset(x, 1, -4);
            helper.assertTrue(sea.getBlockState(pos).is(Blocks.WATER)
                    && sea.getBlockState(pos.below()).is(Blocks.WAXED_CUT_COPPER), "Broken first channel at " + pos);
        }
        for (int z = -3; z <= -1; z++) {
            var pos = well.offset(2, 1, z);
            helper.assertTrue(sea.getBlockState(pos).is(Blocks.WATER)
                    && sea.getBlockState(pos.below()).is(Blocks.WAXED_CUT_COPPER), "Broken second channel at " + pos);
        }
        helper.assertTrue(sea.isWaterAt(well.offset(2, 2, 0)) && sea.isWaterAt(well.offset(2, 3, 0))
                && sea.getBlockState(well.offset(2, 5, 0)).is(TidalBlocks.RETURN_CORAL.get()), "Missing reward channel");
        helper.succeed();
    }

    /// A restored distant hall must solve through its actual sockets and lift swimmers to the surface.
    @GameTest(template = "empty", batch = "crown_reef", timeoutTicks = 200)
    public static void generatedReturnHallCanBeHarvested(GameTestHelper helper) {
        var sea = Objects.requireNonNull(helper.getLevel().getServer().getLevel(PelagicShoal.LEVEL));
        var site = ShoalTerrain.site(520, 8);
        var well = new BlockPos(site.x(), 64, site.z());
        var first = well.offset(-4, 1, -4);
        var turn = well.offset(2, 1, -4);
        var outlet = well.offset(2, 1, 0);
        var coral = outlet.above(4);
        var floor = sea.getBlockState(well);
        var start = sea.getBlockState(first);
        var corner = sea.getBlockState(turn);
        var end = sea.getBlockState(outlet);
        var colony = sea.getBlockState(coral);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        try {
            touch(sea, player, turn);
            for (int i = 0; i < 4; i++) touch(sea, player, outlet);
            helper.assertTrue(sea.getBlockState(well).is(Blocks.SOUL_SAND)
                    && sea.getBlockState(well.atY(127)).is(Blocks.BUBBLE_COLUMN), "Inactive return lift");
            touch(sea, player, coral);
            helper.assertTrue(player.getInventory().countItem(TidalBlocks.GILL_PLATE.get()) == 4,
                    "No plates from the generated fan");
        } finally {
            sea.setBlock(well, floor, Block.UPDATE_CLIENTS);
            sea.setBlock(first, start, Block.UPDATE_CLIENTS);
            sea.setBlock(turn, corner, Block.UPDATE_CLIENTS);
            sea.setBlock(outlet, end, Block.UPDATE_CLIENTS);
            sea.setBlock(coral, colony, Block.UPDATE_CLIENTS);
            for (int y = 65; y < 128; y++) {
                if (sea.getBlockState(well.atY(y)).is(Blocks.BUBBLE_COLUMN)) {
                    sea.setBlock(well.atY(y), Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
        helper.succeed();
    }

    /// Turns a vane or harvests a fan through the ordinary empty-hand interaction.
    private static void touch(ServerLevel sea, Player player, BlockPos pos) {
        var hit = new BlockHitResult(pos.getCenter(), Direction.UP, pos, false);
        sea.getBlockState(pos).useWithoutItem(sea, player, hit);
    }

    /// Waits out slack water before comparing a lit descent section with the same section dismantled.
    @GameTest(template = "empty", batch = "crown_reef", timeoutTicks = 200)
    public static void missingLanternDisablesCurrent(GameTestHelper helper) {
        var sea = Objects.requireNonNull(helper.getLevel().getServer().getLevel(PelagicShoal.LEVEL));
        long time = sea.getGameTime();
        if (PelagicShoal.tide(time) == 0) {
            helper.runAfterDelay(601 - Math.floorMod(time, 600), () -> missingLanternDisablesCurrent(helper));
            return;
        }
        var swimmer = TestPlayers.serverPlayer(helper);
        swimmer.setServerLevel(sea);
        // Fluid sampling includes the adjacent chunk at z = 0 when the swimmer is on the shaft axis.
        sea.getChunk(0, 0);
        sea.getChunk(0, -1);
        swimmer.setPos(8.5, 84, -1.5);
        var lamp = new BlockPos(10, 80, -2);
        var state = sea.getBlockState(lamp);
        swimmer.baseTick();
        helper.assertTrue(swimmer.isInWater(), "Test swimmer did not sample the water in the shaft");
        helper.assertTrue(state.is(Blocks.SEA_LANTERN), "Missing section lamp at " + lamp);
        try {
            swimmer.setDeltaMovement(Vec3.ZERO);
            ShoalCurrents.tick(new PlayerTickEvent.Post(swimmer));
            helper.assertTrue(swimmer.getDeltaMovement().y * PelagicShoal.tide(time) > 0, "Active current missing");
            sea.setBlock(lamp, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
            swimmer.setDeltaMovement(Vec3.ZERO);
            ShoalCurrents.tick(new PlayerTickEvent.Post(swimmer));
            helper.assertTrue(swimmer.getDeltaMovement().equals(Vec3.ZERO), "Dismantled section still moves swimmers");
        } finally {
            sea.setBlock(lamp, state, Block.UPDATE_CLIENTS);
        }
        helper.succeed();
    }

    /// All five towering peaks are exposed, both cheeks breathe, and the raised sky pool matches terrain samples.
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void shoalCrownAndSkyPoolAreReachable(GameTestHelper helper) {
        var sea = Objects.requireNonNull(helper.getLevel().getServer().getLevel(PelagicShoal.LEVEL));
        helper.assertTrue(sea.getHeight() == PelagicShoal.WORLD_HEIGHT, "Expected expanded 384-block height");
        for (int i = -2; i <= 2; i++) {
            var peak = new BlockPos(8 + i * 10, 164 - Math.abs(i) * 8, 29);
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
        helper.assertTrue(sea.getBlockState(new BlockPos(PelagicShoal.HALO_CENTER_X,
                PelagicShoal.HALO_CENTER_Y + PelagicShoal.HALO_RADIUS, PelagicShoal.HALO_CENTER_Z))
                .is(Blocks.SEA_LANTERN), "Missing grand halo apex");
        helper.assertTrue(sea.getBlockState(new BlockPos(PelagicShoal.WATERFALL_X, 180, PelagicShoal.WATERFALL_Z))
                .is(Blocks.WATER), "Missing main sky waterfall");
        helper.assertTrue(sea.getBlockState(new BlockPos(PelagicShoal.PLUME_X, 127, PelagicShoal.PLUME_Z))
                .is(Blocks.BUBBLE_COLUMN), "Missing giant arrival bubble plume");
        var jaw = new BlockPos(8, 101, 18);
        helper.assertTrue(sea.isWaterAt(jaw.below()) && sea.isEmptyBlock(jaw)
                && sea.isEmptyBlock(jaw.above(2)), "Flooded lower observation gallery");
        var lift = new BlockPos(72, PelagicShoal.SKY_POOL_SURFACE, 56);
        for (int ring = 127; ring <= 223; ring += 12) {
            var lamp = lift.atY(ring).east(3);
            helper.assertTrue(sea.getBlockState(lamp).is(Blocks.SEA_LANTERN), "Inactive sky lift ring at " + ring);
            if (ring < 223) {
                var opening = lamp.above(6);
                helper.assertTrue(sea.getBlockState(opening).getCollisionShape(sea, opening).isEmpty()
                        && sea.getFluidState(opening.east()).isEmpty(), "Sealed or overflowing sky lift at " + opening);
            }
        }
        for (int y = 125; y <= PelagicShoal.SKY_POOL_SURFACE; y++) {
            helper.assertTrue(sea.isWaterAt(lift.atY(y)) && sea.getBlockState(lift.atY(y).east(2)).is(Blocks.BUBBLE_COLUMN),
                    "Interrupted sky lift at " + y);
        }
        var generator = sea.getChunkSource().getGenerator();
        int surface = generator.getBaseHeight(72, 56, Heightmap.Types.WORLD_SURFACE_WG, sea, sea.getChunkSource().randomState());
        helper.assertTrue(surface == PelagicShoal.SKY_POOL_SURFACE + 1 && sea.isEmptyBlock(lift.above())
                && sea.getBiome(lift).is(PufferfishPlease.id("starlight_pelagia")), "Invalid upper pool");
        helper.succeed();
    }
}
