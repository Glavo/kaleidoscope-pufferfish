// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.genetics;

import java.util.Comparator;
import java.util.EnumSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Pufferfish;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Underwater courtship goal allowing two willing adult pufferfish to swim together and produce one juvenile.
@NotNullByDefault
public final class PufferfishBreedGoal extends Goal {
    /// Entity owning this breeding goal.
    private final Pufferfish fish;
    /// Currently targeted willing partner in the same water body.
    private @Nullable Pufferfish partner;
    /// Ticks spent close enough to the partner to complete mating.
    private int mateTicks;

    /// Creates a new courtship goal attached to a pufferfish.
    public PufferfishBreedGoal(Pufferfish fish) {
        this.fish = fish;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (fish.level().isClientSide() || !fish.isAlive() || !fish.isInWater() || !PufferfishBreeding.isInLove(fish)) {
            return false;
        }
        partner = findPartner();
        return partner != null;
    }

    @Override
    public boolean canContinueToUse() {
        return partner != null
                && partner.isAlive()
                && fish.isInWater()
                && partner.isInWater()
                && PufferfishBreeding.isInLove(fish)
                && PufferfishBreeding.isInLove(partner)
                && fish.distanceToSqr(partner) <= PufferfishBreeding.MATE_SEARCH_RADIUS * PufferfishBreeding.MATE_SEARCH_RADIUS * 1.5;
    }

    @Override
    public void start() {
        mateTicks = 0;
    }

    @Override
    public void stop() {
        partner = null;
        mateTicks = 0;
    }

    @Override
    public void tick() {
        if (partner == null) return;
        fish.getLookControl().setLookAt(partner, 15.0F, 15.0F);
        fish.getNavigation().moveTo(partner, 1.15);
        double reach = fish.getBbWidth() + partner.getBbWidth() + 0.6;
        if (fish.distanceToSqr(partner) <= reach * reach) {
            if (++mateTicks >= 10 && fish.level() instanceof ServerLevel server) {
                PufferfishBreeding.mate(server, fish, partner);
                mateTicks = 0;
                partner = null;
            }
        } else {
            mateTicks = 0;
        }
    }

    /// Selects the closest courting adult pufferfish in water within search range.
    @Nullable
    private Pufferfish findPartner() {
        var box = fish.getBoundingBox().inflate(PufferfishBreeding.MATE_SEARCH_RADIUS);
        return fish.level().getEntitiesOfClass(Pufferfish.class, box,
                other -> other != fish
                        && other.isAlive()
                        && other.isInWater()
                        && PufferfishBreeding.isInLove(other)
                        && !PufferfishBreeding.isJuvenile(other))
                .stream()
                .min(Comparator.comparingDouble(fish::distanceToSqr))
                .orElse(null);
    }
}
