// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import net.minecraft.util.Mth;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle;
import org.jetbrains.annotations.NotNullByDefault;

import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove.*;
import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle.*;

/// One continuous stroke in the wielder's local frame. Waist and wrist angles are in degrees.
@NotNullByDefault
public record UmbrellaMotionSample(float open, float spinAngleDeg, float flashOpen,
                                   PufferfishUmbrellaMove move, PufferfishUmbrellaStyle style,
                                   float swingProgress, float guard, float windup, float strike,
                                   float reach, float sweep, float lift, float waist, float wrist) {
    /// Smooth acceleration between two normalized times.
    static float ease(float t, float start, float end) {
        float x = Mth.clamp((t - start) / (end - start), 0, 1);
        return x * x * (3 - 2 * x);
    }

    /// Contact is early enough to leave time for the return flourish.
    static float apex(PufferfishUmbrellaStyle style) {
        return style == TITAN ? 0.32F : style == PHANTOM ? 0.23F : 0.26F;
    }

    /// A Hermite spline through preparation, contact, follow-through and return.
    /// Each knot shares a velocity with its neighbors; only the two ends come to rest.
    @NotNullByDefault
    private record Stroke(float t, float hit) {
        /// Interpolates one channel with velocities scaled to the unequal time intervals.
        float path(float draw, float contact, float follow, float back) {
            float start = 0.42F * hit;
            float end = hit + 0.18F;
            float turn = hit + 0.43F;
            float a = contact / hit;
            float b = (follow - draw) / (end - start);
            float c = (back - contact) / (turn - hit);
            float d = -follow / (1 - end);
            if (t < start) return segment(0, start, 0, draw, 0, a);
            if (t < hit) return segment(start, hit, draw, contact, a, b);
            if (t < end) return segment(hit, end, contact, follow, b, c);
            if (t < turn) return segment(end, turn, follow, back, c, d);
            return segment(turn, 1, back, 0, d, 0);
        }

        /// Cubic interpolation with velocity expressed per complete stroke.
        private float segment(float start, float end, float p, float q, float v, float w) {
            float x = (t - start) / (end - start);
            return Mth.lerp(x * x * (3 - 2 * x), p, q) + x * (1 - x) * (end - start) * ((1 - x) * v - x * w);
        }
    }

    /// Light cuts sweep in opposite directions. The last stroke coils inward before opening.
    public static UmbrellaMotionSample frame(float open, PufferfishUmbrellaStyle style, PufferfishUmbrellaMove move,
                                             float t, float guard, float spinDegrees) {
        boolean heavy = style == TITAN;
        boolean phantom = style == PHANTOM;
        float peak = apex(style);
        var stroke = new Stroke(t, peak);
        float windup = ease(t, 0, peak * 0.4F) * (1 - ease(t, peak * 0.4F, peak));
        float strike = ease(t, 0, peak) * (1 - ease(t, peak + 0.04F, 0.94F));
        float flash = move.finisher() ? (heavy ? 0.55F : 0.65F)
                * ease(t, peak - 0.13F, peak) * (1 - ease(t, peak, peak + 0.23F)) : 0;
        float reach = 0;
        float arc = 0;
        float lift = 0;
        float waist = 0;
        float wrist = 0;
        float turns = 0;
        switch (move) {
            case LIGHT_POKE -> {
                reach = stroke.path(0.02F, 0.56F, 0.4F, 0.13F);
                arc = stroke.path(0.18F, 0, -0.16F, 0.04F);
                lift = stroke.path(0.12F, 0.32F, 0.05F, -0.10F);
                waist = stroke.path(4, -12, -9, 0);
                wrist = stroke.path(-16, 13, 5, -12);
                strike *= 0.42F;
            }
            case COMBO_1 -> {
                reach = stroke.path(0.16F, 1, 0.86F, 0.43F);
                arc = stroke.path(0.32F, 0, -0.18F, 0.52F);
                lift = stroke.path(0.36F, 0.05F, 0.24F, -0.08F);
                waist = stroke.path(9, -27, -20, 8);
                wrist = stroke.path(30, 0, 9, -6);
            }
            case COMBO_2 -> {
                reach = stroke.path(0.4F, 0.91F, 0.82F, 0.42F);
                arc = stroke.path(0.96F, -0.22F, -1, -0.67F) * (heavy ? -1 : phantom ? 1.12F : 1);
                lift = stroke.path(0.04F, 0.19F, 0.77F, 0.55F) * (heavy ? -0.74F : 1);
                waist = stroke.path(26, -12, -37, -6) * (heavy ? -1 : 1);
                wrist = stroke.path(-6, 1, 16, 38) * (heavy ? -1 : 1);
                turns = phantom ? -360 : heavy ? -180 : 180;
            }
            case COMBO_3, RIPOSTE, AIR_VAULT -> {
                boolean rising = move != COMBO_3;
                reach = stroke.path(0.54F, 1, 0.82F, 0.36F);
                arc = stroke.path(-0.72F, 0, 0.80F, 0.48F);
                lift = rising ? stroke.path(-0.63F, 0.31F, 1.03F, 0.52F) : stroke.path(0.90F, 0, -0.16F, 0.37F);
                waist = stroke.path(-18, -31, 15, 21);
                wrist = rising ? stroke.path(-17, 8, 25, 11) : stroke.path(38, 0, -17, 17);
                if (heavy) {
                    arc *= 0.25F;
                    lift = stroke.path(1.32F, -0.18F, -0.58F, 0.05F);
                    wrist = stroke.path(45, -12, -22, 8);
                }
                turns = move == AIR_VAULT ? 180 : phantom || move == RIPOSTE ? 540 : 360;
            }
            case OPEN_SWEEP -> {
                reach = stroke.path(0.04F, 0.84F, 0.61F, 0.12F);
                arc = stroke.path(0.86F, 0.08F, -0.91F, -0.44F) * (heavy ? 0.38F : 1);
                lift = stroke.path(0.26F, 0.11F, 0.33F, 0.46F);
                waist = stroke.path(18, -16, -31, -7);
                turns = heavy ? 90 : 240;
            }
            case WIND_READY -> {}
        }
        float turn = turns * ease(t, 0, peak + 0.21F);
        float finish = Math.round(Math.abs(turns) / 360) * Math.signum(turns) * 360;
        turn += (finish - turns) * ease(t, peak + 0.04F, 1);
        return new UmbrellaMotionSample(open, spinDegrees + turn, flash, move, style, t, guard,
                windup, strike, reach, arc, lift, waist, wrist);
    }

    /// Cross-fade an interrupted stroke without taking the long way around the shaft.
    UmbrellaMotionSample blendFrom(UmbrellaMotionSample from, float weight) {
        return new UmbrellaMotionSample(open, Mth.rotLerp(weight, from.spinAngleDeg, spinAngleDeg),
                Mth.lerp(weight, from.flashOpen, flashOpen), move, style, swingProgress, guard,
                Mth.lerp(weight, from.windup, windup), Mth.lerp(weight, from.strike, strike),
                Mth.lerp(weight, from.reach, reach), Mth.lerp(weight, from.sweep, sweep), Mth.lerp(weight, from.lift, lift),
                Mth.lerp(weight, from.waist, waist), Mth.lerp(weight, from.wrist, wrist));
    }

    /// Leave the wrist on the side from which the next cut begins. Ease back only if the player pauses.
    UmbrellaMotionSample recover(float age, int duration) {
        if (move != COMBO_1 && move != COMBO_2) return this;
        float weight = ease(swingProgress, 0.48F, 0.93F) * (1 - ease(age, duration, duration + 4));
        if (weight == 0) return this;
        boolean outside = move == COMBO_1;
        float side = (style == TITAN ? -1 : 1) * (outside ? 1 : -1);
        return new UmbrellaMotionSample(open, spinAngleDeg, flashOpen, move, style, swingProgress, guard,
                windup + weight * 0.32F, strike, Mth.lerp(weight, reach, outside ? 0.36F : 0.48F),
                Mth.lerp(weight, sweep, 0.54F * side), Mth.lerp(weight, lift, outside ? 0.05F : 0.58F),
                Mth.lerp(weight, waist, 14 * side), Mth.lerp(weight, wrist, outside ? -6 : 22));
    }

    /// Leading shoulder rotation about the waist, mirrored with the main hand.
    float turn(float side) {
        return side * waist * Mth.DEG_TO_RAD * (1 - guard);
    }

    /// Keep a low resting hand and lift the wrist through the cut.
    float armPitch(float aim, float gait, float glide) {
        float base = Mth.lerp(open, -0.28F + gait, -1.84F - 0.25F * glide);
        float target = Mth.lerp(open, aim - 1.49F, 0.35F * aim - 1.37F);
        return Mth.lerp(guard, Mth.lerp(reach, base, target) - 0.48F * lift, aim * 0.72F - 1.52F);
    }

    /// The forearm crosses the body while the shoulder leads the change of direction.
    float armYaw(float side) {
        return Mth.lerp(guard, turn(side) * 0.32F - side * (0.08F + 0.14F * open - 0.9F * sweep), -side * 0.19F);
    }

    /// Leave a little clearance between the resting sleeve and hip.
    float armRoll(float side) {
        return side * (0.12F * (1 - open) * (1 - reach) - 0.18F * sweep - 0.12F * guard);
    }

    /// Blade angle relative to the wrist, accounting for the vanilla hand layer's quarter turn.
    float shaftPitch() {
        float folded = -45 - 39 * reach + wrist;
        float raised = 1 - (style == TITAN ? 59 : 38) * strike;
        return Mth.lerp(guard, Mth.lerp(open, folded, raised), -88) * Mth.DEG_TO_RAD;
    }

    /// The edge leads the wrist through a rising cut or a high circular sweep.
    float shaftRoll(float side) {
        return side * Mth.lerp(open, -13 * sweep, 11 - 19 * sweep) * (1 - guard) * Mth.DEG_TO_RAD;
    }

    /// Half bloom only widens the paper. It never tilts the shaft out of the strike.
    public float canopy() {
        return Math.max(open, flashOpen);
    }
}
