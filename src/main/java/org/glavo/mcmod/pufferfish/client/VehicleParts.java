// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/// Rigid vehicle fittings in Y-up model pixels, grouped into one block-atlas batch.
@NotNullByDefault
final class VehicleParts {
    /// Shared marine finishes and emissive glass.
    @NotNullByDefault
    enum Finish {
        /// Dark structural members.
        BEAM("dark_oak_planks"),
        /// Warm timber planking.
        WOOD("spruce_planks"),
        /// Woven basket panels.
        WICKER("bamboo_mosaic"),
        /// Weathered blue-green enamel.
        TEAL("oxidized_copper"),
        /// Deep green backing plates.
        DARK("dark_prismarine"),
        /// Burnished edge trim.
        COPPER("copper_block"),
        /// Brass fasteners and insignia.
        BRASS("gold_block"),
        /// Iron shafts and fireboxes.
        IRON("netherite_block"),
        /// Bleached canvas details.
        CANVAS("white_wool"),
        /// Leather upholstery.
        LEATHER("red_terracotta"),
        /// Twisted suspension lines.
        ROPE("stripped_oak_log"),
        /// Warm light behind lamp grilles.
        LIGHT("ochre_froglight_side");

        /// Resolved against the current atlas after each reload.
        final ResourceLocation texture;

        /// Names a block sprite without retaining the atlas itself.
        Finish(String name) {
            texture = ResourceLocation.withDefaultNamespace("block/" + name);
        }
    }

    /// All faces remain visible from below or inside the passenger compartment.
    private static final @Unmodifiable Set<Direction> FACES = Set.of(Direction.values());
    /// Baked geometry per material.
    private final Map<Finish, List<ModelPart.Cube>> parts = new EnumMap<>(Finish.class);

    /// Adds a box centered at the supplied point with a complete UV net inside its sprite.
    void box(Finish finish, float x, float y, float z, float width, float height, float depth) {
        box(finish, x, y, z, width, height, depth, 0);
    }

    /// Fits the UV net mostly inside the pigmented middle half of a skin, leaving a narrow belly edge.
    void hide(float x, float y, float z, float width, float height, float depth) {
        box(Finish.LEATHER, x, y, z, width, height, depth, Math.round(0.8F * (width + depth)));
    }

    /// Reserves equal margins on the left and right of the sprite.
    private void box(Finish finish, float x, float y, float z, float width, float height, float depth, int margin) {
        parts.computeIfAbsent(finish, ignored -> new ArrayList<>()).add(new ModelPart.Cube(margin, 0,
                x - width / 2, y - height / 2, z - depth / 2, width, height, depth, 0, 0, 0, false,
                Math.max(16, 2 * (width + depth + margin)), Math.max(16, height + depth), FACES));
    }

    /// Emits all materials through the supplied atlas buffer without switching render types.
    void render(PoseStack pose, VertexConsumer buffer, int light, int overlay) {
        render(pose, buffer, light, overlay, null);
    }

    /// Uses a supplied block sprite for the leather surfaces, retaining the default for unskinned fittings.
    void render(PoseStack pose, VertexConsumer buffer, int light, int overlay, @Nullable TextureAtlasSprite hide) {
        var atlas = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
        for (var entry : parts.entrySet()) {
            var finish = entry.getKey();
            var sprite = finish == Finish.LEATHER && hide != null ? hide : atlas.apply(finish.texture);
            var consumer = sprite.wrap(buffer);
            int brightness = finish == Finish.LIGHT ? LightTexture.FULL_BRIGHT : light;
            for (var cube : entry.getValue()) cube.compile(pose.last(), consumer, brightness, overlay, -1);
        }
    }
}
