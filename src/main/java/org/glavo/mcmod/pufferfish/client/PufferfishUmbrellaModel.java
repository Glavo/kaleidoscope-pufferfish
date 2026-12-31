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
import org.glavo.mcmod.pufferfish.PufferfishMaterial;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.PufferfishVariant;
import org.jetbrains.annotations.NotNullByDefault;
import org.joml.Vector3f;

/// Eight hinged gores around a hooked shaft, in blocks relative to the hand.
@NotNullByDefault
public final class PufferfishUmbrellaModel {
    /// Angular spacing of ribs.
    private static final double STEP = Math.PI / 4;
    /// Top of the ferrule under the spearhead.
    private static final float CROWN = 1.09F;

    /// Radius of the fabric at full extension, excluding the short tips.
    static final float RADIUS = 1.04F;

    /// Geometry is emitted directly into the caller's buffers.
    private PufferfishUmbrellaModel() {}

    /// Resolves the current atlas after any resource reload.
    public static TextureAtlasSprite skin(PufferfishVariant variant) {
        return Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(PufferfishPlease.id("block/" + variant.skinName()));
    }

    /// Selects the shaft finish without introducing standalone textures.
    private static String metal(PufferfishMaterial material) {
        return switch (material) {
            case GOLDEN, RADIANT -> "gold_block";
            case NETHERITE, HEAVY, STURDY, SCULK, VOID -> "netherite_block";
            case IRON, DIAMOND, AMETHYST -> "iron_block";
            default -> "copper_block";
        };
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
        var metal = atlas.apply(ResourceLocation.withDefaultNamespace("block/" + metal(variant.material())));
        var wood = atlas.apply(ResourceLocation.withDefaultNamespace("block/dark_oak_planks"));
        var frame = ItemRenderer.getFoilBufferDirect(buffers, RenderType.entitySolid(InventoryMenu.BLOCK_ATLAS), true, foil);
        var hardware = new Surface(pose.last(), frame, metal, light, overlay);
        var grip = new Surface(pose.last(), frame, wood, light, overlay);
        hardware.rod(axis(-0.12F), axis(CROWN), 0.025F, 0.022F);
        grip.rod(axis(-0.19F), axis(0.12F), 0.038F, 0.038F);
        hardware.rod(axis(0.11F), axis(0.15F), 0.045F, 0.045F);
        var last = axis(-0.19F);
        for (int i = 1; i <= 8; i++) {
            double angle = i * Math.PI / 8;
            var point = new Vector3f((float) (0.085 * (1 - Math.cos(angle))),
                    (float) (-0.19 - 0.085 * Math.sin(angle)), 0);
            grip.rod(last, point, 0.035F, 0.035F);
            last = point;
        }
        hardware.rod(last, new Vector3f(0.17F, -0.15F, 0), 0.039F, 0.04F);
        hardware.rod(axis(CROWN - 0.035F), axis(CROWN + 0.045F), 0.063F, 0.052F);
        hardware.rod(axis(CROWN + 0.045F), axis(1.37F - open * 0.13F), 0.065F, 0.001F);
        float collar = 0.23F + 0.49F * open;
        hardware.rod(axis(collar - 0.03F), axis(collar + 0.03F), 0.046F, 0.046F);
        for (int i = 0; i < 8; i++) {
            var shoulder = ring(i, 1, open);
            var edge = ring(i, 2, open);
            hardware.rod(axis(CROWN), shoulder, 0.011F, 0.012F);
            hardware.rod(shoulder, edge, 0.012F, 0.011F);
            hardware.rod(axis(collar), shoulder, 0.009F, 0.009F);
            hardware.rod(edge, radial(i, 0.11F + (RADIUS - 0.04F) * open, edge.y - 0.095F), 0.025F + open * 0.018F, 0.001F);
        }

        // The frame buffer may have been flushed once the cloth batch starts.
        var fabric = ItemRenderer.getFoilBufferDirect(buffers, RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS), true, foil);
        var cloth = new Surface(pose.last(), fabric, skin(variant), light, overlay);
        for (int i = 0; i < 8; i++) {
            for (int band = 0; band < 2; band++) {
                cloth.panel(ring(i, band, open), ring(i + 1, band, open),
                        ring(i + 1, band + 1, open), ring(i, band + 1, open), band * 0.5F, (band + 1) * 0.5F);
            }
        }
    }

    /// Centerline point.
    private static Vector3f axis(float y) {
        return new Vector3f(0, y, 0);
    }

    /// Folded pleats broaden into a two-slope dome around the fixed crown.
    private static Vector3f ring(int i, int band, float open) {
        return switch (band) {
            case 0 -> radial(i, 0.032F, CROWN);
            case 1 -> radial(i, 0.066F + (RADIUS * 0.56F - 0.066F) * open, 0.73F + 0.29F * open);
            default -> radial(i, 0.086F + (RADIUS - 0.086F) * open, 0.32F + 0.50F * open);
        };
    }

    /// Positions a rib endpoint on an octagon.
    private static Vector3f radial(int i, float radius, float height) {
        return new Vector3f((float) Math.cos(i * STEP) * radius, height, (float) Math.sin(i * STEP) * radius);
    }

    /// Draw operations confined to one atlas batch.
    @NotNullByDefault
    private record Surface(PoseStack.Pose pose, VertexConsumer vertices, TextureAtlasSprite sprite, int light, int overlay) {
        /// Builds a tapered prism around an arbitrary segment.
        void rod(Vector3f start, Vector3f end, float r0, float r1) {
            var dir = new Vector3f(end).sub(start).normalize();
            var x = new Vector3f(dir).cross(Math.abs(dir.z) > 0.9F ? new Vector3f(1, 0, 0) : new Vector3f(0, 0, 1)).normalize();
            var z = new Vector3f(dir).cross(x);
            // Seal the exposed shoulders of the spearhead, rim spikes and handle joints.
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
