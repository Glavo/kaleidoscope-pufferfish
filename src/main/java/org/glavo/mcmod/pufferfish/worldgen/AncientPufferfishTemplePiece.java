// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import org.jetbrains.annotations.NotNullByDefault;

/// A rotated palace built in clipped slices on a common seabed foundation.
@NotNullByDefault
public final class AncientPufferfishTemplePiece extends StructurePiece {
    /// Horizontal distance from the central seabed sample to either edge.
    public static final int RADIUS = 32;
    /// Highest roof ornament above the seabed.
    public static final int HEIGHT = 27;
    /// Maximum footing depth below the central seabed sample.
    public static final int FOUNDATION = 12;
    /// Selects worn chapel variants and pairs their archaeological rewards.
    private final long seed;
    /// The approach can face any cardinal direction.
    private final Rotation rotation;
    /// Saved guard stations shared by all slices.
    private int guards;

    /// Chooses a common orientation for every module.
    public AncientPufferfishTemplePiece(BlockPos floor, long seed) {
        super(PufferfishRuins.TEMPLE_PIECE.get(), 0,
                BoundingBox.fromCorners(floor.offset(-RADIUS, -FOUNDATION, -RADIUS), floor.offset(RADIUS, HEIGHT, RADIUS)));
        this.seed = seed;
        rotation = orientation(seed);
    }

    /// Uses a different pair of seed bits from the paired archaeological rolls.
    static Rotation orientation(long seed) {
        return Rotation.values()[(int) (seed >>> 5 & 3)];
    }

    /// Old saves have no rotation field and retain the original north-facing approach.
    public AncientPufferfishTemplePiece(CompoundTag tag) {
        super(PufferfishRuins.TEMPLE_PIECE.get(), tag);
        seed = tag.getLong("DecorationSeed");
        guards = tag.getInt("SpawnedGuards");
        rotation = Rotation.values()[tag.getInt("TempleRotation") & 3];
    }

    /// Saves enough state to resume placement in any neighboring chunk.
    @Override
    protected synchronized void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putLong("DecorationSeed", seed);
        tag.putInt("SpawnedGuards", guards);
        tag.putInt("TempleRotation", rotation.ordinal());
    }

    /// Shared archaeological seed.
    long seed() {
        return seed;
    }

    /// Claims one station before populating it to prevent duplicate guards.
    synchronized boolean claimGuard(int index) {
        if (index < 0 || index >= 6 || (guards & 1 << index) != 0) return false;
        guards |= 1 << index;
        return true;
    }

    /// Places a module anchored to a corner in the unrotated palace.
    private void module(WorldGenLevel level, BoundingBox clip, BlockPos floor, String name, int x, int z) {
        var corner = floor.offset(new BlockPos(x, 0, z).rotate(rotation));
        MarineStructureTemplate.place(level, "temple/temple_" + name, corner, rotation, clip, this);
    }

    /// Writes the foundation before placing only the intersecting temple modules.
    @Override
    public void postProcess(WorldGenLevel level, StructureManager manager, ChunkGenerator generator,
                            RandomSource random, BoundingBox clip, ChunkPos chunk, BlockPos origin) {
        var floor = new BlockPos(boundingBox.minX() + RADIUS, boundingBox.minY() + FOUNDATION, boundingBox.minZ() + RADIUS);
        foundation(level, clip, floor);
        module(level, clip, floor, "approach_gate", -17, -32);
        module(level, clip, floor, "sanctuary_core", -14, -6);
        module(level, clip, floor, "chapel_west" + ((seed & 4) == 0 ? "" : "_ruined"), -32, -8);
        module(level, clip, floor, "chapel_east" + ((seed & 8) == 0 ? "" : "_ruined"), 13, -8);
        module(level, clip, floor, "moon_gate", -17, 22);
        for (int side = -24; side <= 24; side += 48) {
            module(level, clip, floor, "corner_tower", side - 7, -28);
            module(level, clip, floor, "corner_tower_high", side - 7, 17);
        }
    }

    /// Blends the lower terrace into the local seabed and keeps the submerged approach open.
    private void foundation(WorldGenLevel level, BoundingBox clip, BlockPos floor) {
        int minX = Math.max(boundingBox.minX(), clip.minX());
        int maxX = Math.min(boundingBox.maxX(), clip.maxX());
        int minZ = Math.max(boundingBox.minZ(), clip.minZ());
        int maxZ = Math.min(boundingBox.maxZ(), clip.maxZ());
        var inverse = Rotation.values()[(4 - rotation.ordinal()) & 3];
        var cursor = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
            var local = new BlockPos(x - floor.getX(), 0, z - floor.getZ()).rotate(inverse);
            int ax = Math.abs(local.getX()), dz = local.getZ();
            int edge = Math.max(ax, Math.abs(dz - 1));
            boolean stair = dz < -20 && ax <= 10;
            if (!stair && (edge > 31 || ax + Math.abs(dz - 1) > 56 || dz < -20 && ax < 16)) continue;
            for (int y = -1; y >= -FOUNDATION; y--) {
                cursor.set(x, floor.getY() + y, z);
                if (!clip.isInside(cursor) || !isReplaceableByStructures(level.getBlockState(cursor))) break;
                Block stone = y < -7 ? Blocks.DEEPSLATE_TILES : y < -3 ? Blocks.TUFF_BRICKS : Blocks.PRISMARINE;
                level.setBlock(cursor, stone.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            int top = stair ? (dz + 32) / 3 : Math.min(4, 1 + 2 * (31 - edge));
            if (ax >= 11 && ax <= 16 && dz >= -22 && dz <= -11) top = 1;
            for (int y = 0; y <= 12; y++) {
                cursor.set(x, floor.getY() + y, z);
                if (!clip.isInside(cursor)) continue;
                Block stone = y > top ? Blocks.WATER : y == top ? Blocks.PRISMARINE_BRICKS
                        : y < 2 ? Blocks.DEEPSLATE_BRICKS : Blocks.TUFF_BRICKS;
                if (!level.getBlockState(cursor).is(stone)) {
                    level.setBlock(cursor, stone.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
    }
}
