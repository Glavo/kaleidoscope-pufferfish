// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.entity;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.NotNullByDefault;

/// Client-side interpolation state and server authority check shared by pufferfish vehicles.
@NotNullByDefault
final class VehicleInterpolation {
    /// Remaining interpolation ticks toward the latest network target.
    private int steps;
    /// Target world X coordinate.
    private double x;
    /// Target world Y coordinate.
    private double y;
    /// Target world Z coordinate.
    private double z;
    /// Target yaw rotation in degrees.
    private double yRot;
    /// Target pitch rotation in degrees.
    private double xRot;

    /// Records a new remote position and rotation snapshot to interpolate across the given tick count.
    void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.yRot = yRot;
        this.xRot = xRot;
        this.steps = Math.max(1, steps);
    }

    /// Returns the pending target X coordinate, or the supplied current coordinate when idle.
    double targetX(double fallback) {
        return steps > 0 ? x : fallback;
    }

    /// Returns the pending target Y coordinate, or the supplied current coordinate when idle.
    double targetY(double fallback) {
        return steps > 0 ? y : fallback;
    }

    /// Returns the pending target Z coordinate, or the supplied current coordinate when idle.
    double targetZ(double fallback) {
        return steps > 0 ? z : fallback;
    }

    /// Returns the pending target yaw angle, or the supplied current angle when idle.
    float targetYRot(float fallback) {
        return steps > 0 ? (float) yRot : fallback;
    }

    /// Returns the pending target pitch angle, or the supplied current angle when idle.
    float targetXRot(float fallback) {
        return steps > 0 ? (float) xRot : fallback;
    }

    /// Clears any pending remote interpolation steps when local prediction takes control.
    void reset() {
        steps = 0;
    }

    /// Advances the entity smoothly toward the pending target pose by one client tick.
    void tick(Entity entity) {
        if (steps <= 0) return;
        double nextX = entity.getX() + (x - entity.getX()) / steps;
        double nextY = entity.getY() + (y - entity.getY()) / steps;
        double nextZ = entity.getZ() + (z - entity.getZ()) / steps;
        double dYaw = Mth.wrapDegrees(yRot - entity.getYRot());
        entity.setYRot((float) (entity.getYRot() + dYaw / steps));
        entity.setXRot((float) (entity.getXRot() + (xRot - entity.getXRot()) / steps));
        steps--;
        entity.setPos(nextX, nextY, nextZ);
    }

    /// Returns whether the server should simulate physics directly (unoccupied, non-player, or mock driver).
    static boolean shouldSimulateOnServer(Entity vehicle) {
        return !(vehicle.getControllingPassenger() instanceof ServerPlayer player && player.connection != null);
    }
}
