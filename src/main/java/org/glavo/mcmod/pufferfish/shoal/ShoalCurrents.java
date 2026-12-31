// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.NotNullByDefault;

import static java.lang.Math.abs;

/// The copper descent shaft and the sky lift share a one-minute tide.
@NotNullByDefault
final class ShoalCurrents {
    /// Applies thrust only to swimmers within a marked shaft, leaving lateral movement free.
    static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.level().dimension() != PelagicShoal.LEVEL
                || player.isSpectator() || player.isPassenger()) return;
        var level = player.serverLevel();
        BlockPos pos = player.blockPosition();
        if (player.tickCount % 180 == 0) guideToBell(player, pos);
        var site = ShoalTerrain.site(pos.getX(), pos.getZ());
        boolean sky = abs(pos.getX() - site.poolX()) <= 10 && abs(pos.getZ() - site.poolZ()) <= 10;
        int x = sky ? site.poolX() : site.x();
        int z = sky ? site.poolZ() : site.z() - 10;
        int low = sky ? 125 : 67, high = sky ? PelagicShoal.SKY_POOL_SURFACE - 1 : 126;
        int y = pos.getY();
        if (abs(pos.getX() - x) > 16 || abs(pos.getZ() - z) > 19 || y < low - 4 || y > high + 6) return;
        long time = level.getGameTime();
        int tide = PelagicShoal.tide(time);
        if (time % 120 == 0 && y < 74 && level.getBlockState(new BlockPos(x, 64, z + 10)).is(Blocks.DARK_PRISMARINE)) {
            hint(player, "puzzle");
        }
        boolean squall = org.glavo.mcmod.pufferfish.weather.PufferfishWeather.isActive(
                level, org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType.ABYSSAL_SQUALL);
        if (time % (squall ? 3 : 5) == 0) {
            // The pulse traverses a shaft once per active half-cycle.
            double progress = Math.min(1, (time % 600) / 480.0);
            double pulse = Mth.lerp(time % 1200 < 600 ? 1 - progress : progress, low, high);
            level.sendParticles(player, tide < 0 ? ParticleTypes.GLOW : ParticleTypes.BUBBLE, false,
                    x + .5, pulse, z + .5, 14, 1.1, .35, 1.1, .03);
            if (time % 600 == 480) {
                player.playNotifySound(SoundEvents.CONDUIT_ACTIVATE, SoundSource.AMBIENT, .65F, .7F);
            }
        }
        if (abs(pos.getX() - x) > 1 || abs(pos.getZ() - z) > 1 || y < low || y > high
                || !player.isInWater() || player.isShiftKeyDown() || player.getAbilities().flying) return;
        // A dismantled rib disables its section, even inside a player-built pool.
        int ring = sky ? 127 + 12 * band(y - 127) : 68 + 12 * band(y - 68);
        if (!level.getBlockState(new BlockPos(x + (sky ? 3 : 2), ring, z)).is(Blocks.SEA_LANTERN)) return;
        if (time % 80 == 0) hint(player, tide == 0 ? "slack" : tide < 0 ? "dive" : "rise");
        if (tide == 0) return;
        BlockPos target = pos.offset(0, tide < 0 ? -1 : 2, 0);
        if (!level.isWaterAt(target) || !level.getBlockState(target).getCollisionShape(level, target).isEmpty()) return;
        var velocity = player.getDeltaMovement();
        double boost = squall ? 1.35 : 1.0;
        double speed = tide * Math.min(.34, .08 * (tide < 0 ? y - low : high - y)) * boost;
        player.setDeltaMovement(velocity.x, Mth.lerp(.45 * boost, velocity.y, speed), velocity.z);
        player.hurtMarked = true;
    }

    /// Includes the short approach immediately below the first ring.
    private static int band(int height) {
        return Math.max(0, height / 12);
    }

    /// Displays a local navigation cue in the action bar.
    private static void hint(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("message.pufferfish_please.shoal_tide." + key), true);
    }

    /// Points swimmers from the first sky pool to the bell without interrupting a challenge.
    private static void guideToBell(ServerPlayer player, BlockPos pos) {
        if (pos.getY() >= 114 && (SovereignCitadel.trail(pos.getX(), pos.getZ())
                || ShoalTerrain.site(8, 8).nearPool(pos.getX(), pos.getZ()))) {
            player.displayClientMessage(Component.translatable("message.pufferfish_please.leviathan.route"), true);
            return;
        }
        var center = SovereignCitadel.center(pos.getX(), pos.getZ());
        if (pos.closerThan(center, 27) && BrokenGillBellBlock.guardian(player.serverLevel(), center) == null) {
            player.displayClientMessage(Component.translatable("message.pufferfish_please.leviathan.bell"), true);
        }
    }

    /// All state comes from the level clock.
    private ShoalCurrents() {}
}
