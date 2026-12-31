// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.neoforged.neoforge.common.ModConfigSpec;
import org.jetbrains.annotations.NotNullByDefault;

/// Defines server-authoritative balance and safety settings for the pufferfish balloon.
@NotNullByDefault
public final class PufferfishBalloonConfig {
    /// The balloon configuration specification, synchronized from server to client.
    public static final ModConfigSpec SPEC;
    /// Global multiplier applied to balloon horizontal cruise speed.
    public static final ModConfigSpec.DoubleValue SPEED_MULTIPLIER;
    /// Global multiplier applied to balloon climb and descent speed.
    public static final ModConfigSpec.DoubleValue ASCEND_SPEED_MULTIPLIER;
    /// Additive offset in blocks applied to every balloon's ceiling above sea level.
    public static final ModConfigSpec.IntValue CEILING_OFFSET;
    /// Multiplier for blocks traveled per balloon durability point; higher values reduce wear.
    public static final ModConfigSpec.DoubleValue WEAR_DISTANCE_MULTIPLIER;
    /// Whether overpumping a full-durability balloon past maximum pressure bursts and ejects it.
    public static final ModConfigSpec.BooleanValue OVERPRESSURE_BURST_ENABLED;
    /// Whether netherite balloons gain thermal lift speed bonuses over lava or in the Nether.
    public static final ModConfigSpec.BooleanValue NETHER_THERMAL_BONUS_ENABLED;
    /// Whether experience orbs picked up by a pilot also feed awakened or Mending balloon fish.
    public static final ModConfigSpec.BooleanValue SHARE_EXPERIENCE_WITH_BALLOON;

    static {
        var builder = new ModConfigSpec.Builder();
        builder.comment("Pufferfish Balloon settings. Reload the world or server after editing.").push("balloon");
        SPEED_MULTIPLIER = builder.comment("Multiplier applied to balloon horizontal cruising speed.")
                .defineInRange("speedMultiplier", 1.0, 0.1, 5.0);
        ASCEND_SPEED_MULTIPLIER = builder.comment("Multiplier applied to balloon climb and descent speed.")
                .defineInRange("ascendSpeedMultiplier", 1.0, 0.1, 5.0);
        CEILING_OFFSET = builder.comment("Additive block offset applied to balloon ceiling height above sea level.")
                .defineInRange("ceilingOffset", 0, -64, 160);
        WEAR_DISTANCE_MULTIPLIER = builder.comment("Multiplier for flight distance per balloon durability point; higher values reduce wear.")
                .defineInRange("wearDistanceMultiplier", 1.0, 0.1, 10.0);
        OVERPRESSURE_BURST_ENABLED = builder.comment("Allow overpumping a full-durability balloon to burst and eject it.")
                .define("overpressureBurstEnabled", true);
        NETHER_THERMAL_BONUS_ENABLED = builder.comment("Allow netherite balloons to gain extra speed in the Nether or above lava.")
                .define("netherThermalBonusEnabled", true);
        SHARE_EXPERIENCE_WITH_BALLOON = builder.comment("Share experience orbs picked up by a balloon pilot with awakened or Mending balloon fish.")
                .define("shareExperienceWithBalloon", true);
        builder.pop();
        SPEC = builder.build();
    }

    /// Prevents instantiation of the configuration holder.
    private PufferfishBalloonConfig() {}

    /// Returns the configured value, or its default before the server configuration has loaded.
    public static <T> T value(ModConfigSpec.ConfigValue<T> value) {
        return SPEC.isLoaded() ? value.get() : value.getDefault();
    }
}
