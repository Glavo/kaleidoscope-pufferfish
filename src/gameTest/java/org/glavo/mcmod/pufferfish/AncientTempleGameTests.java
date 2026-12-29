// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.entity.MaterialPufferfish;
import org.glavo.mcmod.pufferfish.worldgen.AncientPufferfishTemplePiece;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

/// Exercises the ancient temple piece independently of biome and terrain selection.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class AncientTempleGameTests {
    /// GameTest discovers static tests only.
    private AncientTempleGameTests() {}

    /// Generating the eastern half first and reloading must preserve the whole temple and its guards.
    @GameTest(template = "empty", batch = "ancient_temple")
    public static void templeSurvivesSplitGenerationAndReload(GameTestHelper helper) {
        for (var rotation : Rotation.values()) {
            checkTemple(helper, rotation);
        }
        helper.succeed();
    }

    /// Varies the chapel damage and altar assignments along with the entrance direction.
    private static void checkTemple(GameTestHelper helper, Rotation rotation) {
        var level = helper.getLevel();
        var floor = helper.absolutePos(new BlockPos(2, 150, 2));
        var box = BoundingBox.fromCorners(floor.offset(-32, -12, -32), floor.offset(32, 27, 32));
        long seed = 74392L ^ (rotation.ordinal() * 37L);
        var piece = new AncientPufferfishTemplePiece(floor, seed);
        var context = StructurePieceSerializationContext.fromLevel(level);
        var core = floor.offset(new BlockPos(0, 10, 8).rotate(rotation));
        helper.assertTrue(box.equals(piece.getBoundingBox()), "Incorrect temple bounds");
        try {
            place(level, piece, floor, new BoundingBox(floor.getX() + 1, box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()));
            if (core.getX() <= floor.getX()) helper.assertTrue(level.isEmptyBlock(core), "Eastern clip overwrote the central chamber");
            piece = new AncientPufferfishTemplePiece(piece.createTag(context));
            helper.assertTrue(box.equals(piece.getBoundingBox()), "Reload changed the temple bounds");
            place(level, piece, floor, new BoundingBox(box.minX(), box.minY(), box.minZ(), floor.getX(), box.maxY(), box.maxZ()));
            for (int z = -28; z <= 0; z++) {
                var approach = floor.offset(new BlockPos(0, 7, z).rotate(rotation));
                helper.assertTrue(level.getBlockState(approach).is(Blocks.WATER), "Blocked temple entrance at " + approach);
            }
            var frame = new ArrayList<BlockPos>();
            helper.assertTrue(level.getBlockEntity(core) instanceof PufferfishConduitBlockEntity conduit && conduit.isAncient()
                    && PufferfishConduitBlockEntity.updateFrame(level, core, frame) && frame.size() == 26,
                    "Missing or inactive ancient temple frame");
            checkMoonGate(helper, core, rotation);
            checkTreasures(helper, floor, box, rotation);
            checkGuards(helper, floor, new AncientPufferfishTemplePiece(piece.createTag(context)));
        } finally {
            // Clear the isolated high-altitude fixture before the first water tick.
            level.getEntitiesOfClass(MaterialPufferfish.class, AABB.of(box)).forEach(MaterialPufferfish::discard);
            level.getEntitiesOfClass(ItemEntity.class, AABB.of(box)).forEach(ItemEntity::discard);
            for (var pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
                if (!level.isEmptyBlock(pos)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
            }
        }
    }

    /// Verifies the orientation, water aperture and eight unweathered gate seals relative to the conduit.
    private static void checkMoonGate(GameTestHelper helper, BlockPos core, Rotation rotation) {
        var center = core.offset(new BlockPos(0, 1, 18).rotate(rotation));
        for (int x = -6; x <= 6; x++) {
            for (int y = -6; y <= 6; y++) {
                Block expected;
                if (Math.max(Math.abs(x), Math.abs(y)) <= 2) expected = Blocks.WATER;
                else if (Math.abs(x) == 5 && Math.abs(y) == 5) expected = Blocks.WAXED_CUT_COPPER;
                else if (x * x + y * y == 36) expected = Blocks.SEA_LANTERN;
                else continue;
                var pos = center.offset(new BlockPos(x, y, 0).rotate(rotation));
                helper.assertTrue(helper.getLevel().getBlockState(pos).is(expected), "Invalid moon gate at " + pos);
            }
        }
    }

    /// Restricts generation to the requested part of the temple.
    private static void place(ServerLevel level, AncientPufferfishTemplePiece piece, BlockPos floor, BoundingBox clip) {
        piece.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(), RandomSource.create(45L),
                clip, new ChunkPos(clip.getCenter()), floor);
    }

    /// The two excavation rooms share eight ordinary finds and guarantee one of each rare reward.
    private static void checkTreasures(GameTestHelper helper, BlockPos floor, BoundingBox box, Rotation rotation) {
        var level = helper.getLevel();
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        int east = 0, west = 0, pearls = 0, templates = 0, ordinary = 0;
        @Unmodifiable List<ChunkPos> chunks = ChunkPos.rangeClosed(new ChunkPos(floor.offset(-32, 0, -32)),
                new ChunkPos(floor.offset(32, 0, 32))).toList();
        for (var chunk : chunks) {
            for (var entity : level.getChunk(chunk.x, chunk.z).getBlockEntities().values()) {
                if (!(entity instanceof AncientPrismarineBlockEntity treasure) || !box.isInside(entity.getBlockPos())) continue;
                var offset = treasure.getBlockPos().subtract(floor).rotate(Rotation.values()[(4 - rotation.ordinal()) & 3]);
                helper.assertTrue(Math.abs(Math.abs(offset.getX()) - 22) <= 7 && Math.abs(offset.getZ() - 6) <= 7,
                        "Treasure outside the side chambers at " + offset);
                if (offset.getX() > 0) east++;
                else west++;
                String table = treasure.saveWithFullMetadata(level.registryAccess()).getString("LootTable");
                treasure.unpackLootTable(player);
                var item = treasure.getItem();
                helper.assertTrue(item.getCount() == 1, "Expected a single find from " + table);
                if (table.equals(AncientPrismarineBlockEntity.LOOT_TABLE.location().toString())) ordinary++;
                else if (table.equals("pufferfish_please:archaeology/temple_pearl") && item.is(PufferfishItems.ANCIENT_PEARL)) pearls++;
                else if (table.equals("pufferfish_please:archaeology/temple_template") && item.is(PufferfishItems.UPGRADE_TEMPLATE)) templates++;
                else helper.fail("Incorrect temple treasure from " + table);
            }
        }
        helper.assertTrue(east == 5 && west == 5 && ordinary == 8 && pearls == 1 && templates == 1,
                "Incorrect temple archaeology distribution");
    }

    /// Replaying only the guard spawn cells must not duplicate the original patrol.
    private static void checkGuards(GameTestHelper helper, BlockPos floor, AncientPufferfishTemplePiece piece) {
        var level = helper.getLevel();
        var bounds = AABB.of(piece.getBoundingBox());
        var counts = new EnumMap<PufferfishMobConfig.Kind, Integer>(PufferfishMobConfig.Kind.class);
        for (var fish : level.getEntitiesOfClass(MaterialPufferfish.class, bounds)) {
            counts.merge(fish.kind(), 1, Integer::sum);
            helper.assertTrue(fish.isPersistenceRequired() && fish.hasRestriction() && fish.isHostileToPlayers()
                    && level.isWaterAt(fish.blockPosition()) && level.noCollision(fish), "Invalid temple guard at " + fish.blockPosition());
            place(level, piece, floor, new BoundingBox(fish.blockPosition()));
        }
        helper.assertTrue(counts.equals(Map.of(PufferfishMobConfig.Kind.IRON, 2, PufferfishMobConfig.Kind.STURDY, 2,
                PufferfishMobConfig.Kind.DIAMOND, 2)), "Unexpected temple guards: " + counts);
        helper.assertTrue(level.getEntitiesOfClass(MaterialPufferfish.class, bounds).size() == 6, "Repeated placement duplicated temple guards");
    }
}
