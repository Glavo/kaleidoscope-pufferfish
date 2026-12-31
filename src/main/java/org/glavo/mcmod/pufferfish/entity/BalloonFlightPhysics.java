// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.entity;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import org.glavo.mcmod.pufferfish.PufferfishBalloonConfig;
import org.glavo.mcmod.pufferfish.PufferfishWindBurst;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeather;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Buoyancy, altitude limits, heavy bathyscaphe diving, mooring sway, and squall wind physics for balloons.
@NotNullByDefault
final class BalloonFlightPhysics {
    /// Minimum gaze pitch magnitude in degrees treated as level flight.
    private static final float PITCH_DEADZONE_DEG = 12.0F;
    /// Gaze pitch magnitude in degrees reaching full vertical climb or descent authority.
    private static final float PITCH_FULL_DEG = 80.0F;

    /// Static balloon flight physics helper class only.
    private BalloonFlightPhysics() {}

    /// Computes normalized vertical flight intent in [-1, 1] from Space override and gaze pitch during W/S travel.
    static double verticalIntent(PufferfishBalloon balloon) {
        @Nullable var driver = balloon.getControllingPassenger();
        if (driver == null || !balloon.specs().equipped() || balloon.isLeashed()) {
            return 0.0;
        }
        // Space always overrides look pitch for an immediate vertical climb or emergency pull-up.
        if (balloon.inputAscend) {
            return 1.0;
        }
        double forward = (balloon.inputForward ? 1.0 : 0.0) - (balloon.inputBack ? 1.0 : 0.0);
        if (forward == 0.0) {
            return 0.0;
        }
        float pitch = driver.getXRot();
        float absPitch = Math.abs(pitch);
        if (absPitch <= PITCH_DEADZONE_DEG) {
            return 0.0;
        }
        double norm = Mth.clamp((absPitch - PITCH_DEADZONE_DEG) / (PITCH_FULL_DEG - PITCH_DEADZONE_DEG), 0.0, 1.0);
        double strength = Math.sin(norm * (Math.PI * 0.5));
        double pitchUp = pitch < 0.0F ? 1.0 : -1.0;
        double backScale = forward < 0.0 ? 0.75 : 1.0;
        return Mth.clamp(forward * pitchUp * strength * backScale, -1.0, 1.0);
    }

