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

/// Camera-space hand position and shaft bearing. Positive yaw points across the body.
@NotNullByDefault
record UmbrellaGrip(float x, float y, float depth, float yaw, float elevation) {
    /// Relaxed, tip-up bamboo guard.
    private static final UmbrellaGrip LIGHT = new UmbrellaGrip(0.50F, -0.35F, 0.69F, 4, 45);
    /// A low, braced grip with the iron head outside the sight line.
    private static final UmbrellaGrip HEAVY = new UmbrellaGrip(0.47F, -0.38F, 0.74F, 7, 39);
    /// The crystal blade starts high and close to the outside shoulder.
    private static final UmbrellaGrip CRYSTAL = new UmbrellaGrip(0.52F, -0.32F, 0.68F, -6, 51);

    /// Perspective foreshortens a thrust, so the wrist travels across the view as it extends.
    static UmbrellaGrip folded(UmbrellaMotionSample.Stroke stroke, PufferfishUmbrellaStyle style, PufferfishUmbrellaMove move) {
        var rest = switch (style) {
            case RANGER -> LIGHT;
            case TITAN -> HEAVY;
            case PHANTOM -> CRYSTAL;
        };
        if (stroke.t() <= 0 || stroke.t() >= 1) return rest;
        if (move == PufferfishUmbrellaMove.LIGHT_POKE) {
            return rest.path(stroke, new UmbrellaGrip(0.57F, -0.31F, 0.63F, -19, 27),
                    new UmbrellaGrip(0.36F, -0.36F, 0.88F, 18, 17),
                    new UmbrellaGrip(0.12F, -0.32F, 0.91F, 34, 28), rest);
        }
        return switch (style) {
            case RANGER -> ranger(stroke, move);
            case TITAN -> titan(stroke, move);
            case PHANTOM -> phantom(stroke, move);
        };
    }

    /// Draw back, drive the point through the sight, then lift across the body into a reverse thrust.
    private static UmbrellaGrip ranger(UmbrellaMotionSample.Stroke stroke, PufferfishUmbrellaMove move) {
        return switch (move) {
            case COMBO_1 -> LIGHT.path(stroke,
                    new UmbrellaGrip(0.56F, -0.31F, 0.55F, -28, 33),
                    new UmbrellaGrip(0.40F, -0.39F, 1.00F, 20, 19),
                    new UmbrellaGrip(-0.03F, -0.28F, 1.12F, 33, 31),
                    new UmbrellaGrip(0.39F, -0.36F, 0.77F, -24, 15));
            case COMBO_2, AIR_VAULT -> LIGHT.path(stroke,
                    new UmbrellaGrip(0.52F, -0.32F, 0.63F, -55, 4),
                    new UmbrellaGrip(0.35F, -0.36F, 0.85F, 17, 17),
                    new UmbrellaGrip(-0.31F, -0.14F, 0.77F, 54, 35),
                    new UmbrellaGrip(-0.19F, -0.27F, 0.74F, 36, 54));
            case COMBO_3, RIPOSTE -> LIGHT.path(stroke,
                    new UmbrellaGrip(-0.32F, -0.19F, 0.67F, 43, 41),
                    new UmbrellaGrip(-0.40F, -0.39F, 1.02F, -20, 19),
                    new UmbrellaGrip(0.44F, -0.34F, 1.00F, -26, 4),
                    new UmbrellaGrip(0.55F, -0.31F, 0.68F, -37, 33));
            default -> LIGHT;
        };
    }

    /// Ram with the haft, swing the head down from the far shoulder, then hammer straight down.
    private static UmbrellaGrip titan(UmbrellaMotionSample.Stroke stroke, PufferfishUmbrellaMove move) {
        return switch (move) {
            case COMBO_1 -> HEAVY.path(stroke,
                    new UmbrellaGrip(0.52F, -0.31F, 0.56F, 24, 3),
                    new UmbrellaGrip(0.34F, -0.40F, 1.00F, 16, 18),
                    new UmbrellaGrip(-0.09F, -0.28F, 1.01F, 52, 26),
                    new UmbrellaGrip(-0.09F, -0.29F, 0.75F, 37, 37));
            case COMBO_2 -> HEAVY.path(stroke,
                    new UmbrellaGrip(-0.22F, -0.11F, 0.71F, 55, 32),
                    new UmbrellaGrip(-0.33F, -0.31F, 0.95F, -15, 14),
                    new UmbrellaGrip(0.46F, -0.32F, 0.77F, -55, -6),
                    new UmbrellaGrip(0.56F, -0.34F, 0.69F, -33, 10));
            case COMBO_3, RIPOSTE, AIR_VAULT -> HEAVY.path(stroke,
                    new UmbrellaGrip(0.46F, 0.05F, 0.72F, 34, 43),
                    new UmbrellaGrip(0.21F, -0.38F, 0.94F, 10, 17),
                    new UmbrellaGrip(0.08F, -0.41F, 1.02F, 0, -24),
                    new UmbrellaGrip(0.32F, -0.38F, 0.89F, -8, -9));
            default -> HEAVY;
        };
    }

