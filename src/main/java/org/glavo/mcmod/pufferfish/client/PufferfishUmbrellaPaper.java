// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceMetadata;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.glavo.mcmod.pufferfish.PufferfishMaterial;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.PufferfishVariant;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Generates 64x64 oil-paper canopies textured from each variant's pufferfish skin, replaceable by resource packs.
@NotNullByDefault
final class PufferfishUmbrellaPaper {
    /// Square resolution spanning the whole circular canopy.
    private static final int SIZE = 64;
    /// Radial UV scale matching {@link PufferfishUmbrellaModel}.
    private static final double UV_RADIUS = 0.499;

    /// Sprite factory only.
    private PufferfishUmbrellaPaper() {}

    /// Supplies the paper as an ordinary, replaceable atlas sprite.
    static ResourceLocation id(PufferfishVariant variant) {
        return PufferfishPlease.id("item/" + variant.skinName() + "_umbrella_paper");
    }

    /// Combines real pufferfish skin grain, warm oil-paper wash, radial ribs and classical lacquer borders.
    /// Ownership of {@code source} is transferred to this method and always closed before returning.
    static SpriteContents create(ResourceLocation id, FrameSize size, NativeImage source,
                                 ResourceMetadata metadata, PufferfishVariant variant) {
        try (source) {
            PufferfishSkinTexture.recolorSource(source, variant.skinName());
            if (variant.material() == PufferfishMaterial.GOLDEN) {
                MaterialPufferfishTexture.recolor(source, "golden", true);
            }
            var style = PufferfishUmbrellaStyle.of(variant.material());
            int ribs = switch (style) {
                case RANGER -> 24;
                case TITAN -> 8;
                case PHANTOM -> 12;
            };
            int petals = style == PufferfishUmbrellaStyle.PHANTOM ? 6 : 8;
            int sheen = switch (style) {
                case RANGER -> 0xFFF4D6;
                case TITAN -> 0xC4D2DC;
                case PHANTOM -> 0xF8F0FF;
            };
            int ribColor = switch (style) {
                case RANGER -> 0x5A3F1E;
                case TITAN -> 0x1C2229;
                case PHANTOM -> variant.material() == PufferfishMaterial.VOID ? 0x3D235C : 0x8A6A28;
            };
            int waistColor = switch (style) {
                case RANGER -> 0xF2D99A;
                case TITAN -> 0x9BB0BE;
                case PHANTOM -> 0xFFE8A6;
            };
            int capColor = switch (style) {
                case RANGER -> 0x6E2719;
                case TITAN -> 0x252D36;
                case PHANTOM -> variant.material() == PufferfishMaterial.VOID ? 0x6E3CA8 : 0xD8A842;
            };
            int borderColor = borderColor(variant);
            @Nullable Integer dyeColor = variant.color() == null ? null : variant.color().getTextureDiffuseColor();
            double scaleX = size.width() / 32.0;
            double scaleY = size.height() / 32.0;

            var image = new NativeImage(SIZE, SIZE, false);
            try {
                for (int y = 0; y < SIZE; y++) {
                    double dy = (y + 0.5 - SIZE * 0.5) / (SIZE * UV_RADIUS);
                    for (int x = 0; x < SIZE; x++) {
                        double dx = (x + 0.5 - SIZE * 0.5) / (SIZE * UV_RADIUS);
                        double rawR = Math.hypot(dx, dy);
                        double r = Math.min(1.0, rawR);
                        // Keep corners outside the circular rim filled with opaque border lacquer to avoid mip bleeding.
                        if (rawR > 1.0) {
                            image.setPixelRGBA(x, y, FastColor.ABGR32.fromArgb32(0xFF000000 | borderColor));
                            continue;
                        }
                        double theta = Math.atan2(dy, dx);
                        if (theta < 0) theta += Math.PI * 2.0;

                        // Layer 1: seamlessly mirrored pufferfish dorsal and soft flank texture.
                        double sector = theta * petals / (Math.PI * 2.0);
                        double frac = sector - Math.floor(sector);
                        double sym = frac < 0.5 ? frac * 2.0 : (1.0 - frac) * 2.0;
                        double u = 8.0 + sym * 7.0;
                        double v = Math.min(7.0, (r / 0.82) * 7.0);
                        int color = sampleRgb(source, size, u * scaleX, v * scaleY);
                        if (dyeColor != null) {
                            color = tintRgb(color, dyeColor);
                        }
                        if (r > 0.68) {
                            float bellyMix = 0.35F * Mth.clamp((float) ((r - 0.68) / 0.21), 0.0F, 1.0F);
                            double flankV = 11.0 + Mth.clamp((float) ((r - 0.68) / 0.21), 0.0F, 1.0F) * 3.5;
                            int flank = sampleRgb(source, size, (sym * 7.0) * scaleX, flankV * scaleY);
                            color = lerpRgb(bellyMix, color, flank);
                        }

                        // Layer 2: warm translucent oil-paper center wash.
                        if (r < 0.38) {
                            float wash = (float) (0.28 * Math.pow(1.0 - r / 0.38, 1.6));
                            color = lerpRgb(wash, color, sheen);
                        }
                        if (style == PufferfishUmbrellaStyle.RANGER) {
                            color = lerpRgb(0.05F, color, sheen);
                        }

                        // Layer 3: radial bamboo/steel/crystal ribs and subtle gore pleat shading.
                        double gore = theta * ribs / (Math.PI * 2.0);
                        double goreFrac = gore - Math.floor(gore);
                        double pleat = 1.0 + 0.045 * (2.0 * Math.sin(Math.PI * goreFrac) - 1.0);
                        color = scaleRgb(color, pleat);
                        if (r >= 0.09 && r <= 0.90) {
                            double arcSpacingPx = (Math.PI * 2.0 * Math.max(r, 0.08) * (SIZE * UV_RADIUS)) / ribs;
                            double arcDistPx = Math.min(goreFrac, 1.0 - goreFrac) * arcSpacingPx;
                            if (arcDistPx < 0.85) {
                                float ribMix = (float) (0.17 * (1.0 - arcDistPx / 0.85));
                                color = lerpRgb(ribMix, color, ribColor);
                            }
                        }

                        // Layer 4: fine inner waistline, classical outer lacquer border and crown rosette.
                        if (r >= 0.78 && r <= 0.81) {
                            float waist = 1.0F - (float) (Math.abs(r - 0.795) / 0.015);
                            color = lerpRgb(0.55F * Mth.clamp(waist, 0.0F, 1.0F), color, waistColor);
                        }
                        if (r >= 0.88) {
                            float rim = Mth.clamp((float) ((r - 0.88) / 0.02), 0.0F, 1.0F);
                            int edge = borderColor;
                            if (variant.material() == PufferfishMaterial.VOID && r >= 0.89 && r <= 0.92) {
                                edge = 0xC89B42;
                            }
                            color = lerpRgb(rim, color, edge);
                        }
                        if (r < 0.10) {
                            if (r >= 0.085) {
                                color = lerpRgb(0.65F, color, waistColor);
                            } else {
                                float cap = Mth.clamp((float) ((0.095 - r) / 0.015), 0.0F, 1.0F);
                                color = lerpRgb(cap, color, capColor);
                            }
                        }
                        image.setPixelRGBA(x, y, FastColor.ABGR32.fromArgb32(0xFF000000 | color));
                    }
                }
                return new SpriteContents(id, new FrameSize(SIZE, SIZE), image, ResourceMetadata.EMPTY);
            } catch (RuntimeException | Error exception) {
                image.close();
                throw exception;
            }
        }
    }