    /// Advances balloon flight, mooring, diving, horizontal thrust, and soft-landing physics by one tick.
    static void tick(PufferfishBalloon balloon) {
        var specs = balloon.specs();
        @Nullable var driver = balloon.getControllingPassenger();
        boolean driven = driver != null && specs.equipped();
        if (!driven) {
            balloon.inputForward = false;
            balloon.inputBack = false;
            balloon.inputLeft = false;
            balloon.inputRight = false;
            balloon.inputAscend = false;
        }
        balloon.updateSteeringYaw();
        double verticalIntent = verticalIntent(balloon);

        var vel = balloon.getDeltaMovement();
        double vx = vel.x;
        double vy = vel.y;
        double vz = vel.z;
        boolean inWater = balloon.isInWater();

        // Tethered harbor mooring keeps the balloon bobbing softly above its anchor point.
        @Nullable var leashHolder = balloon.isLeashed() ? balloon.getLeashHolder() : null;
        if (leashHolder != null && leashHolder.level() == balloon.level()) {
            var anchor = leashHolder.position();
            double targetY = specs.equipped() && !specs.heavy()
                    ? anchor.y + 3.6 + Math.sin(balloon.tickCount * 0.06) * 0.35 : anchor.y;
            double dx = anchor.x - balloon.getX();
            double dz = anchor.z - balloon.getZ();
            double horiz = Math.hypot(dx, dz);
            if (horiz > 2.2) {
                double pull = Math.min(0.08, (horiz - 2.2) * 0.03);
                vx += (dx / horiz) * pull;
                vz += (dz / horiz) * pull;
            }
            if (specs.equipped() && !specs.heavy()) {
                vy = Mth.lerp(0.14, vy, (targetY - balloon.getY()) * 0.12);
            } else {
                vy -= 0.04;
            }
            vx *= 0.85;
            vz *= 0.85;
        } else if (!specs.equipped()) {
            // Empty basket drops swiftly in air and floats gently on water.
            if (inWater) {
                double depth = balloon.getFluidHeight(FluidTags.WATER);
                vy = depth > 0.25 ? vy + 0.08 : Math.max(vy, 0.0);
                vy *= 0.72;
                balloon.fallDistance = 0.0F;
            } else {
                vy -= 0.055;
            }
            vx *= 0.88;
            vz *= 0.88;
        } else if (specs.heavy()) {
            // Heavy bathyscaphe easter egg: grounded in air, agile submarine underwater.
            if (inWater) {
                double vTarget = specs.underwaterClimbSpeed() * verticalIntent;
                vy = Mth.lerp(0.22, vy, vTarget);
                balloon.fallDistance = 0.0F;
            } else {
                vy -= 0.08;
                if ((balloon.inputAscend || verticalIntent > 0.25) && balloon.onGround() && balloon.heavyGroanCooldown <= 0) {
                    balloon.heavyGroanCooldown = 25;
                    balloon.level().playSound(null, balloon.blockPosition(),
                            SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.PLAYERS, 0.75F, 0.45F);
                    vy = 0.05;
                }
            }
        } else {
            // Standard buoyant pufferfish hot-air balloon.
            double speedMult = PufferfishBalloonConfig.value(PufferfishBalloonConfig.ASCEND_SPEED_MULTIPLIER);
            double pressureMult = 1.0 + 0.18 * balloon.pressure();
            double thermalMult = specs.netherite() && balloon.isOverThermalHeat()
                    && PufferfishBalloonConfig.value(PufferfishBalloonConfig.NETHER_THERMAL_BONUS_ENABLED) ? 1.25 : 1.0;
            int maxAlt = specs.maxAltitude(balloon.level(), PufferfishBalloonConfig.value(PufferfishBalloonConfig.CEILING_OFFSET));
            double climbRate = specs.climbSpeed() * speedMult * pressureMult * thermalMult;
            double descendRate = Math.max(0.14, specs.climbSpeed() * 1.15) * speedMult;

            if (inWater) {
                double depth = balloon.getFluidHeight(FluidTags.WATER);
                double floatTarget = verticalIntent > 0.0
                        ? Math.max(0.16, climbRate * verticalIntent)
                        : (depth > 0.25 ? 0.12 : 0.0);
                vy = Mth.lerp(0.24, vy, floatTarget);
                balloon.fallDistance = 0.0F;
            } else if (verticalIntent > 0.0 && balloon.getY() < maxAlt && climbRate > 0.0) {
                vy = Mth.lerp(0.22, vy, climbRate * verticalIntent);
                balloon.fallDistance = 0.0F;
            } else if (verticalIntent < 0.0) {
                vy = Mth.lerp(0.22, vy, descendRate * verticalIntent);
                if (specs.windBurstLevel() > 0) balloon.fallDistance = 0.0F;
            } else {
                double drift = switch (specs.deflationStage()) {
                    case 2 -> -0.015;
                    case 3 -> -0.06;
                    default -> 0.0;
                };
                vy = Mth.lerp(0.18, vy, drift);
                if (balloon.getY() > maxAlt && vy > 0.0) vy = 0.0;
            }
        }

        // Horizontal flight thrust relative to the pilot's look yaw, decoupled from basket orientation.
        if (driven && driver != null && !balloon.isLeashed()) {
            double hMult = PufferfishBalloonConfig.value(PufferfishBalloonConfig.SPEED_MULTIPLIER);
            double pressureMult = 1.0 + 0.10 * balloon.pressure();
            double thermalMult = specs.netherite() && balloon.isOverThermalHeat()
                    && PufferfishBalloonConfig.value(PufferfishBalloonConfig.NETHER_THERMAL_BONUS_ENABLED) ? 1.25 : 1.0;
            double weatherMult = specs.radiant()
                    && PufferfishWeather.isActive(balloon.level(), PufferfishWeatherType.STARLIGHT_TIDE) ? 1.15 : 1.0;
            double baseSpeed = specs.heavy() && inWater ? specs.underwaterHorizontalSpeed() : specs.horizontalSpeed();
            double topSpeed = baseSpeed * hMult * pressureMult * thermalMult * weatherMult;

            float lookYawRad = driver.getYRot() * Mth.DEG_TO_RAD;
            double sinYaw = Mth.sin(lookYawRad);
            double cosYaw = Mth.cos(lookYawRad);
            double forward = (balloon.inputForward ? 1.0 : 0.0) - (balloon.inputBack ? 1.0 : 0.0);
            double strafe = (balloon.inputLeft ? 1.0 : 0.0) - (balloon.inputRight ? 1.0 : 0.0);
            // Only attenuate forward/back horizontally when pitching outside the deadzone without Space override.
            double pitchHorizScale = !balloon.inputAscend && Math.abs(driver.getXRot()) > PITCH_DEADZONE_DEG
                    ? Math.cos(driver.getXRot() * Mth.DEG_TO_RAD) : 1.0;
            double fwdScale = forward < 0.0 ? 0.75 : 1.0;
            double strafeScale = 0.85;
            double lx = strafe * strafeScale;
            double lz = forward * fwdScale * pitchHorizScale;
            double mag = Math.hypot(lx, lz);
            if (mag > 1.0) {
                lx /= mag;
                lz /= mag;
            }
            double wishX = lx * cosYaw - lz * sinYaw;
            double wishZ = lz * cosYaw + lx * sinYaw;
            vx += wishX * topSpeed * 0.24;
            vz += wishZ * topSpeed * 0.24;

            double hSpeed = Math.hypot(vx, vz);
            if (hSpeed > topSpeed && topSpeed > 0.0) {
                double scale = topSpeed / hSpeed;
                vx *= scale;
                vz *= scale;
            }
        }
        vx *= 0.88;
        vz *= 0.88;

        // Abyssal Squall crosswinds buffet light balloons at high altitude.
        if (!specs.windStable() && specs.equipped() && !inWater && !balloon.isLeashed()
                && balloon.getY() > BalloonSpecs.baseSeaLevel(balloon.level()) + 24
                && PufferfishWeather.isActive(balloon.level(), PufferfishWeatherType.ABYSSAL_SQUALL)) {
            double gust = Math.sin(balloon.tickCount * 0.04) * 0.025;
            vx += gust;
            vz += Math.cos(balloon.tickCount * 0.03) * 0.018;
        }

        if (specs.fireResistant()) {
            balloon.clearFire();
            for (var passenger : balloon.getPassengers()) passenger.clearFire();
        }

        balloon.updateValveState();
        balloon.setDeltaMovement(vx, vy, vz);
        balloon.move(MoverType.SELF, balloon.getDeltaMovement());

        boolean supported = balloon.onGround() || inWater;
        if (supported && !balloon.wasSupported && balloon.fallDistance > 2.5F
                && specs.windBurstLevel() > 0 && !balloon.level().isClientSide) {
            PufferfishWindBurst.burst(balloon, balloon.balloonFishRaw(), balloon.position());
            balloon.fallDistance = 0.0F;
        }
        if (supported) balloon.fallDistance = 0.0F;
        balloon.wasSupported = supported;
    }
}
