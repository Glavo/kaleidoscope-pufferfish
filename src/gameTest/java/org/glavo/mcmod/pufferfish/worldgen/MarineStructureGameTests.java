// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.worldgen;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;

/// Checks the packaged module format and the interaction between rotation, clipping and marine processors.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class MarineStructureGameTests {
    /// GameTest discovers static methods only.
    private MarineStructureGameTests() {}

    /// Every marine module must load through the vanilla manager and fit in a structure block in any orientation.
    @GameTest(template = "empty")
    public static void marineModulesFitStructureBlocks(GameTestHelper helper) {
        var manager = helper.getLevel().getStructureManager();
        int modules = 0;
        for (var id : manager.listTemplates().toList()) {
            if (!id.getNamespace().equals(PufferfishPlease.MODID)
                    || !(id.getPath().startsWith("shoal/") || id.getPath().startsWith("temple/"))) continue;
            var template = manager.get(id).orElseThrow(() -> new IllegalStateException("Cannot load " + id));
            for (var rotation : Rotation.values()) {
                var box = template.getBoundingBox(new StructurePlaceSettings().setRotation(rotation), BlockPos.ZERO);
                helper.assertTrue(box.getXSpan() > 0 && box.getXSpan() <= 48 && box.getYSpan() > 0 && box.getYSpan() <= 48
                        && box.getZSpan() > 0 && box.getZSpan() <= 48, "Invalid size for " + id + " / " + rotation);
            }
            modules++;
        }
        helper.assertTrue(modules > 0, "No packaged marine structures found");
        helper.succeed();
    }

    /// A flooded pavilion must be identical whether built at once or from opposite sides of a slice boundary.
    @GameTest(template = "empty", batch = "marine_template")
    public static void rotatedPavilionSurvivesSlicing(GameTestHelper helper) {
        var level = helper.getLevel();
        String path = "shoal/kelp_pavilion_intact";
        var template = level.getStructureManager().get(PufferfishPlease.id(path)).orElseThrow();
        var origin = helper.absolutePos(new BlockPos(0, 40, 0));
        for (var rotation : Rotation.values()) {
            var box = template.getBoundingBox(new StructurePlaceSettings().setRotation(rotation), origin);
            var west = new BoundingBox(box.minX(), box.minY(), box.minZ(), box.getCenter().getX(), box.maxY(), box.maxZ());
            var east = new BoundingBox(west.maxX() + 1, box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ());
            try {
                fill(level, box, Blocks.WATER);
                MarineStructureTemplate.place(level, path, origin, rotation, box);
                Map<BlockPos, BlockState> expected = new HashMap<>();
                for (var pos : positions(box)) {
                    var state = level.getBlockState(pos);
                    if (state.hasProperty(BlockStateProperties.WATERLOGGED)) {
                        helper.assertTrue(state.getValue(BlockStateProperties.WATERLOGGED), "Dry fitting at " + pos);
                    }
                    helper.assertTrue(!state.is(Blocks.STRUCTURE_BLOCK), "Unconsumed DATA marker at " + pos);
                    expected.put(pos.immutable(), state);
                }
                helper.assertTrue(expected.values().stream().anyMatch(BlockState::isAir), "Pavilion lost its air pocket");
                helper.assertTrue(expected.values().stream().anyMatch(s -> s.hasProperty(BlockStateProperties.WATERLOGGED)),
                        "Pavilion lost its submerged fittings");
                fill(level, box, Blocks.WATER);
                MarineStructureTemplate.place(level, path, origin, rotation, east);
                for (var pos : positions(west)) {
                    helper.assertTrue(level.getBlockState(pos).is(Blocks.WATER), "Placement crossed the slice at " + pos);
                }
                MarineStructureTemplate.place(level, path, origin, rotation, west);
                expected.forEach((pos, state) -> helper.assertTrue(level.getBlockState(pos) == state,
                        "Split placement changed " + rotation + " at " + pos));
            } finally {
                fill(level, box, Blocks.AIR);
            }
        }
        helper.succeed();
    }

    /// Visits a slice using Minecraft's reusable mutable cursor.
    private static Iterable<BlockPos> positions(BoundingBox box) {
        return BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ());
    }

    /// The fixture sits in empty space under sea level and is removed before any scheduled fluid ticks.
    private static void fill(ServerLevel level, BoundingBox box, Block block) {
        for (var pos : positions(box)) {
            level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
        }
    }
}
