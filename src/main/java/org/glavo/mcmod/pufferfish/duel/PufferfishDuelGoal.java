// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.duel;

import java.util.EnumSet;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.glavo.mcmod.pufferfish.PufferfishCombat;
import org.glavo.mcmod.pufferfish.PufferfishData;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGenes;
import org.glavo.mcmod.pufferfish.genetics.PufferfishTrait;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Lightweight underwater duel AI for ordinary and dyed pufferfish, completely inert outside active duels.
@NotNullByDefault
public final class PufferfishDuelGoal extends Goal {
    /// Phase awaiting chase range before winding up.
    private static final int IDLE = 0;
    /// Inflation windup phase before lunging.
    private static final int WINDUP = 1;
    /// Committed lunge dash phase.
    private static final int RUSH = 2;
    /// Brief recovery pause after a dash attempt.
    private static final int RECOVERY = 3;

    /// Controlled pufferfish instance.
    private final Pufferfish fish;
    /// Current goal phase.
    private int phase = IDLE;
    /// Ticks left in the current non-idle phase.
    private int remaining;
    /// Shared strike cooldown in ticks.
    private int attackCooldown;
    /// Locked unit direction vector for the current lunge.
    private Vec3 rushDirection = Vec3.ZERO;

    /// Creates a duel goal bound to an ordinary or dyed pufferfish.
    public PufferfishDuelGoal(Pufferfish fish) {
        this.fish = fish;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!PufferfishDuels.isFighting(fish) || !fish.isInWater()) return false;
        @Nullable var target = PufferfishDuels.opponent(fish);
        if (target == null || !target.isAlive()) return false;
        fish.setTarget(target);
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        @Nullable var target = PufferfishDuels.opponent(fish);
        return PufferfishDuels.isFighting(fish) && fish.isInWater() && target != null && target.isAlive();
    }

    @Override
    public void start() {
        phase = IDLE;
        remaining = 0;
    }

    @Override
    public void stop() {
        fish.getNavigation().stop();
        fish.setTarget(null);
        phase = IDLE;
        remaining = 0;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        @Nullable var target = PufferfishDuels.opponent(fish);
        if (target == null) return;
        if (attackCooldown > 0) attackCooldown--;
        if (phase != RUSH) fish.getLookControl().setLookAt(target, 30.0F, 30.0F);
        switch (phase) {
            case IDLE -> {
                fish.getNavigation().moveTo(target, 1.15);
                if (attackCooldown == 0 && fish.distanceToSqr(target) <= 16.0) {
                    phase = WINDUP;
                    remaining = 10;
                    fish.setPuffState(2);
                    fish.getNavigation().stop();
                    fish.setDeltaMovement(fish.getDeltaMovement().scale(0.2));
                    fish.playSound(SoundEvents.PUFFER_FISH_BLOW_UP, 0.9F, 1.1F);
                }
            }
            case WINDUP -> {
                fish.getNavigation().stop();
                fish.setDeltaMovement(fish.getDeltaMovement().scale(0.2));
                if (--remaining <= 0) {
                    var delta = target.getBoundingBox().getCenter().subtract(fish.getBoundingBox().getCenter());
                    rushDirection = delta.lengthSqr() > 1.0E-5 ? delta.normalize() : new Vec3(0.0, 0.0, 1.0);
                    phase = RUSH;
                    remaining = 8;
                    fish.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.7F, 1.2F);
                }
            }
            case RUSH -> rush(target);
            case RECOVERY -> {
                fish.getNavigation().stop();
                fish.setDeltaMovement(fish.getDeltaMovement().scale(0.25));
                if (--remaining <= 0) {
                    phase = IDLE;
                }
            }
        }
    }

    /// Executes one tick of the lunge dash and applies gene-scaled damage, knockback and poison on contact.
    private void rush(Pufferfish target) {
        var stored = PufferfishData.stored(fish);
        var genes = PufferfishGenes.of(stored);
        double speed = genes.hasTrait(PufferfishTrait.SWIFT) ? 0.65 : 0.50;
        var motion = rushDirection.scale(speed);
        var start = fish.getBoundingBox().getCenter();
        var end = start.add(motion);
        var wall = fish.level().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, fish));
        var bounds = target.getBoundingBox().inflate(fish.getBbWidth() * 0.5 + 0.25);
        if (wall.getType() == HitResult.Type.MISS && (bounds.contains(start) || bounds.clip(start, end).isPresent())) {
            float damage = Math.max(1.5F, 2.5F * (float) genes.body().weaponDamageMultiplier());
            if (target.hurt(fish.damageSources().mobAttack(fish), damage)) {
                if (!PufferfishDuels.state(target).isStunned()) {
                    PufferfishCombat.applyPassiveEffect(stored, target, fish);
                    double baseKb = 0.55 + PufferfishGeneEffects.weaponKnockbackBonus(stored);
                    if (PufferfishDuels.isSumo(fish)) baseKb = Math.max(0.9, baseKb * 1.6);
                    target.knockback(baseKb, fish.getX() - target.getX(), fish.getZ() - target.getZ());
                    int volatileGrade = genes.traitGrade(PufferfishTrait.VOLATILE);
                    if (volatileGrade > 0 && fish.level() instanceof net.minecraft.server.level.ServerLevel server) {
                        PufferfishGeneEffects.volatileBurst(server, target.blockPosition(), fish, volatileGrade);
                    }
                }
                fish.playSound(SoundEvents.PUFFER_FISH_STING, 0.9F, 1.1F);
            }
            attackCooldown = genes.hasTrait(PufferfishTrait.SWIFT) ? 14 : 20;
            phase = RECOVERY;
            remaining = 14;
            return;
        }
        if (--remaining <= 0 || wall.getType() != HitResult.Type.MISS || fish.horizontalCollision) {
            phase = RECOVERY;
            remaining = 14;
            attackCooldown = 10;
            return;
        }
        fish.setDeltaMovement(motion);
        fish.hasImpulse = true;
    }
}
