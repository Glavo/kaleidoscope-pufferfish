// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.RandomState;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import static java.lang.Math.abs;
import static java.lang.Math.max;
import static java.lang.Math.min;
import static net.minecraft.world.level.block.Blocks.*;

/// Groups living reefs, gardens and geothermal stacks around the sampled seafloor.
@NotNullByDefault
record ShoalEcology(WorldGenLevel level, ChunkPos chunk, RandomState terrain, RandomSource random) {
    /// Independent placement rolls keep tree and vent sites stable when decorations change.
    static boolean grove(long seed, ChunkPos chunk) {
        return RandomSource.create(seed ^ Mth.getSeed(chunk.x, 6, chunk.z)).nextInt(3) != 0;
    }

    /// A quarter of volcanic colonies are active smokers rather than basalt steps.
    static boolean activeVents(long seed, ChunkPos chunk) {
        return RandomSource.create(seed ^ Mth.getSeed(chunk.x, 7, chunk.z)).nextInt(4) == 0;
    }

    /// A quiet path is kept around every ruin and along each ascent shaft.
    void decorate(@Nullable BlockPos landmark, boolean vault) {
        int cx = chunk.getMiddleBlockX(), cz = chunk.getMiddleBlockZ();
        if (landmark == null && !vault && clear(cx, cz)) {
            var base = floor(cx, cz);
            switch (ShoalTerrain.region(terrain, cx, cz)) {
                case ShoalBiomes.LUMINOUS_SHOALS -> {
                    if (base.getY() <= 116 && grove(level.getSeed(), chunk)) coralTree(base);
                    else if (base.getY() >= 110 && random.nextInt(3) == 0) reef(base);
                }
                case ShoalBiomes.OBSIDIAN_VENTS -> {
                    if (activeVents(level.getSeed(), chunk)) chimneys(base);
                    else pillars(base);
                }
                case ShoalBiomes.MIRROR_SEA -> {
                    if (random.nextInt(8) == 0) salt(base);
                }
            }
        }

        var pool = ShoalTerrain.site(cx, cz);
        boolean sky = Math.hypot(cx - pool.poolX(), cz - pool.poolZ()) < 47;
        var patches = terrain.getOrCreateNoise(Noises.SURFACE_SECONDARY);
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) {
            for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
                if (ShoalFeatures.inLift(x, z)) continue;
                if (sky && pool.nearPool(x, z) && random.nextInt(16) == 0) garden(x, z);
                if (landmark != null || ShoalTerrain.reserved(x, z)) continue;
                double noise = patches.getValue(x * 1.8, 37, z * 1.8);
                if (random.nextDouble() > Mth.clamp(0.32 + noise * 0.65, 0.04, 0.8)) continue;
                var pos = floor(x, z);
                if (!level.getBlockState(pos).is(WATER) || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) continue;
                String region = ShoalTerrain.region(terrain, x, z);
                if (vault && !region.equals(ShoalBiomes.OSSUARY) && !region.equals(ShoalBiomes.CRUSHING_ABYSS)) continue;
                switch (region) {
                    case ShoalBiomes.LUMINOUS_SHOALS -> gardenFloor(pos, noise);
                    case ShoalBiomes.EMERALD_KELP_FOREST -> kelp(pos, noise);
                    case ShoalBiomes.MIRROR_SEA -> {
                        if (random.nextInt(8) == 0 && pos.getY() <= 125) crystal(pos, random.nextInt(3));
                    }
                    case ShoalBiomes.OBSIDIAN_VENTS -> volcanic(pos, noise);
                    case ShoalBiomes.OSSUARY -> graveyard(pos);
                    case ShoalBiomes.CRUSHING_ABYSS -> {
                        if (noise > 0.2 && random.nextBoolean()) place(pos, TidalBlocks.coral());
                        else if (random.nextInt(5) == 0) debris(pos, false);
                        else wall(pos, GLOW_LICHEN);
                    }
                    case ShoalBiomes.SILENT_TRENCH -> {
                        if (random.nextInt(10) == 0) place(pos, random.nextBoolean() ? BLACKSTONE : TUFF_SLAB);
                        else wall(pos, noise > 0 ? SCULK_VEIN : GLOW_LICHEN);
                    }
                }
            }
        }
    }

    /// The outermost samples include branch tips, coral fans and loose peripheral rubble.
    static boolean clear(int cx, int cz) {
        for (int x = cx - 7; x <= cx + 7; x++) for (int z = cz - 7; z <= cz + 7; z++) {
            if (ShoalTerrain.reserved(x, z) || ShoalFeatures.inLift(x, z)) return false;
        }
        return true;
    }

    /// All placement and support reads stay within the current chunk.
    private boolean local(BlockPos pos) {
        return (pos.getX() >> 4) == chunk.x && (pos.getZ() >> 4) == chunk.z;
    }

    /// First water block above the unadorned floor.
    private BlockPos floor(int x, int z) {
        return new BlockPos(x, ShoalTerrain.floor(terrain, x, z) + 1, z);
    }

    /// Waterlog partial blocks without overwriting other features or updating the next chunk.
    private boolean place(BlockPos pos, BlockState state) {
        if (!local(pos) || !level.getBlockState(pos).is(WATER)) return false;
        if (state.hasProperty(BlockStateProperties.WATERLOGGED)) state = state.setValue(BlockStateProperties.WATERLOGGED, true);
        if (!level.setBlock(pos, state, Block.UPDATE_CLIENTS)) return false;
        if (state.is(TidalBlocks.TIDE_FAN_CORAL.get())) level.scheduleTick(pos, state.getBlock(), 1);
        return true;
    }

    /// Uses a block's natural orientation for submerged decorations.
    private boolean place(BlockPos pos, Block block) {
        return place(pos, block.defaultBlockState());
    }

    /// A living colony keeps the same color for its skeleton and side fans.
    private void coralTree(BlockPos base) {
        int height = min(126 - base.getY(), 10 + random.nextInt(9));
        int color = random.nextInt(5);
        Block skeleton = switch (color) {
            case 0 -> HORN_CORAL_BLOCK;
            case 1 -> FIRE_CORAL_BLOCK;
            case 2 -> TUBE_CORAL_BLOCK;
            case 3 -> BRAIN_CORAL_BLOCK;
            default -> BUBBLE_CORAL_BLOCK;
        };
        Block fan = switch (color) {
            case 0 -> HORN_CORAL_WALL_FAN;
            case 1 -> FIRE_CORAL_WALL_FAN;
            case 2 -> TUBE_CORAL_WALL_FAN;
            case 3 -> BRAIN_CORAL_WALL_FAN;
            default -> BUBBLE_CORAL_WALL_FAN;
        };
        for (int h = 0; h <= height; h++) {
            var stem = base.above(h);
            place(stem, skeleton);
            if (h < height / 3) for (var dir : Direction.Plane.HORIZONTAL) place(stem.relative(dir), skeleton);
        }
        place(base.above(height + 1), TidalBlocks.coral());
        double angle = random.nextDouble() * Math.PI * 2;
        int count = 3 + random.nextInt(3);
        for (int branch = 0; branch < count; branch++) {
            angle += 2.4;
            int start = height / 4 + branch * height / (count * 2);
            var stem = base.above(start);
            int length = 4 + random.nextInt(3);
            for (int i = 1; i <= length; i++) {
                int y = start + (i * i + length - 1) / length;
                var tip = base.offset((int) Math.round(Math.cos(angle) * i), min(height, y), (int) Math.round(Math.sin(angle) * i));
                // Bridge both horizontal axes before rising so no diagonal branch hangs loose.
                if (stem.getX() != tip.getX()) {
                    stem = stem.offset(tip.getX() - stem.getX(), 0, 0);
                    place(stem, skeleton);
                }
                stem = stem.offset(0, 0, tip.getZ() - stem.getZ());
                place(stem, skeleton);
                while (stem.getY() < tip.getY()) {
                    stem = stem.above();
                    place(stem, skeleton);
                }
                if (i > 1 && level.getBlockState(stem).is(skeleton)) for (var side : Direction.Plane.HORIZONTAL) {
                    if (random.nextInt(3) == 0) place(stem.relative(side), fan.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, side));
                }
            }
            if (level.getBlockState(stem).is(skeleton)) place(stem.above(), branch % 2 == 0 ? TidalBlocks.coral() : pickles());
        }
    }

    /// A broken crescent with a sheltered pool and a nearby school.
    private void reef(BlockPos center) {
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
            double radius = Math.hypot(x, z);
            if (radius < 3 || radius > 6 || z > 1 && abs(x) < 4) continue;
            var pos = floor(center.getX() + x, center.getZ() + z);
            int peak = 128 + random.nextInt(3) - (int) (2 * abs(radius - 4)) - max(0, z);
            for (int y = pos.getY(); y <= peak; y++) {
                var point = pos.atY(y);
                if (y >= 128 && level.isEmptyBlock(point)) {
                    level.setBlock(point, CALCITE.defaultBlockState(), Block.UPDATE_CLIENTS);
                } else place(point, y < peak - 2 ? SANDSTONE : y <= 126 && random.nextInt(6) == 0 ? WET_SPONGE : CALCITE);
            }
        }
        ShoalFeatures.school(level, center.atY(125), random.nextBoolean(), false);
    }

    /// Density bands interleave open sand, sea grass and brightly colored patches.
    private void gardenFloor(BlockPos pos, double noise) {
        int choice = random.nextInt(12);
        if (choice < 4) grass(pos);
        else if (choice < 6) place(pos, pickles());
        else if (choice == 6) place(pos, TidalBlocks.coral());
        else place(pos, switch (choice) {
            case 7 -> noise > 0 ? FIRE_CORAL : FIRE_CORAL_FAN;
            case 8 -> noise > 0 ? TUBE_CORAL_FAN : TUBE_CORAL;
            case 9 -> noise > 0 ? HORN_CORAL : HORN_CORAL_FAN;
            case 10 -> noise > 0 ? BUBBLE_CORAL_FAN : BUBBLE_CORAL;
            default -> noise > 0 ? BRAIN_CORAL : BRAIN_CORAL_FAN;
        });
    }

    /// Varies both the height and light output of the garden.
    private BlockState pickles() {
        return SEA_PICKLE.defaultBlockState().setValue(BlockStateProperties.PICKLES, 1 + random.nextInt(4));
    }

    /// Avoids single halves in tidal pools and below overhanging debris.
    private void grass(BlockPos pos) {
        if (random.nextInt(3) == 0 && level.getBlockState(pos.above()).is(WATER)) {
            if (place(pos, TALL_SEAGRASS)) place(pos.above(), TALL_SEAGRASS.defaultBlockState()
                    .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
        } else place(pos, SEAGRASS);
    }

    /// A seed-jittered aperture within each forest cell keeps the clearing continuous across chunks.
    private void kelp(BlockPos pos, double noise) {
        int x = pos.getX(), z = pos.getZ();
        long seed = Mth.getSeed(Math.floorDiv(x, 40), 9, Math.floorDiv(z, 40)) ^ level.getSeed();
        int dx = Math.floorMod(x, 40) - 11 - Math.floorMod(seed, 18);
        int dz = Math.floorMod(z, 40) - 11 - Math.floorMod(seed >> 12, 18);
        int radius = 6 + Math.floorMod(seed >> 24, 5);
        if (dx * dx + dz * dz <= radius * radius || random.nextInt(4) == 0) {
            switch (random.nextInt(9)) {
                case 0 -> place(pos, pickles());
                case 1 -> place(pos, MOSSY_COBBLESTONE);
                case 2 -> place(pos, MOSSY_COBBLESTONE_SLAB);
                default -> grass(pos);
            }
            return;
        }
        int top = noise > -0.1 ? 124 + random.nextInt(3) : min(124, pos.getY() + 5 + random.nextInt(14));
        while (pos.getY() < top && level.getBlockState(pos.above()).is(WATER)) {
            if (!place(pos, KELP_PLANT)) return;
            pos = pos.above();
        }
        place(pos, KELP.defaultBlockState().setValue(BlockStateProperties.AGE_25, 21 + random.nextInt(5)));
    }

    /// Salt crusts taper into the shallows instead of resting on a glass floor.
    private void salt(BlockPos center) {
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            if (dx * dx + dz * dz > 5) continue;
            var pos = floor(center.getX() + dx, center.getZ() + dz);
            if (pos.getY() < 122) continue;
            int peak = 128 - abs(dx) - abs(dz) + random.nextInt(2);
            for (int y = pos.getY(); y <= peak; y++) {
                var point = pos.atY(y);
                if (y >= 128 && level.isEmptyBlock(point)) {
                    level.setBlock(point, SMOOTH_QUARTZ.defaultBlockState(), Block.UPDATE_CLIENTS);
                } else place(point, CALCITE);
            }
        }
    }

    /// Each bud rests on calcite or a thicker amethyst stem.
    private void crystal(BlockPos pos, int height) {
        if (!place(pos, CALCITE)) return;
        for (int i = 1; i <= height; i++) {
            if (!place(pos.above(i), i == 1 && height > 3 ? SEA_LANTERN : AMETHYST_BLOCK)) return;
        }
        place(pos.above(height + 1), switch (random.nextInt(5)) {
            case 0 -> SMALL_AMETHYST_BUD;
            case 1 -> MEDIUM_AMETHYST_BUD;
            case 2 -> LARGE_AMETHYST_BUD;
            default -> AMETHYST_CLUSTER;
        });
    }

    /// A cluster of neighboring hexagonal columns follows an offset lattice.
    private void pillars(BlockPos center) {
        for (int row = -1; row <= 1; row++) for (int column = -1; column <= 1; column++) {
            if (row != 0 && column == 1) continue;
            int cx = center.getX() + 4 * column + 2 * abs(row);
            int cz = center.getZ() + 4 * row;
            int height = 4 + random.nextInt(11);
            int top = min(126, ShoalTerrain.floor(terrain, cx, cz) + height);
            Block stone = switch (random.nextInt(3)) {
                case 0 -> POLISHED_BASALT;
                case 1 -> BLACKSTONE;
                default -> BASALT;
            };
            for (int x = -2; x <= 1; x++) for (int z = -2; z <= 1; z++) {
                if (abs(2 * x + 1) + abs(2 * z + 1) > 4) continue;
                var pos = floor(cx + x, cz + z);
                for (int y = pos.getY(); y <= top; y++) {
                    Block block = y == top - 2 && x == -2 ? MAGMA_BLOCK
                            : random.nextInt(100) == 0 ? CRYING_OBSIDIAN : stone;
                    place(pos.atY(y), block);
                }
            }
        }
    }

    /// A tall smoker with two or three smaller outlets around it.
    private void chimneys(BlockPos center) {
        smoker(center, 10 + random.nextInt(9), true);
        double angle = random.nextDouble() * Math.PI;
        int mouths = 2 + random.nextInt(2);
        for (int i = 0; i < mouths; i++) {
            angle += Math.PI * 2 / mouths;
            var pos = floor(center.getX() + (int) Math.round(Math.cos(angle) * 5),
                    center.getZ() + (int) Math.round(Math.sin(angle) * 5));
            smoker(pos, 4 + random.nextInt(5), false);
        }
    }

    /// Tapers the body into a waterlogged iron rim, leaving one clear, venting axial shaft.
    private void smoker(BlockPos center, int height, boolean main) {
        int top = min(125, center.getY() + height - 1);
        int width = main ? 3 : 2;
        for (int x = -width; x <= width; x++) for (int z = -width; z <= width; z++) {
            int r = x * x + z * z;
            if (r > width * width) continue;
            var start = floor(center.getX() + x, center.getZ() + z);
            int tip = r <= 1 ? top : top - height * (r + 1) / (width * width + 2);
            for (int y = start.getY(); y <= tip; y++) {
                var stone = r == 0 && y == top ? SOUL_SAND : r > 1 && y == start.getY() ? MAGMA_BLOCK
                        : r <= 1 ? OBSIDIAN : random.nextBoolean() ? BASALT : BLACKSTONE;
                place(start.atY(y), stone);
            }
            if (r == 1 && tip >= start.getY()) place(start.atY(top + 1), main ? BLACKSTONE_WALL : IRON_BARS);
        }
        var source = center.atY(top);
        if (level.getBlockState(source).is(SOUL_SAND)) BubbleColumnBlock.updateColumn(level, source.above(), SOUL_SAND.defaultBlockState());
    }

    /// Fragments of volcanic rock flank the warm glowing seams.
    private void volcanic(BlockPos pos, double noise) {
        if (abs(noise) < 0.06) place(pos, MAGMA_BLOCK);
        else if (random.nextInt(220) == 0) place(pos, GILDED_BLACKSTONE);
        else if (random.nextInt(3) == 0) place(pos, random.nextBoolean() ? BLACKSTONE_SLAB : RED_NETHER_BRICK_SLAB);
    }

    /// Tiny vents and cold pickle lights emerge between low dead coral thickets.
    private void graveyard(BlockPos pos) {
        switch (random.nextInt(40)) {
            case 0 -> {
                if (place(pos, SOUL_SAND)) BubbleColumnBlock.updateColumn(level, pos.above(), SOUL_SAND.defaultBlockState());
            }
            case 1, 2 -> place(pos, pickles());
            case 3, 4, 5 -> debris(pos, true);
            default -> place(pos, switch (random.nextInt(4)) {
                case 0 -> DEAD_BRAIN_CORAL;
                case 1 -> DEAD_TUBE_CORAL;
                case 2 -> DEAD_BRAIN_CORAL_FAN;
                default -> DEAD_TUBE_CORAL_FAN;
            });
        }
    }

    /// A broken segment with a smaller end aligned on the terrain.
    private void debris(BlockPos pos, boolean fossil) {
        var axis = random.nextBoolean() ? Direction.EAST : Direction.SOUTH;
        if (fossil) place(pos, BONE_BLOCK.defaultBlockState().setValue(BlockStateProperties.AXIS, axis.getAxis()));
        else place(pos, random.nextBoolean() ? PRISMARINE_BRICKS : DARK_PRISMARINE);
        var end = pos.relative(axis);
        if (local(end) && level.getBlockState(end.below()).isFaceSturdy(level, end.below(), Direction.UP)) {
            place(end, fossil ? QUARTZ_SLAB : PRISMARINE_BRICK_SLAB);
        }
    }

    /// Clambers up real ledges, leaving small horizontal patches on level terrain.
    private void wall(BlockPos pos, Block covering) {
        for (var dir : Direction.Plane.HORIZONTAL) {
            if (!local(pos.relative(dir))) continue;
            for (int h = 0; h < 12; h++) {
                var cell = pos.above(h);
                var back = cell.relative(dir);
                if (!level.getBlockState(back).isFaceSturdy(level, back, dir.getOpposite())) break;
                if (!place(cell, covering.defaultBlockState().setValue(MultifaceBlock.getFaceProperty(dir), true))) return;
            }
            if (!level.getBlockState(pos).is(WATER)) return;
        }
        if (random.nextBoolean()) place(pos, covering.defaultBlockState().setValue(BlockStateProperties.DOWN, true));
    }

    /// Crystal bouquets emerge through the surface of the sky basin, away from its central lift.
    private void garden(int x, int z) {
        int surfaceY = SkyArchipelago.POOL_SURFACE;
        for (var side : Direction.Plane.HORIZONTAL) {
            var surface = new BlockPos(x, surfaceY, z).relative(side);
            if (!local(surface) || ShoalFeatures.inLift(surface.getX(), surface.getZ()) || !level.getBlockState(surface).is(WATER)) continue;
            var pos = surface;
            while (pos.getY() > surfaceY - 26 && level.getBlockState(pos.below()).is(WATER)) pos = pos.below();
            if (pos.getY() <= surfaceY - 26 || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) continue;
            int height = min(surfaceY - 1 - pos.getY(), 1 + random.nextInt(6));
            if (height < 0) continue;
            crystal(pos, height);
            if (height + pos.getY() == surfaceY - 1 && random.nextInt(4) == 0 && level.isEmptyBlock(surface.above())) {
                level.setBlock(surface, AMETHYST_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
                level.setBlock(surface.above(), END_ROD.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }
}
