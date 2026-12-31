// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.duel;

import net.neoforged.neoforge.common.ModConfigSpec;
import org.jetbrains.annotations.NotNullByDefault;

/// Server-authoritative tuning settings for pufferfish duels, sumo rings and rewards.
@NotNullByDefault
public final class PufferfishDuelConfig {
    /// Server configuration specification synchronized to clients.
    public static final ModConfigSpec SPEC;
    /// Master switch for starting and running pufferfish duels.
    public static final ModConfigSpec.BooleanValue ENABLED;
    /// Enables optional lethal duels when a duel bell is strongly powered and explicitly switched.
    public static final ModConfigSpec.BooleanValue ALLOW_LETHAL_DUELS;
    /// Default radius in blocks of the sumo ring boundary.
    public static final ModConfigSpec.DoubleValue SUMO_RADIUS;
    /// Maximum duration in ticks before an undecided match concludes as a draw.
    public static final ModConfigSpec.IntValue MAX_MATCH_TICKS;
    /// Per-fish cooldown in ticks preventing repeated cultivation XP farming.
    public static final ModConfigSpec.IntValue REWARD_COOLDOWN_TICKS;
    /// Radius in blocks within which spectators see the dual boss bars.
    public static final ModConfigSpec.DoubleValue SPECTATOR_BOSS_BAR_RADIUS;

    static {
        var builder = new ModConfigSpec.Builder();
        builder.comment("Pufferfish duel settings. Reload the world or server after editing.").push("duel");
        ENABLED = builder.comment("Allow players and bells to start pufferfish duels.")
                .define("enabled", true);
        ALLOW_LETHAL_DUELS = builder.comment("Allow strongly powered duel bells to switch to lethal combat mode.")
                .define("allowLethalDuels", false);
        SUMO_RADIUS = builder.comment("Default radius of the golden sumo ring in blocks.")
                .defineInRange("sumoRadius", 5.5, 3.0, 12.0);
        MAX_MATCH_TICKS = builder.comment("Maximum active duel duration in ticks before a draw is declared.")
                .defineInRange("maxMatchTicks", 2400, 200, 12000);
        REWARD_COOLDOWN_TICKS = builder.comment("Cooldown in ticks per fish before awarding duel cultivation XP again.")
                .defineInRange("rewardCooldownTicks", 1200, 0, 72000);
        SPECTATOR_BOSS_BAR_RADIUS = builder.comment("Distance in blocks around the arena where dual boss bars are shown.")
                .defineInRange("spectatorBossBarRadius", 24.0, 8.0, 64.0);
        builder.pop();
        SPEC = builder.build();
    }

    /// Static configuration holder.
    private PufferfishDuelConfig() {}

    /// Returns the configured value, or its default before server configuration loads.
    public static <T> T value(ModConfigSpec.ConfigValue<T> value) {
        return SPEC.isLoaded() ? value.get() : value.getDefault();
    }
}
