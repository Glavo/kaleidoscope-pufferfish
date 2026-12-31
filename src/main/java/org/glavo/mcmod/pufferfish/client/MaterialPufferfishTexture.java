// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.platform.NativeImage;
import org.jetbrains.annotations.Unmodifiable;

/// Shades crafted fish with material highlights while retaining their eyes and mouth.
public final class MaterialPufferfishTexture {
    private static final int[] COPPER = {0x653322, 0x985035, 0xC5724B, 0xE5A076, 0xFFD3AC, 0xFFF0D5};
    private static final int[] IRON = {0x45474C, 0x73787F, 0xA3A9AD, 0xCDD2D3, 0xEDF1EE, 0xFFFFFF};
    private static final int[] DIAMOND = {0x155B63, 0x258C91, 0x39B8B3, 0x6EE1D6, 0xBAFFF1, 0xE9FFFA};
    /// Tileable 8x8 crystalline facet mask inspired by vanilla obsidian.
    private static final String @Unmodifiable [] OBSIDIAN_FACETS = {
            "d..mm...",
            "dd.mh.d.",
            "...d..dd",
            ".m.dd...",
            "mh...d.m",
            "d...dd.m",
            "..d.m..d",
            ".dd.mh.."
    };
    /// Base obsidian body shades ordered from dark shadow to violet midtone.
    private static final int @Unmodifiable [] OBSIDIAN_BODY = {0x0F091A, 0x181029, 0x261A3E, 0x3A275C};
    private static final int[] GOLDEN = {0x752802, 0xB26411, 0xDC9613, 0xFAD64A, 0xFDF55F, 0xFFFDE0};

    private MaterialPufferfishTexture() {}

    /// Identifies the vanilla eye pixels in item or entity UV space.
    private static boolean isEye(int u, int v, boolean entity) {
        return entity
                ? v == 9 && (u == 9 || u == 10 || u == 13 || u == 14)
                    || v == 28 && (u == 17 || u == 21) || v == 29 && (u == 3 || u == 5)
                    || (v == 6 || v == 7) && (u == 25 || u == 29)
                : v == 5 && (u == 9 || u == 10) || v == 6 && (u == 4 || u == 5);
    }

    /// Identifies front-facing facial regions where crystal contrast is softened to keep eyes readable.
    private static boolean isFaceRegion(int u, int v, boolean entity) {
        if (!entity) return v >= 4 && v <= 7 && u >= 3 && u <= 11;
        return u >= 8 && u < 16 && v >= 8 && v < 14
                || u >= 17 && u < 22 && v >= 27 && v < 32
                || u >= 3 && u < 6 && v >= 29 && v < 32;
    }

    /// Recolors the fish inside a vanilla pufferfish bucket sprite with crystalline obsidian shading.
    public static void recolorSturdyBucket(NativeImage image) {
        recolorSturdy(image, false, true);
    }

    /// Recolors the fish inside a vanilla pufferfish bucket sprite for a patterned custom material.
    public static void recolorBucket(NativeImage image, String material) {
        if (material.equals("sturdy")) {
            recolorSturdy(image, false, true);
            return;
        }
        recolorPatterned(image, material, false, true);
    }

    /// Branching seams tile across scaled entity, bucket and inventory sprites.
    private static final String VOID_RIFTS = "..*....." + "..+....." + "...+...+" + "....*++."
            + "...+...." + "++*....." + ".+......" + "..+.....";

