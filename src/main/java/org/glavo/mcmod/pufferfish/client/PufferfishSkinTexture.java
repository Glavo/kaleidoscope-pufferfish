// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.glavo.mcmod.pufferfish.PufferfishMaterial;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceMetadata;

/// Unfolds the inflated pufferfish model's back and lower flank into a tileable skin.
public final class PufferfishSkinTexture {
    /// Lowercase material names handled directly by MaterialPufferfishTexture.
    private static final @Unmodifiable Set<String> MATERIAL_RECOLOR_NAMES = Stream.of(PufferfishMaterial.values())
            .filter(material -> material != PufferfishMaterial.NORMAL
                    && material != PufferfishMaterial.GOLDEN
                    && material != PufferfishMaterial.NETHERITE
                    && material != PufferfishMaterial.HEAVY)
            .map(material -> material.name().toLowerCase(java.util.Locale.ROOT))
            .collect(Collectors.toUnmodifiableSet());

    /// Prevents construction of this texture utility.
    private PufferfishSkinTexture() {}

    /// Returns whether the given fish/skin/equipment identifier uses MaterialPufferfishTexture recoloring.
    static boolean usesMaterialRecolor(String name) {
        String normalized = name.startsWith("waxed_") ? name.substring("waxed_".length()) : name;
        int suffix = normalized.indexOf("_pufferfish");
        if (suffix <= 0) return false;
        String prefix = normalized.substring(0, suffix);
        return prefix.endsWith("copper") || MATERIAL_RECOLOR_NAMES.contains(prefix);
    }

    /// Applies the matching metal fish pattern before sampling a skin or equipment texture.
    public static void recolorSource(NativeImage image, String name) {
        if (name.startsWith("waxed_")) name = name.substring("waxed_".length());
        if (name.startsWith("netherite_")) PufferfishTextures.recolor(image, PufferfishTextures.NETHERITE_COLOR);
        else if (name.startsWith("heavy_")) HeavyPufferfishVisuals.recolor(image, true);
        else if (usesMaterialRecolor(name)) {
            MaterialPufferfishTexture.recolor(image, name.substring(0, name.indexOf("_pufferfish")), true);
        }
    }

    /// Creates a skin sprite with a dorsal center and pale belly edges, excluding eyes and fins.
    /// Each frame has identical opposing edge pixels: the lengthwise pattern is mirrored,
    /// and both belly edges sample the same flank in opposite directions.
    /// Source frames use the vanilla entity texture's 32-by-32 UV layout; larger frames retain
    /// their resolution. Animation frame layout and metadata are retained. The source image
    /// is closed before this method returns or throws; the returned sprite owns the output image.
    ///
    /// @param id the output sprite identifier
    /// @param size the dimensions of one source animation frame
    /// @param source the entity texture, whose ownership is transferred to this method
    /// @param metadata the source animation metadata
    /// @param color the RGB body tint, or null to retain the original skin color
    /// @return the generated skin sprite
    public static SpriteContents create(ResourceLocation id, FrameSize size, NativeImage source,
            ResourceMetadata metadata, @Nullable Integer color) {
        try (source) {
            recolorSource(source, id.getPath().substring(id.getPath().lastIndexOf('/') + 1));
            int width = Math.max(1, size.width() / 2);
            int height = Math.max(1, size.height() / 2);
            var image = new NativeImage(source.getWidth() / size.width() * width,
                    source.getHeight() / size.height() * height, false);
            try {
                for (int y = 0; y < image.getHeight(); y++) {
                    for (int x = 0; x < image.getWidth(); x++) {
                        int localX = x % width;
                        int localY = y % height;
                        double across = localX * 16.0 / width;
                        double edge = Math.min(localX, width - 1 - localX) * 16.0 / width;
                        double along = Math.min(localY, height - 1 - localY) * 16.0 / height;
                        double u;
                        double v;
                        if (edge < 4) {
                            u = along;
                            v = 16 - edge - 16.0 / width;
                        } else {
                            u = across + 4;
                            v = along;
                        }
                        int sourceX = x / width * size.width() + (int) (u * size.width() / 32);
                        int sourceY = y / height * size.height() + (int) (v * size.height() / 32);
                        int pixel = source.getPixelRGBA(sourceX, sourceY);
                        if (id.getPath().equals("block/golden_pufferfish_skin")) {
                            pixel = tint(pixel, edge < 4 ? 0xFFF2A6 : 0xFFC52B);
                        } else if (color != null && edge >= 4) pixel = tint(pixel, color);
                        image.setPixelRGBA(x, y, pixel);
                    }
                }
                return new SpriteContents(id, new FrameSize(width, height), image, metadata);
            } catch (RuntimeException | Error exception) {
                image.close();
                throw exception;
            }
        }
    }

    /// Tints a dorsal pixel using its brightness while retaining its alpha channel.
    private static int tint(int pixel, int color) {
        int brightness = Math.max(pixel & 255, Math.max(pixel >>> 8 & 255, pixel >>> 16 & 255));
        int red = (color >>> 16 & 255) * brightness / 255;
        int green = (color >>> 8 & 255) * brightness / 255;
        int blue = (color & 255) * brightness / 255;
        return pixel & 0xFF000000 | blue << 16 | green << 8 | red;
    }
}
