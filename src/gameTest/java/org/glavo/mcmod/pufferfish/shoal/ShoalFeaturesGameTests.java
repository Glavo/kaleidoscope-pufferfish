// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.level.block.Rotation;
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

    /// All eight regions carry their own colors, characteristic fish, particles and ambient cues.
    @GameTest(template = "empty")
    public static void shoalBiomesHaveDistinctSchools(GameTestHelper helper) {
        var biomes = helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        var colors = new HashSet<Integer>();
        var haze = new HashSet<Integer>();
        var sky = new HashSet<Integer>();
        var fog = new HashSet<Integer>();
        var moods = new HashSet<String>();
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
            helper.assertTrue(colors.add(biome.getWaterColor()) && haze.add(biome.getWaterFogColor())
                    && sky.add(biome.getSkyColor()) && fog.add(biome.getFogColor()), "Duplicate biome tint in " + name);
            var particle = biome.getAmbientParticle().orElseThrow().getOptions().getType();
            var expected = switch (name) {
                case "luminous_shoals" -> ParticleTypes.BUBBLE_POP;
                case "emerald_kelp_forest" -> ParticleTypes.SPORE_BLOSSOM_AIR;
                case "obsidian_vents" -> ParticleTypes.ASH;
                case "ossuary" -> ParticleTypes.WHITE_ASH;
                case "crushing_abyss" -> ParticleTypes.UNDERWATER;
                case "silent_trench" -> ParticleTypes.WARPED_SPORE;
                default -> ParticleTypes.END_ROD;
            };
            helper.assertTrue(particle == expected, "Wrong ambient particle in " + name);
            var mood = biome.getAmbientMood().orElseThrow();
            helper.assertTrue(biome.getAmbientLoop().orElseThrow().isBound() && mood.getTickDelay() > 0
                    && moods.add(mood.getSoundEvent().unwrapKey().orElseThrow().location().toString()),
                    "Missing loop or duplicate mood in " + name);
            var entries = biome.getMobSettings().getMobs(MobCategory.WATER_AMBIENT);
            helper.assertTrue(entries.unwrap().stream().anyMatch(entry -> entry.type == PufferfishMobs.VARIANTS.get(fish).entity().get()),
                    "Missing " + fish + " in " + name);
        });
        helper.succeed();
    }

    /// Every variant has a nonempty, rotatable structure in the live server registry.
    @GameTest(template = "empty")
    public static void outerSeaTemplatesLoad(GameTestHelper helper) {
        var templates = helper.getLevel().getStructureManager();
        for (var name : java.util.List.of("kelp_pavilion_intact", "kelp_pavilion_ruined", "kelp_wreck_small",
                "mirror_arch_wide", "mirror_arch_tall", "ossuary_skull", "ossuary_ribcage", "ossuary_tail",
                "abyss_pillar_standing", "abyss_pillar_fallen", "trench_bell_intact", "trench_bell_tilted",
                "sky_islet_crystal", "sky_islet_waterfall")) {
            var template = templates.get(PufferfishPlease.id("shoal/" + name)).orElseThrow();
            for (var rotation : Rotation.values()) {
                var size = template.getSize(rotation);
                helper.assertTrue(size.getX() > 0 && size.getY() > 0 && size.getZ() > 0, "Empty " + name);
            }
        }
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
        int suspended = 0, submerged = 0;
        for (int y = 3; y <= 10; y++) {
            if (sea.getBlockState(prism.frame(0, y, 0)).is(Blocks.AMETHYST_CLUSTER)) suspended++;
            var point = prism.frame(0, -y - 1, 0);
            if (sea.getBlockState(point).is(Blocks.AMETHYST_CLUSTER) && sea.isWaterAt(point)) submerged++;
        }
        helper.assertTrue(suspended > 0 && submerged == suspended, "Missing reflected crystal pair");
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
                && sea.isEmptyBlock(bell.frame(0, 1, -2)), "Flooded or obstructed diving bell");
        long seed = sea.getSeed() ^ bell.cache().asLong();
        helper.assertTrue(sea.getBlockEntity(bell.cache()) instanceof BarrelBlockEntity barrel
                && barrel.getLootTable() != null && barrel.getLootTable().location().equals(PufferfishPlease.id("chests/silent_trench"))
                && barrel.getLootTableSeed() == (seed == 0 ? 1 : seed),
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
        for (int x = -80; x <= 80; x++) for (int z = -80; z <= 80; z++) {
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
            for (int y = 0; y < 3; y++) {
                var point = pos.above(y);
                if (radius < 3) helper.assertTrue(sea.isEmptyBlock(point), "Flooded air pocket at " + point);
                else helper.assertTrue(sea.getBlockState(point).isCollisionShapeFullBlock(sea, point), "Open wall at " + point);
            }
            var roof = pos.above(3);
            helper.assertTrue(sea.getBlockState(roof).isCollisionShapeFullBlock(sea, roof), "Open roof at " + roof);
        }
        helper.succeed();
    }

    /// The excavation site must cross a chunk seam and still have enough water for ambient schools.
    private static ShoalFeatures.Vault fossil(RandomState terrain, long seed) {
        for (int x = -40; x <= 40; x++) for (int z = -40; z <= 40; z++) {
            @Nullable var vault = ShoalFeatures.vault(terrain, seed, new ChunkPos(x * 2, z * 2));
            if (vault != null && vault.lootSeed() != 0 && vault.center().getY() < 88) return vault;
        }
        throw new AssertionError("No fossil excavation in the seeded terrain sample");
    }

    /// Independent chunk slices join the bent spine and preserve the brushable block below it.
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void shoalFossilsCrossChunkBoundaries(GameTestHelper helper) {
        var level = Objects.requireNonNull(helper.getLevel().getServer().getLevel(PelagicShoal.LEVEL));
        var vault = fossil(level.getChunkSource().randomState(), level.getSeed());
        for (int along = -6; along <= 6; along++) {
            boolean spine = false;
            for (int y = 6; y <= 10; y++) for (int side = -2; side <= 2; side++) {
                var state = level.getBlockState(vault.at(along, y, side));
                helper.assertTrue(!state.is(Blocks.SEA_LANTERN), "A lantern interrupts the fossil");
                if (state.is(Blocks.BONE_BLOCK)) spine = true;
            }
            helper.assertTrue(spine, "Discontinuous fossil spine at " + along);
        }
        var pos = vault.center().above();
        helper.assertTrue(level.getBlockEntity(pos) instanceof AncientPrismarineBlockEntity relic
                && relic.saveWithFullMetadata(level.registryAccess()).getLong("LootTableSeed") == vault.lootSeed(),
                "Missing or unseeded fossil excavation");
        var deep = pos.atY(108);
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