    /// Cross two fast diagonal slashes, circle out and thread the point between them.
    private static UmbrellaGrip phantom(UmbrellaMotionSample.Stroke stroke, PufferfishUmbrellaMove move) {
        return switch (move) {
            case COMBO_1 -> CRYSTAL.path(stroke,
                    new UmbrellaGrip(0.49F, -0.07F, 0.59F, -41, 38),
                    new UmbrellaGrip(0.38F, -0.30F, 0.80F, 18, 14),
                    new UmbrellaGrip(-0.33F, -0.29F, 0.73F, 56, -8),
                    new UmbrellaGrip(-0.23F, -0.34F, 0.68F, 42, 16));
            case COMBO_2, AIR_VAULT -> CRYSTAL.path(stroke,
                    new UmbrellaGrip(-0.34F, -0.29F, 0.68F, 58, -9),
                    new UmbrellaGrip(-0.36F, -0.35F, 0.86F, -17, 16),
                    new UmbrellaGrip(0.49F, -0.08F, 0.66F, -48, 41),
                    new UmbrellaGrip(0.48F, -0.24F, 0.61F, -31, 62));
            case COMBO_3, RIPOSTE -> CRYSTAL.path(stroke,
                    new UmbrellaGrip(0.52F, -0.11F, 0.61F, -42, 49),
                    new UmbrellaGrip(0.42F, -0.40F, 1.02F, 21, 19),
                    new UmbrellaGrip(-0.45F, -0.27F, 0.88F, 37, 26),
                    new UmbrellaGrip(0.06F, -0.35F, 0.69F, -18, -10));
            default -> CRYSTAL;
        };
    }

    /// Use the same contact and follow-through times as the animated shoulders.
    private UmbrellaGrip path(UmbrellaMotionSample.Stroke stroke, UmbrellaGrip draw, UmbrellaGrip hit,
                              UmbrellaGrip follow, UmbrellaGrip back) {
        return new UmbrellaGrip(x + stroke.path(draw.x - x, hit.x - x, follow.x - x, back.x - x),
                y + stroke.path(draw.y - y, hit.y - y, follow.y - y, back.y - y),
                depth + stroke.path(draw.depth - depth, hit.depth - depth, follow.depth - depth, back.depth - depth),
                yaw + stroke.path(draw.yaw - yaw, hit.yaw - yaw, follow.yaw - yaw, back.yaw - yaw),
                elevation + stroke.path(draw.elevation - elevation, hit.elevation - elevation,
                        follow.elevation - elevation, back.elevation - elevation));
    }

    /// Interpolate from the previous hand position when an action is interrupted.
    UmbrellaGrip blend(UmbrellaGrip to, float weight) {
        return new UmbrellaGrip(Mth.lerp(weight, x, to.x), Mth.lerp(weight, y, to.y),
                Mth.lerp(weight, depth, to.depth), Mth.lerp(weight, yaw, to.yaw), Mth.lerp(weight, elevation, to.elevation));
    }

    /// Hold the end of the flourish on the side where the next stroke begins.
    UmbrellaGrip carry(PufferfishUmbrellaStyle style, boolean first, float weight) {
        var next = switch (style) {
            case RANGER -> first ? new UmbrellaGrip(0.47F, -0.32F, 0.68F, -31, 12)
                    : new UmbrellaGrip(-0.21F, -0.26F, 0.71F, 38, 48);
            case TITAN -> first ? new UmbrellaGrip(-0.11F, -0.25F, 0.74F, 39, 34)
                    : new UmbrellaGrip(0.50F, -0.32F, 0.73F, -28, 18);
            case PHANTOM -> first ? new UmbrellaGrip(-0.26F, -0.31F, 0.72F, 42, 8)
                    : new UmbrellaGrip(0.48F, -0.17F, 0.65F, -29, 51);
        };
        return blend(next, weight);
    }

    /// Tilt a raised rim toward the opponent but keep the center of the view clear.
    static UmbrellaGrip view(UmbrellaMotionSample frame) {
        var grip = frame.grip();
        boolean heavy = frame.style() == TITAN;
        if (frame.open() > 0) {
            float cut = frame.strike();
            float arc = frame.sweep();
            float tilt = heavy ? 19 : 13;
            grip = grip.blend(new UmbrellaGrip(0.45F - 0.045F * frame.reach() + 0.24F * arc,
                    -0.24F + 0.065F * frame.lift(), 0.58F + (heavy ? 0.49F : 0.28F) * frame.reach(),
                    -57 * arc, 88 - tilt * cut), frame.open());
        }
        if (frame.guard() > 0) {
            grip = grip.blend(new UmbrellaGrip(heavy ? 0.46F : 0.52F, heavy ? -0.36F : -0.26F,
                    0.76F, -17, heavy ? 8 : 18), frame.guard());
        }
        return grip;
    }

    /// Mirror the bearing, leaving the player's view direction untouched.
    Quaternionf rotation(float side) {
        return new Quaternionf().rotationYXZ(side * yaw * Mth.DEG_TO_RAD, (elevation - 90) * Mth.DEG_TO_RAD, 0);
    }

    /// Place the handle in the palm for both the solid model and historical trail samples.
    void apply(PoseStack pose, float side, float lower, float breath) {
        pose.translate(side * x, y - lower + breath, -depth);
        pose.mulPose(rotation(side));
    }
}
