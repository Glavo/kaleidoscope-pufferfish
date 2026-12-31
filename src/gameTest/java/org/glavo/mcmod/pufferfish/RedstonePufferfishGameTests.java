// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.NotNullByDefault;

/// Verifies redstone pufferfish proximity signals, table comparators, skin pulses, lamps and chariot rail charging.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class RedstonePufferfishGameTests {
    /// Static GameTest entry points only.
    private RedstonePufferfishGameTests() {}

    /// Placed redstone fish output 0 / 7 / 15 by proximity, and redstone lamps emit weak power 15.
    @GameTest(template = "chariot_arena")
    public static void placedRedstoneFishEmitsProximitySignalsAndLampPower(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(6, 2, 10));
        level.setBlockAndUpdate(pos, PufferfishBlocks.PLACED_FISH.get().defaultBlockState());
        var entity = (PlacedPufferfishBlockEntity) level.getBlockEntity(pos);
        helper.assertTrue(entity != null, "Missing placed fish block entity");
        entity.setFish(PufferfishItems.REDSTONE.toStack());

        helper.assertTrue(RedstonePufferfishBehavior.proximityPower(level, pos) == 0, "Expected signal 0 when empty");

        var cow = EntityType.COW.create(level);
        helper.assertTrue(cow != null, "Failed to spawn cow");
        cow.setPos(pos.getX() + 3.5, pos.getY(), pos.getZ() + 0.5);
        level.addFreshEntity(cow);
        helper.assertTrue(RedstonePufferfishBehavior.proximityPower(level, pos) == 7, "Expected mid signal 7 at ~3 blocks");

        cow.setPos(pos.getX() + 1.2, pos.getY(), pos.getZ() + 0.5);
        helper.assertTrue(RedstonePufferfishBehavior.proximityPower(level, pos) == 15, "Expected full signal 15 at ~1 block");
        cow.discard();

        var lampPos = helper.absolutePos(new BlockPos(10, 2, 10));
        var lamp = PufferfishLamps.VARIANTS.get("redstone_pufferfish_lamp").block().get();
        level.setBlockAndUpdate(lampPos, lamp.defaultBlockState());
        helper.assertTrue(level.getSignal(lampPos, Direction.NORTH) == 15
                && level.getDirectSignal(lampPos, Direction.NORTH) == 0, "Redstone lamp should emit weak power 15");
        helper.succeed();
    }

    /// Processing table comparators report 15 / 11 / 7 / 3 according to redstone fish deflation stage.
    @GameTest(template = "chariot_arena")
    public static void processingTableComparatorFollowsDeflation(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(6, 2, 12));
        level.setBlockAndUpdate(pos, PufferfishBlocks.PROCESSING_TABLE.get().defaultBlockState());
        var table = (FishProcessingTableBlockEntity) level.getBlockEntity(pos);
        helper.assertTrue(table != null, "Missing processing table entity");

        int[] expected = {15, 11, 7, 3};
        for (int stage = 0; stage < 4; stage++) {
            var fish = PufferfishItems.REDSTONE.toStack();
            if (stage > 0) {
                PufferfishDurability.activate(fish);
                fish.setDamageValue((fish.getMaxDamage() * stage + 3) / 4);
            }
            table.removeItem();
            table.insert(fish);
            int signal = level.getBlockState(pos).getAnalogOutputSignal(level, pos);
            helper.assertTrue(signal == expected[stage], "Expected comparator " + expected[stage] + " at stage " + stage + ", got " + signal);
        }
        helper.succeed();
    }

    /// Stepping pulse activates redstone skins and passing redstone chariot wheels energize rails and lamps.
    @GameTest(template = "chariot_arena")
    public static void skinPulseAndChariotTrackCharging(GameTestHelper helper) {
        var level = helper.getLevel();
        var skinPos = helper.absolutePos(new BlockPos(6, 2, 14));
        var skinState = PufferfishBlocks.REDSTONE_SKIN.get().defaultBlockState()
                .setValue(PufferfishSkinBlock.FACE, AttachFace.FLOOR);
        level.setBlockAndUpdate(skinPos, skinState);
        helper.assertTrue(level.getSignal(skinPos, Direction.UP) == 0, "Idle redstone skin should output 0");
        RedstonePufferfishBehavior.pulseSkin(level, skinPos);
        helper.assertTrue(level.getSignal(skinPos, Direction.UP) == 15, "Pulsed redstone skin should output 15");

        var railPos = helper.absolutePos(new BlockPos(10, 2, 14));
        var lampPos = helper.absolutePos(new BlockPos(10, 1, 14));
        level.setBlockAndUpdate(lampPos, Blocks.REDSTONE_LAMP.defaultBlockState());
        level.setBlockAndUpdate(railPos, Blocks.POWERED_RAIL.defaultBlockState());
        RedstonePufferfishBehavior.energizeTrack(level, railPos);
        helper.assertTrue(level.getBlockState(railPos).getValue(PoweredRailBlock.POWERED), "Track pulse did not power rail");
        helper.assertTrue(level.getBlockState(lampPos).getValue(RedstoneLampBlock.LIT), "Track pulse did not light lamp");
        level.getEntitiesOfClass(ItemEntity.class, helper.getBounds()).forEach(ItemEntity::discard);
        helper.succeed();
    }
}
