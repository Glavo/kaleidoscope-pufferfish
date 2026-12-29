// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.RandomState;
import net.neoforged.neoforge.event.EventHooks;
import org.glavo.mcmod.pufferfish.AncientPrismarineBlockEntity;
import org.glavo.mcmod.pufferfish.PufferfishBlocks;
import org.glavo.mcmod.pufferfish.PufferfishColors;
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
        if (relic != null) relic.build(level, features.terrain);
        else if (vault != null) features.arches(vault);
        else if (shelter != null) features.hut(shelter);
        else features.outcrops();
        features.plants(relic == null ? shelter : relic.center());
        features.arrivalSchools();
    }

    /// Tropical fish flank the pier. Dyed pufferfish shelter farther out, clear of the diving lane.
    private void arrivalSchools() {
        boolean pier = chunk.z == -2 && (chunk.x == -1 || chunk.x == 0);
        if (!pier && !(chunk.z == 0 && (chunk.x == -1 || chunk.x == 1))) return;
        int x = chunk.getMiddleBlockX(), z = pier ? -25 : 5;
        @Nullable SpawnGroupData group = null;
        for (int i = 0; i < (pier ? 4 : 3); i++) {
            var pos = new BlockPos(x + i - 1, 125 - i % 2, z + i % 2 * 2);
            if (!level.getBlockState(pos).is(Blocks.WATER)) continue;
            @Nullable AbstractFish fish = pier ? EntityType.TROPICAL_FISH.create(level.getLevel())
                    : EntityType.PUFFERFISH.create(level.getLevel());
            if (fish == null) continue;
            fish.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
            group = EventHooks.finalizeMobSpawn(fish, level, level.getCurrentDifficultyAt(pos), MobSpawnType.STRUCTURE, group);
            if (fish.isSpawnCancelled()) continue;
            if (fish instanceof Pufferfish puffer) {
                PufferfishColors.set(puffer, switch (i) {
                    case 0 -> x < 0 ? DyeColor.ORANGE : DyeColor.CYAN;
                    case 1 -> x < 0 ? DyeColor.PINK : DyeColor.LIGHT_BLUE;
                    default -> x < 0 ? DyeColor.YELLOW : DyeColor.LIME;
                });
            }
            fish.setPersistenceRequired();
            level.addFreshEntityWithPassengers(fish);
        }
    }

    /// Replaces open water only. In particular, glass shafts and bubble columns are left intact.
    private boolean place(BlockPos pos, BlockState state) {
        if (!level.getBlockState(pos).is(Blocks.WATER) || !level.setBlock(pos, state, Block.UPDATE_CLIENTS)) return false;
        // Proto-chunks do not invoke the fan's transplant hook.
        if (state.is(TidalBlocks.TIDE_FAN_CORAL.get())) level.scheduleTick(pos, state.getBlock(), 1);
        return true;
    }

    /// Each 32-block cell straddles two chunk boundaries and admits only one kind of landmark.
    private static int cellCenter(int chunkCoordinate) {
        return Math.floorDiv(chunkCoordinate + 1, 2) * 32;
    }

    /// Selects one or two adjacent chunks for open-bottom huts in cells without a vault.
    static @Nullable BlockPos shelter(RandomState terrain, long seed, ChunkPos chunk) {
        var plan = RandomSource.create(seed ^ Mth.getSeed(cellCenter(chunk.x), 3, cellCenter(chunk.z)));
        if (plan.nextInt(4) != 0) return null;
        int first = plan.nextInt(4);
        int slot = (chunk.x & 1) | (chunk.z & 1) << 1;
        // Flipping a single parity bit adds a neighbor across one street, never diagonally.
        int second = first ^ plan.nextInt(3);
        if (slot != first && slot != second) return null;
        int x = chunk.getMiddleBlockX() + plan.nextInt(5) - 2;
        int z = chunk.getMiddleBlockZ() + plan.nextInt(5) - 2;
        if (!ShoalTerrain.region(terrain, x, z).equals("emerald_kelp_forest")) return null;
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int px = x - 3; px <= x + 3; px++) for (int pz = z - 3; pz <= z + 3; pz++) {
            if (ShoalTerrain.reserved(px, pz) || inLift(px, pz)) return null;
            int bed = ShoalTerrain.floor(terrain, px, pz);
            low = Math.min(low, bed);
            high = Math.max(high, bed);
            if (high > 116 || high - low > 7) return null;
        }
        return new BlockPos(x, high + 4, z);
    }

    /// Four worn piers frame a flooded arcade. The continuous stepped roof traps a five-wide air pocket.
    private void hut(BlockPos air) {
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
            int radius = Math.max(Math.abs(x), Math.abs(z));
            int reach = Math.abs(x) + Math.abs(z);
            var pos = air.offset(x, 0, z);
            if (reach >= 5) {
                int bed = ShoalTerrain.floor(terrain, pos.getX(), pos.getZ());
                int depth = reach == 6 ? air.getY() - bed - 1 : 1;
                for (int i = 1; i <= depth; i++) {
                    place(pos.below(i), (random.nextBoolean() ? Blocks.MOSSY_STONE_BRICKS : Blocks.CRACKED_STONE_BRICKS).defaultBlockState());
                }
            }
            for (int y = 0; y <= 5 - radius; y++) {
                Block block;
                if (radius == 3 && y == 0) block = reach == 3 ? Blocks.SEA_LANTERN : Blocks.PRISMARINE_BRICKS;
                else if (radius == 3 && y == 1) block = reach <= 4 ? Blocks.CYAN_STAINED_GLASS : Blocks.MOSSY_STONE_BRICKS;
                else if (y < 4 - radius) block = Blocks.AIR;
                else if (radius == 0 && y == 4) block = Blocks.SEA_LANTERN;
                else if (radius == 3 || y == 5 - radius && reach == radius) block = Blocks.WAXED_OXIDIZED_CUT_COPPER;
                else block = Blocks.STONE_BRICKS;
                place(pos.above(y), block.defaultBlockState());
            }
        }
    }

    /// A shared skeleton or copper fin, with a nonzero seed for an optional archaeological find.
    @NotNullByDefault
    record Vault(int x, int z, int bed, int ridge, boolean acrossX, boolean bone, long lootSeed) {}

    /// Each of the four intersecting chunks computes the same vault without reading its neighbors.
    static @Nullable Vault vault(RandomState terrain, long seed, ChunkPos chunk) {
        int centerX = cellCenter(chunk.x);
        int centerZ = cellCenter(chunk.z);
        var shape = RandomSource.create(seed ^ Mth.getSeed(centerX, 2, centerZ));
        int x = centerX + shape.nextInt(7) - 3;
        int z = centerZ + shape.nextInt(7) - 3;
        if (ShoalTerrain.reserved(x, z) || inLift(x, z)) return null;
        String region = ShoalTerrain.region(terrain, x, z);
        boolean bone = region.equals("ossuary");
        if (!bone && !region.equals("crushing_abyss") || shape.nextInt(bone ? 2 : 4) != 0) return null;

        int bed = ShoalTerrain.floor(terrain, x, z);
        int ridge = Math.min(123, bed + 15 + shape.nextInt(5));
        boolean acrossX = shape.nextBoolean();
        long lootSeed = bone && shape.nextInt(3) == 0 ? shape.nextLong() : 0;
        return new Vault(x, z, bed, ridge, acrossX, bone, lootSeed);
    }

    /// Builds the local sections of the spine, ribs, and excavation site.
    private void arches(Vault vault) {
        int x = vault.x, z = vault.z, ridge = vault.ridge;
        boolean bone = vault.bone, acrossX = vault.acrossX;
        var beam = bone ? Blocks.BONE_BLOCK : Blocks.DARK_PRISMARINE;
        var crown = bone ? Blocks.CALCITE : Blocks.WAXED_WEATHERED_CUT_COPPER;
        for (int d = -12; d <= 12; d++) {
            int cx = acrossX ? x + d : x;
            int cz = acrossX ? z : z + d;
            boolean rib = d % 5 == 0;
            if (bone && available(cx, cz)) {
                place(new BlockPos(cx, ridge + 1, cz), rib ? Blocks.SEA_LANTERN.defaultBlockState()
                        : Blocks.BONE_BLOCK.defaultBlockState().setValue(BlockStateProperties.AXIS,
                                acrossX ? Direction.Axis.X : Direction.Axis.Z));
                if (rib) place(new BlockPos(cx, ridge + 2, cz), crown.defaultBlockState());
            }
            if (!rib || !bone && Math.abs(d) == 5) continue;
            int radius = 10 - Math.abs(d) / 5;
            for (int i = -radius; i <= radius; i++) {
                int px = acrossX ? cx : cx + i;
                int pz = acrossX ? cz + i : cz;
                if (!available(px, pz)) continue;
                // Join successive arc samples at the steep ends and root both feet in the local seabed.
                int inner = Math.max(0, Math.abs(i) - 1);
                int top = ridge - radius + Mth.floor(Math.sqrt(radius * radius - inner * inner));
                int bottom = Math.abs(i) == radius ? ShoalTerrain.floor(terrain, px, pz) + 1
                        : ridge - radius + Mth.floor(Math.sqrt(radius * radius - i * i));
                for (int y = bottom; y <= top; y++) {
                    Block block = Math.abs(i) == radius && y == bottom + 2 ? Blocks.SEA_LANTERN
                            : Math.abs(i) <= 2 || y == bottom && !bone ? crown : beam;
                    place(new BlockPos(px, y, pz), block.defaultBlockState());
                }
            }
        }
        if (bone) skull(vault);
        if (vault.lootSeed != 0 && available(x, z)) {
            var pos = new BlockPos(x, vault.bed + 1, z);
            if (place(pos, PufferfishBlocks.SUSPICIOUS_ANCIENT_PRISMARINE.get().defaultBlockState())
                    && level.getBlockEntity(pos) instanceof AncientPrismarineBlockEntity relic) {
                relic.setLootTable(AncientPrismarineBlockEntity.LOOT_TABLE, vault.lootSeed);
            }
        }
    }

    /// Recessed eyes and a broken jaw fit beneath the last three vertebrae.
    private void skull(Vault vault) {
        for (int d = 10; d <= 12; d++) for (int i = -4; i <= 4; i++) {
            int x = vault.x + (vault.acrossX ? d : i);
            int z = vault.z + (vault.acrossX ? i : d);
            if (!available(x, z)) continue;
            int side = Math.abs(i);
            for (int drop = 0; drop <= 6; drop++) {
                if (side + Math.abs(drop - 3) > 5) continue;
                boolean socket = side >= 2 && side <= 3 && (drop == 2 || drop == 3);
                if (socket && d == 12 || drop == 5 && side % 2 == 1 || drop == 4 && side == 0) continue;
                var block = socket && d == 11 ? side == 2 && drop == 3 ? Blocks.SEA_LANTERN : Blocks.DARK_PRISMARINE
                        : drop == 0 || drop == 5 ? Blocks.CALCITE : Blocks.BONE_BLOCK;
                place(new BlockPos(x, vault.ridge - drop, z), block.defaultBlockState());
            }
        }
    }

    /// Restricts each slice of an arch to unreserved columns in this chunk.
    private boolean available(int x, int z) {
        return x >= chunk.getMinBlockX() && x <= chunk.getMaxBlockX() && z >= chunk.getMinBlockZ() && z <= chunk.getMaxBlockZ()
                && !ShoalTerrain.reserved(x, z) && !inLift(x, z);
    }

    /// Leaves the entire glass shaft free, including the submerged approach below its walls.
    private static boolean inLift(int x, int z) {
        var site = ShoalTerrain.site(x, z);
        return Math.abs(x - site.poolX()) <= 3 && Math.abs(z - site.poolZ()) <= 3;
    }

    /// Grows patches with a three-block margin so no neighboring chunk has to finish them.
    private void outcrops() {
        for (int attempt = 0; attempt < 3; attempt++) {
            int x = chunk.getBlockX(3 + random.nextInt(10));
            int z = chunk.getBlockZ(3 + random.nextInt(10));
            if (ShoalTerrain.reserved(x, z) || inLift(x, z)) continue;
            String region = ShoalTerrain.region(terrain, x, z);
            boolean vent = region.equals("obsidian_vents");
            if (vent ? attempt != 0 || random.nextInt(3) == 0 : !region.equals("luminous_shoals")) continue;
            int height = vent ? 7 + random.nextInt(7) : 2 + random.nextInt(4);
            var coral = switch (random.nextInt(5)) {
                case 0 -> Blocks.HORN_CORAL_BLOCK;
                case 1 -> Blocks.TUBE_CORAL_BLOCK;
                case 2 -> Blocks.FIRE_CORAL_BLOCK;
                case 3 -> Blocks.BUBBLE_CORAL_BLOCK;
                default -> Blocks.BRAIN_CORAL_BLOCK;
            };
            int top = Math.min(125, ShoalTerrain.floor(terrain, x, z) + height);
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                int distance = dx * dx + dz * dz;
                if (distance > 5 || !available(x + dx, z + dz)) continue;
                int bed = ShoalTerrain.floor(terrain, x + dx, z + dz);
                int tip = distance == 0 ? top : Math.min(126, top + random.nextInt(3) - (vent ? 2 * distance : distance));
                if (tip <= bed) continue;
                for (int y = bed + 1; y <= tip; y++) {
                    var stone = distance == 0 || distance == 1 && y == tip ? Blocks.OBSIDIAN
                            : y == bed + 1 && distance >= 2 ? Blocks.MAGMA_BLOCK : Blocks.BASALT;
                    if (!place(new BlockPos(x + dx, y, z + dz), (vent ? stone : coral).defaultBlockState())) break;
                }
                var summit = new BlockPos(x + dx, tip, z + dz);
                if (vent && distance == 0 && level.getBlockState(summit).is(Blocks.OBSIDIAN)) {
                    level.setBlock(summit, Blocks.SOUL_SAND.defaultBlockState(), Block.UPDATE_CLIENTS);
                    BubbleColumnBlock.updateColumn(level, summit.above(), Blocks.SOUL_SAND.defaultBlockState());
                } else if (!vent && level.getBlockState(summit).is(coral) && random.nextBoolean()) {
                    place(summit.above(), TidalBlocks.coral());
                }
            }
            if (vent) return;
        }
    }

    /// Adds individual plants and crystal spires while keeping the routes into nearby ruins open.
    private void plants(@Nullable BlockPos landmark) {
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) {
            for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
                if (inLift(x, z)) continue;
                if (random.nextInt(10) == 0) crystal(x, z);
                if (landmark != null && Math.abs(x - landmark.getX()) <= 6 && Math.abs(z - landmark.getZ()) <= 6) continue;
                if (ShoalTerrain.reserved(x, z) || random.nextInt(4) != 0) continue;
                var pos = new BlockPos(x, ShoalTerrain.floor(terrain, x, z) + 1, z);
                if (!level.getBlockState(pos).is(Blocks.WATER)) continue;
                switch (ShoalTerrain.region(terrain, x, z)) {
                    case "luminous_shoals" -> place(pos, switch (random.nextInt(5)) {
                        case 0 -> TidalBlocks.coral();
                        case 1 -> Blocks.SEA_PICKLE.defaultBlockState().setValue(BlockStateProperties.PICKLES, 1 + random.nextInt(4));
                        default -> Blocks.SEAGRASS.defaultBlockState();
                    });
                    case "emerald_kelp_forest" -> {
                        if (random.nextBoolean()) kelp(pos);
                        else place(pos, Blocks.SEAGRASS.defaultBlockState());
                    }
                    case "ossuary" -> {
                        if (random.nextInt(10) == 0) place(pos, Blocks.DEAD_BRAIN_CORAL.defaultBlockState());
                    }
                    case "crushing_abyss" -> {
                        if (random.nextInt(12) == 0) place(pos, TidalBlocks.coral());
                    }
                    case "mirror_sea" -> {
                        if (random.nextInt(9) == 0) {
                            place(pos, Blocks.AMETHYST_CLUSTER.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true));
                        }
                    }
                    case "silent_trench" -> {
                        if (random.nextInt(8) == 0) {
                            place(pos, Blocks.GLOW_LICHEN.defaultBlockState().setValue(BlockStateProperties.DOWN, true)
                                    .setValue(BlockStateProperties.WATERLOGGED, true));
                        }
                    }
                }
            }
        }
    }

    /// A tall undulating canopy interspersed with younger, shorter fronds.
    private void kelp(BlockPos pos) {
        int height = Math.min(126 - pos.getY(), 6 + random.nextInt(42));
        var tip = pos;
        for (int i = 1; i < height && level.getBlockState(tip.above()).is(Blocks.WATER); i++) {
            place(tip, Blocks.KELP_PLANT.defaultBlockState());
            tip = tip.above();
        }
        place(tip, Blocks.KELP.defaultBlockState().setValue(BlockStateProperties.AGE_25, 21 + random.nextInt(5)));
    }

    /// Grows waterlogged crystals only in open sky basins, never in their access shafts.
    private void crystal(int x, int z) {
        var pos = new BlockPos(x, 207, z);
        if (!level.getBlockState(pos).is(Blocks.WATER) || !level.isEmptyBlock(pos.above())) return;
        while (pos.getY() > 160 && level.getBlockState(pos.below()).is(Blocks.WATER)) pos = pos.below();
        if (pos.getY() <= 160 || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) return;
        int height = Math.min(206 - pos.getY(), 1 + random.nextInt(5));
        for (int i = 0; i < height; i++) {
            place(pos, (i == height - 1 ? Blocks.SEA_LANTERN : Blocks.AMETHYST_BLOCK).defaultBlockState());
            pos = pos.above();
        }
        place(pos, Blocks.AMETHYST_CLUSTER.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true));
    }
}
