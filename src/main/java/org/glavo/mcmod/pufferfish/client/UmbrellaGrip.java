// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.util.Mth;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle.*;

/// Camera-space hand position and shaft orientation. Positive yaw points across the body.
@NotNullByDefault
record UmbrellaGrip(float x, float y, float depth, float yaw, float elevation, float roll) {
    /// Relaxed, tip-up bamboo guard.
    private static final UmbrellaGrip LIGHT = new UmbrellaGrip(0.46F, -0.34F, 0.72F, 4F, 44F, 0F);
    /// Low, steady iron stance outside the center sight line.
    private static final UmbrellaGrip HEAVY = new UmbrellaGrip(0.48F, -0.38F, 0.75F, 6F, 38F, 0F);
    /// High, airy crystal stance near the outside shoulder.
    private static final UmbrellaGrip CRYSTAL = new UmbrellaGrip(0.48F, -0.31F, 0.70F, -4F, 48F, 0F);
    /// Open canopy resting above and to the outside of the crosshair.
    private static final UmbrellaGrip OPEN_IDLE = new UmbrellaGrip(0.50F, -0.16F, 0.62F, -6F, 88F, 0F);

    /// Samples a folded-weapon path starting from the idle guard.
    static UmbrellaGrip folded(float t, PufferfishUmbrellaStyle style, PufferfishUmbrellaMove move) {
        return folded(t, style, move, null);
    }

    /// Samples a folded-weapon path, flowing directly from {@code entryGrip} when chained mid-retraction.
    static UmbrellaGrip folded(float t, PufferfishUmbrellaStyle style, PufferfishUmbrellaMove move,
                               @Nullable UmbrellaGrip entryGrip) {
        var rest = switch (style) {
            case RANGER -> LIGHT;
            case TITAN -> HEAVY;
            case PHANTOM -> CRYSTAL;
        };
        if (t >= 1) return rest;
        if (t <= 0) return entryGrip != null ? entryGrip : rest;
        float duration = Math.max(1.0F, move.duration(style));
        float strikeEnd = Math.min(0.65F, move.strikeTicks(style) / duration);
        float holdEnd = Math.min(0.80F, move.holdEndTicks(style) / duration);
        if (move == PufferfishUmbrellaMove.LIGHT_POKE) {
            return flow(rest, new UmbrellaGrip(0.34F, -0.34F, 0.92F, 12F, 24F, 0F),
                    t, strikeEnd, holdEnd, entryGrip);
        }
        return switch (style) {
            case RANGER -> ranger(t, move, strikeEnd, holdEnd, entryGrip);
            case TITAN -> titan(t, move, strikeEnd, holdEnd, entryGrip);
            case PHANTOM -> phantom(t, move, strikeEnd, holdEnd, entryGrip);
        };
    }

    /// Straight thrust, flowing right-to-left willow sweep, and returning half-bloom pierce.
    private static UmbrellaGrip ranger(float t, PufferfishUmbrellaMove move,
                                       float strikeEnd, float holdEnd, @Nullable UmbrellaGrip entryGrip) {
        return switch (move) {
            case COMBO_1 -> flow(LIGHT,
                    new UmbrellaGrip(0.14F, -0.30F, 1.10F, 10F, 15F, 0F),
                    t, strikeEnd, holdEnd, entryGrip);
            case COMBO_2 -> arcFlow(LIGHT,
                    new UmbrellaGrip(0.32F, -0.36F, 0.96F, -8F, 22F, 36F),
                    new UmbrellaGrip(-0.20F, -0.18F, 0.88F, 36F, 36F, 44F),
                    t, strikeEnd, holdEnd, entryGrip);
            case COMBO_3, RIPOSTE -> flow(LIGHT,
                    new UmbrellaGrip(0.16F, -0.26F, 1.08F, 8F, 14F, 0F),
                    t, strikeEnd, holdEnd, entryGrip);
            case AIR_VAULT -> arcFlow(LIGHT,
                    new UmbrellaGrip(0.42F, -0.38F, 0.78F, -14F, 18F, 32F),
                    new UmbrellaGrip(0.04F, -0.14F, 0.88F, 24F, 52F, 24F),
                    t, strikeEnd, holdEnd, entryGrip);
            default -> LIGHT;
        };
    }