    /// Shades patterned fish using tileable 8x8 masks.
    private static void recolorPatterned(NativeImage image, String material, boolean entity, boolean bucket) {
        int size = entity ? 32 : 16;
        for (int y = 0; y < image.getHeight(); y++) {
            int v = y % image.getWidth() * size / image.getWidth();
            for (int x = 0; x < image.getWidth(); x++) {
                int u = x * size / image.getWidth();
                int pixel = image.getPixelRGBA(x, y);
                if ((pixel >>> 24) == 0) continue;
                int red = pixel & 255;
                int green = pixel >>> 8 & 255;
                int blue = pixel >>> 16 & 255;
                int brightness = Math.max(red, Math.max(green, blue));
                boolean warm = red > blue + 12 && green > blue + 8;
                boolean bucketFin = bucket && blue > red + 25 && green >= blue - 35 && v <= 9 && (u <= 3 || u >= 11);
                if (bucket && !warm && !bucketFin) continue;
                char mark = OBSIDIAN_FACETS[v & 7].charAt(u & 7);
                boolean face = isFaceRegion(u, v, entity);
                int rgb = switch (material) {
                    case "redstone" -> {
                        if (!bucket && isEye(u, v, entity)) yield brightness < 120 ? 0x1A0404 : 0xFF4230;
                        if (brightness < 75) yield 0x260808;
                        if (blue > red + 10) yield brightness >= 185 ? 0xC43B2E : 0x7A1C16;
                        if (blue >= 115 && red >= 210) yield brightness >= 245 ? 0xB89B96 : 0x8C6B67;
                        yield mark == 'h' ? 0xFF3824 : mark == 'm' ? 0xC91E16 : mark == 'd' ? 0x4A0C0C
                                : face ? 0x8F201B : brightness > 200 ? 0xA8241C : 0x6E1410;
                    }
                    case "amethyst" -> {
                        if (!bucket && isEye(u, v, entity)) yield brightness < 120 ? 0x23103B : 0xFFF0FF;
                        if (brightness < 75) yield 0x2A1447;
                        if (blue > red + 10) yield brightness >= 185 ? 0xEBD2FF : 0x9B6CE0;
                        if (blue >= 115 && red >= 210) yield brightness >= 245 ? 0xE5CCF7 : 0xB996D9;
                        yield mark == 'h' ? 0xF7E8FF : mark == 'm' ? 0xC99BFF : mark == 'd' ? 0x5B368F
                                : face ? 0xA678E8 : brightness > 200 ? 0xB88BF5 : 0x7E52C4;
                    }
                    case "void" -> {
                        if (!bucket && isEye(u, v, entity)) yield brightness < 120 ? 0xE57DFF : 0xFFF0FF;
                        if (brightness < 65) yield 0x0B0812;
                        if (blue >= 115 && red >= 210) yield brightness >= 245 ? 0x432361 : 0x32194A;
                        char seam = VOID_RIFTS.charAt((v & 7) * 8 + (u & 7));
                        if (seam == '*') yield 0xE57DFF;
                        if (seam == '+') yield 0xCC00FA;
                        if (blue > red + 10) yield 0x65349B;
                        yield mark == 'd' ? 0x0B0812 : brightness > 185 ? 0x1C102B : 0x130D20;
                    }
                    case "sculk" -> {
                        if (!bucket && isEye(u, v, entity)) yield brightness < 120 ? 0x041217 : 0x68FFF2;
                        if (brightness < 75) yield 0x040F14;
                        if (blue > red + 10) yield brightness >= 185 ? 0x8DABA8 : 0x4D6B6E;
                        if (blue >= 115 && red >= 210) yield brightness >= 245 ? 0x9CB3B5 : 0x688287;
                        yield mark == 'h' ? 0x68FFF2 : mark == 'm' ? 0x1CD2C6 : mark == 'd' ? 0x06191F
                                : face ? 0x0E2F38 : brightness > 200 ? 0x16444F : 0x0A242C;
                    }
                    default -> throw new IllegalArgumentException("Unknown patterned material: " + material);
                };
                image.setPixelRGBA(x, y, pixel & 0xFF000000 | (rgb & 255) << 16 | rgb & 0xFF00 | rgb >>> 16);
            }
        }
    }

