// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.glavo.mcmod.pufferfish.worldgen.MarineStructureTemplate;
import org.jetbrains.annotations.NotNullByDefault;

import static java.lang.Math.abs;

/// Assembles a single arrival sanctuary and a recurring return hall in each outlying valley.
@NotNullByDefault
final class CrownReef {
    /// The current decoration region.
    private final WorldGenLevel level;
    /// Chunk bounds for template clipping.
    private final BoundingBox clip;
    /// Center of the local return well, used as the horizontal origin for every module.
    private final ShoalTerrain.Site site;

    /// Binds the decorations to one chunk.
    private CrownReef(WorldGenLevel level, ChunkPos chunk) {
        this.level = level;
        clip = MarineStructureTemplate.clip(level, chunk);
        site = ShoalTerrain.site(chunk.getMiddleBlockX(), chunk.getMiddleBlockZ());
    }

    /// Places the reef only once while keeping every return well accessible.
    static void decorate(WorldGenLevel level, ChunkPos chunk) {
        var reef = new CrownReef(level, chunk);
        if (reef.site.arrival()) {
            if (reef.overlaps(-104, -104, 88, 88)) reef.garden();
            if (reef.overlaps(-28, -72, 12, -34)) {
                reef.place("arrival_piles", -28, 52, -56);
                reef.place("arrival_quay", -28, 100, -72);
            }
            if (reef.overlaps(-45, 2, 45, 39)) reef.guardian();
        }
        if (reef.overlaps(-18, -18, 17, 17)) {
            reef.place("return_hall", -18, 60, -18);
            for (int y = 68; y < 128; y += 12) reef.place("diving_bell_shaft", -9, y, -13);
        }
    }

    /// Tests an inclusive rectangle relative to the return well.
    private boolean overlaps(int x1, int z1, int x2, int z2) {
        return clip.intersects(site.x() + x1, site.z() + z1, site.x() + x2, site.z() + z2);
    }

    /// Module heights are absolute and independent of the surrounding seabed.
    private void place(String name, int x, int y, int z) {
        var origin = new BlockPos(site.x() + x, y, site.z() + z);
        MarineStructureTemplate.place(level, "shoal/crown/" + name, origin, Rotation.NONE, clip);
    }

    /// The arch, cheek chambers, fractured fins and four sectors of the bronze halo meet at the head.
    private void guardian() {
        place("crowned_guardian_base", -16, 54, 16);
        place("crowned_guardian_head", -22, 90, 5);
        place("crowned_guardian_spires", -21, 118, 16);
        place("crowned_guardian_wings_west", -45, 85, 2);
        place("crowned_guardian_wings_east", 14, 85, 2);
        place("crowned_guardian_halo_south_west", -35, 73, 37);
        place("crowned_guardian_halo_south_east", 0, 73, 37);
        place("crowned_guardian_halo_north_west", -35, 108, 37);
        place("crowned_guardian_halo_north_east", 0, 108, 37);
    }

    /// Seeds the surrounding living fringe, leaving the well and the approach clear.
    private void garden() {
        var random = level.getLevel().getChunkSource().randomState();
        for (int x = clip.minX(); x <= clip.maxX(); x++) for (int z = clip.minZ(); z <= clip.maxZ(); z++) {
            if (abs(x) > 96 || abs(z) > 96 || abs(x - site.x()) < 21 && abs(z - site.z()) < 23) continue;
            int bed = ShoalTerrain.floor(random, x, z);
            if (bed > 123 || bed < 70) continue;
            var pos = new BlockPos(x, bed + 1, z);
            long sample = Mth.getSeed(x, bed, z);
            if (Math.floorMod(sample, 17) == 0) {
                var coral = TidalBlocks.coral();
                level.setBlock(pos, coral, Block.UPDATE_CLIENTS);
                level.scheduleTick(pos, coral.getBlock(), 1);
            } else if (Math.floorMod(sample, 7) == 0) {
                level.setBlock(pos, Blocks.SEAGRASS.defaultBlockState(), Block.UPDATE_CLIENTS);
            } else if (Math.floorMod(sample, 37) == 0) {
                var coral = ((sample & 1) == 0 ? Blocks.FIRE_CORAL_BLOCK : Blocks.BUBBLE_CORAL_BLOCK).defaultBlockState();
                level.setBlock(pos, coral, Block.UPDATE_CLIENTS);
                level.setBlock(pos.above(), coral, Block.UPDATE_CLIENTS);
                level.setBlock(pos.above(2), Blocks.SEA_PICKLE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }
}
