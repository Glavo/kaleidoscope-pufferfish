// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceMetadata;
import net.minecraft.util.FastColor;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.PufferfishVariant;
import org.jetbrains.annotations.NotNullByDefault;

/// One continuous oil-paper print across all gores, with a flowering branch and a small pufferfish seal.
@NotNullByDefault
final class PufferfishUmbrellaPaper {
    /// The square spans the whole canopy, including the bound rim.
    private static final int SIZE = 64;
    /// Work in RGB and convert to the native byte order only when writing a pixel.
    private final NativeImage image = new NativeImage(SIZE, SIZE, false);

    /// Supplies the paper as an ordinary, replaceable atlas sprite.
    static ResourceLocation id(PufferfishVariant variant) {
        return PufferfishPlease.id("item/" + variant.skinName() + "_umbrella_paper");
    }

    /// Transfers the completed image to the sprite.
    static SpriteContents create(PufferfishVariant variant) {
        var paper = new PufferfishUmbrellaPaper(variant);
        return new SpriteContents(id(variant), new FrameSize(SIZE, SIZE), paper.image, ResourceMetadata.EMPTY);
    }

    /// Preserves the dye or material family while keeping the natural paper visible.
    private static int pigment(PufferfishVariant variant) {
        if (variant.color() != null) return variant.color().getTextureDiffuseColor();
        return switch (variant.material()) {
            case NORMAL -> 0xF5BA52;
            case COPPER -> switch (variant.oxidation()) {
                case 0 -> 0xCD6A3F;
                case 1 -> 0xBC8469;
                case 2 -> 0x5A9B87;
                default -> 0x2B9D8E;
            };
            case IRON -> 0xA3BBC6;
            case GOLDEN -> 0xE9AB12;
            case DIAMOND -> 0x40D5D7;
            case STURDY -> 0x406699;
            case REDSTONE -> 0xC62318;
            case AMETHYST -> 0xAE7DE7;
            case SCULK -> 0x0F5556;
            case NETHERITE -> 0x583E4E;
            case HEAVY -> 0x36414B;
            case RADIANT -> 0xFFF274;
            case VOID -> 0x422165;
        };
    }

    /// Two concentric rims and faint radial folds show the turn of the cloth.
    private PufferfishUmbrellaPaper(PufferfishVariant variant) {
        int dye = pigment(variant);
        boolean dark = (dye >> 16 & 255) + 2 * (dye >> 8 & 255) + (dye & 255) < 424;
        int edge = mix(dye, 0x401B1B, dark ? 0.42F : 0.68F);
        int ink = dark ? 0xEACF98 : 0x542829;
        int flower = dark ? 0xFFBDA8 : 0xBD3531;
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                double u = x - 31.5;
                double v = y - 31.5;
                double r = Math.hypot(u, v);
                float fold = (float) Math.cos(PufferfishUmbrellaModel.RIBS * Math.atan2(v, u));
                float grain = ((x * 47 + y * 31 + x * y * 13) & 15) * 0.0025F;
                float wash = (dark ? 0.08F : 0.29F) + (float) (32 - r) * 0.008F + 0.035F * fold + grain;
                int paper = mix(dye, 0xFFF4CE, Math.max(0, wash));
                if (r > 30.5 || r > 27.3 && r < 28.55 || r < 3.4) paper = edge;
                else if (r > 29.4 || r < 4.4) paper = 0xF5CD79;
                pixel(x, y, paper);
            }
        }
        line(7, 46, 15, 42, ink);
        line(7, 47, 15, 43, ink);
        line(15, 42, 22, 32, ink);
        line(22, 32, 21, 23, ink);
        line(21, 23, 25, 17, ink);
        line(15, 42, 15, 30, ink);
        line(15, 34, 11, 30, ink);
        line(22, 30, 15, 23, ink);
        line(12, 44, 23, 45, ink);
        line(23, 45, 30, 41, ink);
        blossom(15, 35, flower);
        blossom(21, 27, flower);
        blossom(24, 45, flower);
        blossom(25, 17, flower);
        pixel(15, 23, flower);
        pixel(11, 30, flower);
        pixel(29, 24, flower);
        pixel(30, 25, flower);
        pixel(33, 16, flower);
        pixel(34, 16, flower);
        // A small round fish swimming toward the branch.
        for (int y = -4; y <= 4; y++) {
            for (int x = -5; x <= 5; x++) {
                if (x * x + y * y <= 21) pixel(46 + x, 34 + y, y > 1 ? 0xFFEBB6 : ink);
            }
        }
        for (int i = 1; i < 3; i++) line(50 + i, 34 - i, 50 + i, 34 + i, ink);
        pixel(43, 33, 0x241D2A);
        pixel(44, 33, 0xFFF3DB);
        pixel(44, 32, 0xFFF3DB);
        pixel(47, 29, ink);
        pixel(45, 29, ink);
        pixel(48, 33, flower);
        pixel(47, 34, flower);
        pixel(39, 31, ink);
        pixel(37, 28, ink);
    }

    /// Five petals with a gilt center.
    private void blossom(int x, int y, int color) {
        for (int i = 0; i < 5; i++) {
            double angle = i * (2 * Math.PI / 5) + 0.4;
            int dx = (int) Math.round(2 * Math.sin(angle));
            int dy = (int) Math.round(2 * Math.cos(angle));
            pixel(x + dx, y + dy, color);
            pixel(x + dx / 2, y + dy, color);
            pixel(x + dx, y + dy / 2, color);
        }
        pixel(x, y, 0xFFCE6A);
    }

    /// Paints a one-pixel branch between the specified endpoints.
    private void line(int x, int y, int endX, int endY, int color) {
        int steps = Math.max(Math.abs(endX - x), Math.abs(endY - y));
        for (int i = 0; i <= steps; i++) {
            float t = (float) i / steps;
            pixel(x + Math.round((endX - x) * t), y + Math.round((endY - y) * t), color);
        }
    }

    /// Draws an opaque pixel in the native texture format.
    private void pixel(int x, int y, int rgb) {
        image.setPixelRGBA(x, y, FastColor.ABGR32.fromArgb32(0xFF000000 | rgb));
    }

    /// Interpolates pigment and unpainted paper colors.
    private static int mix(int color, int other, float weight) {
        return FastColor.ARGB32.lerp(weight, color, other);
    }
}
