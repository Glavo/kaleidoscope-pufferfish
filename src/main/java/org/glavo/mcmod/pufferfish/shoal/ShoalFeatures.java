// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.animal.AbstractFish;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.RandomState;
import net.neoforged.neoforge.event.EventHooks;
import org.glavo.mcmod.pufferfish.AncientPrismarineBlockEntity;
import org.glavo.mcmod.pufferfish.PufferfishBlocks;
import org.glavo.mcmod.pufferfish.PufferfishColors;
import org.glavo.mcmod.pufferfish.worldgen.MarineStructureTemplate;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Seeds submerged scenery independently of the order in which neighboring chunks generate.
@NotNullByDefault
public final class ShoalFeatures {
    /// The local generation region.
    private final WorldGenLevel level;
    /// Only columns in this chunk may be inspected or changed.
    private final ChunkPos chunk;
    /// The same terrain sampler used to fill the ocean floor.
    private final RandomState terrain;
    /// Stream for small, single-chunk features.
    private final RandomSource random;

    /// Binds a decoration pass to one chunk and its world seed.
    private ShoalFeatures(WorldGenLevel level, ChunkPos chunk) {
        this.level = level;
        this.chunk = chunk;
        this.terrain = level.getLevel().getChunkSource().randomState();
        this.random = RandomSource.create(level.getSeed() ^ Mth.getSeed(chunk.x, 1, chunk.z));
    }

    /// Places landmarks first so plants cannot obstruct relics, vents or arches.
    public static void decorate(WorldGenLevel level, ChunkPos chunk) {
        var features = new ShoalFeatures(level, chunk);
        @Nullable var vault = vault(features.terrain, level.getSeed(), chunk);
        @Nullable var shelter = vault == null ? shelter(features.terrain, level.getSeed(), chunk) : null;
        @Nullable var relic = vault == null && shelter == null ? OuterSeaRelic.locate(features.terrain, level.getSeed(), chunk) : null;
        @Nullable BlockPos landmark = relic == null ? shelter : relic.center();
        if (relic != null) relic.build(level, features.terrain);
        else if (vault != null) features.assemblage(vault);
        else if (shelter != null) features.pavilion(shelter);
        else {
            landmark = wreck(features.terrain, level.getSeed(), chunk);
            if (landmark != null) features.placeWreck(landmark);
        }
        new ShoalEcology(level, chunk, features.terrain, features.random).decorate(landmark, vault != null);
        features.arrivalSchools();
    }

    /// Large migratory schools of golden pufferfish and tropical fish curve from the pier toward the guardian's gills.
    private void arrivalSchools() {
        boolean flankWest = chunk.x == -1 && (chunk.z == -2 || chunk.z == -1 || chunk.z == 0);
        boolean flankEast = chunk.x == 0 && (chunk.z == -2 || chunk.z == -1 || chunk.z == 0) || (chunk.x == 1 && chunk.z == 0);
        if (!flankWest && !flankEast) return;
        int x = chunk.getMiddleBlockX();
        int z = chunk.getMiddleBlockZ();
        int y = chunk.z == -2 ? 123 : chunk.z == -1 ? 121 : 119;
        boolean tropical = chunk.z == -2;
        school(level, new BlockPos(x, y, z), tropical, true);
    }

    /// Keeps only the arrival schools persistent; outer reefs use ordinary ambient populations.
    static void school(WorldGenLevel level, BlockPos center, boolean tropical, boolean persistent) {
        int x = center.getX();
        @Nullable SpawnGroupData group = null;
        int size = persistent ? (tropical ? 4 : 3) : (tropical ? 4 : 3);
        for (int i = 0; i < size; i++) {
            var pos = center.offset(i - 1, -i % 2, (i % 2) * 2);
            if (!level.getBlockState(pos).is(Blocks.WATER)) continue;
            @Nullable AbstractFish fish = tropical ? EntityType.TROPICAL_FISH.create(level.getLevel())
                    : EntityType.PUFFERFISH.create(level.getLevel());
            if (fish == null) continue;
            fish.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
            group = EventHooks.finalizeMobSpawn(fish, level, level.getCurrentDifficultyAt(pos), MobSpawnType.STRUCTURE, group);
            if (fish.isSpawnCancelled()) continue;
            if (fish instanceof Pufferfish puffer) {
                PufferfishColors.set(puffer, persistent ? switch (Math.floorMod(x + i, 3)) {
                    case 0 -> DyeColor.YELLOW;
                    case 1 -> DyeColor.ORANGE;
                    default -> x < 0 ? DyeColor.PINK : DyeColor.CYAN;
                } : switch (i) {
                    case 0 -> x < 0 ? DyeColor.ORANGE : DyeColor.CYAN;
                    case 1 -> x < 0 ? DyeColor.PINK : DyeColor.LIGHT_BLUE;
                    default -> x < 0 ? DyeColor.YELLOW : DyeColor.LIME;
                });
            }
            if (persistent) fish.setPersistenceRequired();
            level.addFreshEntityWithPassengers(fish);
        }
    }

