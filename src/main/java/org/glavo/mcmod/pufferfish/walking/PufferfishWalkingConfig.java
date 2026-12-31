// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.walking;

import net.neoforged.neoforge.common.ModConfigSpec;
import org.jetbrains.annotations.NotNullByDefault;

/// Server-authoritative tuning settings for leashed pufferfish walking, guarding and foraging.
@NotNullByDefault
public final class PufferfishWalkingConfig {
    /// Server configuration specification synchronized to clients.
    public static final ModConfigSpec SPEC;
    /// Master switch for leashing pufferfish and air-balloon walking physics.
    public static final ModConfigSpec.BooleanValue ENABLED;
    /// Enables yo-yo guard strikes and fence-post watch alerts against nearby enemies.
    public static final ModConfigSpec.BooleanValue GUARD_ENABLED;
    /// Allows dragged heavy pufferfish to crush small grass, ferns and flowers along their path.
    public static final ModConfigSpec.BooleanValue HEAVY_DRAG_TRAMPLES_PLANTS;
    /// Horizontal blocks walked per cultivation XP and breeding-cooldown reward cycle.
    public static final ModConfigSpec.DoubleValue WALK_REWARD_DISTANCE;
    /// Cooldown in ticks between lucky-trait roadside foraging drops.
    public static final ModConfigSpec.IntValue FORAGE_COOLDOWN_TICKS;
    /// Base cultivation XP awarded per walk reward cycle before gene and weather multipliers.
    public static final ModConfigSpec.IntValue WALK_CULTIVATION_XP;

    static {
        var builder = new ModConfigSpec.Builder();
        builder.comment("Pufferfish walking, guard and foraging settings. Reload the world or server after editing.").push("walking");
        ENABLED = builder.comment("Allow leashing pufferfish with vanilla leads and floating/dragging land physics.")
                .define("enabled", true);
        GUARD_ENABLED = builder.comment("Allow leashed pufferfish to strike nearby non-creeper enemies and trigger watch alerts.")
                .define("guardEnabled", true);
        HEAVY_DRAG_TRAMPLES_PLANTS = builder.comment("Allow dragged heavy pufferfish to crush grass, ferns and flowers when mobGriefing is enabled.")
                .define("heavyDragTramplesPlants", true);
        WALK_REWARD_DISTANCE = builder.comment("Horizontal distance in blocks required for each walk reward cycle.")
                .defineInRange("walkRewardDistance", 50.0, 5.0, 1000.0);
        FORAGE_COOLDOWN_TICKS = builder.comment("Cooldown in ticks between lucky walk foraging drops.")
                .defineInRange("forageCooldownTicks", 2400, 100, 72000);
        WALK_CULTIVATION_XP = builder.comment("Base cultivation XP awarded to awakened fish each walk reward cycle.")
                .defineInRange("walkCultivationXp", 10, 0, 1000);
        builder.pop();
        SPEC = builder.build();
    }

    /// Static configuration holder.
    private PufferfishWalkingConfig() {}

    /// Returns the configured value, or its default before server configuration loads.
    public static <T> T value(ModConfigSpec.ConfigValue<T> value) {
        return SPEC.isLoaded() ? value.get() : value.getDefault();
    }
}
