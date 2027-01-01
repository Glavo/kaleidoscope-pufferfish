// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.serialization.MapCodec;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.DyeColor;
import org.glavo.mcmod.pufferfish.PufferfishMaterial;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.PufferfishBlocks;
import org.glavo.mcmod.pufferfish.PufferfishVariant;

/// Registers generated fish and equipment sprites with resource pack overrides.
public final class PufferfishSpriteSource implements SpriteSource {
    public static final SpriteSourceType TYPE = new SpriteSourceType(MapCodec.unit(PufferfishSpriteSource::new));

    /// Adds the appropriate sprite supplier for each variant to the block atlas.
    @Override
    public void run(ResourceManager manager, Output output) {
        for (var name : org.glavo.mcmod.pufferfish.PufferfishMobs.VARIANTS.keySet()) {
            var id = PufferfishPlease.id("item/" + name + "_bucket");
            var replacement = manager.getResource(TEXTURE_ID_CONVERTER.idToFile(id));
            if (replacement.isPresent()) output.add(id, replacement.get());
            else manager.getResource(ResourceLocation.withDefaultNamespace("textures/item/pufferfish_bucket.png"))
                    .ifPresent(resource -> output.add(id, loader -> loader.loadSprite(id, resource, (sprite, size, image, metadata) -> {
                        recolorBucket(image, name);
                        return new SpriteContents(sprite, size, image, metadata);
                    })));
        }
        for (var name : org.glavo.mcmod.pufferfish.PufferfishArmor.VARIANTS.keySet()) {
            var id = PufferfishPlease.id("item/" + name);
            var replacement = manager.getResource(TEXTURE_ID_CONVERTER.idToFile(id));
            if (replacement.isPresent()) output.add(id, replacement.get());
            else manager.getResource(ResourceLocation.withDefaultNamespace("textures/item/leather_" + name.substring(name.lastIndexOf('_') + 1) + ".png"))
                    .ifPresent(resource -> output.add(id, loader -> loader.loadSprite(id, resource, (sprite, size, image, metadata) -> {
                        PufferfishArmorTextures.skin(manager, image, name, false);
                        return new SpriteContents(sprite, size, image, metadata);
                    })));
        }
        for (var name : org.glavo.mcmod.pufferfish.PufferfishCatArmor.VARIANTS.keySet()) {
            var id = PufferfishPlease.id("item/" + name);
            var replacement = manager.getResource(TEXTURE_ID_CONVERTER.idToFile(id));
            if (replacement.isPresent()) output.add(id, replacement.get());
            else manager.getResource(ResourceLocation.withDefaultNamespace("textures/item/wolf_armor.png"))
                    .ifPresent(resource -> output.add(id, loader -> loader.loadSprite(id, resource, (sprite, size, image, metadata) -> {
                        PufferfishArmorTextures.skin(manager, image, name, false);
                        return new SpriteContents(sprite, size, image, metadata);
                    })));
            var wornId = PufferfishPlease.id("entity/cat/" + name);
            var wornReplacement = manager.getResource(TEXTURE_ID_CONVERTER.idToFile(wornId));
            if (wornReplacement.isPresent()) output.add(wornId, wornReplacement.get());
            else manager.getResource(ResourceLocation.withDefaultNamespace("textures/entity/wolf/wolf_armor.png"))
                    .ifPresent(resource -> output.add(wornId, loader -> loader.loadSprite(wornId, resource, (sprite, size, image, metadata) -> {
                        PufferfishArmorTextures.skin(manager, image, name, true);
                        return new SpriteContents(sprite, size, image, metadata);
                    })));
        }
        for (boolean bucket : new boolean[] {false, true}) {
            ResourceLocation original = ResourceLocation.withDefaultNamespace(bucket ? "item/pufferfish_bucket" : "item/pufferfish");
            for (DyeColor color : DyeColor.values()) {
                ResourceLocation id = PufferfishTextures.item(color, bucket);
                var replacement = manager.getResource(TEXTURE_ID_CONVERTER.idToFile(id));
                if (replacement.isPresent()) output.add(id, replacement.get());
                else manager.getResource(TEXTURE_ID_CONVERTER.idToFile(original))
                        .ifPresent(resource -> output.add(id, loader -> loader.loadSprite(id, resource, (name, size, image, metadata) -> {
                            PufferfishTextures.recolor(image, color);
                            return new SpriteContents(name, size, image, metadata);
                        })));
            }
        }
        addSashimi(manager, output);
        addDish(manager, output, false);
        addDish(manager, output, true);
        addZosui(manager, output);
        var aspicTexture = PufferfishPlease.id("block/pufferfish_aspic");
        var aspicReplacement = manager.getResource(TEXTURE_ID_CONVERTER.idToFile(aspicTexture));
        if (aspicReplacement.isPresent()) output.add(aspicTexture, aspicReplacement.get());
        else output.add(aspicTexture, loader -> PufferfishAspicTexture.create(aspicTexture));
        var pieTexture = PufferfishPlease.id("block/pufferfish_stargazy_pie");
        var pieReplacement = manager.getResource(TEXTURE_ID_CONVERTER.idToFile(pieTexture));
        if (pieReplacement.isPresent()) output.add(pieTexture, pieReplacement.get());
        else output.add(pieTexture, loader -> PufferfishPieTexture.create(pieTexture, manager));
        for (boolean raw : new boolean[] {true, false}) {
            var id = PufferfishPlease.id("item/" + (raw ? "raw_" : "") + "pufferfish_baozi");
            var replacement = manager.getResource(TEXTURE_ID_CONVERTER.idToFile(id));
            if (replacement.isPresent()) output.add(id, replacement.get());
            else output.add(id, loader -> PufferfishBaoziTexture.create(id, raw));
        }
        for (var variant : PufferfishVariant.ALL) {
            addSkin(manager, output, variant.skinName(), variant.color());
            var paper = PufferfishUmbrellaPaper.id(variant);
            var replacement = manager.getResource(TEXTURE_ID_CONVERTER.idToFile(paper));
            if (replacement.isPresent()) {
                output.add(paper, replacement.get());
            } else {
                var source = ResourceLocation.withDefaultNamespace("entity/fish/pufferfish");
                manager.getResource(TEXTURE_ID_CONVERTER.idToFile(source)).ifPresent(resource ->
                        output.add(paper, loader -> loader.loadSprite(paper, resource, (name, size, image, metadata) ->
                                PufferfishUmbrellaPaper.create(name, size, image, metadata, variant))));
            }
            if (variant.material() != PufferfishMaterial.NORMAL && !variant.waxed()) {
                addItem(manager, output, variant.fishName(),
                        variant.material() == PufferfishMaterial.NETHERITE ? PufferfishTextures.NETHERITE_COLOR : 0);
            }
        }
    }

