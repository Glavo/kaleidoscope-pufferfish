// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.neoforge.event.EventHooks;
import org.glavo.mcmod.pufferfish.AncientPrismarineBlockEntity;
import org.glavo.mcmod.pufferfish.PlacedPufferfishBlockEntity;
import org.glavo.mcmod.pufferfish.PufferfishBlocks;
import org.glavo.mcmod.pufferfish.PufferfishItems;
import org.glavo.mcmod.pufferfish.PufferfishMobs;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Places one north-facing palace in independently generated chunk slices.
@NotNullByDefault
public final class AncientPufferfishTemplePiece extends StructurePiece {
    /// Horizontal distance from the central seabed sample to either edge.
    public static final int RADIUS = 32;
    /// Highest roof ornament above the seabed.
    public static final int HEIGHT = 27;
    /// Maximum depth of the footings below the central seabed sample.
    public static final int FOUNDATION = 12;
    /// Guaranteed find on one of the two chapel altars.
    private static final ResourceKey<LootTable> PEARL = ResourceKey.create(Registries.LOOT_TABLE,
            PufferfishPlease.id("archaeology/temple_pearl"));
    /// Guaranteed find on the opposite altar.
    private static final ResourceKey<LootTable> TEMPLATE = ResourceKey.create(Registries.LOOT_TABLE,
            PufferfishPlease.id("archaeology/temple_template"));
    /// Determines the altar pairing and each independent archaeological roll.
    private final long seed;
    /// One bit per sentry so reloading a partly generated temple never restocks patrols.
    private int guards;

    /// Anchors the stairs, main hall and both chapels to a common floor height.
    public AncientPufferfishTemplePiece(BlockPos floor, long seed) {
        super(PufferfishRuins.TEMPLE_PIECE.get(), 0,
                BoundingBox.fromCorners(floor.offset(-RADIUS, -FOUNDATION, -RADIUS), floor.offset(RADIUS, HEIGHT, RADIUS)));
        this.seed = seed;
    }

    /// Restores the placement bounds, loot seed and already populated guard stations.
    public AncientPufferfishTemplePiece(CompoundTag tag) {
        super(PufferfishRuins.TEMPLE_PIECE.get(), tag);
        seed = tag.getLong("DecorationSeed");
        guards = tag.getInt("SpawnedGuards");
    }

    /// Saves the state shared by all chunks intersecting the temple.
    @Override
    protected synchronized void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putLong("DecorationSeed", seed);
        tag.putInt("SpawnedGuards", guards);
    }

    /// Writes only the intersecting columns, including supports down to the first solid seabed block.
    @Override
    public void postProcess(WorldGenLevel level, StructureManager manager, ChunkGenerator generator,
                            RandomSource random, BoundingBox clip, ChunkPos chunk, BlockPos origin) {
        var floor = new BlockPos(boundingBox.minX() + RADIUS, boundingBox.minY() + FOUNDATION, boundingBox.minZ() + RADIUS);
        var pos = new BlockPos.MutableBlockPos();
        int startY = Math.max(0, clip.minY() - floor.getY());
        int endY = Math.min(HEIGHT, clip.maxY() - floor.getY());
        int startX = Math.max(-RADIUS, clip.minX() - floor.getX());
        int endX = Math.min(RADIUS, clip.maxX() - floor.getX());
        int startZ = Math.max(-RADIUS, clip.minZ() - floor.getZ());
        int endZ = Math.min(RADIUS, clip.maxZ() - floor.getZ());
        for (int x = startX; x <= endX; x++) for (int z = startZ; z <= endZ; z++) {
            if (AncientTempleLayout.at(x, 0, z) != Blocks.STRUCTURE_VOID) {
                for (int y = -1; y >= -FOUNDATION; y--) {
                    pos.setWithOffset(floor, x, y, z);
                    if (!isReplaceableByStructures(level.getBlockState(pos))) break;
                    if (clip.isInside(pos)) level.setBlock(pos, Blocks.PRISMARINE.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
            for (int y = startY; y <= endY; y++) {
                var block = AncientTempleLayout.at(x, y, z);
                if (block == Blocks.STRUCTURE_VOID) continue;
                pos.setWithOffset(floor, x, y, z);
                var state = submerged(block, x);
                if (level.getBlockState(pos) == state) continue;
                level.setBlock(pos, state, Block.UPDATE_CLIENTS);
                if (block == PufferfishBlocks.SUSPICIOUS_ANCIENT_PRISMARINE.get()
                        && level.getBlockEntity(pos) instanceof AncientPrismarineBlockEntity find) {
                    var table = AncientPrismarineBlockEntity.LOOT_TABLE;
                    if (y == 6) table = (x > 0) == ((seed & 1) == 0) ? PEARL : TEMPLATE;
                    long lootSeed = seed ^ pos.asLong();
                    find.setLootTable(table, lootSeed == 0 ? 1 : lootSeed);
                } else if (block == PufferfishBlocks.PLACED_FISH.get()
                        && level.getBlockEntity(pos) instanceof PlacedPufferfishBlockEntity fish) {
                    fish.setFish(z == -4 ? PufferfishItems.COPPER.toStack() : PufferfishItems.IRON.toStack());
                }
            }
        }
        for (int side = -1; side <= 1; side += 2) {
            int i = side < 0 ? 0 : 3;
            guard(level, clip, floor.offset(side * 5, 7, -17), i, "iron_pufferfish");
            guard(level, clip, floor.offset(side * 22, 8, 1), i + 1, "sturdy_pufferfish");
            guard(level, clip, floor.offset(side * 4, 9, 9), i + 2, "diamond_pufferfish");
        }
    }

    /// Waterlogs partial blocks and faces the stairs uphill and the spikes into the aisles.
    private static BlockState submerged(Block block, int x) {
        var state = block.defaultBlockState();
        if (state.hasProperty(BlockStateProperties.WATERLOGGED)) state = state.setValue(BlockStateProperties.WATERLOGGED, true);
        if (block == Blocks.PRISMARINE_BRICK_STAIRS) return state.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
        if (block == PufferfishBlocks.PLACED_FISH.get()) {
            return state.setValue(BlockStateProperties.HORIZONTAL_FACING, x < (x > 0 ? 22 : -22) ? Direction.EAST : Direction.WEST);
        }
        return state;
    }

    /// Binds each sentry to its own room, even when another chunk generates the central conduit.
    private synchronized void guard(WorldGenLevel level, BoundingBox clip, BlockPos pos, int index, String variant) {
        if (!clip.isInside(pos) || (guards & (1 << index)) != 0) return;
        guards |= 1 << index;
        @Nullable var fish = PufferfishMobs.VARIANTS.get(variant).entity().get().create(level.getLevel());
        if (fish == null) return;
        fish.moveTo(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 0, 0);
        EventHooks.finalizeMobSpawn(fish, level, level.getCurrentDifficultyAt(pos), MobSpawnType.STRUCTURE, null);
        if (fish.isSpawnCancelled()) return;
        fish.guard(pos);
        level.addFreshEntityWithPassengers(fish);
    }
}
