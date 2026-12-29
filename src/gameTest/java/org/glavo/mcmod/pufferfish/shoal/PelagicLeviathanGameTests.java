// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import java.util.List;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.test.TestPlayers;
import org.jetbrains.annotations.NotNullByDefault;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/// Exercises the actual citadel, synchronized attack stages and portable rewards.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class PelagicLeviathanGameTests {
    /// GameTest entry points are static.
    private PelagicLeviathanGameTests() {}

    /// Interacts through the same block hook as a player.
    private static void touch(ServerLevel level, ServerPlayer player, BlockPos pos) {
        player.setPos(pos.south().getBottomCenter());
        level.getBlockState(pos).useWithoutItem(level, player, new BlockHitResult(pos.getCenter(), Direction.UP, pos, false));
    }

    /// Holds the actual spawn area while saved entity sections become available.
    @GameTest(template = "empty", batch = "shoal_challenge", timeoutTicks = 300)
    public static void challengeAndRewards(GameTestHelper helper) {
        var level = Objects.requireNonNull(helper.getLevel().getServer().getLevel(PelagicShoal.LEVEL));
        var center = SovereignCitadel.center(328, 56);
        var chunk = new ChunkPos(center);
        level.getChunkSource().addRegionTicket(TicketType.FORCED, chunk, 2, chunk, true);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            level.getChunk(chunk.x + dx, chunk.z + dz);
        }
        waitForArena(helper, level, center, chunk, 240);
    }

    /// Entity sections and terrain finish loading independently, especially in new worlds.
    private static void waitForArena(GameTestHelper helper, ServerLevel level, BlockPos center, ChunkPos chunk, int remaining) {
        helper.runAfterDelay(2, () -> {
            if (remaining > 0 && (!level.isPositionEntityTicking(center) || !level.areEntitiesLoaded(chunk.toLong()))) {
                waitForArena(helper, level, center, chunk, remaining - 2);
                return;
            }
            try {
                challenge(helper, level, center);
            } finally {
                for (var boss : level.getEntitiesOfClass(PelagicLeviathan.class, new AABB(center).inflate(12))) boss.discard();
                for (var drop : level.getEntitiesOfClass(ItemEntity.class, new AABB(center).inflate(10))) drop.discard();
                for (var side : Direction.Plane.HORIZONTAL) {
                    level.setBlockAndUpdate(center.relative(side, 13).above(), SovereignBlocks.VANE.get().defaultBlockState()
                            .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,
                                    side.getClockWise()));
                }
                level.getChunkSource().removeRegionTicket(TicketType.FORCED, chunk, 2, chunk, true);
            }
            helper.succeed();
        });
    }

    /// Rings twice, interrupts a charge, checks loot and rings again after victory.
    private static void challenge(GameTestHelper helper, ServerLevel level, BlockPos center) {
        var bell = center.north(18).above();
        var player = TestPlayers.serverPlayer(helper);
        player.setServerLevel(level);
        var second = TestPlayers.serverPlayer(helper);
        second.setServerLevel(level);
        helper.assertTrue(level.isPositionEntityTicking(center), "Citadel is not ticking");
        helper.assertTrue(level.areEntitiesLoaded(ChunkPos.asLong(center)), "Citadel entities did not finish loading");
        helper.assertTrue(level.getBlockState(bell).is(SovereignBlocks.BELL.get()), "Missing challenge bell");
        helper.assertTrue(BrokenGillBellBlock.guardian(level, center) == null, "Entering the room started a fight");
        touch(level, player, bell);
        touch(level, second, bell);
        var bosses = level.getEntitiesOfClass(PelagicLeviathan.class, new AABB(center).inflate(12));
        helper.assertTrue(bosses.size() == 1, "Expected one leviathan after two rings, got " + bosses.size());
        var boss = bosses.getFirst();
        helper.assertTrue(boss.canBreatheUnderwater() && boss.getBbWidth() == 5, "Invalid initial breath");
        var party = List.of(player, second);
        for (int i = 0; i < 80; i++) boss.breathe(level, party);
        helper.assertTrue(boss.phase() == PelagicLeviathan.HOLD && boss.getBbWidth() == 8, "Shell failed to inflate");
        var attack = player.damageSources().playerAttack(player);
        helper.assertTrue(!boss.hurt(attack, 15), "A sealed shell was vulnerable");
        var vane = center.west(13).above();
        var obstacle = center.west(7).above();
        var previous = level.getBlockState(obstacle);
        try {
            level.setBlockAndUpdate(obstacle, Blocks.STONE.defaultBlockState());
            touch(level, player, vane);
            helper.assertTrue(boss.phase() == PelagicLeviathan.HOLD, "A blocked channel vented the shell");
        } finally {
            level.setBlockAndUpdate(obstacle, previous);
        }
        touch(level, second, center.east(13).above());
        helper.assertTrue(boss.phase() == PelagicLeviathan.EXPOSED && !level.getBlockState(vane).getValue(LIT),
                "Second player could not interrupt the shared charge");
        helper.assertTrue(boss.hurt(attack, 10) && boss.getHealth() < boss.getMaxHealth() - 10, "Missing gill weakness");
        boss.setHealth(100);
        for (int i = 0; i < 180; i++) boss.breathe(level, party);
        int lit = 0;
        for (var side : Direction.Plane.HORIZONTAL) {
            if (level.getBlockState(center.relative(side, 13).above()).getValue(LIT)) lit++;
        }
        helper.assertTrue(lit == 2, "Low-health branch count was " + lit);
        for (int i = 0; i < 168; i++) boss.breathe(level, party);
        helper.assertTrue(boss.phase() == PelagicLeviathan.EXPOSED, "Blast never ended");
        boss.hurt(attack, 1000);
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(center).inflate(10));
        helper.assertTrue(drops.size() == 2 && drops.stream().anyMatch(item -> item.getItem().is(SovereignBlocks.TROPHY.get().asItem()))
                && drops.stream().anyMatch(item -> item.getItem().is(SovereignBlocks.PATTERN.get())), "Missing victory rewards");
        boss.discard();
        touch(level, player, bell);
        helper.assertTrue(BrokenGillBellBlock.guardian(level, center) != null, "Victory permanently locked the bell");
    }

    /// A traveling blast hits only once and respects ribs, elevation and saved hit history.
    @GameTest(template = "empty", batch = "shoal_wave")
    public static void waveRespectsCover(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(3, 130, 3));
        var boss = Objects.requireNonNull(SovereignBlocks.LEVIATHAN.get().create(level));
        boss.setPos(origin.getBottomCenter());
        var exposed = TestPlayers.serverPlayer(helper);
        var behind = TestPlayers.serverPlayer(helper);
        var above = TestPlayers.serverPlayer(helper);
        var players = List.of(exposed, behind, above);
        for (var player : players) TestPlayers.allowDamage(player);
        exposed.setPos(origin.east(10).getBottomCenter());
        behind.setPos(origin.west(10).getBottomCenter());
        above.setPos(origin.south(10).above(9).getBottomCenter());
        var rib = origin.west(5);
        try {
            for (int y = 0; y <= 5; y++) level.setBlockAndUpdate(rib.above(y), Blocks.STONE.defaultBlockState());
            for (int i = 0; i < 220; i++) boss.breathe(level, players);
            float after = exposed.getHealth();
            helper.assertTrue(boss.phase() == PelagicLeviathan.EXHALE && after < exposed.getMaxHealth(),
                    "The wave did not reach an uncovered swimmer");
            var restored = Objects.requireNonNull(SovereignBlocks.LEVIATHAN.get().create(level));
            restored.load(boss.saveWithoutId(new CompoundTag()));
            exposed.invulnerableTime = 0;
            for (int i = 0; i < 28; i++) restored.breathe(level, players);
            helper.assertTrue(restored.phase() == PelagicLeviathan.EXPOSED && exposed.getHealth() == after,
                    "Reload restarted a breath or hit the same swimmer twice");
            helper.assertTrue(behind.getHealth() == behind.getMaxHealth() && above.getHealth() == above.getMaxHealth(),
                    "Wave bypassed cover or the upper escape route");
        } finally {
            for (int y = 0; y <= 5; y++) level.setBlockAndUpdate(rib.above(y), Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

    /// The exact pattern tag carried by the drop must resolve in a loom.
    @GameTest(template = "empty")
    public static void copperHaloPattern(GameTestHelper helper) {
        var patterns = helper.getLevel().registryAccess().registryOrThrow(Registries.BANNER_PATTERN);
        var choices = patterns.getTagOrEmpty(SovereignBlocks.PATTERN.get().getBannerPattern()).iterator();
        helper.assertTrue(choices.hasNext() && choices.next().value().assetId().equals(PufferfishPlease.id("copper_halo"))
                && !choices.hasNext(), "Incorrect pattern selection");
        helper.succeed();
    }
}
