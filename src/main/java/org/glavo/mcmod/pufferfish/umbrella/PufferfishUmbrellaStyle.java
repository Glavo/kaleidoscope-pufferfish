// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.umbrella;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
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

    /// Last tick to follow up, measured from the previous cut and including attack recovery.
    public int comboWindow(Player player) {
        int recovery = Mth.ceil(PufferfishUmbrellaMove.COMBO_CHARGE * player.getCurrentItemAttackStrengthDelay() - 0.5F);
        int limit = value(this == TITAN ? HEAVY_COMBO_WINDOW : COMBO_WINDOW);
        return Math.min(limit, Mth.clamp(recovery, 1, limit) + value(COMBO_GRACE));
    }
}