    /// Bilinearly samples an RGB texel inside the first animation frame of {@code source}.
    private static int sampleRgb(NativeImage source, FrameSize size, double x, double y) {
        int maxX = Math.max(0, size.width() - 1);
        int maxY = Math.max(0, size.height() - 1);
        double cx = Mth.clamp(x, 0.0, maxX);
        double cy = Mth.clamp(y, 0.0, maxY);
        int x0 = (int) Math.floor(cx);
        int y0 = (int) Math.floor(cy);
        int x1 = Math.min(x0 + 1, maxX);
        int y1 = Math.min(y0 + 1, maxY);
        float fx = (float) (cx - x0);
        float fy = (float) (cy - y0);
        int c00 = abgrToRgb(source.getPixelRGBA(x0, y0));
        int c10 = abgrToRgb(source.getPixelRGBA(x1, y0));
        int c01 = abgrToRgb(source.getPixelRGBA(x0, y1));
        int c11 = abgrToRgb(source.getPixelRGBA(x1, y1));
        int top = lerpRgb(fx, c00, c10);
        int bottom = lerpRgb(fx, c01, c11);
        return lerpRgb(fy, top, bottom);
    }

    /// Converts a packed ABGR pixel from {@link NativeImage} to a 24-bit RGB integer.
    private static int abgrToRgb(int abgr) {
        return ((abgr & 0xFF) << 16) | (abgr & 0xFF00) | ((abgr >>> 16) & 0xFF);
    }

