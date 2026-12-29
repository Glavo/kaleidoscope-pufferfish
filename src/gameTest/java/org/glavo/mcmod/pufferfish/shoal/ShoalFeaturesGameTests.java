// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.RandomState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.AncientPrismarineBlockEntity;
import org.glavo.mcmod.pufferfish.PufferfishMobs;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/// Checks biome data and submerged landmarks generated with the active server seed.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class ShoalFeaturesGameTests {
    /// GameTest uses static entry points.
    private ShoalFeaturesGameTests() {}

    /// Each region must load a distinct water palette and its characteristic material fish.
    @GameTest(template = "empty")
    public static void shoalBiomesHaveDistinctSchools(GameTestHelper helper) {
        var biomes = helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        var colors = new HashSet<Integer>();
        @Unmodifiable Map<String, String> schools = Map.of(
                "luminous_shoals", "copper_pufferfish",
                "emerald_kelp_forest", "exposed_copper_pufferfish",
                "crushing_abyss", "heavy_pufferfish",
                "ossuary", "iron_pufferfish",
                "obsidian_vents", "sturdy_pufferfish",
                "mirror_sea", "diamond_pufferfish",
                "silent_trench", "netherite_pufferfish",
                "starlight_pelagia", "radiant_pufferfish");
        schools.forEach((name, fish) -> {
            var biome = biomes.getOrThrow(ResourceKey.create(Registries.BIOME, PufferfishPlease.id(name)));
            helper.assertTrue(colors.add(biome.getWaterColor()), "Duplicate water color in " + name);
            var entries = biome.getMobSettings().getMobs(MobCategory.WATER_AMBIENT);
            helper.assertTrue(entries.unwrap().stream().anyMatch(entry -> entry.type == PufferfishMobs.VARIANTS.get(fish).entity().get()),
                    "Missing " + fish + " in " + name);
        });
        helper.succeed();
    }

    /// Searches the outer sea for a landmark clear of biome transitions and competing features.
    private static OuterSeaRelic relic(RandomState terrain, long seed, boolean mirror) {
        String region = mirror ? "mirror_sea" : "silent_trench";
        for (int x = -96; x <= 96; x++) for (int z = -96; z <= -40; z++) {
            var chunk = new ChunkPos(x, z);
            @Nullable var plan = OuterSeaRelic.locate(terrain, seed, chunk);
            if (plan == null || plan.mirror() != mirror || ShoalFeatures.vault(terrain, seed, chunk) != null
                    || ShoalFeatures.shelter(terrain, seed, chunk) != null) continue;
            boolean clear = true;
            for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) {
                var pos = plan.center().offset(dx, 0, dz);
                if (!ShoalTerrain.region(terrain, pos.getX(), pos.getZ()).equals(region)) clear = false;
            }
            if (clear) return plan;
        }
        throw new AssertionError("Missing outer sea landmark in " + region);
    }

    /// A reflected crystal frame leaves a three-wide navigable channel across the actual waterline.
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void mirrorPrismHasBoatPassage(GameTestHelper helper) {
        var sea = Objects.requireNonNull(helper.getLevel().getServer().getLevel(PelagicShoal.LEVEL));
        var prism = relic(sea.getChunkSource().randomState(), sea.getSeed(), true);
        helper.assertTrue(sea.getBiome(prism.center()).is(PufferfishPlease.id("mirror_sea")), "Mirror in wrong biome");
        for (int side = -1; side <= 1; side++) for (int depth = -3; depth <= 3; depth++) {
            var pos = prism.frame(side, 0, depth);
            helper.assertTrue(sea.isWaterAt(pos.below()) && sea.isEmptyBlock(pos) && sea.isEmptyBlock(pos.above()),
                    "Blocked surface passage at " + pos);
        }
        for (int side = -6; side <= 6; side++) {
            int y = 6 - Math.abs(side);
            var above = sea.getBlockState(prism.frame(side, y, 0));
            var below = sea.getBlockState(prism.frame(side, -y - 1, 0));
            helper.assertTrue(above.is(below.getBlock()) && above.is(Math.abs(side) == 3 ? Blocks.SEA_LANTERN : Blocks.CALCITE),
                    "Asymmetric mirror frame at " + side);
        }
        helper.assertTrue(sea.getBlockState(prism.frame(0, -5, 0)).is(Blocks.AMETHYST_CLUSTER)
                && sea.isWaterAt(prism.frame(0, -5, 0)), "Missing submerged crystal");
        helper.succeed();
    }

    /// The bell has an accessible dry cache and a continuous escape current to the surface.
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void silentTrenchBellHasEscapeRoute(GameTestHelper helper) {
        var sea = Objects.requireNonNull(helper.getLevel().getServer().getLevel(PelagicShoal.LEVEL));
        var bell = relic(sea.getChunkSource().randomState(), sea.getSeed(), false);
        var center = bell.center();
        helper.assertTrue(sea.getBiome(center).is(PufferfishPlease.id("silent_trench")), "Bell in wrong biome");
        helper.assertTrue(sea.isWaterAt(center.below()) && sea.isEmptyBlock(center) && sea.isEmptyBlock(center.above())
                && sea.isEmptyBlock(bell.cache().south()), "Flooded or obstructed diving bell");
        helper.assertTrue(sea.getBlockEntity(bell.cache()) instanceof BarrelBlockEntity barrel
                && barrel.saveWithFullMetadata(sea.registryAccess()).getLong("LootTableSeed") == bell.lootSeed(),
                "Missing or unseeded trench cache");
        for (int side = 0; side < 6; side++) {
            helper.assertTrue(sea.isWaterAt(bell.frame(side, -1, 0)), "Blocked diving bell entrance");
        }
        for (int y = center.getY() - 1; y < 128; y++) {
            var state = sea.getBlockState(bell.frame(6, 0, 0).atY(y));
            helper.assertTrue(state.is(Blocks.BUBBLE_COLUMN) && !state.getValue(BlockStateProperties.DRAG), "Missing lift at " + y);
        }
        helper.succeed();
    }

    /// Samples possible streets without loading any rejected chunks.
    private static BlockPos shelter(RandomState terrain, long seed) {
        for (int x = -32; x <= 32; x++) for (int z = -32; z <= 32; z++) {
            var chunk = new ChunkPos(x, z);
            @Nullable var air = ShoalFeatures.shelter(terrain, seed, chunk);
            if (air != null && ShoalFeatures.vault(terrain, seed, chunk) == null) return air;
        }
        throw new AssertionError("No kelp hut in the seeded terrain sample");
    }

    /// The lower arcade admits swimmers from every direction; the entire stepped ceiling stays dry.
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void kelpHutHasAirAndOpenApproaches(GameTestHelper helper) {
        var sea = Objects.requireNonNull(helper.getLevel().getServer().getLevel(PelagicShoal.LEVEL));
        var air = shelter(sea.getChunkSource().randomState(), sea.getSeed());
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
            int radius = Math.max(Math.abs(x), Math.abs(z));
            var pos = air.offset(x, 0, z);
            helper.assertTrue(!ShoalTerrain.reserved(pos.getX(), pos.getZ()), "Hut overlaps a return hall");
            if (x == 0 || z == 0) {
                helper.assertTrue(sea.getBlockState(pos.below()).is(Blocks.WATER)
                        && sea.getBlockState(pos.below(2)).is(Blocks.WATER), "Blocked approach below " + pos);
            }
            int ceiling = radius == 3 ? 0 : 4 - radius;
            for (int y = 0; y < ceiling; y++) {
                helper.assertTrue(sea.isEmptyBlock(pos.above(y)), "Flooded air pocket at " + pos.above(y));
            }
            for (int y = ceiling; y <= 5 - radius; y++) {
                var wall = pos.above(y);
                helper.assertTrue(sea.getBlockState(wall).isCollisionShapeFullBlock(sea, wall), "Open roof or window at " + wall);
            }
        }
        helper.succeed();
    }

    /// Locates an unburied fossil using only terrain samples, without loading candidate chunks.
    private static ShoalFeatures.Vault fossil(RandomState terrain, long seed) {
        for (int x = -24; x <= 24; x++) for (int z = -24; z <= 24; z++) {
            @Nullable var vault = ShoalFeatures.vault(terrain, seed, new ChunkPos(x * 2, z * 2));
            if (vault == null || vault.lootSeed() == 0 || vault.ridge() > 100) continue;
            var site = ShoalTerrain.site(vault.x(), vault.z());
            if (Math.hypot(vault.x() - site.x(), vault.z() - site.z()) < 160) continue;
            boolean clear = true;
            for (int d = -12; d <= 12; d++) {
                int px = vault.x() + (vault.acrossX() ? d : 0);
                int pz = vault.z() + (vault.acrossX() ? 0 : d);
                if (ShoalTerrain.floor(terrain, px, pz) >= vault.ridge()) clear = false;
            }
            var eye = eye(vault);
            if (ShoalTerrain.floor(terrain, eye.getX(), eye.getZ()) >= eye.getY()) continue;
            if (clear) return vault;
        }
        throw new AssertionError("No unobstructed fossil in the seeded terrain sample");
    }

    /// Uses the socket in the same chunk as the end of the spine.
    private static BlockPos eye(ShoalFeatures.Vault vault) {
        int lateral = (vault.acrossX() ? vault.z() : vault.x()) & 15;
        int side = lateral < 8 ? 2 : -2;
        return new BlockPos(vault.x() + (vault.acrossX() ? 11 : side), vault.ridge() - 3,
                vault.z() + (vault.acrossX() ? side : 11));
    }

    /// Two neighboring chunks must agree on the spine, its loot seed and deep-water spawning.
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void shoalFossilsCrossChunkBoundaries(GameTestHelper helper) {
        var level = Objects.requireNonNull(helper.getLevel().getServer().getLevel(PelagicShoal.LEVEL));
        var terrain = level.getChunkSource().randomState();
        var vault = fossil(terrain, level.getSeed());
        for (int d = -12; d <= 12; d++) {
            var pos = new BlockPos(vault.x() + (vault.acrossX() ? d : 0), vault.ridge() + 1,
                    vault.z() + (vault.acrossX() ? 0 : d));
            helper.assertTrue(level.getBlockState(pos).is(d % 5 == 0 ? Blocks.SEA_LANTERN : Blocks.BONE_BLOCK),
                    "Discontinuous fossil spine at " + pos);
        }
        helper.assertTrue(level.getBlockState(eye(vault)).is(Blocks.SEA_LANTERN), "Missing recessed skull light");
        var pos = new BlockPos(vault.x(), vault.bed() + 1, vault.z());
        helper.assertTrue(level.getBlockEntity(pos) instanceof AncientPrismarineBlockEntity relic
                && relic.saveWithFullMetadata(level.registryAccess()).getLong("LootTableSeed") == vault.lootSeed(),
                "Missing or unseeded fossil excavation");
        var deep = new BlockPos(vault.x(), 108, vault.z());
        var iron = PufferfishMobs.VARIANTS.get("iron_pufferfish");
        var rolls = RandomSource.create(74392L);
        var expected = RandomSource.create(74392L);
        for (int i = 0; i < 32; i++) {
            boolean spawned = SpawnPlacements.checkSpawnRules(iron.entity().get(), level, MobSpawnType.NATURAL, deep, rolls);
            helper.assertTrue(spawned == (expected.nextInt(iron.rarity()) == 0), "Incorrect deep-water spawn rarity");
        }
        helper.succeed();
    }
}
