// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.util.Mth;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle;
import org.jetbrains.annotations.NotNullByDefault;
import org.joml.Quaternionf;

import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle.*;

/// Camera-space hand position and shaft orientation. Positive yaw points across the body.
@NotNullByDefault
record UmbrellaGrip(float x, float y, float depth, float yaw, float elevation, float roll) {
    /// Relaxed, tip-up bamboo guard.
    private static final UmbrellaGrip LIGHT = new UmbrellaGrip(0.48F, -0.34F, 0.72F, 4F, 44F, 0F);
    /// Low, steady iron stance outside the center sight line.
    private static final UmbrellaGrip HEAVY = new UmbrellaGrip(0.48F, -0.38F, 0.75F, 6F, 38F, 0F);
    /// High, airy crystal stance near the outside shoulder.
    private static final UmbrellaGrip CRYSTAL = new UmbrellaGrip(0.50F, -0.31F, 0.70F, -4F, 48F, 0F);
    /// Open canopy resting above and to the outside of the crosshair.
    private static final UmbrellaGrip OPEN_IDLE = new UmbrellaGrip(0.50F, -0.16F, 0.62F, -6F, 88F, 0F);

    /// Samples a restrained, readable folded-weapon path using two-stage asymmetric easing.
    static UmbrellaGrip folded(float t, PufferfishUmbrellaStyle style, PufferfishUmbrellaMove move) {
        var rest = switch (style) {
            case RANGER -> LIGHT;
            case TITAN -> HEAVY;
            case PHANTOM -> CRYSTAL;
        };
        if (t <= 0 || t >= 1) return rest;
        if (move == PufferfishUmbrellaMove.LIGHT_POKE) {
            return thrust(rest, new UmbrellaGrip(0.34F, -0.34F, 0.92F, 12F, 24F, 0F), t, 0.30F, 0.38F);
        }
        return switch (style) {
            case RANGER -> ranger(t, move);
            case TITAN -> titan(t, move);
            case PHANTOM -> phantom(t, move);
        };
    }

    /// Straight point, single diagonal willow sweep, and poised half-bloom thrust.
    private static UmbrellaGrip ranger(float t, PufferfishUmbrellaMove move) {
        return switch (move) {
            case COMBO_1 -> {
                var base = thrust(LIGHT, new UmbrellaGrip(0.20F, -0.32F, 1.06F, 12F, 18F, 0F), t, 0.30F, 0.38F);
                float flick = 8F * UmbrellaMotionSample.ease(t, 0.22F, 0.38F) * (1 - UmbrellaMotionSample.settle(t, 0.38F));
                yield new UmbrellaGrip(base.x, base.y, base.depth, base.yaw, base.elevation + flick, base.roll);
            }
            case COMBO_2 -> arc(LIGHT,
                    new UmbrellaGrip(0.54F, -0.38F, 0.70F, -26F, 26F, 48F),
                    new UmbrellaGrip(-0.14F, -0.20F, 0.84F, 34F, 34F, 48F),
                    t, 0.10F, 0.38F, 0.46F);
            case COMBO_3, RIPOSTE -> thrust(LIGHT,
                    new UmbrellaGrip(0.20F, -0.28F, 1.04F, 10F, 14F, 0F), t, 0.30F, 0.42F);
            case AIR_VAULT -> arc(LIGHT,
                    new UmbrellaGrip(0.48F, -0.40F, 0.72F, -18F, 18F, 36F),
                    new UmbrellaGrip(0.04F, -0.14F, 0.88F, 24F, 52F, 24F),
                    t, 0.10F, 0.36F, 0.44F);
            default -> LIGHT;
        };
    }

