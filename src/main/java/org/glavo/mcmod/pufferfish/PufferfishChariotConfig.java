// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.neoforged.neoforge.common.ModConfigSpec;
import org.jetbrains.annotations.NotNullByDefault;

/// Defines server-authoritative balance and safety settings for the pufferfish chariot.
@NotNullByDefault
public final class PufferfishChariotConfig {
    /// The chariot configuration specification, synchronized from server to client.
    public static final ModConfigSpec SPEC;
    /// Global multiplier applied to chariot cruising speed and boost impulse.
    public static final ModConfigSpec.DoubleValue SPEED_MULTIPLIER;
    /// Global multiplier applied to chariot ramming damage and heavy landing shockwaves.
    public static final ModConfigSpec.DoubleValue RAM_DAMAGE_MULTIPLIER;
    /// Global multiplier applied to blocks traveled per point of wheel durability spent.
    public static final ModConfigSpec.DoubleValue WEAR_DISTANCE_MULTIPLIER;
    /// Whether pumping a full-durability wheel past maximum pressure bursts and ejects it.
    public static final ModConfigSpec.BooleanValue OVERPRESSURE_BURST_ENABLED;
    /// Whether reinforced wheels crush blocks listed in the crushable block tag at high speed.
    public static final ModConfigSpec.BooleanValue CRUSH_WEAK_BLOCKS;
    /// Whether leaf blocks are included when weak block crushing is enabled.
    public static final ModConfigSpec.BooleanValue CRUSH_LEAVES;
    /// Cooldown in ticks between puff-jet boosts.
    public static final ModConfigSpec.IntValue BOOST_COOLDOWN_TICKS;
    /// Whether experience orbs picked up by a driver also feed awakened wheels and mending wheels.
    public static final ModConfigSpec.BooleanValue SHARE_EXPERIENCE_WITH_WHEELS;

    static {
        var builder = new ModConfigSpec.Builder();
        builder.comment("Pufferfish Chariot settings. Reload the world or server after editing.").push("chariot");
        SPEED_MULTIPLIER = builder.comment("Multiplier applied to chariot top speed and acceleration.")
                .defineInRange("speedMultiplier", 1.0, 0.1, 5.0);
        RAM_DAMAGE_MULTIPLIER = builder.comment("Multiplier applied to chariot ramming damage and heavy wheel landing shockwaves.")
                .defineInRange("ramDamageMultiplier", 1.0, 0.0, 10.0);
        WEAR_DISTANCE_MULTIPLIER = builder.comment("Multiplier for blocks traveled per wheel durability point; higher values reduce wear.")
                .defineInRange("wearDistanceMultiplier", 1.0, 0.1, 10.0);
        OVERPRESSURE_BURST_ENABLED = builder.comment("Allow overpumping a full-durability wheel to burst and eject it.")
                .define("overpressureBurstEnabled", true);
        CRUSH_WEAK_BLOCKS = builder.comment("Allow chariots with reinforced wheels to crush blocks in pufferfish_please:chariot_crushable at high speed.")
                .define("crushWeakBlocks", true);
        CRUSH_LEAVES = builder.comment("Allow crushing blocks tagged as minecraft:leaves when crushWeakBlocks is enabled.")
                .define("crushLeaves", true);
        BOOST_COOLDOWN_TICKS = builder.comment("Cooldown in ticks between puff-jet boosts.")
                .defineInRange("boostCooldownTicks", 60, 10, 600);
        SHARE_EXPERIENCE_WITH_WHEELS = builder.comment("Share experience orbs picked up by a chariot driver with awakened or Mending wheels.")
                .define("shareExperienceWithWheels", true);
        builder.pop();
        SPEC = builder.build();
    }

    /// Prevents construction of the configuration holder.
    private PufferfishChariotConfig() {}

    /// Returns the configured value, or its default before the server configuration has loaded.
    public static <T> T value(ModConfigSpec.ConfigValue<T> value) {
        return SPEC.isLoaded() ? value.get() : value.getDefault();
    }
}
