// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import org.glavo.mcmod.pufferfish.PufferfishVariant;
import org.jetbrains.annotations.NotNullByDefault;
import org.joml.Vector3f;

/// A bamboo-framed oil-paper parasol, in blocks relative to the hand.
@NotNullByDefault
public final class PufferfishUmbrellaModel {
    /// Number of narrow bamboo splints supporting the painted paper.
    static final int RIBS = 24;
    /// Angular spacing of ribs.
    private static final double STEP = Math.PI * 2 / RIBS;
    /// Height of the paper crown above the hand.
    private static final float CROWN = 1.10F;

    /// Radius of the fabric at full extension, excluding the short tips.
    static final float RADIUS = 1.04F;

    /// Geometry is emitted directly into the caller's buffers.
    private PufferfishUmbrellaModel() {}

    /// Resolves the current atlas after any resource reload.
    public static TextureAtlasSprite skin(PufferfishVariant variant) {
        return Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(PufferfishUmbrellaPaper.id(variant));
    }

    /// Rotates the entire mechanism around its own shaft without changing the wielder's grip.
    public static void render(PoseStack pose, MultiBufferSource buffers, int light, int overlay,
                              PufferfishVariant variant, boolean foil, float open, float spinDegrees) {
        pose.pushPose();
        try {
            pose.mulPose(Axis.YP.rotationDegrees(spinDegrees));
            render(pose, buffers, light, overlay, variant, foil, open);
        } finally {
            pose.popPose();
        }
    }

