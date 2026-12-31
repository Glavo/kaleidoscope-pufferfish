// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.umbrella;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.glavo.mcmod.pufferfish.PufferfishMaterial;
import org.glavo.mcmod.pufferfish.VoidPufferfishBehavior;
import org.jetbrains.annotations.NotNullByDefault;

import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaConfig.*;
import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove.*;
import static org.glavo.mcmod.pufferfish.umbrella.UmbrellaSwingPayload.*;

/// Server-authoritative hit steps. Input flags never specify a position or strength.
@NotNullByDefault
final class PufferfishUmbrellaFootwork {
    /// Static movement helpers only.
    private PufferfishUmbrellaFootwork() {}

    /// Resolves one move after damage, with heavy smash handled by the weapon's vanilla hit hooks.
    static void apply(ServerLevel level, Player player, PufferfishUmbrellaItem item, LivingEntity target,
                      UmbrellaChain chain, PufferfishUmbrellaMove move, byte bits, boolean lunge) {
        if (player.isPassenger() || player.isFallFlying() || player.getAbilities().flying
                || player.isInWater() || player.isInLava()) return;
        boolean heavy = item.style() == PufferfishUmbrellaStyle.TITAN;
        boolean shadow = item.variant.material() == PufferfishMaterial.VOID;
        long now = level.getGameTime();
        var forward = Vec3.directionFromRotation(0, player.getYRot());
        int z = ((bits & FORWARD) != 0 ? 1 : 0) - ((bits & BACK) != 0 ? 1 : 0);
        int x = ((bits & LEFT) != 0 ? 1 : 0) - ((bits & RIGHT) != 0 ? 1 : 0);
        var side = new Vec3(forward.z, 0, -forward.x).scale(x);
        if (move == AIR_VAULT) {
            if (heavy) return;
            chain.vaults++;
            var velocity = player.getDeltaMovement();
            player.setDeltaMovement(velocity.x, Math.max(velocity.y, 0.34), velocity.z);
            player.resetFallDistance();
            player.hurtMarked = true;
            return;
        }
        if (shadow && (lunge || move == RIPOSTE)) {
            chain.nextLunge = now + 40;
            VoidPufferfishBehavior.thrust(level, player, target);
            return;
        }
        if (!player.onGround()) return;
        if (move == RIPOSTE) {
            if (heavy) step(level, player, forward, 0.24, 0);
            else step(level, player, forward, z < 0 ? -0.45 : 0.42, 0);
        } else if (move == COMBO_1 && lunge) {
            chain.nextLunge = now + value(LUNGE_COOLDOWN);
            step(level, player, forward, 0.28, 0);
        } else if (move == COMBO_2 && !heavy && x != 0) {
            step(level, player, side, 0.26, 0);
        } else if (move == OPEN_SWEEP && !heavy && z < 0) {
            step(level, player, forward, -0.2, 0);
        } else if (move == COMBO_3 && now >= chain.nextStep && (x != 0 || z != 0)) {
            if (heavy && z <= 0) return;
            chain.nextStep = now + 18;
            if (heavy) step(level, player, forward, 0.24, 0);
            else if (shadow) VoidPufferfishBehavior.umbrellaStep(level, player, forward.scale(z).add(side).normalize());
            else if (z != 0) step(level, player, forward, z < 0 ? -0.38 : 0.34, z < 0 ? 0.14 : 0);
            else step(level, player, side, 0.34, 0);
        }
    }

    /// Check the whole approach and both landing samples before applying any impulse.
    private static void step(ServerLevel level, Player player, Vec3 direction, double speed, double lift) {
        double scale = value(FOOTWORK);
        if (scale <= 0) return;
        var unit = speed < 0 ? direction.reverse() : direction;
        double distance = Math.max(1.8, 1.8 * scale);
        var path = player.getBoundingBox().expandTowards(unit.scale(distance)).expandTowards(0, lift, 0);
        if (!level.getWorldBorder().isWithinBounds(path) || !level.noCollision(player, path)
                || !supported(level, player.position().add(unit))
                || !supported(level, player.position().add(unit.scale(1.8)))
                || distance > 1.8 && !supported(level, player.position().add(unit.scale(distance)))) return;
        player.push(direction.x * speed * scale, lift, direction.z * speed * scale);
        player.hurtMarked = true;
    }

    /// Solid support or water must occur within three blocks, before lava or a damaging floor.
    private static boolean supported(ServerLevel level, Vec3 point) {
        var pos = BlockPos.containing(point.add(0, -0.01, 0));
        if (!level.hasChunkAt(pos)) return false;
        for (int i = 0; i < 3; i++, pos = pos.below()) {
            var state = level.getBlockState(pos);
            if (state.getFluidState().is(FluidTags.LAVA) || state.is(Blocks.MAGMA_BLOCK)
                    || state.is(Blocks.CACTUS) || state.is(BlockTags.FIRE) || state.is(BlockTags.CAMPFIRES)) return false;
            if (state.getFluidState().is(FluidTags.WATER) || state.isFaceSturdy(level, pos, Direction.UP)) return true;
        }
        return false;
    }
}
