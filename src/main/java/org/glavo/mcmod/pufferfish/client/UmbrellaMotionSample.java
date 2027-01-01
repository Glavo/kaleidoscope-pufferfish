// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import net.minecraft.util.Mth;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle.*;

/// One graceful stroke sampled in the wielder's local frame. Waist and wrist angles are in degrees.
@NotNullByDefault
public record UmbrellaMotionSample(float open, float spinAngleDeg, float flashOpen,
                                   PufferfishUmbrellaMove move, PufferfishUmbrellaStyle style,
                                   float swingProgress, float guard, float windup, float strike,
                                   float reach, float sweep, float lift, float waist, float wrist, UmbrellaGrip grip) {
    /// Smooth acceleration between two normalized times.
    static float ease(float t, float start, float end) {
        float x = Mth.clamp((t - start) / (end - start), 0, 1);
        return x * x * (3 - 2 * x);
    }

    /// Fast outward release that settles softly at the apex.
    static float easeOutCubic(float u) {
        float c = Mth.clamp(u, 0, 1);
        float inv = 1 - c;
        return 1 - inv * inv * inv;
    }

    /// Slow-departing, smooth-settling quadratic curve so the retracted window lingers clearly.
    static float easeInOutQuad(float u) {
        float c = Mth.clamp(u, 0, 1);
        return c < 0.5F ? 2 * c * c : 1 - (-2 * c + 2) * (-2 * c + 2) * 0.5F;
    }

    /// Normalized outward strike phase ending at {@code peak}.
    static float out(float t, float peak) {
        if (t <= 0) return 0;
        if (t >= peak) return 1;
        return easeOutCubic(t / peak);
    }

    /// Normalized return phase beginning at {@code holdEnd}.
    static float settle(float t, float holdEnd) {
        if (t <= holdEnd) return 0;
        if (t >= 1) return 1;
        return easeInOutQuad((t - holdEnd) / (1 - holdEnd));
    }

    /// Asymmetric two-stage envelope: quick extension, brief poised hold, lingering smooth return.
    static float holdBack(float t, float peak, float holdEnd) {
        if (t <= 0 || t >= 1) return 0;
        if (t < peak) return out(t, peak);
        if (t <= holdEnd) return 1;
        return 1 - settle(t, holdEnd);
    }

    /// Single-arc envelope without multi-segment overshoot.
    private static float arcValue(float t, float poiseEnd, float strikeEnd, float holdEnd,
                                  float startVal, float endVal) {
        if (t <= 0 || t >= 1) return 0;
        if (t < poiseEnd) return Mth.lerp(easeInOutQuad(t / poiseEnd), 0, startVal);
        if (t < strikeEnd) return Mth.lerp(easeOutCubic((t - poiseEnd) / (strikeEnd - poiseEnd)), startVal, endVal);
        if (t <= holdEnd) return endVal;
        return Mth.lerp(easeInOutQuad((t - holdEnd) / (1 - holdEnd)), endVal, 0);
    }

    /// Samples a standalone move starting from the idle guard.
    public static UmbrellaMotionSample frame(float open, PufferfishUmbrellaStyle style, PufferfishUmbrellaMove move,
                                             float t, float guard, float spinDegrees) {
        return frame(open, style, move, t, guard, spinDegrees, null, 0F);
    }

    /// Samples both camera views from a shared move timeline, continuing smoothly from an entry pose if chained.
    public static UmbrellaMotionSample frame(float open, PufferfishUmbrellaStyle style, PufferfishUmbrellaMove move,
                                             float t, float guard, float spinDegrees,
                                             @Nullable UmbrellaGrip entryGrip, float entrySpin) {
        boolean heavy = style == TITAN;
        boolean phantom = style == PHANTOM;
        float duration = Math.max(1.0F, move.duration(style));
        float peak = Math.min(0.65F, move.strikeTicks(style) / duration);
        float hold = Math.min(0.80F, move.holdEndTicks(style) / duration);
        float hb = holdBack(t, peak, hold);
        float windup = ease(t, 0, peak * 0.45F) * (1 - ease(t, peak * 0.45F, peak));
        float strike = switch (move) {
            case WIND_READY -> 0;
            case LIGHT_POKE -> 0.45F * hb;
            default -> hb;
        };
        float flash = 0;
        if (move.finisher()) {
            float amp = switch (style) {
                case RANGER -> 0.52F;
                case TITAN -> 0.48F;
                case PHANTOM -> 0.56F;
            };
            flash = amp * ease(t, peak * 0.70F, Math.min(hold, peak * 1.15F))
                    * (1 - ease(t, hold, Math.min(0.85F, hold + 0.30F)));
        }
        float reach = 0;
        float arc = 0;
        float lift = 0;
        float waist = 0;
        float wrist = 0;
        float turn = 0;
        float poise = peak * 0.25F;
        switch (move) {
            case LIGHT_POKE -> {
                reach = 0.48F * hb;
                lift = 0.14F * hb;
                waist = -6F * hb;
                wrist = 10F * hb;
            }
            case COMBO_1 -> {
                if (heavy) {
                    reach = 0.90F * hb;
                    lift = -0.10F * hb;
                    waist = -14F * hb;
                    wrist = -6F * hb;
                } else if (phantom) {
                    reach = 0.92F * hb;
                    lift = 0.14F * hb;
                    waist = -12F * hb;
                    wrist = 8F * hb;
                    turn = -180F * ease(t, 0.04F, Math.min(0.85F, hold + 0.25F));
                } else {
                    reach = 0.92F * hb;
                    lift = 0.12F * hb;
                    waist = -12F * hb;
                    wrist = 8F * hb;
                }
            }
            case COMBO_2 -> {
                if (heavy) {
                    reach = 0.78F * hb;
                    arc = arcValue(t, poise, peak, hold, -0.48F, 0.48F);
                    lift = arcValue(t, poise, peak, hold, 0.52F, -0.32F);
                    waist = arcValue(t, poise, peak, hold, -10F, 14F);
                    wrist = arcValue(t, poise, peak, hold, 18F, -14F);
                    turn = -90F * hb;
                } else if (phantom) {
                    reach = 0.76F * hb;
                    arc = arcValue(t, poise, peak, hold, 0.45F, -0.45F);
                    lift = arcValue(t, poise, peak, hold, -0.20F, 0.44F);
                    waist = arcValue(t, poise, peak, hold, 8F, -14F);
                    wrist = 14F * hb;
                    turn = 360F * ease(t, 0.04F, Math.min(0.85F, hold + 0.30F));
                } else {
                    reach = 0.76F * hb;
                    arc = arcValue(t, poise, peak, hold, 0.45F, -0.45F);
                    lift = arcValue(t, poise, peak, hold, -0.18F, 0.38F);
                    waist = arcValue(t, poise, peak, hold, 8F, -14F);
                    wrist = 12F * hb;
                    turn = 180F * ease(t, 0.04F, Math.min(0.85F, hold + 0.25F));
                }
            }
            case COMBO_3, RIPOSTE -> {
                if (heavy) {
                    reach = 0.88F * hb;
                    lift = arcValue(t, poise, peak, hold, 0.72F, -0.35F);
                    waist = -12F * hb;
                    wrist = arcValue(t, poise, peak, hold, 24F, -18F);
                } else {
                    reach = 0.94F * hb;
                    lift = 0.08F * hb;
                    waist = -14F * hb;
                    wrist = 6F * hb;
                    float spin = phantom || move == PufferfishUmbrellaMove.RIPOSTE ? 540F : 360F;
                    turn = spin * ease(t, 0.06F, Math.min(0.88F, hold + 0.35F));
                }
            }
            case AIR_VAULT -> {
                if (heavy) {
                    reach = 0.85F * hb;
                    lift = arcValue(t, poise, peak, hold, 0.65F, -0.38F);
                    waist = -10F * hb;
                    wrist = arcValue(t, poise, peak, hold, 22F, -16F);
                } else {
                    float dir = phantom ? 1F : -1F;
                    reach = 0.72F * hb;
                    arc = arcValue(t, poise, peak, hold, -0.30F * dir, 0.36F * dir);
                    lift = arcValue(t, poise, peak, hold, -0.20F, 0.58F);
                    waist = 10F * dir * hb;
                    wrist = 14F * hb;
                    turn = 180F * ease(t, 0.06F, Math.min(0.82F, hold + 0.30F));
                }
            }
            case OPEN_SWEEP -> {
                float dir = phantom ? -1F : 1F;
                reach = 0.52F * hb;
                arc = arcValue(t, poise, peak, hold, 0.28F * dir, -0.38F * dir);
                lift = 0.12F * hb;
                waist = -10F * dir * hb;
                turn = heavy ? 90F * hb : (phantom ? -210F : 210F) * ease(t, 0.06F, 0.88F);
            }
            case WIND_READY -> {}
        }
        return new UmbrellaMotionSample(open, spinDegrees + entrySpin + turn, flash, move, style, t, guard,
                windup, strike, reach, arc, lift, waist, wrist, UmbrellaGrip.folded(t, style, move, entryGrip));
    }

    /// Returns a copy with a subtle forward twitch applied to the grip for an early uncharged click.
    UmbrellaMotionSample withNudge(float amount) {
        return new UmbrellaMotionSample(open, spinAngleDeg, flashOpen, move, style, swingProgress, guard,
                windup, strike, reach, sweep, lift, waist, wrist, grip.nudge(amount));
    }

    /// Leading shoulder rotation about the waist, clamped to a natural torso twist.
    float turn(float side) {
        return Mth.clamp(waist, -16F, 16F) * side * Mth.DEG_TO_RAD * (1 - guard);
    }

    /// Keeps a relaxed arm at rest and lifts cleanly into the overhead open shelter or strike.
    float armPitch(float aim, float gait, float glide) {
        float base = Mth.lerp(open, -0.28F + gait, -1.84F - 0.25F * glide);
        float target = Mth.lerp(open, aim - 1.49F, 0.35F * aim - 1.37F);
        return Mth.lerp(guard, Mth.lerp(reach, base, target) - 0.42F * lift, aim * 0.72F - 1.52F);
    }

    /// Balances overhead canopy clearance against natural sweeping shoulder follow-through.
    float armYaw(float side) {
        return Mth.lerp(guard, turn(side) * 0.32F - side * (0.08F + 0.14F * open - 0.82F * sweep), -side * 0.19F);
    }

    /// Adds slight hip clearance at rest and gentle banking into sweeps.
    float armRoll(float side) {
        return side * (0.12F * (1 - open) * (1 - reach) - 0.16F * sweep - 0.12F * guard);
    }

    /// Blade pitch relative to the wrist, keeping open idle vertical overhead.
    float shaftPitch() {
        float folded = -45 - 34 * reach + wrist;
        float raised = 1 - (style == TITAN ? 44 : 28) * strike;
        return Mth.lerp(guard, Mth.lerp(open, folded, raised), -88) * Mth.DEG_TO_RAD;
    }

    /// Keeps the raised canopy tilted slightly outward while banking softly through cuts.
    float shaftRoll(float side) {
        return side * Mth.lerp(open, -12 * sweep, 11 - 16 * sweep) * (1 - guard) * Mth.DEG_TO_RAD;
    }

    /// Half bloom opens the canopy smoothly without tilting the shaft off axis.
    public float canopy() {
        return Math.max(open, flashOpen);
    }
}
