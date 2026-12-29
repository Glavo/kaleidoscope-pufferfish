// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Loads data-pack modules and applies a rotated slice without updating neighboring chunks.
@NotNullByDefault
public final class MarineStructureTemplate {
    /// Static placement helpers.
    private MarineStructureTemplate() {}

    /// Limits every write to the decorating chunk.
    public static BoundingBox clip(WorldGenLevel level, ChunkPos chunk) {
        return new BoundingBox(chunk.getMinBlockX(), level.getMinBuildHeight(), chunk.getMinBlockZ(),
                chunk.getMaxBlockX(), level.getMaxBuildHeight() - 1, chunk.getMaxBlockZ());
    }

    /// Places a structure relative to its local origin, rotating around the origin.
    public static void place(WorldGenLevel level, String path, BlockPos origin, Rotation rotation, BoundingBox clip) {
        place(level, path, origin, rotation, clip, null);
    }

    /// Temple slices share guard and loot state across independent module placements.
    static void place(WorldGenLevel level, String path, BlockPos origin, Rotation rotation, BoundingBox clip,
                      @Nullable AncientPufferfishTemplePiece temple) {
        var id = PufferfishPlease.id(path);
        var template = level.getLevel().getStructureManager().get(id)
                .orElseThrow(() -> new IllegalStateException("Missing marine structure: " + id));
        long seed = level.getSeed() ^ origin.asLong() ^ path.hashCode();
        var settings = new StructurePlaceSettings().setRotation(rotation).setBoundingBox(clip)
                .setRandom(RandomSource.create(seed)).setIgnoreEntities(true)
                .setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING).setKnownShape(true);
        if (!template.getBoundingBox(settings, origin).intersects(clip)) return;
        var markers = new TemplateDataMarkers(level, path, clip, temple);
        settings.addProcessor(new MarineWeatheringProcessor(markers));
        template.placeInWorld(level, origin, origin, settings, RandomSource.create(seed),
                Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
        markers.finish();
    }
}
