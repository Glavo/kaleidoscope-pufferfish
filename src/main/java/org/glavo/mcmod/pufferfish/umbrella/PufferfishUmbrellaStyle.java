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
    /// A thrust followed by one wide rising sweep.
    RANGER(3, 120, 0.55F, 0.35),
    /// A shield push followed by a heavy descending cleave.
    TITAN(3.4, 150, 0.65F, 0.9),
    /// Two opposing cuts share the light sweep's secondary damage.
    PHANTOM(3, 100, 0.275F, 0.18);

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

    /// Only the crystal blade cuts across the body on its first stroke.
    public boolean sweeps(PufferfishUmbrellaMove move) {
        return move == PufferfishUmbrellaMove.COMBO_2 || this == PHANTOM && move == PufferfishUmbrellaMove.COMBO_1;
    }

    /// A reverse cut moves from the opposite shoulder toward the weapon hand.
    public boolean reverseCut(PufferfishUmbrellaMove move) {
        return move == PufferfishUmbrellaMove.COMBO_2 && this != RANGER;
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

    /// Last tick to follow up, measured from the previous cut and including attack recovery.
    public int comboWindow(Player player) {
        int recovery = Mth.ceil(PufferfishUmbrellaMove.COMBO_CHARGE * player.getCurrentItemAttackStrengthDelay() - 0.5F);
        int limit = value(this == TITAN ? HEAVY_COMBO_WINDOW : COMBO_WINDOW);
        return Math.min(limit, Mth.clamp(recovery, 1, limit) + value(COMBO_GRACE));
    }
}
