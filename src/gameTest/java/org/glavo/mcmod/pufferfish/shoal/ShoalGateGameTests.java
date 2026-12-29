// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import io.netty.channel.embedded.EmbeddedChannel;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.PufferfishBlocks;
import org.glavo.mcmod.pufferfish.PufferfishItems;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.test.TestPlayers;
import org.jetbrains.annotations.NotNullByDefault;

/// Exercises pearl activation and dimension travel through player-built moon gates.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class ShoalGateGameTests {
    /// GameTest discovers static tests only.
    private ShoalGateGameTests() {}

    /// Builds two differently oriented arches above the test area and removes them before fluids tick.
    @GameTest(template = "empty", batch = "shoal_gate")
    public static void sharedGatesHavePersonalReturnRoutes(GameTestHelper helper) {
        var level = helper.getLevel();
        var core = helper.absolutePos(new BlockPos(2, 150, 2));
        var south = core.above().south(18);
        var east = core.above().east(18);
        var blocks = new HashSet<BlockPos>();
        var opener = TestPlayers.serverPlayer(helper);
        var guest = TestPlayers.serverPlayer(helper);
        // Dimension changes synchronize NeoForge attachments through the connection's channel.
        var openerChannel = new EmbeddedChannel(opener.connection.getConnection());
        var guestChannel = new EmbeddedChannel(guest.connection.getConnection());
        try {
            level.addNewPlayer(opener);
            level.addNewPlayer(guest);
            core(level, blocks, core);
            arch(level, blocks, south, Direction.SOUTH);
            arch(level, blocks, east, Direction.EAST);
            opener.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(PufferfishItems.ANCIENT_PEARL.get()));
            guest.setPos(south.getBottomCenter());

            put(level, blocks, core.above(2), Blocks.WATER);
            activate(opener, core, Direction.SOUTH);
            ShoalGate.checkTravel(guest);
            helper.assertTrue(guest.level() == level, "An incomplete frame opened a gate");
            put(level, blocks, core.above(2), Blocks.PRISMARINE);
            put(level, blocks, core.below(), Blocks.AIR);
            activate(opener, core, Direction.SOUTH);
            ShoalGate.checkTravel(guest);
            helper.assertTrue(guest.level() == level, "A dry core opened a gate");
            put(level, blocks, core.below(), Blocks.WATER);
            activate(opener, core, Direction.SOUTH);
            put(level, blocks, south.east(2), Blocks.STONE);
            ShoalGate.checkTravel(guest);
            helper.assertTrue(guest.level() == level, "An obstructed curtain did not close");

            put(level, blocks, south.east(2), Blocks.WATER);
            activate(opener, core, Direction.SOUTH);
            guest.setPos(east.getBottomCenter());
            ShoalGate.checkTravel(guest);
            helper.assertTrue(guest.level() == level, "The other arch opened as well");
            guest.setPos(south.getBottomCenter());
            ShoalGate.checkTravel(guest);
            checkArrival(helper, guest);
            activate(opener, core, Direction.EAST);
            helper.assertTrue(opener.getMainHandItem().getCount() == 1, "Opening the arch consumed the pearl");
            opener.setPos(east.getBottomCenter());
            ShoalGate.checkTravel(opener);
            checkArrival(helper, opener);

            // A broken arch must not trap the guest or overwrite the opener's separate address.
            var saved = guest.saveWithoutId(new CompoundTag()).copy();
            guest.getPersistentData().remove(ServerPlayer.PERSISTED_NBT_TAG);
            guest.load(saved);
            put(level, blocks, south, Blocks.STONE);
            put(level, blocks, south.north(3), Blocks.AIR);
            guest.setPos(new BlockPos(0, 131, -52).getBottomCenter());
            ShoalGate.checkTravel(guest);
            helper.assertTrue(guest.level().dimension() == PelagicShoal.LEVEL, "Cooldown allowed immediate reentry");
            guest.setPortalCooldown(0);
            ShoalGate.checkTravel(guest);
            helper.assertTrue(guest.level() == level && guest.blockPosition().closerThan(south, 6)
                    && level.isWaterAt(guest.blockPosition()) && level.noCollision(guest), "Guest lost the safe route home");

            opener.setPortalCooldown(0);
            opener.setShiftKeyDown(true);
            for (int i = 0; i < 59; i++) ShoalGate.checkTravel(opener);
            helper.assertTrue(opener.level().dimension() == PelagicShoal.LEVEL, "Emergency return triggered too early");
            ShoalGate.checkTravel(opener);
            helper.assertTrue(opener.level() == level && opener.blockPosition().equals(east.west(3))
                            && opener.getDirection() == Direction.WEST,
                    "Emergency exit returned to the wrong arch");
        } finally {
            opener.serverLevel().removePlayerImmediately(opener, Entity.RemovalReason.DISCARDED);
            guest.serverLevel().removePlayerImmediately(guest, Entity.RemovalReason.DISCARDED);
            openerChannel.finishAndReleaseAll();
            guestChannel.finishAndReleaseAll();
            for (var pos : blocks) level.setBlock(pos, Blocks.AIR.defaultBlockState(),
                    Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
        }
        helper.succeed();
    }

    /// A traveler lands dry, facing the landmark, and starts with portal protection.
    private static void checkArrival(GameTestHelper helper, ServerPlayer player) {
        helper.assertTrue(player.level().dimension() == PelagicShoal.LEVEL, "The selected gate did not send the player");
        helper.assertTrue(player.blockPosition().equals(new BlockPos(0, 131, -48)) && player.getDirection() == Direction.SOUTH
                && player.level().isEmptyBlock(player.blockPosition()) && player.isOnPortalCooldown(), "Wrong shore landing");
        player.hasChangedDimension();
    }

    /// Uses the regular interaction event so the test also verifies registration.
    private static void activate(ServerPlayer player, BlockPos core, Direction direction) {
        player.setPos(core.relative(direction.getOpposite(), 2).getBottomCenter());
        player.setYRot(direction.toYRot());
        var hit = new BlockHitResult(core.getCenter(), direction.getOpposite(), core, false);
        NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, core, hit));
    }

    /// Builds the three intersecting five-by-five rings around a submerged ancient core.
    private static void core(ServerLevel level, Set<BlockPos> blocks, BlockPos center) {
        for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) for (int z = -2; z <= 2; z++) {
            boolean outer = Math.max(Math.max(Math.abs(x), Math.abs(y)), Math.abs(z)) == 2;
            if (!outer || x * y * z == 0) put(level, blocks, center.offset(x, y, z), outer ? Blocks.PRISMARINE : Blocks.WATER);
        }
        put(level, blocks, center, PufferfishBlocks.ANCIENT_CONDUIT.get());
    }

    /// Places the eight seals, water curtain and approach for one direction.
    private static void arch(ServerLevel level, Set<BlockPos> blocks, BlockPos center, Direction direction) {
        var across = direction.getClockWise();
        for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) {
            put(level, blocks, center.relative(across, x).above(y), Blocks.WATER);
        }
        for (int sign = -1; sign <= 1; sign += 2) {
            put(level, blocks, center.relative(across, sign * 6), Blocks.SEA_LANTERN);
            put(level, blocks, center.above(sign * 6), Blocks.SEA_LANTERN);
            put(level, blocks, center.relative(across, sign * 5).above(5), Blocks.WAXED_CUT_COPPER);
            put(level, blocks, center.relative(across, sign * 5).below(5), Blocks.WAXED_CUT_COPPER);
        }
        put(level, blocks, center.relative(direction.getOpposite(), 3), Blocks.WATER);
        put(level, blocks, center.relative(direction.getOpposite(), 4), Blocks.WATER);
    }

    /// Tracks the exact cells to restore outside the small template.
    private static void put(ServerLevel level, Set<BlockPos> blocks, BlockPos pos, Block block) {
        blocks.add(pos);
        level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
    }
}
