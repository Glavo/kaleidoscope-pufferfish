// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import net.minecraft.util.Mth;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle;
import org.jetbrains.annotations.NotNullByDefault;

import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove.*;
import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle.*;

/// Continuous wrist, shoulder and cloth channels shared by both camera views.
@NotNullByDefault
public record UmbrellaMotionSample(float open, float spinAngleDeg, float flashOpen,
                                   PufferfishUmbrellaMove move, PufferfishUmbrellaStyle style,
                                   float swingProgress, float guard, float windup, float strike,
                                   float reach, float sweep, float lift) {
    /// Smooth acceleration between two normalized times.
    static float ease(float t, float start, float end) {
        float x = Mth.clamp((t - start) / (end - start), 0, 1);
        return x * x * (3 - 2 * x);
    }

    /// A short preparation leaves most of the stroke for follow-through and recovery.
    static float apex(PufferfishUmbrellaStyle style) {
        return style == TITAN ? 0.36F : style == PHANTOM ? 0.26F : 0.29F;
    }

    /// The wrist leads the cut. The shaft continues turning as the arm comes back around.
    public static UmbrellaMotionSample frame(float open, PufferfishUmbrellaStyle style, PufferfishUmbrellaMove move,
                                             float t, float guard, float spinDegrees) {
        boolean heavy = style == TITAN;
        boolean phantom = style == PHANTOM;
        float peak = apex(style);
        float draw = peak * 0.43F;
        float windup = ease(t, 0, draw) * (1 - ease(t, draw, peak));
        float strike = ease(t, draw * 0.72F, peak) * (1 - ease(t, peak + 0.045F, 1));
        float follow = ease(t, peak, peak + 0.23F) * (1 - ease(t, peak + 0.23F, 1));
        float arc = ease(t, 0, draw) - 2 * ease(t, draw, 2 * peak - draw) + ease(t, 2 * peak - draw, 1);
        float flash = move.finisher() ? (heavy ? 0.55F : 0.65F)
                * ease(t, peak - 0.15F, peak) * (1 - ease(t, peak, peak + 0.27F)) : 0;
        float turns = switch (move) {
            case COMBO_2 -> phantom ? -360 : heavy ? -180 : 180;
            case COMBO_3 -> phantom ? 540 : 360;
            case RIPOSTE -> 540;
            case AIR_VAULT -> heavy ? 0 : 180;
            case OPEN_SWEEP -> heavy ? 90 : 240;
            default -> 0;
        };
        float twist = turns * ease(t, 0, peak + 0.22F);
        // Carry the hook around in the same direction through recovery.
        float settle = Math.abs(turns) < 180 ? 0 : Math.signum(turns) * (float) Math.ceil(Math.abs(turns) / 360) * 360;
        twist += (settle - turns) * ease(t, peak + 0.04F, 1);
        float extension = switch (move) {
            case LIGHT_POKE -> 0.38F;
            case COMBO_2 -> 0.62F;
            case COMBO_3 -> 1.08F;
            case RIPOSTE -> 1.15F;
            case OPEN_SWEEP -> heavy ? 0.87F : 0.46F;
            case AIR_VAULT -> 0.82F;
            default -> 1;
        };
        float reach = extension * strike - (heavy ? 0.2F : 0.11F) * windup - 0.13F * follow;
        float sweep = switch (move) {
            case COMBO_1 -> heavy ? 0 : 0.26F * windup - 0.14F * strike + 0.3F * follow;
            case COMBO_2 -> heavy ? -arc : phantom ? 1.13F * arc : arc;
            case COMBO_3 -> heavy ? 0 : -0.47F * windup + 0.45F * follow;
            case RIPOSTE -> heavy ? 0 : 0.64F * arc;
            case OPEN_SWEEP -> heavy ? 0 : 0.89F * arc;
            case AIR_VAULT -> heavy ? 0 : -0.72F * arc;
            case LIGHT_POKE -> 0.22F * open * arc;
            default -> 0;
        };
        float lift = switch (move) {
            case COMBO_1 -> -0.45F * windup + 0.10F * strike - 0.32F * follow;
            case COMBO_2 -> -0.64F * sweep - 0.26F * follow;
            case COMBO_3 -> heavy ? windup - 0.51F * strike : 0.52F * windup - 0.38F * follow;
            case RIPOSTE, AIR_VAULT -> heavy ? 1.28F * windup - 0.58F * strike
                    : 0.64F * strike - 0.55F * windup + 0.3F * follow;
            case OPEN_SWEEP -> 0.24F * windup + 0.23F * follow;
            default -> 0;
        };
        if (move == LIGHT_POKE) strike *= 0.42F;
        return new UmbrellaMotionSample(open, spinDegrees + twist, flash, move, style, t, guard,
                windup, strike, reach, sweep, lift);
    }

    /// Cross-fade an interrupted stroke without taking the long way around the shaft.
    UmbrellaMotionSample blendFrom(UmbrellaMotionSample from, float weight) {
        return new UmbrellaMotionSample(open, Mth.rotLerp(weight, from.spinAngleDeg, spinAngleDeg),
                Mth.lerp(weight, from.flashOpen, flashOpen), move, style, swingProgress, guard,
                Mth.lerp(weight, from.windup, windup), Mth.lerp(weight, from.strike, strike),
                Mth.lerp(weight, from.reach, reach), Mth.lerp(weight, from.sweep, sweep), Mth.lerp(weight, from.lift, lift));
    }

    /// Half bloom only widens the cloth. It never tilts the shaft out of the strike.
    public float canopy() {
        return Math.max(open, flashOpen);
    }
}
