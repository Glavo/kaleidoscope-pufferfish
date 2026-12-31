// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.duel;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Spectator boss bar visibility syncing and nearby arena announcements for active duels.
@NotNullByDefault
final class DuelHud {
    /// Static duel HUD helper only.
    private DuelHud() {}

    /// Updates progress bars and performs allocation-light delta updates for spectators within range.
    static void updateBossBars(ServerLevel level, PufferfishDuelManager.DuelMatch match, Pufferfish red, Pufferfish blue) {
        double radius = PufferfishDuelConfig.value(PufferfishDuelConfig.SPECTATOR_BOSS_BAR_RADIUS);
        double radiusSq = radius * radius;
        float redProgress = match.mode == PufferfishDuelMode.SUMO
                ? (float) Math.max(0.0, 1.0 - Math.hypot(red.getX() - match.center.x, red.getZ() - match.center.z) / match.sumoRadius)
                : Math.max(0.0F, Math.min(1.0F, red.getHealth() / Math.max(1.0F, red.getMaxHealth())));
        float blueProgress = match.mode == PufferfishDuelMode.SUMO
                ? (float) Math.max(0.0, 1.0 - Math.hypot(blue.getX() - match.center.x, blue.getZ() - match.center.z) / match.sumoRadius)
                : Math.max(0.0F, Math.min(1.0F, blue.getHealth() / Math.max(1.0F, blue.getMaxHealth())));
        match.redBar.setProgress(redProgress);
        match.blueBar.setProgress(blueProgress);

        var currentViewers = match.redBar.getPlayers();
        @Nullable List<ServerPlayer> toRemove = null;
        for (var viewer : currentViewers) {
            if (viewer.level() != level || viewer.isRemoved() || viewer.distanceToSqr(match.center) > radiusSq) {
                if (toRemove == null) toRemove = new ArrayList<>();
                toRemove.add(viewer);
            }
        }
        if (toRemove != null) {
            for (var viewer : toRemove) {
                match.redBar.removePlayer(viewer);
                match.blueBar.removePlayer(viewer);
            }
        }
        for (var player : level.players()) {
            if (player.distanceToSqr(match.center) <= radiusSq && !currentViewers.contains(player)) {
                match.redBar.addPlayer(player);
                match.blueBar.addPlayer(player);
            }
        }
    }

    /// Sends a concise duel announcement to all players within spectator range.
    static void broadcastNearby(ServerLevel level, Vec3 center, Component message) {
        double radius = PufferfishDuelConfig.value(PufferfishDuelConfig.SPECTATOR_BOSS_BAR_RADIUS);
        double radiusSq = radius * radius;
        for (var player : level.players()) {
            if (player.distanceToSqr(center) <= radiusSq) {
                player.displayClientMessage(message.copy().withStyle(ChatFormatting.GOLD), true);
            }
        }
    }
}
