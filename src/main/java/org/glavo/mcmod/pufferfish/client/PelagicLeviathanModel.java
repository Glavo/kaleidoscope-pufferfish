// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.EnumSet;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.Direction;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.glavo.mcmod.pufferfish.shoal.PelagicLeviathan;
import org.jetbrains.annotations.NotNullByDefault;

/// A five-crested puffer with folding quills, hinged opercula and independent fin rays.
@NotNullByDefault
final class PelagicLeviathanModel extends EntityModel<PelagicLeviathan> {
    /// The same grain covers each face, including thin spines.
    private static final ModelPart.Cube CUBE = new ModelPart.Cube(0, 0, -8, -8, -8, 16, 16, 16,
            0, 0, 0, false, 16, 16, EnumSet.allOf(Direction.class));
    /// Recesses between the scales and behind the eyes.
    private static final int INK = 0xFF071528;
    /// Dorsal scales and the crown.
    private static final int DEEP = 0xFF11404F;
    /// Cheeks and fin membranes.
    private static final int JADE = 0xFF228585;
    /// Silver ventral scales.
    private static final int PEARL = 0xFFA5E3D0;
    /// The mineral seams that recur in the reef statue.
    private static final int COPPER = 0xFFF79358;
    /// Quill tips and beak.
    private static final int BONE = 0xFFFFE2A7;
    /// Animation time in ticks, including the interpolated fraction.
    private float age;
    /// Continuous deployment of crown, quills and fins.
    private float spread;
    /// Current combat cue for eyes, mouth and gill covers.
    private int phase;

    /// Tints each piece while preserving vanilla invisibility, hurt flash and outlines.
    @NotNullByDefault
    private record Skin(PoseStack pose, VertexConsumer buffer, int light, int overlay, int tint) {
        /// Draws a centered cuboid in model coordinates.
        void box(int color, float x, float y, float z, float width, float height, float depth) {
            pose.pushPose();
            pose.translate(x, y, z);
            pose.scale(width, height, depth);
            CUBE.compile(pose.last(), buffer, light, overlay, FastColor.ARGB32.multiply(color, tint));
            pose.popPose();
        }
    }

    /// Shares the same interpolation as the renderer's body scale.
    @Override
    public void prepareMobModel(PelagicLeviathan entity, float swing, float speed, float partialTick) {
        spread = entity.inflation(partialTick);
    }

    /// Keeps all moving parts on one clock even when the guardian is stationary.
    @Override
    public void setupAnim(PelagicLeviathan entity, float swing, float speed, float age, float yaw, float pitch) {
        this.age = age;
        phase = entity.phase();
    }