    /// Adds a resource-pack cooked dish sprite or the built-in bowl sprite.
    private static void addDish(ResourceManager manager, Output output, boolean rice) {
        var id = PufferfishPlease.id("item/" + (rice ? "braised_pufferfish_rice_bowl" : "braised_pufferfish"));
        var replacement = manager.getResource(TEXTURE_ID_CONVERTER.idToFile(id));
        if (replacement.isPresent()) output.add(id, replacement.get());
        else output.add(id, loader -> PufferfishDishTexture.create(id, rice));
    }

    /// Adds a resource-pack rice soup sprite or the built-in fish and rice soup sprite.
    private static void addZosui(ResourceManager manager, Output output) {
        var id = PufferfishPlease.id("item/pufferfish_zosui");
        var replacement = manager.getResource(TEXTURE_ID_CONVERTER.idToFile(id));
        if (replacement.isPresent()) output.add(id, replacement.get());
        else output.add(id, loader -> PufferfishDishTexture.createZosui(id));
    }

    /// Adds a resource-pack sashimi sprite or the built-in sliced-fish sprite.
    private static void addSashimi(ResourceManager manager, Output output) {
        var id = PufferfishPlease.id("item/pufferfish_sashimi");
        var replacement = manager.getResource(TEXTURE_ID_CONVERTER.idToFile(id));
        if (replacement.isPresent()) {
            output.add(id, replacement.get());
        } else {
            output.add(id, loader -> PufferfishSashimiTexture.create(id));
        }
    }