    /// Grounded push, weighty descending cleave, and poised overhead press.
    private static UmbrellaGrip titan(float t, PufferfishUmbrellaMove move) {
        return switch (move) {
            case COMBO_1 -> thrust(HEAVY,
                    new UmbrellaGrip(0.24F, -0.42F, 1.02F, 14F, 14F, 0F), t, 0.34F, 0.44F);
            case COMBO_2 -> arc(HEAVY,
                    new UmbrellaGrip(-0.08F, -0.16F, 0.76F, 28F, 42F, -38F),
                    new UmbrellaGrip(0.48F, -0.42F, 0.86F, -24F, 12F, 26F),
                    t, 0.16F, 0.42F, 0.52F);
            case COMBO_3, RIPOSTE, AIR_VAULT -> arc(HEAVY,
                    new UmbrellaGrip(0.36F, -0.12F, 0.72F, 8F, 54F, 0F),
                    new UmbrellaGrip(0.22F, -0.44F, 1.02F, 10F, 6F, 0F),
                    t, 0.16F, 0.38F, 0.50F);
            default -> HEAVY;
        };
    }

    /// Crisp opposing diagonal cuts followed by an ethereal spinning pierce.
    private static UmbrellaGrip phantom(float t, PufferfishUmbrellaMove move) {
        return switch (move) {
            case COMBO_1 -> arc(CRYSTAL,
                    new UmbrellaGrip(0.52F, -0.18F, 0.68F, -24F, 48F, -34F),
                    new UmbrellaGrip(-0.06F, -0.34F, 0.94F, 26F, 16F, 34F),
                    t, 0.10F, 0.36F, 0.44F);
            case COMBO_2 -> arc(CRYSTAL,
                    new UmbrellaGrip(-0.08F, -0.36F, 0.74F, 28F, 14F, 38F),
                    new UmbrellaGrip(0.48F, -0.16F, 0.84F, -26F, 46F, -32F),
                    t, 0.10F, 0.38F, 0.46F);
            case COMBO_3, RIPOSTE -> thrust(CRYSTAL,
                    new UmbrellaGrip(0.18F, -0.26F, 1.06F, 10F, 16F, 0F), t, 0.30F, 0.42F);
            case AIR_VAULT -> arc(CRYSTAL,
                    new UmbrellaGrip(-0.04F, -0.36F, 0.74F, 22F, 16F, 32F),
                    new UmbrellaGrip(0.44F, -0.14F, 0.86F, -22F, 50F, -24F),
                    t, 0.10F, 0.36F, 0.44F);
            default -> CRYSTAL;
        };
    }

    /// Drives straight outward quickly, pauses briefly at the apex, then glides back to rest.
    private static UmbrellaGrip thrust(UmbrellaGrip rest, UmbrellaGrip target, float t, float peak, float holdEnd) {
        return rest.blend(target, UmbrellaMotionSample.holdBack(t, peak, holdEnd));
    }

    /// Moves smoothly to poise, cuts decisively to the far end, pauses, and settles back to rest.
    private static UmbrellaGrip arc(UmbrellaGrip rest, UmbrellaGrip start, UmbrellaGrip end,
                                    float t, float poiseEnd, float strikeEnd, float holdEnd) {
        if (t <= 0 || t >= 1) return rest;
        if (t < poiseEnd) return rest.blend(start, UmbrellaMotionSample.easeSine(t / poiseEnd));
        if (t < strikeEnd) return start.blend(end, UmbrellaMotionSample.easeOutCubic((t - poiseEnd) / (strikeEnd - poiseEnd)));
        if (t <= holdEnd) return end;
        return end.blend(rest, UmbrellaMotionSample.easeSine((t - holdEnd) / (1 - holdEnd)));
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
            if (frame.move() == PufferfishUmbrellaMove.OPEN_SWEEP && t > 0 && t < 1) {
                openGrip = arc(OPEN_IDLE,
                        new UmbrellaGrip(0.54F, -0.16F, 0.64F, -15F, 84F, 0F),
                        new UmbrellaGrip(0.34F, -0.14F, heavy ? 0.84F : 0.80F,
                                heavy ? 22F : 28F, heavy ? 76F : 78F, 0F),
                        t, 0.10F, heavy ? 0.40F : 0.36F, heavy ? 0.50F : 0.44F);
            } else if (frame.move() == PufferfishUmbrellaMove.LIGHT_POKE && t > 0 && t < 1) {
                openGrip = thrust(OPEN_IDLE, new UmbrellaGrip(0.44F, -0.16F, 0.72F, 6F, 82F, 0F), t, 0.30F, 0.38F);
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