    /// Two adjacent chunks agree on this center even across the negative coordinate axes.
    private static int cellCenter(int coordinate) {
        return Math.floorDiv(coordinate + 1, 2) * 32;
    }

    /// Leaves the entire access shaft and its submerged approach unmodified.
    static boolean inLift(int x, int z) {
        var site = ShoalTerrain.site(x, z);
        return Math.abs(x - site.poolX()) <= 5 && Math.abs(z - site.poolZ()) <= 5;
    }

    /// Rejects steep sites and protects nearby navigation routes before placing any timber.
    private static @Nullable BlockPos woodSite(RandomState terrain, ChunkPos chunk) {
        int x = chunk.getMiddleBlockX(), z = chunk.getMiddleBlockZ();
        if (!ShoalTerrain.region(terrain, x, z).equals("emerald_kelp_forest")) return null;
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int px = x - 7; px <= x + 7; px++) for (int pz = z - 7; pz <= z + 7; pz++) {
            if (ShoalTerrain.reserved(px, pz) || inLift(px, pz)) return null;
            int bed = ShoalTerrain.floor(terrain, px, pz);
            low = Math.min(low, bed);
            high = Math.max(high, bed);
            if (high > 112 || high - low > 14) return null;
        }
        return new BlockPos(x, high, z);
    }

    /// Selects one or two neighboring pavilions, each with space for an open approach below the floor.
    static @Nullable BlockPos shelter(RandomState terrain, long seed, ChunkPos chunk) {
        var plan = RandomSource.create(seed ^ Mth.getSeed(cellCenter(chunk.x), 3, cellCenter(chunk.z)));
        if (plan.nextInt(4) != 0) return null;
        int first = plan.nextInt(4);
        int slot = (chunk.x & 1) | (chunk.z & 1) << 1;
        if (slot != first && slot != (first ^ plan.nextInt(3))) return null;
        @Nullable var bed = woodSite(terrain, chunk);
        return bed == null ? null : bed.above(4);
    }

    /// The bases continue down to the sea floor while all four sides remain open beneath the dry room.
    private void pavilion(BlockPos air) {
        var rotation = Rotation.getRandom(random);
        MarineStructureTemplate.place(level, random.nextBoolean() ? "shoal/kelp_pavilion_intact" : "shoal/kelp_pavilion_ruined",
                air.offset(new BlockPos(-6, -3, -6).rotate(rotation)), rotation, MarineStructureTemplate.clip(level, chunk));
        for (int dx = -3; dx <= 3; dx += 6) for (int dz = -3; dz <= 3; dz += 6) {
            var pos = air.offset(dx, 0, dz);
            int bed = ShoalTerrain.floor(terrain, pos.getX(), pos.getZ());
            for (int y = bed + 1; y < pos.getY() - 3; y++) {
                var block = y <= bed + 2 ? Blocks.MOSSY_STONE_BRICKS : Blocks.STRIPPED_SPRUCE_LOG;
                level.setBlock(pos.atY(y), block.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    /// The wreck's location is independent of shape variation in other decorations.
    static @Nullable BlockPos wreck(RandomState terrain, long seed, ChunkPos chunk) {
        var plan = RandomSource.create(seed ^ Mth.getSeed(chunk.x, 5, chunk.z));
        return plan.nextInt(12) == 0 ? woodSite(terrain, chunk) : null;
    }

    /// Buries the keel in a low mound without obscuring the supply barrel.
    private void placeWreck(BlockPos pos) {
        var rotation = Rotation.getRandom(random);
        for (int x = -6; x <= 6; x++) for (int z = -2; z <= 2; z++) {
            var point = pos.offset(new BlockPos(x, 0, z).rotate(rotation));
            int bed = ShoalTerrain.floor(terrain, point.getX(), point.getZ());
            for (int y = bed + 1; y < pos.getY() - Math.abs(z); y++) {
                level.setBlock(point.atY(y), Blocks.CLAY.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        MarineStructureTemplate.place(level, "shoal/kelp_wreck_small", pos.offset(new BlockPos(-7, -2, -5).rotate(rotation)),
                rotation, MarineStructureTemplate.clip(level, chunk));
    }

    /// A composite whale fall or colonnade shared by a two-by-two group of chunks.
    @NotNullByDefault
    record Vault(BlockPos center, Rotation rotation, boolean bone, long lootSeed) {
        /// Rotates all pieces around their common central axis.
        BlockPos at(int dx, int dy, int dz) {
            return center.offset(new BlockPos(dx, dy, dz).rotate(rotation));
        }
    }

    /// Picks components without reading adjacent chunks or allowing a piece into a protected area.
    static @Nullable Vault vault(RandomState terrain, long seed, ChunkPos chunk) {
        int cx = cellCenter(chunk.x), cz = cellCenter(chunk.z);
        var shape = RandomSource.create(seed ^ Mth.getSeed(cx, 2, cz));
        int x = cx + shape.nextInt(3) - 1, z = cz + shape.nextInt(3) - 1;
        if (ShoalTerrain.reserved(x, z)) return null;
        String region = ShoalTerrain.region(terrain, x, z);
        boolean bone = region.equals("ossuary");
        if (!bone && !region.equals("crushing_abyss") || shape.nextInt(bone ? 2 : 3) != 0) return null;
        int bed = ShoalTerrain.floor(terrain, x, z);
        if (bed > 96) return null;
        for (int dx = -14; dx <= 14; dx++) for (int dz = -14; dz <= 14; dz++) {
            if (ShoalTerrain.reserved(x + dx, z + dz) || inLift(x + dx, z + dz)) return null;
        }
        var rotation = Rotation.getRandom(shape);
        long lootSeed = bone && shape.nextInt(3) == 0 ? shape.nextLong() : 0;
        return new Vault(new BlockPos(x, bed, z), rotation, bone, lootSeed);
    }

    /// Anchors the pieces in sediment; a single graded strip keeps the spine and brush site exposed.
    private void assemblage(Vault vault) {
        var clip = MarineStructureTemplate.clip(level, chunk);
        for (int x = -13; x <= 13; x++) for (int z = -9; z <= 9; z++) {
            var floor = vault.at(x, 0, z);
            if (!clip.isInside(floor)) continue;
            int old = ShoalTerrain.floor(terrain, floor.getX(), floor.getZ());
            int edge = Math.min(14 - Math.abs(x), 10 - Math.abs(z));
            double blend = Math.min(1, edge / 4.0);
            int y = (int) Math.round(Mth.lerp(blend, old, floor.getY()));
            var rock = vault.bone ? Blocks.TUFF : Blocks.DEEPSLATE;
            for (int i = old + 1; i <= y; i++) level.setBlock(floor.atY(i), rock.defaultBlockState(), Block.UPDATE_CLIENTS);
            if (vault.bone && old < 128) {
                level.setBlock(floor.atY(y), Blocks.GRAVEL.defaultBlockState(), Block.UPDATE_CLIENTS);
                for (int i = y + 1; i <= old; i++) level.setBlock(floor.atY(i), Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        if (!vault.bone) {
            MarineStructureTemplate.place(level, "shoal/abyss_pillar_standing", vault.at(-11, -2, -6), vault.rotation, clip);
            MarineStructureTemplate.place(level, "shoal/abyss_pillar_fallen", vault.at(1, -2, -6), vault.rotation, clip);
            return;
        }
        MarineStructureTemplate.place(level, "shoal/ossuary_tail", vault.at(-13, -2, -7), vault.rotation, clip);
        MarineStructureTemplate.place(level, "shoal/ossuary_ribcage", vault.at(-6, -2, -10), vault.rotation, clip);
        MarineStructureTemplate.place(level, "shoal/ossuary_skull", vault.at(7, -2, -7), vault.rotation, clip);
        var vent = vault.at(-2, 0, 2);
        if (clip.isInside(vent)) {
            level.setBlock(vent, Blocks.SOUL_SAND.defaultBlockState(), Block.UPDATE_CLIENTS);
            BubbleColumnBlock.updateColumn(level, vent.above(), Blocks.SOUL_SAND.defaultBlockState());
        }
        var find = vault.center.above();
        if (vault.lootSeed != 0 && clip.isInside(find)) {
            level.setBlock(find, PufferfishBlocks.SUSPICIOUS_ANCIENT_PRISMARINE.get().defaultBlockState(), Block.UPDATE_CLIENTS);
            if (level.getBlockEntity(find) instanceof AncientPrismarineBlockEntity relic) {
                relic.setLootTable(AncientPrismarineBlockEntity.LOOT_TABLE, vault.lootSeed);
            }
        }
    }
}