    /// Grounded thrust, weighty sweeping cleave, and pressing iron finisher.
    private static UmbrellaGrip titan(float t, PufferfishUmbrellaMove move,
                                      float strikeEnd, float holdEnd, @Nullable UmbrellaGrip entryGrip) {
        return switch (move) {
            case COMBO_1 -> flow(HEAVY,
                    new UmbrellaGrip(0.20F, -0.40F, 1.04F, 12F, 14F, 0F),
                    t, strikeEnd, holdEnd, entryGrip);
            case COMBO_2 -> arcFlow(HEAVY,
                    new UmbrellaGrip(-0.12F, -0.30F, 0.96F, 24F, 24F, -24F),
                    new UmbrellaGrip(0.44F, -0.38F, 0.86F, -24F, 18F, 26F),
                    t, strikeEnd, holdEnd, entryGrip);
            case COMBO_3, RIPOSTE, AIR_VAULT -> arcFlow(HEAVY,
                    new UmbrellaGrip(0.34F, -0.14F, 0.78F, 6F, 50F, 0F),
                    new UmbrellaGrip(0.20F, -0.42F, 1.02F, 8F, 8F, 0F),
                    t, strikeEnd, holdEnd, entryGrip);
            default -> HEAVY;
        };
    }

    /// High straight thrust, swirling diagonal sweep, and ethereal returning pierce.
    private static UmbrellaGrip phantom(float t, PufferfishUmbrellaMove move,
                                        float strikeEnd, float holdEnd, @Nullable UmbrellaGrip entryGrip) {
        return switch (move) {
            case COMBO_1 -> flow(CRYSTAL,
                    new UmbrellaGrip(0.12F, -0.26F, 1.10F, 10F, 17F, 0F),
                    t, strikeEnd, holdEnd, entryGrip);
            case COMBO_2 -> arcFlow(CRYSTAL,
                    new UmbrellaGrip(0.30F, -0.34F, 0.96F, -10F, 22F, 36F),
                    new UmbrellaGrip(-0.22F, -0.16F, 0.88F, 36F, 38F, 44F),
                    t, strikeEnd, holdEnd, entryGrip);
            case COMBO_3, RIPOSTE -> flow(CRYSTAL,
                    new UmbrellaGrip(0.14F, -0.24F, 1.10F, 8F, 15F, 0F),
                    t, strikeEnd, holdEnd, entryGrip);
            case AIR_VAULT -> arcFlow(CRYSTAL,
                    new UmbrellaGrip(0.40F, -0.36F, 0.78F, -14F, 20F, 30F),
                    new UmbrellaGrip(0.02F, -0.14F, 0.88F, 24F, 52F, 24F),
                    t, strikeEnd, holdEnd, entryGrip);
            default -> CRYSTAL;
        };
    }

    /// Flows straight from {@code entryGrip} (or {@code rest}) to {@code target}, holds, then retracts smoothly.
    private static UmbrellaGrip flow(UmbrellaGrip rest, UmbrellaGrip target, float t,
                                     float strikeEnd, float holdEnd, @Nullable UmbrellaGrip entryGrip) {
        var from = entryGrip != null ? entryGrip : rest;
        if (t <= 0) return from;
        if (t >= 1) return rest;
        if (t < strikeEnd) return from.blend(target, UmbrellaMotionSample.easeOutCubic(t / strikeEnd));
        if (t <= holdEnd) return target;
        return target.blend(rest, UmbrellaMotionSample.easeInOutQuad((t - holdEnd) / (1 - holdEnd)));
    }

