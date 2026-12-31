// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.glavo.mcmod.pufferfish.PufferfishLamps;
import org.glavo.mcmod.pufferfish.worldgen.MarineStructureTemplate;
import org.jetbrains.annotations.NotNullByDefault;

import static java.lang.Math.abs;

/// Assembles the elevated arrival cliff, colossal Crown Reef sanctuary and recurring return halls.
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

    /// Places the reef only once while keeping every return well and puzzle chamber accessible.
    static void decorate(WorldGenLevel level, ChunkPos chunk) {
        var reef = new CrownReef(level, chunk);
        if (reef.site.arrival()) {
            if (reef.overlaps(-104, -104, 88, 88)) reef.garden();
            if (reef.overlaps(-36, -78, 28, -26)) reef.arrivalCliff();
            if (reef.overlaps(-64, -10, 64, 50)) {
                reef.guardian();
                reef.grandHalo();
                reef.grandCrowns();
                reef.grandEyes();
                reef.bubblePlume();
            }
        }
        if (reef.overlaps(-18, -18, 17, 17)) {
            reef.place("return_hall", -18, 60, -18);
            for (int y = 68; y < PelagicShoal.SEA_LEVEL; y += 12) reef.place("diving_bell_shaft", -9, y, -13);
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

    /// Writes a block only when inside the chunk being decorated.
    private void set(int x, int y, int z, BlockState state) {
        if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) return;
        if (!clip.isInside(x, y, z)) return;
        level.setBlock(new BlockPos(x, y, z), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /// Writes a default block state inside this chunk.
    private void set(int x, int y, int z, Block block) {
        set(x, y, z, block.defaultBlockState());
    }

    /// Builds the elevated white-stone arrival cliff, return moon gate, framing pillars and sweeping harbor stairs.
    private void arrivalCliff() {
        var gate = ShoalGate.RETURN;
        var lamp = PufferfishLamps.VARIANTS.get("copper_pufferfish_lamp");
        var lampState = (lamp != null ? lamp.block().get() : PufferfishLamps.VARIANTS.values().iterator().next().block().get()).defaultBlockState();
        var litBulb = Blocks.WAXED_COPPER_BULB.defaultBlockState().setValue(BlockStateProperties.LIT, true);

        // Sculpted sea-cliff terrace descending into the bay down to Y = 104.
        for (int x = Math.max(-22, clip.minX()); x <= Math.min(22, clip.maxX()); x++) {
            for (int z = Math.max(-64, clip.minZ()); z <= Math.min(-38, clip.maxZ()); z++) {
                double dx = x / 15.0;
                double dz = (z + 50.0) / 11.0;
                double oval = dx * dx + dz * dz;
                if (oval > 1.85) continue;
                int top = oval <= 1.05 ? 145 : (int) Math.round(145 - (oval - 1.05) * 32.0);
                int bottom = oval <= 1.0 ? 112 : 122;
                for (int y = bottom; y <= top; y++) {
                    Block block;
                    if (y == top) {
                        block = (Math.abs(x) <= 2 && z >= -52 && z <= -43) ? Blocks.SMOOTH_QUARTZ
                                : (Math.abs(x) + Math.abs(z)) % 5 == 0 ? Blocks.PRISMARINE_BRICKS : Blocks.CALCITE;
                    } else if (y >= top - 4) {
                        block = (y + x + z) % 3 == 0 ? Blocks.CALCITE : Blocks.SMOOTH_SANDSTONE;
                    } else if (y >= 127) {
                        block = Blocks.PRISMARINE;
                    } else {
                        block = (y & 3) == 0 ? Blocks.DARK_PRISMARINE : Blocks.TUFF;
                    }
                    set(x, y, z, block);
                }
                if (oval <= 0.92) {
                    for (int y = 146; y <= 156; y++) set(x, y, z, Blocks.AIR);
                }
            }
        }

        // Clear the entire five-by-five return aperture and arrival headroom.
        for (int x = -2; x <= 2; x++) {
            for (int y = gate.getY() - 2; y <= gate.getY() + 2; y++) {
                for (int z = gate.getZ() - 2; z <= gate.getZ() + 2; z++) {
                    set(x, y, z, Blocks.AIR);
                }
            }
        }
        for (int y = ShoalGate.LANDING.getY(); y <= ShoalGate.LANDING.getY() + 4; y++) {
            set(0, y, ShoalGate.LANDING.getZ(), Blocks.AIR);
        }

        // Ornate oxidized bronze return arch rising above the cliff terrace.
        int archZ = gate.getZ() + 1;
        for (int x = -8; x <= 8; x++) {
            for (int y = 145; y <= 158; y++) {
                double dist = Math.hypot(x, y - (gate.getY() + 1));
                if (dist < 5.6 || dist > 7.6) continue;
                Block block = Math.abs(dist - 6.6) < 0.55
                        ? Blocks.WAXED_CHISELED_COPPER : Blocks.WAXED_OXIDIZED_CHISELED_COPPER;
                set(x, y, archZ, block);
                set(x, y, archZ - 1, dist > 6.3 ? Blocks.TUFF_BRICKS : Blocks.WAXED_WEATHERED_CUT_COPPER);
            }
        }
        // Key beacon bulb verified by tests right above the return aperture.
        set(gate.getX(), gate.getY() + 8, archZ, litBulb);
        set(gate.getX() - 1, gate.getY() + 8, archZ, Blocks.SEA_LANTERN);
        set(gate.getX() + 1, gate.getY() + 8, archZ, Blocks.SEA_LANTERN);

        // Twin cliffside harbor pufferfish lamps framing the view toward Crown Reef.
        for (int side = -1; side <= 1; side += 2) {
            int lx = 5 * side;
            set(lx, 146, -46, Blocks.WAXED_CUT_COPPER);
            set(lx, 147, -46, lampState);
            set(lx, 145, -46, Blocks.WAXED_CHISELED_COPPER);
            // Low balustrade along the front overlook edge.
            for (int bx = 3; bx <= 7; bx++) {
                set(side * bx, 146, -42, bx == 7 ? Blocks.WAXED_CHISELED_COPPER : Blocks.DIORITE_WALL);
            }
            // Foreground coral flower outcrops and ancient ruined columns.
            int px = side * 12;
            for (int y = 146; y <= 152 + (side > 0 ? 1 : 0); y++) {
                set(px, y, -45, y % 2 == 0 ? Blocks.WAXED_WEATHERED_CUT_COPPER : Blocks.PRISMARINE_BRICKS);
                set(px + side, Math.min(y, 149), -44, Blocks.CALCITE);
            }
            set(px + side, 147, -43, side < 0 ? Blocks.BUBBLE_CORAL_BLOCK : Blocks.FIRE_CORAL_BLOCK);
            set(px + side, 148, -43, Blocks.SEA_PICKLE.defaultBlockState().setValue(BlockStateProperties.PICKLES, 3));
            set(px + side * 2, 146, -45, side < 0 ? Blocks.HORN_CORAL_BLOCK : Blocks.BRAIN_CORAL_BLOCK);
            set(px + side * 2, 147, -45, Blocks.SMOOTH_QUARTZ_SLAB);

            // Sweeping grand staircases curving down from Y = 145 to the sea-level landing docks.
            for (int step = 0; step <= 17; step++) {
                int y = 145 - step;
                int sx = side * (9 + (step < 6 ? step : 6));
                int sz = -44 + (step < 6 ? 0 : step - 5);
                for (int w = -1; w <= 1; w++) {
                    int bx = step < 6 ? sx : sx + w;
                    int bz = step < 6 ? sz + w : sz;
                    set(bx, y, bz, Blocks.SMOOTH_QUARTZ);
                    for (int air = 1; air <= 4; air++) set(bx, y + air, bz, Blocks.AIR);
                    if (y > 128) set(bx, y - 1, bz, Blocks.CALCITE);
                    if (step % 3 == 0) {
                        for (int pillar = 124; pillar < y; pillar++) {
                            set(bx, pillar, bz, Blocks.PRISMARINE_BRICKS);
                        }
                    }
                }
                if (step % 4 == 0) {
                    int railX = step < 6 ? sx : sx + side * 2;
                    int railZ = step < 6 ? sz + 2 : sz;
                    set(railX, y, railZ, Blocks.WAXED_CUT_COPPER);
                    set(railX, y + 1, railZ, litBulb);
                }
            }

            // Sea-level wooden dock for kayaks and diving departures.
            for (int x = 11; x <= 18; x++) {
                for (int z = -34; z <= -28; z++) {
                    int dx = side * x;
                    set(dx, 128, z, Blocks.SPRUCE_PLANKS);
                    for (int air = 1; air <= 3; air++) set(dx, 128 + air, z, Blocks.AIR);
                    if ((x == 11 || x == 18) && (z == -34 || z == -28)) {
                        for (int py = 116; py <= 129; py++) set(dx, py, z, Blocks.SPRUCE_LOG);
                        set(dx, 130, z, Blocks.SEA_LANTERN);
                    }
                }
            }
        }
    }

    /// Places the original underwater guardian modules preserving every interior chamber and arcade.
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

    /// Builds the towering 60-block-radius oxidized bronze halo soaring 46 blocks above the bay.
    private void grandHalo() {
        int cx = PelagicShoal.HALO_CENTER_X;
        int cy = PelagicShoal.HALO_CENTER_Y;
        int cz = PelagicShoal.HALO_CENTER_Z;
        int radius = PelagicShoal.HALO_RADIUS;
        if (!clip.intersects(cx - radius - 3, cz - 3, cx + radius + 3, cz + 3)) return;
        var litBulb = Blocks.WAXED_COPPER_BULB.defaultBlockState().setValue(BlockStateProperties.LIT, true);

        int xMin = Math.max(clip.minX(), cx - radius - 2);
        int xMax = Math.min(clip.maxX(), cx + radius + 2);
        int zMin = Math.max(clip.minZ(), cz - 2);
        int zMax = Math.min(clip.maxZ(), cz + 2);
        for (int x = xMin; x <= xMax; x++) {
            int dx = x - cx;
            for (int y = 96; y <= cy + radius + 2; y++) {
                int dy = y - cy;
                double dist = Math.hypot(dx, dy);
                if (dist < radius - 2.6 || dist > radius + 1.8) continue;
                double angle = Math.toDegrees(Math.atan2(dy, dx));
                double spoke = Math.abs(Math.IEEEremainder(angle, 15.0));
                for (int z = zMin; z <= zMax; z++) {
                    int dz = abs(z - cz);
                    if (dz == 2 && (dist < radius - 1.5 || dist > radius + 0.7)) continue;
                    BlockState state;
                    if (dz == 0 && Math.abs(dist - radius) < 0.9 && spoke < 1.8) {
                        state = (Math.abs(Math.IEEEremainder(angle, 30.0)) < 1.8)
                                ? Blocks.SEA_LANTERN.defaultBlockState() : litBulb;
                    } else if (dist > radius + 0.4 || dist < radius - 1.6) {
                        state = ((x + y) & 1) == 0
                                ? Blocks.WAXED_OXIDIZED_CHISELED_COPPER.defaultBlockState()
                                : Blocks.TUFF_BRICKS.defaultBlockState();
                    } else if (dz == 0) {
                        state = Blocks.WAXED_CUT_COPPER.defaultBlockState();
                    } else {
                        state = Blocks.WAXED_WEATHERED_CUT_COPPER.defaultBlockState();
                    }
                    set(x, y, z, state);
                }
            }
        }
        // Guarantee the apex crown beacon reads cleanly at (8, 174, 45).
        set(cx, cy + radius, cz, Blocks.SEA_LANTERN);
    }

    /// Raises five dramatic stepped jade-and-calcite crown peaks with copper bands and bay-facing waterfalls.
    private void grandCrowns() {
        int cz = site.z() + 21;
        var stream = Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 8);
        var litBulb = Blocks.WAXED_COPPER_BULB.defaultBlockState().setValue(BlockStateProperties.LIT, true);
        for (int i = -2; i <= 2; i++) {
            int cx = site.x() + i * 10;
            int peak = 164 - abs(i) * 8;
            int baseRadius = i == 0 ? 6 : abs(i) == 1 ? 5 : 4;
            if (!clip.intersects(cx - baseRadius - 1, cz - baseRadius - 2, cx + baseRadius + 1, cz + baseRadius + 1)) {
                continue;
            }
            for (int y = 124; y <= peak; y++) {
                double t = (double) (y - 124) / (peak - 124);
                double r = Math.max(0.6, baseRadius * (1.0 - t * 0.88));
                int span = Mth.ceil(r);
                boolean collar = y == 140 || y == 152 || y == 134;
                for (int dx = -span; dx <= span; dx++) {
                    for (int dz = -span; dz <= span; dz++) {
                        double d = Math.hypot(dx, dz);
                        if (d > r) continue;
                        BlockState state;
                        if (y == peak) {
                            state = Blocks.CALCITE.defaultBlockState();
                        } else if (y >= peak - 4) {
                            state = (dx == 0 && dz == 0 && y == peak - 2)
                                    ? Blocks.SEA_LANTERN.defaultBlockState() : Blocks.CALCITE.defaultBlockState();
                        } else if (collar && d >= r - 1.1) {
                            state = (abs(dx) + abs(dz)) % 2 == 0
                                    ? Blocks.WAXED_CUT_COPPER.defaultBlockState() : litBulb;
                        } else {
                            state = (y + dx + dz) % 4 == 0 ? Blocks.PRISMARINE.defaultBlockState()
                                    : y % 5 == 0 ? Blocks.MOSSY_COBBLESTONE.defaultBlockState()
                                    : Blocks.DARK_PRISMARINE.defaultBlockState();
                        }
                        set(cx + dx, y, cz + dz, state);
                    }
                }
            }
            set(cx, peak + 1, cz, Blocks.AIR);
            // Slender silver waterfall spilling down the front of the central three spires.
            if (abs(i) <= 1) {
                int fallZ = cz - baseRadius + 1;
                int topY = peak - 10;
                for (int y = topY; y >= PelagicShoal.SEA_LEVEL; y--) {
                    set(cx, y, fallZ, stream);
                }
            }
        }
    }

    /// Sculpts shallow glowing ice-blue eyes visible from the arrival cliff looking down through clear water.
    private void grandEyes() {
        int z = site.z() + 10;
        var glass = Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState();
        for (int side = -1; side <= 1; side += 2) {
            int centerX = site.x() + side * 12;
            if (!clip.intersects(centerX - 5, z - 2, centerX + 5, z + 3)) continue;
            for (int dx = -3; dx <= 3; dx++) {
                int tilt = (dx * side) / 2;
                int eyeY = 117 + tilt;
                set(centerX + dx, eyeY, z, glass);
                set(centerX + dx, eyeY, z + 1, abs(dx) <= 1 ? Blocks.SEA_LANTERN : Blocks.DIAMOND_BLOCK);
                set(centerX + dx, eyeY + 1, z, glass);
                set(centerX + dx, eyeY + 1, z + 1, Blocks.SEA_LANTERN);
                // Emerald brow ridge rising to Y = 124 just beneath the surface.
                int browY = Math.min(124, eyeY + 3);
                for (int by = eyeY + 2; by <= browY; by++) {
                    set(centerX + dx, by, z, Blocks.PRISMARINE_BRICKS);
                    set(centerX + dx, by, z + 1, Blocks.DARK_PRISMARINE);
                }
            }
        }
    }

    /// Raises a permanent 3x3 glowing soul-sand bubble vortex in the basin flanking the Crown Reef.
    private void bubblePlume() {
        int cx = PelagicShoal.PLUME_X;
        int cz = PelagicShoal.PLUME_Z;
        if (!clip.intersects(cx - 3, cz - 3, cx + 3, cz + 3)) return;
        var random = level.getLevel().getChunkSource().randomState();
        int bed = ShoalTerrain.floor(random, cx, cz);
        int base = Math.min(108, bed + 2);
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                int r = dx * dx + dz * dz;
                if (r > 10) continue;
                int x = cx + dx, z = cz + dz;
                if (abs(dx) <= 1 && abs(dz) <= 1) {
                    set(x, base - 1, z, Blocks.DARK_PRISMARINE);
                    set(x, base, z, Blocks.SOUL_SAND);
                    if (clip.isInside(x, base + 1, z)) {
                        BubbleColumnBlock.updateColumn(level, new BlockPos(x, base + 1, z), Blocks.SOUL_SAND.defaultBlockState());
                    }
                } else if (r >= 5 && r <= 9) {
                    set(x, base, z, (dx + dz) % 2 == 0 ? Blocks.SEA_LANTERN : Blocks.WAXED_OXIDIZED_CHISELED_COPPER);
                }
            }
        }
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