    /// Brightness-preserving RGB tint matching {@link PufferfishSkinTexture}.
    private static int tintRgb(int rgb, int dye) {
        int red = rgb >>> 16 & 255;
        int green = rgb >>> 8 & 255;
        int blue = rgb & 255;
        int brightness = Math.max(red, Math.max(green, blue));
        int r = (dye >>> 16 & 255) * brightness / 255;
        int g = (dye >>> 8 & 255) * brightness / 255;
        int b = (dye & 255) * brightness / 255;
        return r << 16 | g << 8 | b;
    }

    /// Linearly interpolates two packed 24-bit RGB colors.
    private static int lerpRgb(float weight, int from, int to) {
        float w = Mth.clamp(weight, 0.0F, 1.0F);
        int r = Math.round(Mth.lerp(w, (from >>> 16) & 255, (to >>> 16) & 255));
        int g = Math.round(Mth.lerp(w, (from >>> 8) & 255, (to >>> 8) & 255));
        int b = Math.round(Mth.lerp(w, from & 255, to & 255));
        return (r << 16) | (g << 8) | b;
    }

    /// Gently scales RGB luminance for rib pleat shading.
    private static int scaleRgb(int rgb, double factor) {
        int r = Mth.clamp((int) Math.round(((rgb >>> 16) & 255) * factor), 0, 255);
        int g = Mth.clamp((int) Math.round(((rgb >>> 8) & 255) * factor), 0, 255);
        int b = Mth.clamp((int) Math.round((rgb & 255) * factor), 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    /// Chooses a classical lacquer or darkened metallic rim color matching each variant.
    private static int borderColor(PufferfishVariant variant) {
        if (variant.color() != null) {
            return lerpRgb(0.55F, variant.color().getTextureDiffuseColor(), 0x3A2116);
        }
        return switch (variant.material()) {
            case NORMAL -> 0x7C3221;
            case COPPER -> switch (variant.oxidation()) {
                case 0 -> 0x6D341E;
                case 1 -> 0x5E4435;
                case 2 -> 0x2A5448;
                default -> 0x16554C;
            };
            case IRON -> 0x4E5B66;
            case GOLDEN -> 0x9C650D;
            case DIAMOND -> 0x19696D;
            case STURDY -> 0x1C132D;
            case REDSTONE -> 0x66100C;
            case AMETHYST -> 0x563288;
            case SCULK -> 0x072B2E;
            case NETHERITE -> 0x2E2029;
            case HEAVY -> 0x222C38;
            case RADIANT -> 0xE5B23A;
            case VOID -> 0x3E1E5C;
        };
    }
}
