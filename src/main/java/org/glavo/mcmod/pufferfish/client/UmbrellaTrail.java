// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import org.glavo.mcmod.pufferfish.PufferfishMaterial;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle;
import org.jetbrains.annotations.NotNullByDefault;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove.*;

/// A short, tapered brush stroke traced by the weapon tip, independent of frame rate.
@NotNullByDefault
final class UmbrellaTrail {
    /// The arc follows the previous two to three ticks of motion.
    private static final int SEGMENTS = 12;

    /// Rendering helpers only.
    private UmbrellaTrail() {}

    /// Reconstruct the hand's local transform so successive samples share the same camera basis.
    private static Matrix4f grip(UmbrellaMotionSample frame, float side, boolean firstPerson) {
        if (firstPerson) {
            var pose = new PoseStack();
            UmbrellaGrip.view(frame).apply(pose, side, 0, 0);
            return pose.last().pose();
        }
        float turn = frame.turn(side);
        // Match ModelPart.translateAndRotate and the vanilla item layer's hand offset.
        return new Matrix4f().translate(-side * 0.3125F * Mth.cos(turn), 0.125F, side * 0.3125F * Mth.sin(turn))
                .rotateZYX(frame.armRoll(side), frame.armYaw(side), frame.armPitch(0, 0, 0))
                .rotateX(-Mth.HALF_PI).rotateY(Mth.PI).translate(side / 16, 0.125F, -0.625F)
                .rotateX(frame.shaftPitch()).rotateZ(frame.shaftRoll(side));
    }

    /// Sample the visible travel of the tip during a cut. The soft inner edge fades into the air.
    static void draw(PoseStack pose, MultiBufferSource buffers, UmbrellaMotionSample frame,
                     PufferfishMaterial material, float side, boolean firstPerson) {
        float t = frame.swingProgress();
        float draw = 0.42F * UmbrellaMotionSample.apex(frame.style());
        if (frame.open() > 0 || frame.guard() > 0 || frame.move() == LIGHT_POKE
                || t <= draw || t >= 0.60F) return;
        int color = switch (material) {
            case HEAVY -> 0xCFD7DD;
            case VOID -> 0xCB9AFF;
            case RADIANT, GOLDEN -> 0xFFE693;
            case REDSTONE -> 0xFF9681;
            case AMETHYST -> 0xE6BDFF;
            case SCULK -> 0x5AD9C8;
            default -> 0xBCF4ED;
        };
        var basis = new Matrix4f(pose.last().pose()).mul(grip(frame, side, firstPerson).invert());
        var vertices = buffers.getBuffer(RenderType.debugStructureQuads());
        float fade = UmbrellaMotionSample.ease(t, draw, draw + 0.10F) * (1 - UmbrellaMotionSample.ease(t, 0.41F, 0.60F));
        float length = Math.min(t - draw, frame.style() == PufferfishUmbrellaStyle.PHANTOM ? 0.25F : 0.18F);
        float width = switch (frame.style()) {
            case RANGER -> 0.24F;
            case TITAN -> 0.42F;
            case PHANTOM -> 0.34F;
        };
        float extent = PufferfishUmbrellaModel.tip(frame.style());
        var previous = new Vector3f();
        var inside = new Vector3f();
        int opacity = 0;
        for (int i = 0; i <= SEGMENTS; i++) {
            float u = (float) i / SEGMENTS;
            var sample = i == SEGMENTS ? frame : UmbrellaMotionSample.frame(0, frame.style(), frame.move(),
                    t - length * (1 - u), 0, 0);
            var transform = grip(sample, side, firstPerson);
            float pressure = Mth.sin(Mth.PI * u);
            var tip = transform.transformPosition(new Vector3f(0, extent, 0));
            var inner = transform.transformPosition(new Vector3f(0, extent - pressure * width, 0));
            int alpha = (int) (fade * pressure * (frame.move() == RIPOSTE ? 196 : 148));
            if (i > 0) {
                vertex(vertices, basis, previous, color, opacity);
                vertex(vertices, basis, tip, color, alpha);
                vertex(vertices, basis, inner, color, 0);
                vertex(vertices, basis, inside, color, 0);
            }
            previous = tip;
            inside = inner;
            opacity = alpha;
        }
    }

    /// Emit unlit, depth-tested color with no depth writes.
    private static void vertex(VertexConsumer vertices, Matrix4f basis, Vector3f point, int color, int opacity) {
        vertices.addVertex(basis, point.x, point.y, point.z).setColor(color | (opacity << 24));
    }
}
