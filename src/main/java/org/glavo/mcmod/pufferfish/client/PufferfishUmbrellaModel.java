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
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import org.glavo.mcmod.pufferfish.PufferfishMaterial;
import org.glavo.mcmod.pufferfish.PufferfishVariant;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle;
import org.jetbrains.annotations.NotNullByDefault;
import org.joml.Vector3f;

import java.util.function.Function;

/// Variant-specific folding frames in blocks relative to the wielder's hand.
@NotNullByDefault
public final class PufferfishUmbrellaModel {
    /// Height of the canopy crown above the hand.
    private static final float CROWN = 1.10F;
    /// Radius of the fabric at full extension, excluding the short tips.
    static final float RADIUS = 1.04F;

    /// Determines the cross-section along the shaft.
    private final PufferfishUmbrellaStyle style;
    /// Normalized travel of the sliding collar.
    private final float open;
    /// Number of panels around the shaft.
    private final int ribs;
    /// Angular spacing of adjacent ribs.
    private final double step;

    /// Keeps all joints and cloth panels on the same moving rings.
    private PufferfishUmbrellaModel(PufferfishUmbrellaStyle style, float open) {
        this.style = style;
        this.open = open;
        ribs = switch (style) {
            case RANGER -> 24;
            case TITAN -> 8;
            case PHANTOM -> 12;
        };
        step = Math.PI * 2 / ribs;
    }

    /// Distance from the grip to the end of the weapon, including the finial.
    public static float tip(PufferfishUmbrellaStyle style) {
        return switch (style) {
            case RANGER -> 1.221F;
            case TITAN -> 1.30F;
            case PHANTOM -> 1.26F;
        };
    }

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
        var model = new PufferfishUmbrellaModel(PufferfishUmbrellaStyle.of(variant.material()), open);
        var atlas = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
        var frame = ItemRenderer.getFoilBufferDirect(buffers, RenderType.entitySolid(InventoryMenu.BLOCK_ATLAS), true, foil);
        Function<String, Surface> block = name -> new Surface(pose.last(), frame,
                atlas.apply(ResourceLocation.withDefaultNamespace("block/" + name)), light, overlay);
        switch (model.style) {
            case RANGER -> model.bamboo(block.apply("stripped_bamboo_block"), block.apply("mangrove_planks"), block.apply("red_wool"));
            case TITAN -> model.steel(block.apply("netherite_block"), block.apply("iron_block"), block.apply("brown_wool"));
            case PHANTOM -> model.crystal(block.apply(variant.material() == PufferfishMaterial.VOID ? "amethyst_block" : "gold_block"),
                    block.apply("quartz_block_side"));
        }

