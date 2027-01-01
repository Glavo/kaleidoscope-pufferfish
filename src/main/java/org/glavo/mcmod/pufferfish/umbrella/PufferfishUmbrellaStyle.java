// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.umbrella;

import net.minecraft.world.entity.player.Player;
import org.glavo.mcmod.pufferfish.PufferfishMaterial;
import org.jetbrains.annotations.NotNullByDefault;

import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaConfig.*;

/// Handling, charge time and combo cadence for each umbrella school.
@NotNullByDefault
public enum PufferfishUmbrellaStyle {
    /// A thrust followed by one wide rising sweep.
    RANGER(3, 120, 0.55F, 0.35),
    /// A shield push followed by a heavy descending cleave.
    TITAN(3.4, 150, 0.65F, 0.9),
    /// A high thrust followed by a crisp diagonal sweep.
    PHANTOM(3, 100, 0.55F, 0.35);

    /// Maximum distance to a secondary target.
    final double sweepRadius;
    /// Full horizontal angle in degrees for both hit detection and particle trails.
    public final int sweepDegrees;
    /// Fraction of attack damage applied per secondary hit.
    final float sweepDamage;
    /// Lateral impulse imparted to a secondary target.
    final double sweepKnockback;

    /// Defines the folded blade's striking arc.
    PufferfishUmbrellaStyle(double radius, int degrees, float damage, double knockback) {
        sweepRadius = radius;
        sweepDegrees = degrees;
        sweepDamage = damage;
        sweepKnockback = knockback;
    }

    /// All three schools open with a thrust and sweep on the second cut.
    public boolean sweeps(PufferfishUmbrellaMove move) {
        return move == PufferfishUmbrellaMove.COMBO_2;
    }

    /// Only the heavy blade cuts from the opposite shoulder toward the weapon hand.
    public boolean reverseCut(PufferfishUmbrellaMove move) {
        return move == PufferfishUmbrellaMove.COMBO_2 && this == TITAN;
    }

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

    /// Duration in ticks of the visible retraction window and combo chain.
    public int comboWindow() {
        return value(this == TITAN ? HEAVY_COMBO_WINDOW : COMBO_WINDOW);
    }

    /// Last tick to follow up, measured from the previous cut.
    public int comboWindow(Player player) {
        return comboWindow();
    }
}
