// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.weather;

import net.neoforged.neoforge.common.ModConfigSpec;
import org.jetbrains.annotations.NotNullByDefault;

/// Server-authoritative configuration for the custom pufferfish weather system.
@NotNullByDefault
public final class PufferfishWeatherConfig {
    /// The weather configuration specification.
    public static final ModConfigSpec SPEC;
    /// Enables natural Pufferfish Rain upgrades when Overworld rain begins.
    public static final ModConfigSpec.BooleanValue PUFFERFISH_RAIN_ENABLED;
    /// Chance that a fresh Overworld rainstorm upgrades to Pufferfish Rain.
    public static final ModConfigSpec.DoubleValue PUFFERFISH_RAIN_CHANCE;
    /// Fraction of rain-dropped pufferfish that burst on land instead of flopping alive.
    public static final ModConfigSpec.DoubleValue RAIN_VOLATILE_CHANCE;
    /// Maximum combined live and falling pufferfish allowed within 48 blocks of a player before pausing drops.
    public static final ModConfigSpec.IntValue RAIN_ENTITY_CAP;
    /// Chance per 20-tick pulse to spawn one falling pufferfish near an eligible player.
    public static final ModConfigSpec.DoubleValue RAIN_SPAWN_CHANCE;
    /// Enables natural Brine Mist in the Overworld at dawn and dusk.
    public static final ModConfigSpec.BooleanValue BRINE_MIST_ENABLED;
    /// Per-check probability of Brine Mist during clear dawn/dusk windows.
    public static final ModConfigSpec.DoubleValue BRINE_MIST_CHANCE;
    /// Bonus chance during Brine Mist to fish up an extra pufferfish.
    public static final ModConfigSpec.DoubleValue BRINE_MIST_FISHING_BONUS;
    /// Enables natural Starlight Tide at dusk in the Pelagic Shoal.
    public static final ModConfigSpec.BooleanValue STARLIGHT_TIDE_ENABLED;
    /// Chance that nightfall triggers Starlight Tide in the Pelagic Shoal.
    public static final ModConfigSpec.DoubleValue STARLIGHT_TIDE_CHANCE;
    /// Enables natural Abyssal Squall in the Pelagic Shoal.
    public static final ModConfigSpec.BooleanValue ABYSSAL_SQUALL_ENABLED;
    /// Per-600-tick check probability of Abyssal Squall in the Pelagic Shoal.
    public static final ModConfigSpec.DoubleValue ABYSSAL_SQUALL_CHANCE;
    /// Whether sleeping through the night clears active storm/tide weather overlays.
    public static final ModConfigSpec.BooleanValue CLEAR_ON_SLEEP;
    /// Minimum cooldown in ticks after a custom weather event ends before another may start naturally.
    public static final ModConfigSpec.IntValue COOLDOWN_MIN_TICKS;
    /// Maximum cooldown in ticks after a custom weather event ends before another may start naturally.
    public static final ModConfigSpec.IntValue COOLDOWN_MAX_TICKS;

    static {
        var builder = new ModConfigSpec.Builder();
        builder.comment("Custom weather overlay settings. Reload the world or server after editing.").push("weather");
        CLEAR_ON_SLEEP = builder.comment("Clear active Pufferfish Rain, Abyssal Squall, and Starlight Tide when players sleep through the night.")
                .define("clearOnSleep", true);
        COOLDOWN_MIN_TICKS = builder.comment("Minimum natural cooldown in ticks after a custom weather event ends.")
                .defineInRange("cooldownMinTicks", 18000, 0, 720000);
        COOLDOWN_MAX_TICKS = builder.comment("Maximum natural cooldown in ticks after a custom weather event ends.")
                .defineInRange("cooldownMaxTicks", 36000, 0, 720000);

        builder.push("pufferfishRain");
        PUFFERFISH_RAIN_ENABLED = builder.comment("Allow Overworld rainfall to occasionally upgrade into Pufferfish Rain.")
                .define("enabled", true);
        PUFFERFISH_RAIN_CHANCE = builder.comment("Chance for a new rainstorm to upgrade to Pufferfish Rain.")
                .defineInRange("chance", 0.10, 0.0, 1.0);
        RAIN_VOLATILE_CHANCE = builder.comment("Chance that a falling pufferfish bursts on dry land instead of landing alive.")
                .defineInRange("volatileChance", 0.35, 0.0, 1.0);
        RAIN_ENTITY_CAP = builder.comment("Maximum pufferfish (live plus falling) within 48 blocks of a player during Pufferfish Rain.")
                .defineInRange("entityCap", 16, 1, 128);
        RAIN_SPAWN_CHANCE = builder.comment("Chance per 20-tick interval to drop one pufferfish near an eligible player.")
                .defineInRange("spawnChance", 0.65, 0.0, 1.0);
        builder.pop().push("brineMist");
        BRINE_MIST_ENABLED = builder.comment("Allow Brine Mist to form in the Overworld at dawn and dusk.")
                .define("enabled", true);
        BRINE_MIST_CHANCE = builder.comment("Chance per 200-tick check inside clear dawn/dusk windows.")
                .defineInRange("chance", 0.025, 0.0, 1.0);
        BRINE_MIST_FISHING_BONUS = builder.comment("Bonus chance to catch an extra pufferfish while fishing in Brine Mist.")
                .defineInRange("fishingBonusChance", 0.15, 0.0, 1.0);
        builder.pop().push("starlightTide");
        STARLIGHT_TIDE_ENABLED = builder.comment("Allow Starlight Tide to appear at nightfall in the Pelagic Shoal.")
                .define("enabled", true);
        STARLIGHT_TIDE_CHANCE = builder.comment("Chance for nightfall in the Pelagic Shoal to trigger Starlight Tide.")
                .defineInRange("chance", 0.25, 0.0, 1.0);
        builder.pop().push("abyssalSquall");
        ABYSSAL_SQUALL_ENABLED = builder.comment("Allow Abyssal Squall storms in the Pelagic Shoal.")
                .define("enabled", true);
        ABYSSAL_SQUALL_CHANCE = builder.comment("Chance per 600-tick check in the Pelagic Shoal to start Abyssal Squall.")
                .defineInRange("chance", 0.012, 0.0, 1.0);
        builder.pop(2);
        SPEC = builder.build();
    }

    /// Prevents instantiation of the config holder.
    private PufferfishWeatherConfig() {}

    /// Returns the configured value, or its default before the server configuration has loaded.
    public static <T> T value(ModConfigSpec.ConfigValue<T> value) {
        return SPEC.isLoaded() ? value.get() : value.getDefault();
    }
}
