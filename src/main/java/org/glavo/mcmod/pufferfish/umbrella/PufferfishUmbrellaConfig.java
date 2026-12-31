// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.umbrella;

import net.neoforged.neoforge.common.ModConfigSpec;
import org.jetbrains.annotations.NotNullByDefault;

/// Server-synchronized tuning for umbrella movement and combat.
@NotNullByDefault
public final class PufferfishUmbrellaConfig {
    /// Server configuration specification.
    public static final ModConfigSpec SPEC;
    /// Enables umbrella abilities.
    public static final ModConfigSpec.BooleanValue ENABLED;
    /// Extra reach in blocks.
    public static final ModConfigSpec.DoubleValue REACH;
    /// Multiplier on material descent speeds.
    public static final ModConfigSpec.DoubleValue GLIDE_SPEED;
    /// Fractional damage bonus for a sprint thrust.
    public static final ModConfigSpec.DoubleValue LUNGE_BONUS;
    /// Ticks between lunges.
    public static final ModConfigSpec.IntValue LUNGE_COOLDOWN;
    /// Continuous use ticks before a canopy starts spinning.
    public static final ModConfigSpec.IntValue SPIN_HOLD_TICKS;
    /// Maximum interval between charged strikes for light and phantom styles.
    public static final ModConfigSpec.IntValue COMBO_WINDOW;
    /// Maximum interval between charged strikes for the slower heavy style.
    public static final ModConfigSpec.IntValue HEAVY_COMBO_WINDOW;
    /// Additional ticks after the next strike reaches combo strength, subject to the style limit.
    public static final ModConfigSpec.IntValue COMBO_GRACE;
    /// Scales physical steps without increasing teleport distances.
    public static final ModConfigSpec.DoubleValue FOOTWORK;
    /// Opening gust duration in ticks.
    public static final ModConfigSpec.IntValue PARRY_WINDOW;
    /// Minimum ticks between gusts.
    public static final ModConfigSpec.IntValue PARRY_COOLDOWN;
    /// Chance per five seconds under a thunderstorm.
    public static final ModConfigSpec.DoubleValue LIGHTNING_CHANCE;
    /// Scales heavy landing damage.
    public static final ModConfigSpec.DoubleValue SLAM_DAMAGE;

    static {
        var builder = new ModConfigSpec.Builder();
        ENABLED = builder.define("enabled", true);
        REACH = builder.defineInRange("spearReach", 1.25, 0.0, 5.0);
        GLIDE_SPEED = builder.defineInRange("glideSpeedMultiplier", 1.0, 0.1, 4.0);
        LUNGE_BONUS = builder.defineInRange("lungeDamageBonus", 0.25, 0.0, 3.0);
        LUNGE_COOLDOWN = builder.defineInRange("lungeCooldownTicks", 20, 1, 1200);
        SPIN_HOLD_TICKS = builder.defineInRange("spinHoldTicks", 6, 1, 15);
        COMBO_WINDOW = builder.defineInRange("comboWindowTicks", 32, 1, 200);
        HEAVY_COMBO_WINDOW = builder.defineInRange("heavyComboWindowTicks", 42, 1, 200);
        COMBO_GRACE = builder.comment("Ticks to continue a combo after the next attack reaches 85% strength.",
                "The style window still caps the total interval between strikes.")
                .defineInRange("comboGraceTicks", 6, 0, 100);
        FOOTWORK = builder.defineInRange("footworkMultiplier", 1.0, 0.0, 2.0);
        PARRY_WINDOW = builder.defineInRange("parryWindowTicks", 6, 1, 25);
        PARRY_COOLDOWN = builder.defineInRange("parryCooldownTicks", 25, 1, 1200);
        LIGHTNING_CHANCE = builder.defineInRange("lightningChance", 0.05, 0.0, 1.0);
        SLAM_DAMAGE = builder.defineInRange("slamDamageMultiplier", 1.0, 0.0, 5.0);
        SPEC = builder.build();
    }

    /// Static settings only.
    private PufferfishUmbrellaConfig() {}

    /// Uses defaults during registry bootstrap.
    public static <T> T value(ModConfigSpec.ConfigValue<T> setting) {
        return SPEC.isLoaded() ? setting.get() : setting.getDefault();
    }

    /// Whether umbrella abilities are active.
    public static boolean enabled() {
        return value(ENABLED);
    }
}
