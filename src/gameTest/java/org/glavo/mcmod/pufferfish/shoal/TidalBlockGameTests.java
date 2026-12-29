// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AGE_2;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/// End-to-end hall interactions and home aquarium currents.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class TidalBlockGameTests {
    /// Only static tests are registered.
    private TidalBlockGameTests() {}

    /// Uses the actual empty-hand block interaction.
    private static void touch(ServerLevel level, Player player, BlockPos pos) {
        level.getBlockState(pos).useWithoutItem(level, player, new BlockHitResult(pos.getCenter(), Direction.UP, pos, false));
    }

    /// Replaces the test region before any scheduled water ticks.
    private static void fill(ServerLevel level, BlockPos from, BlockPos to, Block block) {
        for (var pos : BlockPos.betweenClosed(from, to)) {
            level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
        }
    }

    /// Checks water continuity, rotation, the permanent lift and one crop per outgoing tide.
    @GameTest(template = "empty", batch = "return_hall")
    public static void returnHallPuzzle(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var second = helper.makeMockPlayer(GameType.SURVIVAL);
        var well = helper.absolutePos(new BlockPos(3, 120, 3));
        var a = well.offset(-4, 1, -4);
        var b = well.offset(2, 1, -4);
        var c = well.offset(2, 1, 0);
        var coral = c.above(4);
        try {
            fill(level, a, coral, Blocks.WATER);
            level.setBlockAndUpdate(well, Blocks.PRISMARINE.defaultBlockState());
            level.setBlockAndUpdate(a, TidalBlocks.vane(Direction.EAST));
            level.setBlockAndUpdate(b, TidalBlocks.vane(Direction.EAST));
            level.setBlockAndUpdate(c, TidalBlocks.vane(Direction.NORTH));
            level.setBlockAndUpdate(coral.below(), Blocks.SEA_LANTERN.defaultBlockState());
            level.setBlockAndUpdate(coral, TidalBlocks.rewardCoral());
            level.setBlockAndUpdate(c.above(), Blocks.STONE.defaultBlockState());
            touch(level, player, b);
            helper.assertTrue(level.getBlockState(a).getValue(LIT) && level.getBlockState(b).getValue(LIT),
                    "First turn should light both horizontal channels");
            for (int i = 0; i < 4; i++) touch(level, player, c);
            helper.assertTrue(level.getBlockState(c).getValue(FACING) == Direction.UP
                    && !level.getBlockState(c).getValue(LIT) && level.getBlockState(coral).getValue(AGE_2) == 0,
                    "A blocked riser must not activate the hall");
            level.setBlockAndUpdate(c.above(), Blocks.WATER.defaultBlockState());
            for (int i = 0; i < 6; i++) touch(level, player, c);
            helper.assertTrue(level.getBlockState(well).is(Blocks.SOUL_SAND)
                    && level.getBlockState(well.above(5)).is(Blocks.BUBBLE_COLUMN), "No upward bubble column");
            touch(level, player, coral);
            touch(level, second, coral);
            touch(level, second, a);
            var plate = TidalBlocks.GILL_PLATE.get();
            helper.assertTrue(player.getInventory().countItem(plate) == 4 && second.getInventory().countItem(plate) == 0
                    && level.getBlockState(a).getValue(FACING) == Direction.EAST
                    && level.getBlockState(coral).getValue(AGE_2) == 1, "Replay reset the vanes or duplicated the harvest");
            helper.assertTrue(level.getBlockTicks().hasScheduledTick(coral, TidalBlocks.RETURN_CORAL.get())
                    && ReturnCoralBlock.ticksUntilHarvest(599) == 1 && ReturnCoralBlock.ticksUntilHarvest(600) == 1200
                    && ReturnCoralBlock.ticksUntilHarvest(1200) == 600, "Incorrect outgoing tide schedule");
            level.getBlockState(coral).tick(level, coral, level.random);
            touch(level, second, coral);
            helper.assertTrue(second.getInventory().countItem(plate) == 4, "A new tide did not replenish the coral");
        } finally {
            fill(level, a.below(), coral, Blocks.AIR);
        }
        helper.succeed();
    }

    /// Checks the portable recipe, eight-block reach, braking, obstruction, reversal and cancellation.
    @GameTest(template = "empty", batch = "return_hall")
    public static void aquariumCurrent(GameTestHelper helper) {
        var level = helper.getLevel();
        var input = CraftingInput.of(3, 1, List.of(new ItemStack(Items.COPPER_INGOT),
                new ItemStack(Blocks.PRISMARINE), TidalBlocks.GILL_PLATE.toStack()));
        var result = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow()
                .value().assemble(input, level.registryAccess());
        helper.assertTrue(result.is(TidalBlocks.TIDAL_GILL_BRICKS.get().asItem()) && result.getCount() == 4,
                "One plate should yield four gill bricks");
        var brick = TidalBlocks.TIDAL_GILL_BRICKS.get().defaultBlockState();
        var pos = helper.absolutePos(new BlockPos(2, 95, 2));
        try {
            fill(level, pos.east(), pos.east(9), Blocks.WATER);
            level.setBlockAndUpdate(pos, brick.setValue(FACING, Direction.EAST));
            Vec3 center = GillBrickBlock.current(level, pos.east(4));
            Vec3 end = GillBrickBlock.current(level, pos.east(8));
            helper.assertTrue(center.x > end.x && end.x > 0 && GillBrickBlock.current(level, pos.east(9)).lengthSqr() == 0,
                    "The current should slow and stop at its eight-block limit");
            level.setBlockAndUpdate(pos.west(), Blocks.REDSTONE_BLOCK.defaultBlockState());
            helper.assertTrue(GillBrickBlock.current(level, pos.east(4)).x < 0, "Powered jet should draw swimmers in");
            level.setBlockAndUpdate(pos.east(2), Blocks.GLASS.defaultBlockState());
            helper.assertTrue(GillBrickBlock.current(level, pos.east(4)).lengthSqr() == 0, "Jet passed through glass");
            level.setBlockAndUpdate(pos.east(2), Blocks.AIR.defaultBlockState());
            helper.assertTrue(GillBrickBlock.current(level, pos.east(4)).lengthSqr() == 0, "Jet passed through air");
            level.setBlockAndUpdate(pos.east(2), Blocks.WATER.defaultBlockState());
            level.setBlockAndUpdate(pos.west(), Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(pos.east(8), brick.setValue(FACING, Direction.WEST));
            helper.assertTrue(GillBrickBlock.current(level, pos.east(4)).lengthSqr() == 0, "Opposed jets did not cancel");
        } finally {
            fill(level, pos.west(), pos.east(9), Blocks.AIR);
        }
        helper.succeed();
    }
}