    /// Centers the 32-unit body in the hit box. Only the eyes, gills and small markings emit light.
    @Override
    public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, int color) {
        var skin = new Skin(pose, buffer, light, overlay, color);
        var glow = new Skin(pose, buffer, LightTexture.FULL_BRIGHT, overlay, color);
        int signal = switch (phase) {
            case PelagicLeviathan.HOLD, PelagicLeviathan.EXHALE -> 0xFFFF673B;
            case PelagicLeviathan.EXPOSED -> 0xFFFFDC60;
            default -> 0xFF62FFFF;
        };
        pose.pushPose();
        pose.translate(0, 1 + 0.012F * Mth.sin(age * 0.11F), 0);
        pose.scale(1 / 32F, 1 / 32F, 1 / 32F);
        pose.mulPose(Axis.ZP.rotation(0.024F * Mth.sin(age * 0.09F)));
        skin.box(DEEP, 0, -1, 0, 26, 24, 25);
        skin.box(JADE, 0, 0, 0, 30, 18, 20);
        skin.box(DEEP, 0, -1, 0, 22, 18, 28);
        skin.box(JADE, 0, 5, -12, 22.5F, 9, 4.4F);
        skin.box(PEARL, 0, 10, 0, 26.4F, 4, 22);
        skin.box(PEARL, 0, 13, 0, 20, 3, 17);
        skin.box(DEEP, 0, -13, 0, 19, 2.5F, 18);
        skin.box(COPPER, 0, -10, -13.8F, 19, 1.3F, 1.2F);
        skin.box(COPPER, 0, -7.4F, -14, 2, 6, 2);
        glow.box(signal, 0, -7.5F, -15, 1, 2.5F, 0.5F);
        mouth(skin);
        crest(skin, glow, signal);
        tail(skin);
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i < 3; i++) {
                if (phase == PelagicLeviathan.HOLD) glow.box(signal, side * (3 + 2 * i), -10, -14.5F, 1, 1, 0.5F);
                skin.box(JADE, side * 7, 14.5F, i * 4 - 4, 5, 0.5F, 1);
                glow.box(signal, side * 15, -6, 2 + i * 2.6F, 0.5F, 1, 1);
                skin.box(JADE, side * (5 + i * 2), -6 + i * 4, 14, 2, 3, 0.6F);
                glow.box(signal, side * (5 + i * 2), -6 + i * 4, 14.3F, 1, 1, 0.3F);
            }
            eye(skin, glow, side, signal);
            gills(skin, glow, side, signal);
            fin(skin, glow, side, signal);
            quills(skin, side);
        }
        pose.popPose();
    }

    /// The beak closes to a seam under pressure and opens widest for the blast.
    private void mouth(Skin skin) {
        float gap = switch (phase) {
            case PelagicLeviathan.HOLD -> 0.5F;
            case PelagicLeviathan.EXHALE -> 4;
            case PelagicLeviathan.INHALE -> 2 + spread;
            default -> 1.4F + 0.4F * Mth.sin(age * 0.5F);
        };
        skin.box(DEEP, 0, 4, -14.5F, 9, gap + 3.6F, 2.5F);
        skin.box(INK, 0, 4, -15.8F, 7.5F, gap + 1, 0.6F);
        skin.box(PEARL, 0, 4.8F + gap / 2, -16, 7, 1.5F, 1.4F);
        skin.box(JADE, 0, 3.1F - gap / 2, -16, 7, 1.5F, 1.8F);
        for (int side = -1; side <= 1; side += 2) {
            skin.box(BONE, side * 3.1F, 3.8F - gap / 2, -16.3F, 1.1F, 1.8F, 0.9F);
            var pose = skin.pose;
            pose.pushPose();
            pose.translate(side * 9, 6, -13.6F);
            pose.mulPose(Axis.ZP.rotation(-side * 0.64F));
            skin.box(COPPER, 0, 2, 0, 2.3F, 5, 2.2F);
            skin.box(BONE, 0, 5.8F, 0, 1.2F, 3.6F, 1.3F);
            pose.popPose();
        }
    }

    /// The narrow slits sit behind a sloping copper brow and dim when the gills open.
    private void eye(Skin skin, Skin glow, int side, int signal) {
        var pose = skin.pose;
        pose.pushPose();
        pose.translate(side * 6, -3.6F, -14);
        pose.mulPose(Axis.ZP.rotation(-side * 0.17F));
        skin.box(INK, 0, 0, 0, 8.5F, 4.5F, 1.5F);
        skin.box(COPPER, 0, -2.2F, -0.3F, 9.5F, 1.2F, 2);
        float slit = phase == PelagicLeviathan.EXPOSED ? 0.4F : 1.1F;
        glow.box(signal, 0, 0, -0.8F, 6, slit, 0.4F);
        if (phase != PelagicLeviathan.EXPOSED) glow.box(0xFFFFFFFF, -side, 0, -1, 0.8F, 1.8F, 0.3F);
        pose.popPose();
        for (int i = 0; i < 3; i++) {
            glow.box(signal, side * (8 + i), 1.5F + i * 1.4F, -14.3F, 0.8F, 0.8F, 0.4F);
        }
    }

    /// Each crown spike inclines backwards as the fish releases its breath.
    private void crest(Skin skin, Skin glow, int signal) {
        var pose = skin.pose;
        for (int i = -2; i <= 2; i++) {
            float height = 11 - 3 * Math.abs(i);
            pose.pushPose();
            pose.translate(i * 4.5F, -12.5F, -7);
            pose.mulPose(Axis.ZP.rotation(i * 0.13F));
            pose.mulPose(Axis.XP.rotation(-0.53F + 0.42F * spread));
            skin.box(DEEP, 0, -height / 2, 0, 3.5F, height, 3.5F);
            skin.box(JADE, 0, -height / 4, 0, 4.3F, height / 2, 3.8F);
            skin.box(COPPER, 0, -height / 2, -1.8F, 1.3F, height, 0.6F);
            skin.box(COPPER, 0, -height, 0, 2.6F, 1.7F, 2.6F);
            glow.box(signal, 0, -height - 1.5F, 0, 1, 2, 1);
            pose.popPose();
        }
    }

    /// Hinged covers reveal three broad luminous gill slits during the damage window.
    private void gills(Skin skin, Skin glow, int side, int signal) {
        boolean exposed = phase == PelagicLeviathan.EXPOSED;
        float angle = exposed
                ? 1.15F + 0.1F * Mth.sin(age * 0.48F)
                : 0.12F + (1 - spread) * (0.13F + 0.1F * Mth.sin(age * 0.21F));
        for (int i = 0; i < 3; i++) {
            float z = -9.5F + i * 3.5F;
            glow.box(signal, side * 15, 0, z + 1.5F, 0.35F, 9 - i, 2.8F);
            var pose = skin.pose;
            pose.pushPose();
            pose.translate(side * 15.25F, 0, z);
            pose.mulPose(Axis.YP.rotation(side * angle));
            skin.box(DEEP, 0, 0, 1.4F, 0.65F, 11 - i, 2.8F);
            if (exposed) glow.box(signal, 0, 0, 2.8F, 0.9F, 10 - i, 0.8F);
            else skin.box(COPPER, 0, 0, 2.8F, 0.8F, 10 - i, 0.5F);
            pose.popPose();
        }
    }

    /// The paired fins fan out to echo the copper ribs of the statue.
    private void fin(Skin skin, Skin glow, int side, int signal) {
        var pose = skin.pose;
        pose.pushPose();
        pose.translate(side * 14, 0, 2);
        pose.mulPose(Axis.YP.rotation(-side * (0.9F - 0.6F * spread + 0.14F * Mth.sin(age * 0.23F))));
        pose.mulPose(Axis.ZP.rotation(side * (0.12F * Mth.sin(age * 0.15F)
                + (phase == PelagicLeviathan.EXPOSED ? 0.55F : 0))));
        for (int i = -2; i <= 2; i++) {
            float length = 12 + Math.abs(i);
            pose.pushPose();
            pose.mulPose(Axis.ZP.rotation(side * i * (0.27F + spread * 0.13F)));
            // Offset overlapping membranes so neighboring rays never share a depth plane.
            pose.translate(0, 0, i * 0.05F);
            skin.box(JADE, side * 5, 0, 0, 10, 3.6F, 0.8F);
            skin.box(COPPER, side * length / 2, 0, 0, length, 1, 1.4F);
            glow.box(signal, side * length, 0, 0, 1.5F, 0.8F, 0.8F);
            pose.popPose();
        }
        pose.popPose();
    }

    /// Pairs of staggered spines lie back along the flanks before inflation.
    private void quills(Skin skin, int side) {
        var pose = skin.pose;
        for (int i = 0; i < 2; i++) {
            pose.pushPose();
            pose.translate(side * 5, -13, i * 7);
            pose.mulPose(Axis.ZP.rotation(side * 0.3F));
            pose.mulPose(Axis.XP.rotation(-1.1F + 0.8F * spread));
            skin.box(JADE, 0, -2, 0, 4, 4.5F, 4);
            skin.box(COPPER, 0, -5, 0, 2.6F, 2.5F, 2.6F);
            skin.box(BONE, 0, -7, 0, 1.6F, 2, 1.6F);
            pose.popPose();
        }
        for (int row = -1; row <= 1; row += 2) {
            for (int i = -1; i <= 1; i++) {
                pose.pushPose();
                pose.translate(side * 11, row * 9, i * 8);
                pose.mulPose(Axis.ZP.rotation(side * (row < 0 ? 0.7F : 2.4F)));
                pose.mulPose(Axis.XP.rotation(-1.08F + 0.93F * spread));
                pose.scale(1, 1 + 0.25F * spread, 1);
                skin.box(DEEP, 0, -3, 0, 3.6F, 6, 3.6F);
                skin.box(COPPER, 0, -6, 0, 2, 3, 2);
                skin.box(BONE, 0, -8, 0, 1.1F, 2, 1.1F);
                pose.popPose();
            }
        }
    }

    /// A sweeping tail stem drives two forked lobes behind the broad body.
    private void tail(Skin skin) {
        var pose = skin.pose;
        pose.pushPose();
        pose.translate(0, 0, 12);
        pose.mulPose(Axis.YP.rotation((0.32F - spread * 0.2F) * Mth.sin(age * 0.19F)));
        skin.box(DEEP, 0, 0, 3, 7, 8, 7);
        skin.box(COPPER, 0, 0, 6.2F, 7.5F, 8.5F, 1);
        pose.translate(0, 0, 6);
        pose.mulPose(Axis.YP.rotation(0.24F * Mth.sin(age * 0.19F - 0.8F)));
        for (int i = -2; i <= 2; i++) {
            pose.pushPose();
            pose.mulPose(Axis.XP.rotation(i * 0.4F));
            pose.translate(i * 0.08F, 0, 0);
            float length = 7 + 3 * Math.abs(i);
            skin.box(JADE, 0, 0, length / 2, 1.5F, 4, length);
            skin.box(COPPER, 0, 0, length / 2, 2, 0.8F, length + 1);
            pose.popPose();
        }
        pose.popPose();
    }
}