    /// Shades a sturdy fish with deep crystalline obsidian, muted basalt-lavender belly, and smoked-amethyst fins.
    private static void recolorSturdy(NativeImage image, boolean entity, boolean bucket) {
        int size = entity ? 32 : 16;
        for (int y = 0; y < image.getHeight(); y++) {
            int v = y % image.getWidth() * size / image.getWidth();
            for (int x = 0; x < image.getWidth(); x++) {
                int u = x * size / image.getWidth();
                int pixel = image.getPixelRGBA(x, y);
                if ((pixel >>> 24) == 0) continue;
                int red = pixel & 255;
                int green = pixel >>> 8 & 255;
                int blue = pixel >>> 16 & 255;
                int brightness = Math.max(red, Math.max(green, blue));
                boolean warm = red > blue + 12 && green > blue + 8;
                // Only recolor the cyan-blue fins protruding from the bucket, leaving water and iron intact.
                boolean bucketFin = bucket && blue > red + 25 && green >= blue - 35 && v <= 9 && (u <= 3 || u >= 11);
                if (bucket && !warm && !bucketFin) continue;

                int rgb;
                if (!bucket && isEye(u, v, entity)) {
                    rgb = brightness < 120 ? 0x07050C : 0xEFE2FF;
                } else if (brightness < 75) {
                    rgb = 0x080510;
                } else if (blue > red + 10) {
                    rgb = brightness >= 185 ? 0x997CC9 : brightness >= 150 ? 0x6F559C : 0x4A366E;
                } else if (blue >= 115 && red >= 210) {
                    rgb = brightness >= 245 ? 0x8A7BA6 : brightness >= 230 ? 0x6D5F8A : 0x52456B;
                    if (!entity && !bucket && (v == 9 || v == 10) && u >= 5 && u <= 7) rgb = 0xAA9AC7;
                } else {
                    char facet = OBSIDIAN_FACETS[v & 7].charAt(u & 7);
                    boolean face = isFaceRegion(u, v, entity);
                    int base = brightness < 150 ? 0 : brightness < 190 ? 1 : brightness < 220 ? 2 : 3;
                    rgb = OBSIDIAN_BODY[base];
                    if (facet == 'd') {
                        rgb = base == 0 ? 0x06030C : 0x0D0817;
                    } else if (facet == 'm') {
                        rgb = face ? (base >= 2 ? 0x422D69 : 0x2E1F4D) : (base >= 2 ? 0x573C87 : 0x3D2963);
                    } else if (facet == 'h') {
                        rgb = face ? (base >= 2 ? 0x5F4291 : 0x442E6E) : (base >= 2 ? 0x8760C2 : 0x614294);
                    }
                    if (!entity && !bucket && brightness >= 210 && v >= 2 && v <= 5 && (u + v == 9 || u + v == 10)) {
                        rgb = 0xB38EE8;
                    }
                }
                image.setPixelRGBA(x, y, pixel & 0xFF000000 | (rgb & 255) << 16 | rgb & 0xFF00 | rgb >>> 16);
            }
        }
    }

    /// Recolors the vanilla sprite or entity atlas while preserving facial details.
    public static void recolor(NativeImage image, String material, boolean entity) {
        if (material.equals("sturdy")) {
            recolorSturdy(image, entity, false);
            return;
        }
        if (material.equals("redstone") || material.equals("amethyst") || material.equals("sculk") || material.equals("void")) {
            recolorPatterned(image, material, entity, false);
            return;
        }
        int[] palette = switch (material) {
            case "copper" -> COPPER;
            case "exposed_copper" -> new int[] {0x4B4931, 0x77704C, 0xA08056, 0xB9996C, 0xD5BA8B, 0xE5D7AC};
            case "weathered_copper" -> new int[] {0x294E3D, 0x3C7257, 0x589779, 0x7DB393, 0xADD6B8, 0xD1E8CF};
            case "oxidized_copper" -> new int[] {0x174E43, 0x267566, 0x399B85, 0x58B69C, 0x8BD6BC, 0xBEEBDC};
            case "iron" -> IRON;
            case "diamond" -> DIAMOND;
            case "golden" -> GOLDEN;
            case "radiant" -> new int[] {0x656080, 0x9A92AE, 0xC8BDD3, 0xE7DAE7, 0xFFF1D5, 0xFFFFFF};
            default -> throw new IllegalArgumentException("Unknown pufferfish material: " + material);
        };
        int size = entity ? 32 : 16;
        for (int y = 0; y < image.getHeight(); y++) {
            int v = y % image.getWidth() * size / image.getWidth();
            for (int x = 0; x < image.getWidth(); x++) {
                int u = x * size / image.getWidth();
                int pixel = image.getPixelRGBA(x, y);
                int brightness = Math.max(pixel & 255, Math.max(pixel >>> 8 & 255, pixel >>> 16 & 255));
                if ((pixel >>> 24) == 0 || brightness < 75 || isEye(u, v, entity)) continue;
                int shade = brightness < 150 ? 0 : brightness < 190 ? 1 : brightness < 220 ? 2 : brightness < 245 ? 3 : 4;
                if (!entity && brightness >= 210 && v >= 2 && v <= 5 && (u + v == 9 || u + v == 10)) shade = 5;
                int rgb = palette[shade];
                image.setPixelRGBA(x, y, pixel & 0xFF000000 | (rgb & 255) << 16 | rgb & 0xFF00 | rgb >>> 16);
            }
        }
    }
}