    /// Adds an item sprite from a resource-pack replacement or a recolored vanilla pufferfish.
    private static void addItem(ResourceManager manager, Output output, String itemName, int color) {
        var id = PufferfishPlease.id("item/" + itemName);
        var replacement = manager.getResource(TEXTURE_ID_CONVERTER.idToFile(id));
        if (replacement.isPresent()) {
            output.add(id, replacement.get());
        } else {
            manager.getResource(TEXTURE_ID_CONVERTER.idToFile(ResourceLocation.withDefaultNamespace("item/pufferfish")))
                    .ifPresent(resource -> output.add(id, loader -> loader.loadSprite(id, resource, (name, size, image, metadata) -> {
                        if (itemName.equals("heavy_pufferfish")) HeavyPufferfishVisuals.recolor(image, false);
                        else if (itemName.equals("golden_pufferfish")) GoldenPufferfishTexture.recolor(image);
                        else if (PufferfishSkinTexture.usesMaterialRecolor(itemName)) {
                            MaterialPufferfishTexture.recolor(image, itemName.substring(0, itemName.length() - "_pufferfish".length()), false);
                        }
                        else PufferfishTextures.recolor(image, color);
                        if (itemName.equals("radiant_pufferfish")) return RadiantPufferfishVisuals.createItemSprite(name, size, image);
                        if (itemName.equals("netherite_pufferfish")) PufferfishTextures.whiteEyes(image, false, PufferfishTextures.NETHERITE_EYE_COLOR);
                        return new SpriteContents(name, size, image, metadata);
                    })));
        }
    }

    /// Adds a skin sprite from a resource-pack replacement or the entity's unfolded skin.
    private static void addSkin(ResourceManager manager, Output output, String skinName, @org.jetbrains.annotations.Nullable DyeColor color) {
        var id = PufferfishPlease.id("block/" + skinName);
        var replacement = manager.getResource(TEXTURE_ID_CONVERTER.idToFile(id));
        if (replacement.isPresent()) {
            output.add(id, replacement.get());
            return;
        }
        var source = ResourceLocation.withDefaultNamespace("entity/fish/pufferfish");
        manager.getResource(TEXTURE_ID_CONVERTER.idToFile(source)).ifPresent(resource ->
                output.add(id, loader -> loader.loadSprite(id, resource, (name, size, image, metadata) ->
                        PufferfishSkinTexture.create(name, size, image, metadata, color == null ? null : color.getTextureDiffuseColor()))));
    }

    @Override
    public SpriteSourceType type() {
        return TYPE;
    }

    /// Materials whose bucket sprites use dedicated full-bucket recoloring.
    private static final java.util.Set<String> FULL_BUCKET_RECOLOR_MATERIALS = java.util.EnumSet.of(
            PufferfishMaterial.STURDY, PufferfishMaterial.REDSTONE, PufferfishMaterial.AMETHYST,
            PufferfishMaterial.SCULK, PufferfishMaterial.VOID).stream()
            .map(material -> material.name().toLowerCase(java.util.Locale.ROOT))
            .collect(java.util.stream.Collectors.toUnmodifiableSet());

    /// Recolors the fish portion of a vanilla bucket sprite while leaving bucket iron and water intact.
    private static void recolorBucket(com.mojang.blaze3d.platform.NativeImage image, String name) {
        String material = name.replace("waxed_", "").replace("_pufferfish", "");
        if (FULL_BUCKET_RECOLOR_MATERIALS.contains(material)) {
            MaterialPufferfishTexture.recolorBucket(image, material);
            return;
        }
        try (var original = new com.mojang.blaze3d.platform.NativeImage(image.getWidth(), image.getHeight(), false)) {
            original.copyFrom(image);
            if (material.equals("netherite")) PufferfishTextures.recolor(image, PufferfishTextures.NETHERITE_COLOR);
            else if (material.equals("heavy")) HeavyPufferfishVisuals.recolor(image, false);
            else MaterialPufferfishTexture.recolor(image, material, false);
            for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
                int pixel = original.getPixelRGBA(x, y);
                int red = pixel & 255, green = pixel >>> 8 & 255, blue = pixel >>> 16 & 255;
                if (red <= blue + 12 || green <= blue + 8) image.setPixelRGBA(x, y, pixel);
            }
        }
    }
}
