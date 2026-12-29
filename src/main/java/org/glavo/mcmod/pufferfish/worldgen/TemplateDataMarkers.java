// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.worldgen;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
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

/// Resolves DATA markers after the owning slice is complete. No state is shared between chunks.
@NotNullByDefault
final class TemplateDataMarkers {
    /// Destination of this particular placement.
    private final WorldGenLevel level;
    /// Structure path without the namespace.
    private final String path;
    /// No post-processing may touch an adjacent slice.
    private final BoundingBox clip;
    /// Saved room state when the module belongs to an ancient temple.
    private final @Nullable AncientPufferfishTemplePiece temple;
    /// Deferred actions depend on final block entities and clear spawn cells.
    private final List<Runnable> actions = new ArrayList<>();
    /// Positions suitable for low-density aquatic growth.
    private final MarineOvergrowthPass overgrowth = new MarineOvergrowthPass();

    /// Collects work only for positions within this clip.
    TemplateDataMarkers(WorldGenLevel level, String path, BoundingBox clip, @Nullable AncientPufferfishTemplePiece temple) {
        this.level = level;
        this.path = path;
        this.clip = clip;
        this.temple = temple;
    }

    /// Both the temple and test replicas of it are entirely submerged.
    int waterline() {
        return temple == null ? level.getSeaLevel() : Integer.MAX_VALUE;
    }

    /// Preserves gate seals, wing tips and floor circuitry.
    boolean protectCopper() {
        return path.startsWith("temple/temple_moon_gate") || path.startsWith("shoal/crown/return_hall")
                || path.startsWith("shoal/crown/crowned_guardian_wings");
    }

    /// Records a candidate only in areas where plants cannot obscure a puzzle or a traversable aperture.
    void grow(BlockPos pos, BlockState state, long salt) {
        if (!protectCopper() && !path.contains("shaft") && !path.contains("mirror_arch")
                && !path.contains("citadel_floor") && !path.contains("bell") && !path.contains("pavilion")) {
            overgrowth.offer(pos, state, salt, path.startsWith("shoal/ossuary_") || path.startsWith("shoal/abyss_pillar_"));
        }
    }

    /// Replaces marker cells with their real contents before the vanilla rotation pass.
    @Nullable StructureBlockInfo record(BlockPos pos, CompoundTag tag) {
        String key = tag.getString("metadata");
        if (key.startsWith("loot:")) {
            if (clip.isInside(pos.below())) actions.add(() -> bindLoot(pos.below(), key.substring(5)));
            return null;
        }
        BlockState state;
        if (key.startsWith("guard:")) {
            actions.add(() -> guard(pos, key.substring(6)));
            state = Blocks.WATER.defaultBlockState();
        } else if (key.startsWith("placed_fish:")) {
            var tokens = key.split(":");
            boolean copper = tokens[1].startsWith("copper");
            var facing = tokens.length > 2 && tokens[2].equals("west") ? Direction.WEST : Direction.EAST;
            state = PufferfishBlocks.PLACED_FISH.get().defaultBlockState()
                    .setValue(BlockStateProperties.WATERLOGGED, true).setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
            actions.add(() -> {
                if (level.getBlockEntity(pos) instanceof PlacedPufferfishBlockEntity fish) {
                    fish.setFish(copper ? PufferfishItems.COPPER.toStack() : PufferfishItems.IRON.toStack());
                }
            });
        } else if (key.equals("air_pocket")) {
            state = Blocks.AIR.defaultBlockState();
        } else if (key.equals("eroded_eave")) {
            state = (Math.floorMod(Mth.getSeed(pos), 8) == 0 ? Blocks.WATER : Blocks.DARK_PRISMARINE_SLAB)
                    .defaultBlockState();
            if (state.hasProperty(BlockStateProperties.WATERLOGGED)) state = state.setValue(BlockStateProperties.WATERLOGGED, true);
        } else {
            return null;
        }
        return new StructureBlockInfo(pos, state, null);
    }

    /// Binds loot to the container directly below the marker. Only the two chapel altars swap.
    private void bindLoot(BlockPos pos, String name) {
        long seed = temple == null ? level.getSeed() : temple.seed();
        if (name.equals("west_altar") || name.equals("east_altar")) {
            name = name.equals("east_altar") == ((seed & 1) == 0) ? "archaeology/temple_pearl" : "archaeology/temple_template";
        }
        var id = name.contains(":") ? ResourceLocation.parse(name) : PufferfishPlease.id(name);
        ResourceKey<LootTable> table = ResourceKey.create(Registries.LOOT_TABLE, id);
        long roll = seed ^ pos.asLong();
        if (roll == 0) roll = 1;
        if (level.getBlockEntity(pos) instanceof AncientPrismarineBlockEntity find) find.setLootTable(table, roll);
        else if (level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity chest) chest.setLootTable(table, roll);
    }

    /// The optional station index makes spawning idempotent across temple saves and chunk retries.
    private void guard(BlockPos pos, String data) {
        var fields = data.split(":");
        if (temple != null && fields.length > 1 && !temple.claimGuard(Integer.parseInt(fields[1]))) return;
        @Nullable var variant = PufferfishMobs.VARIANTS.get(fields[0]);
        if (variant == null) return;
        @Nullable var fish = variant.entity().get().create(level.getLevel());
        if (fish == null) return;
        fish.moveTo(pos.getCenter(), 0, 0);
        EventHooks.finalizeMobSpawn(fish, level, level.getCurrentDifficultyAt(pos), MobSpawnType.STRUCTURE, null);
        if (fish.isSpawnCancelled()) return;
        fish.guard(pos);
        level.addFreshEntityWithPassengers(fish);
    }

    /// Initializes block entities before allowing cosmetic growth around the masonry.
    void finish() {
        actions.forEach(Runnable::run);
        overgrowth.place(level, clip);
    }
}
