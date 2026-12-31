// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.walking;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.phys.Vec3;
import org.glavo.mcmod.pufferfish.genetics.PufferfishBodyGene;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGenes;
import org.glavo.mcmod.pufferfish.genetics.PufferfishTrait;
import org.jetbrains.annotations.NotNullByDefault;

/// Air-balloon hovering and heavy ground-dragging physics for leashed pufferfish.
@NotNullByDefault
final class PufferfishWalkingPhysics {
    /// Static walking physics helpers only.
    private PufferfishWalkingPhysics() {}

    /// Computes hover height and spring-damped air-balloon motion behind a handler or above a fence knot.
    static void tickFloatingBalloon(ServerLevel server, Pufferfish fish, Entity holder, PufferfishGenes genes) {
        fish.setNoGravity(true);
        fish.setPuffState(2);
        fish.fallDistance = 0.0F;

        int buoyant = genes.traitGrade(PufferfishTrait.BUOYANT);
        double hoverY = 1.85;
        if (buoyant >= 2) hoverY += 1.05;
        else if (buoyant == 1) hoverY += 0.55;
        if (genes.body() == PufferfishBodyGene.COLOSSAL) hoverY += 0.35;
        else if (genes.body() == PufferfishBodyGene.PYGMY) hoverY -= 0.35;

        double bobPhase = (fish.tickCount + fish.getId()) * 0.14;
        double bobY = Math.sin(bobPhase) * 0.14;
        double swayX = Math.cos(bobPhase * 0.55) * 0.12;
        double swayZ = Math.sin(bobPhase * 0.45) * 0.12;

        Vec3 target;
        if (holder instanceof LeashFenceKnotEntity) {
            target = new Vec3(holder.getX() + swayX, holder.getY() + hoverY + bobY, holder.getZ() + swayZ);
        } else {
            float yawRad = holder.getYRot() * ((float) Math.PI / 180.0F);
            double backX = Math.sin(yawRad) * 2.2;
            double backZ = -Math.cos(yawRad) * 2.2;
            target = new Vec3(holder.getX() + backX + swayX, holder.getY() + hoverY + bobY, holder.getZ() + backZ + swayZ);
        }

        // Prevent hovering upward into solid ceilings.
        var headPos = BlockPos.containing(target.x, target.y + fish.getBbHeight() * 0.6, target.z);
        if (!server.getBlockState(headPos).getCollisionShape(server, headPos).isEmpty()) {
            target = new Vec3(target.x, Math.min(target.y, headPos.getY() - fish.getBbHeight() * 0.65), target.z);
        }

        var delta = target.subtract(fish.position());
        double distSq = holder.distanceToSqr(fish);
        double pull = distSq > 42.25 ? 0.30 : 0.16;
        var desired = delta.scale(pull);
        double maxSpeed = distSq > 42.25 ? 0.72 : 0.42;
        if (desired.lengthSqr() > maxSpeed * maxSpeed) {
            desired = desired.normalize().scale(maxSpeed);
        }
        var smoothed = fish.getDeltaMovement().scale(0.55).add(desired.scale(0.45));
        if (fish.horizontalCollision && delta.horizontalDistanceSqr() > 0.25) {
            smoothed = new Vec3(smoothed.x, Math.max(smoothed.y, 0.12), smoothed.z);
        }
        fish.setDeltaMovement(smoothed);
        fish.hasImpulse = true;
    }

    /// Keeps heavy pufferfish grounded while pulling them across terrain with sparks, grind noises and plant crushing.
    static void tickHeavyDrag(ServerLevel server, Pufferfish fish, Entity holder) {
        double dx = holder.getX() - fish.getX();
        double dz = holder.getZ() - fish.getZ();
        double horizDist = Math.hypot(dx, dz);
        if (horizDist > 2.6) {
            double strength = horizDist > 6.5 ? 0.24 : 0.12;
            var current = fish.getDeltaMovement();
            fish.setDeltaMovement(current.x * 0.6 + (dx / horizDist) * strength,
                    current.y,
                    current.z * 0.6 + (dz / horizDist) * strength);
            fish.hasImpulse = true;
        }
        double speedSq = fish.getDeltaMovement().horizontalDistanceSqr();
        if (speedSq > 0.0016) {
            if (fish.tickCount % 4 == 0) {
                var groundPos = fish.getOnPos();
                var groundState = server.getBlockState(groundPos);
                if (!groundState.isAir()) {
                    server.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, groundState),
                            fish.getX(), fish.getY() + 0.05, fish.getZ(), 3, 0.2, 0.04, 0.2, 0.05);
                }
                server.sendParticles(ParticleTypes.CRIT, fish.getX(), fish.getY() + 0.08, fish.getZ(), 1, 0.15, 0.04, 0.15, 0.04);
            }
            if (fish.tickCount % 14 == 0) {
                server.playSound(null, fish.blockPosition(), SoundEvents.GRINDSTONE_USE, SoundSource.NEUTRAL, 0.25F, 0.65F);
            }
            if (PufferfishWalkingConfig.value(PufferfishWalkingConfig.HEAVY_DRAG_TRAMPLES_PLANTS)
                    && server.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) {
                var here = fish.blockPosition();
                crushPlantIfEligible(server, here, fish);
                var stepAhead = BlockPos.containing(
                        fish.getX() + Math.signum(fish.getDeltaMovement().x) * 0.35,
                        fish.getY() + 0.1,
                        fish.getZ() + Math.signum(fish.getDeltaMovement().z) * 0.35);
                if (!stepAhead.equals(here)) crushPlantIfEligible(server, stepAhead, fish);
            }
        }
    }

    /// Destroys fragile non-crop grass, ferns and flowers beneath a dragged heavy pufferfish.
    private static void crushPlantIfEligible(ServerLevel server, BlockPos pos, Pufferfish fish) {
        var state = server.getBlockState(pos);
        if (isCrushablePlant(state)) {
            server.destroyBlock(pos, true, fish);
        }
    }

    /// Identifies small wild vegetation that heavy pufferfish flatten when dragged.
    private static boolean isCrushablePlant(BlockState state) {
        return state.is(Blocks.SHORT_GRASS)
                || state.is(Blocks.TALL_GRASS)
                || state.is(Blocks.FERN)
                || state.is(Blocks.LARGE_FERN)
                || state.is(Blocks.DEAD_BUSH)
                || state.is(BlockTags.SMALL_FLOWERS)
                || state.is(BlockTags.TALL_FLOWERS);
    }

    /// Returns whether at least two blocks of open space lie beneath the fish for slow-falling release safety.
    static boolean isHighAboveGround(ServerLevel server, Pufferfish fish) {
        var base = BlockPos.containing(fish.getX(), fish.getY(), fish.getZ());
        for (int dy = 1; dy <= 2; dy++) {
            var below = base.below(dy);
            if (!server.getBlockState(below).getCollisionShape(server, below).isEmpty()) {
                return false;
            }
        }
        return true;
    }
}
