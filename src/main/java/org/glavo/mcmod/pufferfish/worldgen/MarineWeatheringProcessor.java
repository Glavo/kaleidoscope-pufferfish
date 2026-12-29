// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.worldgen;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Applies position-stable marine patina without reading or updating adjoining chunks.
@NotNullByDefault
public final class MarineWeatheringProcessor extends StructureProcessor {
    /// Data packs may tune the fraction of eligible masonry that weathers.
    static final MapCodec<MarineWeatheringProcessor> CODEC = com.mojang.serialization.Codec.floatRange(0, 1)
            .optionalFieldOf("chance", .19F).xmap(MarineWeatheringProcessor::new, processor -> processor.chance);
    /// Probability for eligible full blocks only.
    private final float chance;
    /// Per-slice marker collection, absent when used by an unrelated processor list.
    private final @Nullable TemplateDataMarkers markers;

    /// Creates a standalone processor for a data pack.
    private MarineWeatheringProcessor(float chance) {
        this.chance = chance;
        markers = null;
    }

    /// Binds the processor to a single placement including its dry volume and protected fixtures.
    MarineWeatheringProcessor(TemplateDataMarkers markers) {
        chance = .19F;
        this.markers = markers;
    }

    /// Returns the registered serializer.
    @Override
    protected StructureProcessorType<?> getType() {
        return PufferfishRuins.WEATHERING.get();
    }

    /// Discards out-of-slice positions before any world access or random sampling.
    @Override
    public @Nullable StructureBlockInfo process(LevelReader level, BlockPos origin, BlockPos pivot,
            StructureBlockInfo source, StructureBlockInfo info, StructurePlaceSettings settings, @Nullable StructureTemplate template) {
        var pos = info.pos();
        @Nullable var clip = settings.getBoundingBox();
        if (clip != null && !clip.isInside(pos)) return null;
        var state = info.state();
        if (state.is(Blocks.STRUCTURE_VOID)) return null;
        if (state.is(Blocks.STRUCTURE_BLOCK)) {
            if (markers == null || info.nbt() == null) return null;
            return markers.record(pos, info.nbt());
        }
        boolean wet = pos.getY() < (markers != null ? markers.waterline() : level.getSeaLevel());
        if (wet && state.hasProperty(BlockStateProperties.WATERLOGGED)) {
            state = state.setValue(BlockStateProperties.WATERLOGGED, true);
        }
        long salt = Mth.getSeed(pos);
        if ((salt & 65535) < chance * 65536) {
            state = age(state, (int) ((salt >>> 16) % 3));
        }
        if (markers != null && wet && (salt >>> 24 & 15) == 0) markers.grow(pos, state, salt);
        return state == info.state() ? info : new StructureBlockInfo(pos, state, info.nbt());
    }

    /// Moon gate seals and puzzle inlays use unworn copper.
    private BlockState age(BlockState state, int index) {
        if (state.is(Blocks.PRISMARINE_BRICKS)) {
            return (index == 0 ? Blocks.MOSSY_STONE_BRICKS : index == 1 ? Blocks.PRISMARINE : Blocks.TUFF_BRICKS).defaultBlockState();
        }
        if (state.is(Blocks.DEEPSLATE_BRICKS)) {
            return (index == 0 ? Blocks.CRACKED_DEEPSLATE_BRICKS : index == 1 ? Blocks.DEEPSLATE_TILES : Blocks.TUFF_BRICKS).defaultBlockState();
        }
        if (state.is(Blocks.WAXED_CUT_COPPER) && markers != null && !markers.protectCopper()) {
            return (index == 0 ? Blocks.WAXED_WEATHERED_CUT_COPPER : Blocks.WAXED_EXPOSED_CUT_COPPER).defaultBlockState();
        }
        return state;
    }
}