    /// Emits all hardware before requesting the separate canopy consumer.
    public static void render(PoseStack pose, MultiBufferSource buffers, int light, int overlay,
                              PufferfishVariant variant, boolean foil, float open) {
        var atlas = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
        var bamboo = atlas.apply(ResourceLocation.withDefaultNamespace("block/stripped_bamboo_block"));
        var binding = atlas.apply(ResourceLocation.withDefaultNamespace("block/mangrove_planks"));
        var silk = atlas.apply(ResourceLocation.withDefaultNamespace("block/red_wool"));
        var frame = ItemRenderer.getFoilBufferDirect(buffers, RenderType.entitySolid(InventoryMenu.BLOCK_ATLAS), true, foil);
        var cane = new Surface(pose.last(), frame, bamboo, light, overlay);
        var lacquer = new Surface(pose.last(), frame, binding, light, overlay);
        var thread = new Surface(pose.last(), frame, silk, light, overlay);
        cane.rod(axis(-0.19F), axis(CROWN + 0.11F), 0.017F, 0.012F);
        cane.rod(axis(-0.18F), axis(0.13F), 0.025F, 0.023F);
        lacquer.rod(axis(0.115F), axis(0.14F), 0.027F, 0.027F);
        lacquer.rod(axis(-0.19F), axis(-0.16F), 0.027F, 0.027F);
        lacquer.rod(axis(CROWN - 0.026F), axis(CROWN + 0.034F), 0.041F, 0.026F);
        lacquer.rod(axis(CROWN + 0.093F), axis(CROWN + 0.121F), 0.017F, 0.014F);
        // A short silk knot hangs below the straight handle.
        thread.rod(axis(-0.18F), axis(-0.24F), 0.005F, 0.005F);
        thread.rod(axis(-0.235F), axis(-0.258F), 0.013F, 0.015F);
        thread.rod(axis(-0.258F), axis(-0.35F), 0.009F, 0.022F);
        float collar = 0.19F + 0.46F * open;
        lacquer.rod(axis(collar - 0.03F), axis(collar + 0.03F), 0.03F, 0.026F);
        if (open > 0.02F) {
            for (int i = 0; i < RIBS; i++) {
                var elbow = ring(i, 1, open).add(0, -0.014F, 0);
                var tip = ring(i, 2, open).add(0, -0.012F, 0);
                cane.rod(axis(CROWN - 0.021F), elbow, 0.006F, 0.007F);
                cane.rod(elbow, tip, 0.007F, 0.004F);
                cane.rod(axis(collar), elbow, 0.005F, 0.004F);
            }
        }

        // A single circular print stays registered across the ribs at every opening angle.
        var fabric = ItemRenderer.getFoilBufferDirect(buffers, RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS), true, foil);
        var paper = new Surface(pose.last(), fabric, skin(variant), light, overlay);
        for (int i = 0; i < RIBS; i++) {
            paper.gore(i, 0, open, 0.025F, 0.46F);
            paper.gore(i, 1, open, 0.46F, 1);
        }
    }

    /// Centerline point.
    private static Vector3f axis(float y) {
        return new Vector3f(0, y, 0);
    }

    /// A slim bundle of pleats spreads into a shallow, almost conical canopy.
    private static Vector3f ring(int i, int band, float open) {
        float pleat = (i & 1) == 0 ? 0 : -0.009F * (1 - open);
        float radius = switch (band) {
            case 0 -> 0.025F;
            case 1 -> 0.039F + (RADIUS * 0.46F - 0.039F) * open + pleat;
            default -> 0.055F + (RADIUS - 0.055F) * open + pleat;
        };
        float y = switch (band) {
            case 0 -> CROWN;
            case 1 -> 0.69F + 0.31F * open;
            default -> 0.26F + 0.61F * open;
        };
        return new Vector3f((float) Math.cos(i * STEP) * radius, y, (float) Math.sin(i * STEP) * radius);
    }

    /// Draw operations confined to one atlas batch.
    @NotNullByDefault
    private record Surface(PoseStack.Pose pose, VertexConsumer vertices, TextureAtlasSprite sprite, int light, int overlay) {
        /// Builds a tapered prism around an arbitrary segment.
        void rod(Vector3f start, Vector3f end, float r0, float r1) {
            var dir = new Vector3f(end).sub(start).normalize();
            var x = new Vector3f(dir).cross(Math.abs(dir.z) > 0.9F ? new Vector3f(1, 0, 0) : new Vector3f(0, 0, 1)).normalize();
            var z = new Vector3f(dir).cross(x);
            // Close the exposed ends of the cane and bindings.
            cap(start, x, z, -r0, r0);
            cap(end, x, z, r1, r1);
            for (int i = 0; i < 4; i++) {
                var a = new Vector3f(start).fma(r0, x).fma(-r0, z);
                var b = new Vector3f(start).fma(r0, x).fma(r0, z);
                var c = new Vector3f(end).fma(r1, x).fma(r1, z);
                var d = new Vector3f(end).fma(r1, x).fma(-r1, z);
                panel(a, b, c, d, 0, 1);
                var next = x.negate();
                x = z;
                z = next;
            }
        }

        /// Opposite winding keeps the two end faces visible from outside the prism.
        private void cap(Vector3f center, Vector3f x, Vector3f z, float width, float depth) {
            panel(new Vector3f(center).fma(-width, x).fma(-depth, z),
                    new Vector3f(center).fma(width, x).fma(-depth, z),
                    new Vector3f(center).fma(width, x).fma(depth, z),
                    new Vector3f(center).fma(-width, x).fma(depth, z), 0, 1);
        }

        /// Paints a trapezoid of paper using radial coordinates on the unfolded disc.
        void gore(int i, int band, float open, float inner, float outer) {
            var a = ring(i, band, open);
            var b = ring(i + 1, band, open);
            var c = ring(i + 1, band + 1, open);
            var d = ring(i, band + 1, open);
            var normal = new Vector3f(b).sub(a).cross(new Vector3f(d).sub(a)).normalize();
            paperVertex(a, i, inner, normal);
            paperVertex(b, i + 1, inner, normal);
            paperVertex(c, i + 1, outer, normal);
            paperVertex(d, i, outer, normal);
        }

        /// Leave a fraction of a texel inside the sprite to prevent edge bleeding.
        private void paperVertex(Vector3f point, int i, float radius, Vector3f normal) {
            vertex(point, 0.5F + 0.499F * radius * (float) Math.cos(i * STEP),
                    0.5F + 0.499F * radius * (float) Math.sin(i * STEP), normal);
        }

        /// Shades a quad from its geometry with continuous texture coordinates between bands.
        void panel(Vector3f a, Vector3f b, Vector3f c, Vector3f d, float v0, float v1) {
            var normal = new Vector3f(b).sub(a).cross(new Vector3f(d).sub(a)).normalize();
            vertex(a, 0, v0, normal);
            vertex(b, 1, v0, normal);
            vertex(c, 1, v1, normal);
            vertex(d, 0, v1, normal);
        }

        /// Maps normalized UVs to the active atlas sprite.
        void vertex(Vector3f point, float u, float v, Vector3f normal) {
            vertices.addVertex(pose, point.x, point.y, point.z).setColor(-1).setUv(sprite.getU(u), sprite.getV(v))
                    .setOverlay(overlay).setLight(light).setNormal(pose, normal.x, normal.y, normal.z);
        }
    }
}
