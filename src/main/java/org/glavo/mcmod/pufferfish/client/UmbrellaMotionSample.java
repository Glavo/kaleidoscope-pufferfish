// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import net.minecraft.util.Mth;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle;
import org.jetbrains.annotations.NotNullByDefault;

import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove.*;
import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle.*;

/// A single frame of the same strike for the arm, grip, canopy and ribs.
@NotNullByDefault
public record UmbrellaMotionSample(float open, float spinAngleDeg, float flashOpen,
                                    PufferfishUmbrellaMove move, PufferfishUmbrellaStyle style,
                                    float swingProgress, float guard) {
    /// Smooth acceleration between two normalized times.
    static float ease(float t, float start, float end) {
        float x = Mth.clamp((t - start) / (end - start), 0, 1);
        return x * x * (3 - 2 * x);
    }

    /// The heavy windup spends more time overhead before the downstroke.
    static float apex(PufferfishUmbrellaStyle style) {
        return style == TITAN ? 0.56F : style == PHANTOM ? 0.39F : 0.43F;
    }

    /// The shaft turns independently of the hand. Opening flashes never change the saved component.
    public static UmbrellaMotionSample frame(float open, PufferfishUmbrellaStyle style, PufferfishUmbrellaMove move,
                                             float t, float guard, float spinDegrees) {
        float peak = apex(style);
        float flash = move.finisher() ? (style == TITAN ? 0.55F : 0.65F)
                * ease(t, peak - 0.16F, peak) * (1 - ease(t, peak, peak + 0.26F)) : 0;
        float turns = switch (move) {
            case COMBO_2 -> style == PHANTOM ? -360 : style == TITAN ? -180 : 180;
            case COMBO_3 -> style == PHANTOM ? 540 : 360;
            case RIPOSTE -> 540;
            case AIR_VAULT -> style == TITAN ? 0 : 180;
            case OPEN_SWEEP -> style == TITAN ? 90 : 240;
            default -> 0;
        };
        float twist = turns * ease(t, 0.08F, peak + 0.23F);
        // Finish with the hook facing its resting direction, even after a half turn.
        twist += (360 * Math.round(turns / 360) - turns) * ease(t, peak + 0.23F, 1);
        return new UmbrellaMotionSample(open, spinDegrees + twist, flash, move, style, t, guard);
    }

    /// Half bloom only widens the cloth. It never tilts the shaft out of the strike.
    public float canopy() {
        return Math.max(open, flashOpen);
    }

    /// Draw-back phase before the arm extends.
    float windup() {
        float crest = apex(style) * 0.43F;
        return ease(swingProgress, 0, crest) * (1 - ease(swingProgress, crest, apex(style)));
    }

    /// Contact and recovery weight.
    float strike() {
        float peak = apex(style);
        return ease(swingProgress, peak * 0.43F, peak) * (1 - ease(swingProgress, peak, 1));
    }

    /// Forward displacement relative to a full light thrust.
    float reach() {
        float amplitude = switch (move) {
            case LIGHT_POKE -> 0.42F;
            case COMBO_2 -> 0.52F;
            case COMBO_3 -> 1.14F;
            case RIPOSTE -> 1.24F;
            case OPEN_SWEEP -> style == TITAN ? 0.84F : 0.36F;
            case AIR_VAULT -> 0.82F;
            default -> 1;
        };
        return amplitude * strike() - (style == TITAN ? 0.26F : 0.14F) * windup();
    }

    /// Signed diagonal travel from preparation through follow-through.
    float sweep() {
        float t = swingProgress;
        float peak = apex(style);
        float arc = ease(t, 0, peak * 0.48F) - 2 * ease(t, peak * 0.48F, peak + 0.21F)
                + ease(t, peak + 0.21F, 1);
        return switch (move) {
            case COMBO_2 -> style == TITAN ? -arc : style == PHANTOM ? 1.16F * arc : arc;
            case OPEN_SWEEP -> style == TITAN ? 0 : 0.94F * arc;
            case AIR_VAULT -> style == TITAN ? 0 : -0.68F * arc;
            case RIPOSTE -> style == TITAN ? 0 : 0.48F * arc;
            default -> 0;
        };
    }

    /// Extra vertical travel for rising cuts and plunging blows.
    float lift() {
        if (style == TITAN && (move == AIR_VAULT || move.finisher())) {
            return (move == AIR_VAULT ? 1.35F : 1) * windup() - 0.52F * strike();
        }
        return switch (move) {
            case COMBO_2 -> -0.75F * sweep();
            case AIR_VAULT, RIPOSTE -> 0.80F * strike() - 0.62F * windup();
            case COMBO_1 -> style == TITAN ? -0.4F * windup() : -0.24F * windup();
            default -> 0;
        };
    }
}
