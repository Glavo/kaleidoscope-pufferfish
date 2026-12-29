// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.glavo.mcmod.pufferfish.worldgen.MarineStructureTemplate;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

import static java.lang.Math.abs;
import static java.lang.Math.max;
import static java.lang.Math.min;

/// A flooded court with a ribbed dome, a bell on its north side and an open western descent.
@NotNullByDefault
final class SovereignCitadel {
    /// The first court lies east of the arrival reef, between two return wells.
    private static final BlockPos FIRST = new BlockPos(328, 45, 56);
    /// Each repeat has the same clearance from the wells and the elevated basins.
    private static final int SPACING = 1024;
    /// The seabed below the stepped foundation.
    private static final int BED = 39;
    /// Horizontal distance west from the court to its descent shaft.
    private static final int SHAFT = 32;
    /// Navigation lights follow a shallow S from the arrival sky pool to the first shaft.
    private static final @Unmodifiable List<Beacon> BEACONS = List.of(
            new Beacon(104, 56, false), new Beacon(134, 66, true), new Beacon(164, 68, false),
            new Beacon(194, 58, false), new Beacon(224, 45, true), new Beacon(254, 44, false),
            new Beacon(284, 53, true));

    /// Horizontal anchor and condition of one surface signal.
    @NotNullByDefault
    private record Beacon(int x, int z, boolean ruined) {
        /// Extends repeated foundation sections below the lowest corner of the tower.
        void place(WorldGenLevel level, BoundingBox clip) {
            if (!clip.intersects(x - 5, z - 5, x + 5, z + 5)) return;
            var random = level.getLevel().getChunkSource().randomState();
            int bed = 105;
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                bed = min(bed, ShoalTerrain.floor(random, x + dx, z + dz));
            }
            for (int y = 74; y + 31 > bed; y -= 32) {
                module(level, clip, "beacon_foundation", new BlockPos(x - 2, y, z - 2), Rotation.NONE);
            }
            module(level, clip, ruined ? "beacon_ruin" : "beacon_spire", new BlockPos(x - 5, 106, z - 5), Rotation.NONE);
        }
    }

    /// Static layout only.
    private SovereignCitadel() {}

    /// Signed distance to the nearest repeat along one axis, including negative world coordinates.
    private static int offset(int coordinate, int first) {
        return Math.floorMod(coordinate - first + SPACING / 2, SPACING) - SPACING / 2;
    }

    /// Returns the common reference point for the boss, the bell and all four controls.
    static BlockPos center(int x, int z) {
        return new BlockPos(x - offset(x, FIRST.getX()), FIRST.getY(), z - offset(z, FIRST.getZ()));
    }

    /// Keeps the entire basin and a margin around the entrance clear of unrelated features.
    static boolean reserved(int x, int z) {
        int dx = offset(x, FIRST.getX()), dz = offset(z, FIRST.getZ());
        return dx * dx + dz * dz <= 64 * 64;
    }

    /// Only the first sky pool has a long navigational trail to its neighboring court.
    static boolean trail(int x, int z) {
        return x >= 96 && x <= FIRST.getX() - SHAFT && abs(z - FIRST.getZ()) <= 24;
    }

    /// Preserves a swim lane beneath the surface markers and eases the shelf down into the basin.
    static int floor(int x, int z, int baseFloor) {
        if (trail(x, z)) {
            int edge = max(100 - x, abs(z - FIRST.getZ()) - 16);
            baseFloor = min(baseFloor, 105 + max(0, edge) * 3);
        }
        if (!reserved(x, z)) return baseFloor;
        int dx = offset(x, FIRST.getX()), dz = offset(z, FIRST.getZ());
        double t = Mth.clamp((Math.sqrt(dx * dx + dz * dz) - 43) / 21, 0, 1);
        return (int) Math.round(Mth.lerp(t * t * (3 - 2 * t), BED, baseFloor));
    }

    /// Each quadrant owns its clockwise edge and leaves its other edge to the adjacent sector.
    static void decorate(WorldGenLevel level, ChunkPos chunk) {
        var origin = center(chunk.getMiddleBlockX(), chunk.getMiddleBlockZ());
        var clip = MarineStructureTemplate.clip(level, chunk);
        if (origin.equals(FIRST)) for (var beacon : BEACONS) beacon.place(level, clip);
        int x = origin.getX(), z = origin.getZ();
        if (clip.intersects(x - 40, z - 10, x - 20, z + 10)) {
            module(level, clip, "citadel_descent_shaft", origin.offset(-40, -6, -10), Rotation.NONE);
            module(level, clip, "citadel_descent_light", origin.offset(-40, 42, -10), Rotation.NONE);
        }
        if (!clip.intersects(x - 33, z - 33, x + 33, z + 33)) return;
        module(level, clip, "citadel_floor_center", origin.offset(-10, -5, -10), Rotation.NONE);
        for (var rotation : Rotation.values()) {
            module(level, clip, "citadel_quadrant", origin.below(5), rotation);
            var tip = origin.offset(new BlockPos(16, 43, 16).rotate(rotation));
            module(level, clip, "citadel_finial", tip, rotation);
        }
        module(level, clip, "citadel_oculus", origin.offset(-10, 29, -10), Rotation.NONE);
        module(level, clip, "citadel_bell_shrine", origin.offset(-5, 0, -20), Rotation.NONE);
    }

    /// All rotations pivot around the local template origin.
    private static void module(WorldGenLevel level, BoundingBox clip, String name, BlockPos origin, Rotation rotation) {
        MarineStructureTemplate.place(level, "shoal/citadel/" + name, origin, rotation, clip);
    }
}