    /// Curves from {@code entryGrip} (or {@code rest}) through {@code mid} to {@code end}, then retracts smoothly.
    private static UmbrellaGrip arcFlow(UmbrellaGrip rest, UmbrellaGrip mid, UmbrellaGrip end, float t,
                                        float strikeEnd, float holdEnd, @Nullable UmbrellaGrip entryGrip) {
        var from = entryGrip != null ? entryGrip : rest;
        if (t <= 0) return from;
        if (t >= 1) return rest;
        if (t < strikeEnd) {
            float u = UmbrellaMotionSample.easeOutCubic(t / strikeEnd);
            return from.blend(mid, u).blend(mid.blend(end, u), u);
        }
        if (t <= holdEnd) return end;
        return end.blend(rest, UmbrellaMotionSample.easeInOutQuad((t - holdEnd) / (1 - holdEnd)));
    }

    /// Applies a slight forward twitch during an early poke without disrupting retraction.
    UmbrellaGrip nudge(float amount) {
        return new UmbrellaGrip(x, y, depth + 0.06F * amount, yaw, elevation - 3F * amount, roll);
    }

    /// Linearly blends every hand coordinate and shaft angle.
    UmbrellaGrip blend(UmbrellaGrip to, float weight) {
        return new UmbrellaGrip(Mth.lerp(weight, x, to.x), Mth.lerp(weight, y, to.y),
                Mth.lerp(weight, depth, to.depth), Mth.lerp(weight, yaw, to.yaw),
                Mth.lerp(weight, elevation, to.elevation), Mth.lerp(weight, roll, to.roll));
    }

    /// Places open and spinning canopies to the outside so the center sight line stays clear.
    static UmbrellaGrip view(UmbrellaMotionSample frame) {
        var grip = frame.grip();
        boolean heavy = frame.style() == TITAN;
        if (frame.open() > 0) {
            var openGrip = OPEN_IDLE;
            float t = frame.swingProgress();
            float duration = Math.max(1.0F, frame.move().duration(frame.style()));
            float strikeEnd = Math.min(0.65F, frame.move().strikeTicks(frame.style()) / duration);
            float holdEnd = Math.min(0.80F, frame.move().holdEndTicks(frame.style()) / duration);
            if (frame.move() == PufferfishUmbrellaMove.OPEN_SWEEP && t > 0 && t < 1) {
                openGrip = arcFlow(OPEN_IDLE,
                        new UmbrellaGrip(0.54F, -0.16F, 0.64F, -15F, 84F, 0F),
                        new UmbrellaGrip(0.34F, -0.14F, heavy ? 0.84F : 0.80F,
                                heavy ? 22F : 28F, heavy ? 76F : 78F, 0F),
                        t, strikeEnd, holdEnd, null);
            } else if (frame.move() == PufferfishUmbrellaMove.LIGHT_POKE && t > 0 && t < 1) {
                openGrip = flow(OPEN_IDLE, new UmbrellaGrip(0.44F, -0.16F, 0.72F, 6F, 82F, 0F),
                        t, strikeEnd, holdEnd, null);
            }
            grip = grip.blend(openGrip, frame.open());
        }
        if (frame.guard() > 0) {
            // Angle the shaft outward so the uniformly scaled spinning circle sits clear of the reticle.
            grip = grip.blend(new UmbrellaGrip(0.44F, heavy ? -0.28F : -0.24F, 0.80F,
                    heavy ? -26F : -28F, heavy ? 16F : 22F, 0F), frame.guard());
        }
        return grip;
    }

    /// Mirrors yaw and roll across hands while preserving shaft elevation and forward direction.
    Quaternionf rotation(float side) {
        return new Quaternionf().rotationYXZ(side * yaw * Mth.DEG_TO_RAD,
                (elevation - 90) * Mth.DEG_TO_RAD, side * roll * Mth.DEG_TO_RAD);
    }

    /// Places the grip in the first-person hand transform.
    void apply(PoseStack pose, float side, float lower, float breath) {
        pose.translate(side * x, y - lower + breath, -depth);
        pose.mulPose(rotation(side));
    }
}
