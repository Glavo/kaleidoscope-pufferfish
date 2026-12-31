// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.DimensionSpecialEffectsManager;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.client.PelagicShoalEffects;
import org.glavo.mcmod.pufferfish.client.ShoalGrandeurEffects;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType;
import org.jetbrains.annotations.NotNullByDefault;

/// Verifies the Shoal's atmosphere and baked textures after every client resource reload.
@NotNullByDefault
public final class ShoalAtmosphereClientTest {
    /// Static smoke checks only.
    private ShoalAtmosphereClientTest() {}

    /// Rejects the overworld fallback, missing sprites and lost animation metadata.
    public static void verify(Minecraft minecraft) {
        var effects = DimensionSpecialEffectsManager.getForType(PelagicShoal.LEVEL.location());
        if (!(effects instanceof PelagicShoalEffects) || effects.getCloudHeight() != PelagicShoal.CLOUD_HEIGHT
                || effects.hasGround() || effects.skyType() != DimensionSpecialEffects.SkyType.NORMAL) {
            throw new IllegalStateException("Missing Pelagic Shoal atmosphere");
        }
        var dawn = PelagicShoalEffects.skyPalette(0.25F, PufferfishWeatherType.NONE, 0.0F);
        var nightSky = PelagicShoalEffects.skyPalette(0.5F, PufferfishWeatherType.NONE, 0.0F);
        var starlight = PelagicShoalEffects.skyPalette(0.5F, PufferfishWeatherType.STARLIGHT_TIDE, 1.0F);
        if (!(dawn.horizon().x > dawn.horizon().z && dawn.ringAlpha() > 0.2F
                && starlight.auroraAlpha() > nightSky.auroraAlpha()
                && nightSky.starAlpha() > dawn.starAlpha())) {
            throw new IllegalStateException("Invalid Pelagic Shoal sky palette");
        }
        if (!(ShoalGrandeurEffects.shaftAlpha(108.0, 0.8F, 22.0F, 0.5F) > 0.0F
                && ShoalGrandeurEffects.shaftAlpha(132.0, 0.8F, 22.0F, 0.5F) == 0.0F
                && ShoalGrandeurEffects.shaftAlpha(60.0, 0.8F, 22.0F, 0.5F) == 0.0F)) {
            throw new IllegalStateException("Invalid underwater light shaft visibility curve");
        }
        var night = effects.getBrightnessDependentFogColor(new Vec3(1, 1, 1), 0);
        if (!(night.z > night.y && night.y > night.x && night.x > 0)) {
            throw new IllegalStateException("Expected a blue nighttime horizon");
        }
        for (var name : List.of("luminous_shoals", "mirror_sea", "starlight_pelagia")) verifyRange(name, 112, 144);
        for (var name : List.of("emerald_kelp_forest", "obsidian_vents", "ossuary")) verifyRange(name, 72, 96);
        for (var name : List.of("crushing_abyss", "silent_trench")) verifyRange(name, 48, 64);

        for (var name : List.of("tidal_gill_bricks_front", "tidal_gill_bricks_side", "tidal_gill_bricks_back",
                "return_vane_front", "return_vane_side", "return_vane_back", "return_vane_lit_front", "return_vane_lit_side",
                "tide_fan_coral", "tide_fan_coral_closed", "tide_fan_coral_light", "return_coral", "return_coral_light",
                "citadel_stone", "citadel_bronze", "citadel_jade", "citadel_pearl", "citadel_gold", "broken_gill_bell",
                "bell_yoke", "leviathan_effigy", "leviathan_scales", "gill_plate")) {
            var id = PufferfishPlease.id((name.equals("gill_plate") ? "item/" : "block/") + name);
            var contents = minecraft.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(id).contents();
            boolean animated = name.equals("tidal_gill_bricks_front") || name.startsWith("return_vane_lit_");
            if (!contents.name().equals(id) || contents.width() != 16 || contents.height() != 16
                    || animated && contents.getUniqueFrames().count() < 2) {
                throw new IllegalStateException("Invalid Shoal sprite " + id);
            }
        }
        for (var block : List.of(TidalBlocks.TIDAL_GILL_BRICKS.get(), TidalBlocks.RETURN_VANE.get(),
                TidalBlocks.RETURN_CORAL.get(), TidalBlocks.TIDE_FAN_CORAL.get(), SovereignBlocks.VANE.get(),
                SovereignBlocks.BELL.get(), SovereignBlocks.TROPHY.get())) {
            verifyBlock(minecraft, block);
        }
    }

    /// Checks the intended depth band and enhanced visibility when diving with assistance.
    private static void verifyRange(String name, int min, int max) {
        float base = PelagicShoalEffects.visibility(name, false);
        if (base < min || base > max || PelagicShoalEffects.visibility(name, true) <= base) {
            throw new IllegalStateException("Invalid underwater range in " + name);
        }
    }

    /// Exercises every facing and pose, including lit, waterlogged and harvested states.
    private static void verifyBlock(Minecraft minecraft, Block block) {
        var random = RandomSource.create(11);
        for (var state : block.getStateDefinition().getPossibleStates()) {
            var model = minecraft.getBlockRenderer().getBlockModel(state);
            if (model == minecraft.getModelManager().getMissingModel()) {
                throw new IllegalStateException("Missing Shoal block model " + state);
            }
            if (state.hasProperty(BlockStateProperties.FACING) || block == SovereignBlocks.VANE.get()) {
                Direction direction = block == SovereignBlocks.VANE.get() ? state.getValue(BlockStateProperties.HORIZONTAL_FACING)
                        : state.getValue(BlockStateProperties.FACING);
                if (model.getQuads(state, direction, random).stream().noneMatch(quad ->
                        quad.getSprite().contents().name().getPath().endsWith("_front"))) {
                    throw new IllegalStateException("Incorrect outlet facing for " + state);
                }
            } else if (model.getQuads(state, null, random).isEmpty()) {
                throw new IllegalStateException("Empty Shoal block model " + state);
            }
        }
    }
}
