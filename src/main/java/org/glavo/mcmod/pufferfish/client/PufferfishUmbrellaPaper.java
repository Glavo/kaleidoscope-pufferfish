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
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle;
import org.jetbrains.annotations.NotNullByDefault;

/// Undecorated canopy material, replaceable per variant by resource packs.
@NotNullByDefault
final class PufferfishUmbrellaPaper {
    /// Square spanning the whole canopy.
    private static final int SIZE = 32;

    /// Sprite factory only.
    private PufferfishUmbrellaPaper() {}

    /// Supplies the paper as an ordinary, replaceable atlas sprite.
    static ResourceLocation id(PufferfishVariant variant) {
        return PufferfishPlease.id("item/" + variant.skinName() + "_umbrella_paper");
    }

    /// A soft wash fades from the crown to the original dye at the edge.
    static SpriteContents create(PufferfishVariant variant) {
        var image = new NativeImage(SIZE, SIZE, false);
        int pigment = pigment(variant);
        int sheen = switch (PufferfishUmbrellaStyle.of(variant.material())) {
            case RANGER -> 0xFFF2CA;
            case TITAN -> 0xBACCD7;
            case PHANTOM -> 0xFFFAFF;
        };
        float center = (SIZE - 1) * 0.5F;
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                float radius = (float) Math.hypot(x - center, y - center) / center;
                float wash = 0.2F * Math.max(0, 1 - radius);
                int color = FastColor.ARGB32.lerp(wash, pigment, sheen);
                image.setPixelRGBA(x, y, FastColor.ABGR32.fromArgb32(0xFF000000 | color));
            }
        }
        return new SpriteContents(id(variant), new FrameSize(SIZE, SIZE), image, ResourceMetadata.EMPTY);
    }

    /// Base shade of the dyed skin or material.
    private static int pigment(PufferfishVariant variant) {
        if (variant.color() != null) return variant.color().getTextureDiffuseColor();
        return switch (variant.material()) {
            case NORMAL -> 0xF1C578;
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
            case HEAVY -> 0x344456;
            case RADIANT -> 0xF9D755;
            case VOID -> 0x54277B;
        };
    }
}
