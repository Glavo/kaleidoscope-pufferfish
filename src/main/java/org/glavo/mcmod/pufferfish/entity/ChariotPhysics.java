// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.entity;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.glavo.mcmod.pufferfish.PufferfishChariotConfig;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeather;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType;
import org.jetbrains.annotations.NotNullByDefault;

/// Ground driving, steering, downhill acceleration, water sinking/buoyancy, and lava floating physics for chariots.
@NotNullByDefault
final class ChariotPhysics {
    /// Downward probe keeping grounded chariots attached to descending stair and slab steps.
    private static final Vec3 STEP_DOWN_PROBE = new Vec3(0.0, -1.00001, 0.0);

    /// Static chariot physics helper class only.
    private ChariotPhysics() {}

    /// Advances chariot movement, steering, fluid buoyancy, gravity, and step-down tracking by one tick.
    static void tick(PufferfishChariot chariot) {
        var specs = chariot.specs();
        var driver = chariot.getControllingPassenger();
        boolean driven = driver != null && specs.wheelCount() > 0;
        if (!driven) {
            chariot.inputForward = false;
            chariot.inputBack = false;
            chariot.inputLeft = false;
            chariot.inputRight = false;
        }
        chariot.updateSteerAngle();

        boolean inWater = chariot.isInWater();
        boolean inLava = chariot.isInLava();
        var vel = chariot.getDeltaMovement();
        double vx = vel.x;
        double vy = vel.y;
        double vz = vel.z;

        // Vertical physics: gravity, water sinking/buoyancy, lava floating, radiant slow fall.
        double gravity = 0.06;
        if (inLava && specs.lavaProof()) {
            double depth = chariot.getFluidHeight(FluidTags.LAVA);
            if (depth > 0.25) {
                vy += 0.095;
            } else {
                vy = Math.max(vy, 0.0);
            }
            vy *= 0.72;
            chariot.clearFire();
            for (var passenger : chariot.getPassengers()) passenger.clearFire();
            chariot.fallDistance = 0.0F;
        } else if (inWater) {
            if (specs.sinksInWater()) {
                vy -= gravity * 1.15;
                vy *= 0.88;
            } else {
                double depth = chariot.getFluidHeight(FluidTags.WATER);
                if (depth > 0.25) {
                    vy += 0.095;
                } else {
                    vy = Math.max(vy, -0.02);
                }
                vy *= 0.75;
            }
            chariot.fallDistance = 0.0F;
        } else {
            vy -= gravity;
            if (specs.hasRadiant() && vy < -0.22 && specs.heavyCount() < 2) {
                // Gentle glide when carrying radiant wheels without a heavy smash setup.
                vy = Math.max(vy, -0.22);
            }
        }

        double rad = chariot.getYRot() * Mth.DEG_TO_RAD;
        double fwdX = -Mth.sin((float) rad);
        double fwdZ = Mth.cos((float) rad);
        double rightX = Mth.cos((float) rad);
        double rightZ = Mth.sin((float) rad);
        double forwardSpeed = vx * fwdX + vz * fwdZ;
        double lateralSpeed = vx * rightX + vz * rightZ;

        if (driven) {
            double speedMult = PufferfishChariotConfig.value(PufferfishChariotConfig.SPEED_MULTIPLIER);
            double topSpeed = specs.maxSpeed() * speedMult;
            if (specs.hasRadiant() && PufferfishWeather.isActive(
                    chariot.level(), PufferfishWeatherType.STARLIGHT_TIDE)) {
                topSpeed *= 1.10;
            }
            if (specs.heavyCount() > 0 && isMovingDownhill(chariot, fwdX, fwdZ)) {
                double downhillCap = specs.downhillMaxSpeed() * speedMult;
                topSpeed = Math.max(topSpeed, downhillCap);
            }
            if (inWater && !specs.sinksInWater()) {
                // Keep boats faster on water surfaces.
                topSpeed *= 0.40;
            } else if (inWater && specs.sinksInWater()) {
                topSpeed *= 0.88;
            } else if (inLava && specs.lavaProof()) {
                topSpeed *= 0.70;
            }

            double throttle = (chariot.inputForward ? 1.0 : 0.0) - (chariot.inputBack ? 1.0 : 0.0);
            double steer = (chariot.inputRight ? 1.0 : 0.0) - (chariot.inputLeft ? 1.0 : 0.0);
            if (steer != 0.0) {
                float speedScale = Math.abs(forwardSpeed) < 0.04 ? 0.35F : 1.0F;
                float dir = forwardSpeed < -0.04 ? -1.0F : 1.0F;
                float turnRate = 3.8F * speedScale * dir;
                chariot.setYRot(chariot.getYRot() + (float) (steer * turnRate));
            }
            if (Math.abs(forwardSpeed) > 0.08 && specs.steeringBias() != 0.0F) {
                float biasScale = (float) Math.min(1.0, Math.abs(forwardSpeed) / 0.35);
                chariot.setYRot(chariot.getYRot() + specs.steeringBias() * biasScale);
            }

            // Reproject axes after applying steering.
            rad = chariot.getYRot() * Mth.DEG_TO_RAD;
            fwdX = -Mth.sin((float) rad);
            fwdZ = Mth.cos((float) rad);
            rightX = Mth.cos((float) rad);
            rightZ = Mth.sin((float) rad);

            double accel = 0.045 * specs.accel() * speedMult;
            if (throttle > 0.0) {
                forwardSpeed += accel;
                if (chariot.boostTicks() <= 0 && forwardSpeed > topSpeed) {
                    forwardSpeed = Mth.lerp(0.22, forwardSpeed, topSpeed);
                }
            } else if (throttle < 0.0) {
                forwardSpeed -= accel * 0.85;
                double reverseCap = topSpeed * 0.5;
                if (forwardSpeed < -reverseCap) {
                    forwardSpeed = Mth.lerp(0.22, forwardSpeed, -reverseCap);
                }
            } else {
                forwardSpeed *= chariot.onGround() ? 0.86 : 0.94;
            }
            lateralSpeed *= chariot.onGround() ? 0.45 : 0.78;
        } else {
            double drag = (chariot.onGround() || inWater || inLava) ? 0.80 : 0.95;
            forwardSpeed *= drag;
            lateralSpeed *= drag;
        }

        vx = fwdX * forwardSpeed + rightX * lateralSpeed;
        vz = fwdZ * forwardSpeed + rightZ * lateralSpeed;
        if (Math.hypot(vx, vz) < 0.002 && !driven) {
            vx = 0.0;
            vz = 0.0;
        }

        chariot.setDeltaMovement(vx, vy, vz);
        var motion = chariot.getDeltaMovement();
        if (driven && chariot.onGround() && vy < 0.0 && !inWater && !inLava && motion.horizontalDistanceSqr() > 0.0) {
            // After the rear wheels clear a ledge, follow the next tread without accelerating a longer fall.
            double floorY = Entity.collideBoundingBox(chariot, STEP_DOWN_PROBE, chariot.getBoundingBox(),
                    chariot.level(), List.of()).y;
            if (floorY < vy && floorY >= -1.0) motion = new Vec3(vx, STEP_DOWN_PROBE.y, vz);
        }
        chariot.move(MoverType.SELF, motion);
        if (!chariot.onGround()) {
            chariot.peakFallDistance = Math.max(chariot.peakFallDistance, chariot.fallDistance);
        }
    }

    /// Detects whether the terrain directly ahead drops below the chariot's current elevation.
    private static boolean isMovingDownhill(PufferfishChariot chariot, double fwdX, double fwdZ) {
        if (!chariot.onGround() && chariot.getDeltaMovement().y < -0.06) return true;
        var current = BlockPos.containing(chariot.getX(), chariot.getY() - 0.1, chariot.getZ());
        var ahead = BlockPos.containing(chariot.getX() + fwdX * 1.1, chariot.getY() - 0.1, chariot.getZ() + fwdZ * 1.1);
        return chariot.level().getBlockState(ahead).isAir() && !chariot.level().getBlockState(current).isAir();
    }
}
