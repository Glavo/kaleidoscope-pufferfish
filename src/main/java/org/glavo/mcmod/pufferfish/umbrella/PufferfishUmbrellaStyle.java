// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.umbrella;

import org.glavo.mcmod.pufferfish.PufferfishMaterial;
import org.jetbrains.annotations.NotNullByDefault;

import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaConfig.*;

/// Handling, charge time and combo cadence for each umbrella school.
@NotNullByDefault
public enum PufferfishUmbrellaStyle {
    /// Light thrusts and evasive steps.
    RANGER,
    /// Heavy sweeps, shockwaves and plunging strikes.
    TITAN,
    /// Light footwork with radiant or void finishers.
    PHANTOM;

    /// Maps a skin to its school.
    public static PufferfishUmbrellaStyle of(PufferfishMaterial material) {
        return switch (material) {
            case HEAVY -> TITAN;
            case VOID, RADIANT -> PHANTOM;
            default -> RANGER;
        };
    }

    /// Total held ticks needed to charge the release.
    public int chargeTicks() {
        return this == TITAN ? 20 : 16;
    }

    /// Ticks available to continue a charged sequence.
    public int comboWindow() {
        return value(this == TITAN ? HEAVY_COMBO_WINDOW : COMBO_WINDOW);
    }
}