        var type = model.style == PufferfishUmbrellaStyle.PHANTOM
                ? RenderType.entityTranslucent(InventoryMenu.BLOCK_ATLAS) : RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
        var fabric = ItemRenderer.getFoilBufferDirect(buffers, type, true, foil);
        var paper = new Surface(pose.last(), fabric, skin(variant), light, overlay);
        for (int i = 0; i < model.ribs; i++) {
            model.gore(paper, i, 0, 0.025F, 0.46F);
            model.gore(paper, i, 1, 0.46F, 1);
        }
    }

    /// Straight bamboo handle, silk knot and fine two-piece stretchers under the paper.
    private void bamboo(Surface cane, Surface lacquer, Surface thread) {
        cane.rod(axis(-0.19F), axis(CROWN + 0.11F), 0.017F, 0.012F);
        cane.rod(axis(-0.18F), axis(0.13F), 0.025F, 0.023F);
        lacquer.rod(axis(0.115F), axis(0.14F), 0.027F, 0.027F);
        lacquer.rod(axis(-0.19F), axis(-0.16F), 0.027F, 0.027F);
        lacquer.rod(axis(CROWN - 0.026F), axis(CROWN + 0.034F), 0.041F, 0.026F);
        lacquer.rod(axis(CROWN + 0.093F), axis(tip(style)), 0.017F, 0.014F);
        // A short silk knot hangs below the straight handle.
        thread.rod(axis(-0.18F), axis(-0.24F), 0.005F, 0.005F);
        thread.rod(axis(-0.235F), axis(-0.258F), 0.013F, 0.015F);
        thread.rod(axis(-0.258F), axis(-0.35F), 0.009F, 0.022F);
        float collar = 0.19F + 0.46F * open;
        lacquer.rod(axis(collar - 0.03F), axis(collar + 0.03F), 0.03F, 0.026F);
        if (open > 0.02F) {
            for (int i = 0; i < ribs; i++) {
                var elbow = ring(i, 1).add(0, -0.014F, 0);
                var tip = ring(i, 2).add(0, -0.012F, 0);
                cane.rod(axis(CROWN - 0.021F), elbow, 0.006F, 0.007F);
                cane.rod(elbow, tip, 0.007F, 0.004F);
                cane.rod(axis(collar), elbow, 0.005F, 0.004F);
            }
        }
    }

    /// Heavy iron ferrules and exterior flanges collapse around the head of a long-handled mace.
    private void steel(Surface steel, Surface iron, Surface leather) {
        steel.rod(axis(-0.36F), axis(CROWN), 0.03F, 0.026F);
        leather.rod(axis(-0.315F), axis(0.18F), 0.042F, 0.039F);
        iron.rod(axis(-0.335F), axis(-0.30F), 0.049F, 0.049F);
        steel.rod(axis(-0.38F), axis(-0.33F), 0.047F, 0.06F);
        iron.rod(axis(0.17F), axis(0.215F), 0.05F, 0.062F);
        steel.rod(axis(1.06F), axis(1.20F), 0.085F, 0.10F);
        iron.rod(axis(1.20F), axis(1.23F), 0.104F, 0.104F);
        steel.rod(axis(1.23F), axis(tip(style)), 0.104F, 0.072F);
        float collar = Mth.lerp(open, 0.30F, 0.58F);
        steel.rod(axis(collar - 0.04F), axis(collar + 0.04F), 0.064F, 0.052F);
        iron.rod(axis(collar - 0.01F), axis(collar + 0.01F), 0.065F, 0.065F);
        for (int i = 0; i < ribs; i++) {
            var elbow = ring(i, 1);
            var end = ring(i, 2);
            steel.rod(ring(i, 0), elbow, 0.026F, 0.03F);
            steel.rod(elbow, end, 0.03F, 0.016F);
            iron.rod(end, ring(i + 1, 2), 0.014F, 0.014F);
            steel.rod(axis(collar), elbow, 0.018F, 0.012F);
        }
    }

    /// Suspended crystal blades float just clear of the membrane, leaving a gap at every joint.
    private void crystal(Surface gem, Surface pearl) {
        gem.rod(axis(-0.20F), axis(0.18F), 0.027F, 0.024F);
        pearl.rod(axis(0.16F), axis(1.10F), 0.018F, 0.012F);
        pearl.rod(axis(-0.20F), axis(-0.17F), 0.031F, 0.031F);
        gem.rod(axis(-0.22F), axis(-0.26F), 0.006F, 0.036F);
        gem.rod(axis(-0.26F), axis(-0.34F), 0.036F, 0.002F);
        gem.rod(axis(0.15F), axis(0.22F), 0.04F, 0.009F);
        gem.rod(axis(CROWN - 0.05F), axis(CROWN + 0.025F), 0.03F, 0.047F);
        pearl.rod(axis(CROWN + 0.025F), axis(tip(style)), 0.047F, 0.002F);
        for (int i = 0; i < ribs; i += 2) {
            var start = ring(i, 0);
            var elbow = ring(i, 1);
            var end = ring(i, 2);
            gem.rod(start, new Vector3f(start).lerp(elbow, 0.91F), 0.016F, 0.004F);
            var joint = new Vector3f(elbow).lerp(end, 0.32F);
            pearl.rod(elbow, joint, 0.003F, 0.019F);
            gem.rod(joint, end, 0.019F, 0.009F);
            pearl.rod(end, new Vector3f(elbow).lerp(end, 1.13F), 0.017F, 0.001F);
        }
    }

    /// Centerline point.
    private static Vector3f axis(float y) {
        return new Vector3f(0, y, 0);
    }

    /// Folded bundles differ in section. The steel head widens high on the shaft and the crystal tips fan out.
    private Vector3f ring(int i, int band) {
        float radius;
        float y;
        if (band == 0) {
            radius = 0.025F;
            y = CROWN;
        } else if (band == 1) {
            float folded = switch (style) {
                case RANGER -> (i & 1) == 0 ? 0.039F : 0.030F;
                case TITAN -> 0.117F;
                case PHANTOM -> 0.056F;
            };
            radius = Mth.lerp(open, folded, RADIUS * 0.46F);
            y = switch (style) {
                case RANGER -> Mth.lerp(open, 0.69F, 1.0F);
                case TITAN -> Mth.lerp(open, 0.94F, 1.055F);
                case PHANTOM -> Mth.lerp(open, 0.72F, 0.965F);
            };
        } else {
            float folded = switch (style) {
                case RANGER -> (i & 1) == 0 ? 0.055F : 0.046F;
                case TITAN -> 0.079F;
                case PHANTOM -> 0.070F;
            };
            boolean inset = style == PufferfishUmbrellaStyle.PHANTOM && (i & 1) != 0;
            radius = Mth.lerp(open, folded, inset ? 0.94F : RADIUS);
            y = switch (style) {
                case RANGER -> Mth.lerp(open, 0.26F, 0.87F);
                case TITAN -> Mth.lerp(open, 0.40F, 0.85F);
                case PHANTOM -> Mth.lerp(open, 0.32F, inset ? 0.91F : 0.85F);
            };
        }
        return new Vector3f((float) Math.cos(i * step) * radius, y, (float) Math.sin(i * step) * radius);
    }

    /// Radial UVs keep a custom sprite aligned as the canopy opens.
    private void gore(Surface paper, int i, int band, float inner, float outer) {
        var a = ring(i, band);
        var b = ring(i + 1, band);
        var c = ring(i + 1, band + 1);
        var d = ring(i, band + 1);
        var normal = new Vector3f(b).sub(a).cross(new Vector3f(d).sub(a)).normalize();
        int color = style == PufferfishUmbrellaStyle.PHANTOM ? 0xBCFFFFFF : -1;
        paper.paperVertex(a, i * step, inner, normal, color);
        paper.paperVertex(b, (i + 1) * step, inner, normal, color);
        paper.paperVertex(c, (i + 1) * step, outer, normal, color);
        paper.paperVertex(d, i * step, outer, normal, color);
    }

    /// Draw operations confined to one atlas batch.
    @NotNullByDefault
    private record Surface(PoseStack.Pose pose, VertexConsumer vertices, TextureAtlasSprite sprite, int light, int overlay) {
        /// Builds a tapered prism around an arbitrary segment.
        void rod(Vector3f start, Vector3f end, float r0, float r1) {
            var dir = new Vector3f(end).sub(start).normalize();
            var x = new Vector3f(dir).cross(Math.abs(dir.z) > 0.9F ? new Vector3f(1, 0, 0) : new Vector3f(0, 0, 1)).normalize();
            var z = new Vector3f(dir).cross(x);
            // Close both ends of the prism.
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

        /// Leave a fraction of a texel inside the sprite to prevent edge bleeding.
        private void paperVertex(Vector3f point, double angle, float radius, Vector3f normal, int color) {
            vertex(point, 0.5F + 0.499F * radius * (float) Math.cos(angle),
                    0.5F + 0.499F * radius * (float) Math.sin(angle), normal, color);
        }

        /// Shades a quad from its geometry with continuous texture coordinates between bands.
        void panel(Vector3f a, Vector3f b, Vector3f c, Vector3f d, float v0, float v1) {
            var normal = new Vector3f(b).sub(a).cross(new Vector3f(d).sub(a)).normalize();
            vertex(a, 0, v0, normal, -1);
            vertex(b, 1, v0, normal, -1);
            vertex(c, 1, v1, normal, -1);
            vertex(d, 0, v1, normal, -1);
        }

        /// Maps normalized UVs to the active atlas sprite.
        void vertex(Vector3f point, float u, float v, Vector3f normal, int color) {
            vertices.addVertex(pose, point.x, point.y, point.z).setColor(color).setUv(sprite.getU(u), sprite.getV(v))
                    .setOverlay(overlay).setLight(light).setNormal(pose, normal.x, normal.y, normal.z);
        }
    }
}
