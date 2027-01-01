// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.glavo.mcmod.pufferfish.AmethystResonance;
import org.glavo.mcmod.pufferfish.PufferfishMaterial;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaItem;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaState;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle;
import org.glavo.mcmod.pufferfish.umbrella.UmbrellaActionPayload;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove.*;

/// Generates refined, aim-relative wind wake and sword-qi particles for both camera views.
@NotNullByDefault
final class PufferfishUmbrellaEffects {
    /// Delicate ivory wind wake for oil paper.
    private static final DustParticleOptions WIND = new DustParticleOptions(new Vector3f(0.82F, 0.94F, 0.97F), 0.45F);
    /// Cool steel filings on heavy strikes.
    private static final DustParticleOptions IRON = new DustParticleOptions(new Vector3f(0.56F, 0.64F, 0.72F), 0.68F);
    /// Warm gold mist for radiant canopies.
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(1.0F, 0.80F, 0.28F), 0.52F);
    /// Soft violet mist for void canopies.
    private static final DustParticleOptions VOID_DUST = new DustParticleOptions(new Vector3f(0.68F, 0.36F, 0.94F), 0.48F);
    /// Teal echo dust for sculk canopies.
    private static final DustParticleOptions SCULK_DUST = new DustParticleOptions(new Vector3f(0.18F, 0.78F, 0.76F), 0.48F);

    /// Client-side particle hooks only.
    private PufferfishUmbrellaEffects() {}

    /// Signals a newly available counter with a waist-high wind ring without interrupting animations.
    static void wind(Player player) {
        if (player.level() instanceof ClientLevel level) {
            ring(level, player.position().add(0, 0.9, 0), new Vec3(1, 0, 0), new Vec3(0, 0, 1), 1.0, WIND, 16, 0.035);
        }
    }

    /// Emits spinning currents and strike particles for every visible nearby wielder.
    static void tick(PlayerTickEvent.Post event) {
        var player = event.getEntity();
        if (!(player.level() instanceof ClientLevel level) || !player.isAlive() || player.isSpectator()) return;
        PufferfishUmbrellaPose.tick(player);
        @Nullable var action = PufferfishUmbrellaPose.action(player);
        var held = player.getUseItem();
        boolean spinning = PufferfishUmbrellaItem.isSpinning(player, held);
        if (action == null && !spinning) return;
        var client = Minecraft.getInstance();
        @Nullable var viewer = client.player;
        if (viewer == null || viewer.distanceToSqr(player) > 48 * 48 || player.isInvisibleTo(viewer)) return;
        boolean firstPerson = client.getCameraEntity() == player && client.options.getCameraType().isFirstPerson();
        var forward = player.getLookAngle();
        var right = Vec3.directionFromRotation(0, player.getYRot() + 90);
        var up = right.cross(forward).normalize();
        int sideSign = player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        var side = right.scale(sideSign);
        var grip = firstPerson
                ? player.getEyePosition().add(forward.scale(0.35)).add(up.scale(-0.22))
                : player.getEyePosition().add(0, -0.32, 0);
        if (spinning && held.getItem() instanceof PufferfishUmbrellaItem item) {
            var center = firstPerson
                    ? grip.add(forward.scale(1.45)).add(side.scale(0.55))
                    : grip.add(forward.scale(1.15));
            double radius = firstPerson ? 0.62 : PufferfishUmbrellaModel.RADIUS * 0.92;
            spin(level, player, item, center, right, up, radius);
        }
        if (action != null) {
            int age = player.tickCount - action.startTick();
            trail(level, player, action, age, grip, forward, side, up, firstPerson);
        }
    }

    /// Selects material-matched wind particles with occasional brighter accents.
    private static ParticleOptions dust(PufferfishMaterial material, int index) {
        return switch (material) {
            case VOID -> index % 3 == 0 ? ParticleTypes.REVERSE_PORTAL : VOID_DUST;
            case RADIANT -> index % 3 == 0 ? ParticleTypes.END_ROD : GOLD;
            case AMETHYST -> AmethystResonance.AMETHYST_DUST;
            case SCULK -> index % 3 == 0 ? ParticleTypes.SCULK_SOUL : SCULK_DUST;
            case REDSTONE -> DustParticleOptions.REDSTONE;
            case HEAVY -> IRON;
            default -> WIND;
        };
    }

    /// Draws two revolving rim currents, soft breeze audio and a charge glint.
    private static void spin(ClientLevel level, Player player, PufferfishUmbrellaItem item,
                             Vec3 center, Vec3 right, Vec3 up, double radius) {
        int ticks = player.getTicksUsingItem();
        boolean heavy = item.style() == PufferfishUmbrellaStyle.TITAN;
        boolean submerged = heavy && player.isInWater();
        var material = item.variant.material();
        double turn = Math.toRadians((heavy ? 16 : 28) * ticks);
        for (int i = 0; i < 2; i++) {
            double angle = turn + i * Math.PI;
            var offset = right.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
            var point = center.add(offset.scale(radius));
            var type = submerged ? ParticleTypes.BUBBLE : dust(material, ticks + i);
            level.addParticle(type, point.x, point.y, point.z, offset.x * 0.018, offset.y * 0.018, offset.z * 0.018);
        }
        if (ticks % 14 == 6) {
            level.playLocalSound(player, SoundEvents.BREEZE_WHIRL, SoundSource.PLAYERS, 0.22F, heavy ? 0.65F : 1.3F);
        }
        if (ticks % 2 == 0 && ticks >= item.style().chargeTicks()) {
            var tip = center.add(player.getLookAngle().scale(0.24));
            level.addParticle(material == PufferfishMaterial.VOID ? ParticleTypes.REVERSE_PORTAL : ParticleTypes.END_ROD,
                    tip.x, tip.y, tip.z, 0, 0.012, 0);
        }
        if (material == PufferfishMaterial.RADIANT && ticks % 20 == 0) {
            ring(level, center, right, up, radius + 0.06, GOLD, 14, 0.02);
        }
    }

    /// Plays lightweight frame and air cues locally while vanilla supplies impact sounds.
    private static void swing(ClientLevel level, Player player, UmbrellaActionPayload cue, int age, int apex) {
        var move = cue.move();
        if (age == 1 && move != LIGHT_POKE) {
            switch (cue.style()) {
                case TITAN -> level.playLocalSound(player, SoundEvents.ARMOR_EQUIP_IRON.value(),
                        SoundSource.PLAYERS, 0.22F, move.finisher() ? 0.77F : 0.96F);
                case PHANTOM -> level.playLocalSound(player, SoundEvents.AMETHYST_CLUSTER_STEP,
                        SoundSource.PLAYERS, 0.24F, move == COMBO_2 ? 1.62F : 1.18F);
                case RANGER -> {}
            }
        }
        if (age != Math.max(1, apex - 1)) return;
        var sound = switch (cue.style()) {
            case RANGER -> move == COMBO_1 || move.finisher() ? SoundEvents.TRIDENT_THROW.value() : SoundEvents.PLAYER_ATTACK_SWEEP;
            case TITAN -> SoundEvents.PLAYER_ATTACK_SWEEP;
            case PHANTOM -> SoundEvents.WIND_CHARGE_THROW;
        };
        float pitch = switch (cue.style()) {
            case RANGER -> move.finisher() ? 1.18F : 1.47F;
            case TITAN -> move.finisher() || move == AIR_VAULT ? 0.66F : 0.83F;
            case PHANTOM -> move == COMBO_2 ? 1.72F : 1.44F;
        };
        level.playLocalSound(player, sound, SoundSource.PLAYERS, move == LIGHT_POKE ? 0.12F : 0.32F, pitch);
    }

    /// Emits restrained mid-ground particle choreography visible in both first and third person.
    private static void trail(ClientLevel level, Player player, PufferfishUmbrellaPose.Action action, int age,
                              Vec3 grip, Vec3 forward, Vec3 side, Vec3 up, boolean firstPerson) {
        var cue = action.cue();
        var move = cue.move();
        var material = ((PufferfishUmbrellaItem) action.item()).variant.material();
        boolean heavy = cue.style() == PufferfishUmbrellaStyle.TITAN;
        boolean phantom = cue.style() == PufferfishUmbrellaStyle.PHANTOM;
        int apex = Math.max(1, Math.round(UmbrellaMotionSample.apex(cue.style()) * action.durationTicks()));
        swing(level, player, cue, age, apex);
        if (move == WIND_READY) return;
        boolean openPoke = move == LIGHT_POKE && PufferfishUmbrellaState.of(player.getMainHandItem()).open();
        if (move == LIGHT_POKE) {
            if (openPoke && age == apex) {
                for (int i = 0; i < 2; i++) {
                    var point = grip.add(forward.scale(1.85 + 0.18 * i)).add(side.scale((i - 0.5) * 0.28));
                    level.addParticle(WIND, point.x, point.y, point.z, 0, 0.01, 0);
                }
            }
            return;
        }
        if (move == COMBO_1 && !cue.style().sweeps(move)) {
            if (age == apex) {
                for (int i = 0; i < 5; i++) {
                    var point = grip.add(forward.scale(1.75 + 0.175 * i)).add(up.scale(0.03 * i));
                    if (heavy) point = point.add(side.scale(i % 2 == 0 ? -0.12 : 0.12));
                    level.addParticle(dust(material, i), point.x, point.y, point.z,
                            forward.x * 0.03, forward.y * 0.03, forward.z * 0.03);
                }
            }
            return;
        }
        if (move.finisher()) {
            if (age == apex) {
                var center = grip.add(forward.scale(2.0));
                if (heavy) {
                    level.addParticle(ParticleTypes.SMALL_GUST, center.x, center.y, center.z, 0, 0, 0);
                    ring(level, center, side, up, 0.78, IRON, 14, 0.045);
                } else {
                    ring(level, center, side, up, 0.65, dust(material, 0), move == RIPOSTE ? 16 : 14, 0.035);
                    if (move == RIPOSTE || cue.empowered()) {
                        ring(level, center, side, up, 0.95, WIND, 16, 0.042);
                    }
                }
            }
            return;
        }
        if (move == AIR_VAULT && age == apex) {
            if (heavy) {
                var impact = player.position().add(forward.scale(1.8)).add(0, 0.35, 0);
                level.addParticle(ParticleTypes.SMALL_GUST, impact.x, impact.y, impact.z, 0, 0, 0);
            } else {
                ring(level, player.position().add(0, 0.15, 0), new Vec3(1, 0, 0), new Vec3(0, 0, 1),
                        0.72, ParticleTypes.CLOUD, 14, 0.04);
            }
        }
        int begin = Math.max(1, apex - 1);
        int end = apex + 2;
        if (age < begin || age >= end) return;
        if (move == OPEN_SWEEP) {
            double radius = 1.85;
            double lift = firstPerson ? 0.25 : 0.40;
            for (int k = 0; k < 3; k++) {
                double t = (age - begin + (k + 0.5) / 3.0) / (end - begin);
                double angle = Math.toRadians((0.5 - t) * 100.0) * (phantom ? -1 : 1);
                var point = grip.add(forward.scale(Math.cos(angle) * radius))
                        .add(side.scale(Math.sin(angle) * radius))
                        .add(up.scale(lift - 0.12 * Math.sin(Math.PI * t)));
                level.addParticle(dust(material, k), point.x, point.y, point.z, 0, 0.008, 0);
            }
            return;
        }
        if (move == AIR_VAULT && heavy) return;
        boolean diagonalSweep = cue.style().sweeps(move);
        if (diagonalSweep && age == apex) {
            var sweepPos = grip.add(forward.scale(2.15)).add(up.scale(-0.08));
            level.addParticle(ParticleTypes.SWEEP_ATTACK, sweepPos.x, sweepPos.y, sweepPos.z, 0, 0, 0);
        }
        int samples = cue.empowered() ? 4 : 3;
        double radius = firstPerson ? 1.95 : 2.15;
        boolean reverse = move == AIR_VAULT ? phantom : cue.style().reverseCut(move);
        boolean descending = heavy || phantom && move == COMBO_1;
        for (int k = 0; k < samples; k++) {
            double t = (age - begin + (k + 0.5) / samples) / (end - begin);
            double angle = Math.toRadians((0.5 - t) * 110.0) * (reverse ? -1 : 1);
            double height = (t - 0.5) * (move == AIR_VAULT ? 1.05 : 0.85) * (descending ? -1 : 1);
            var point = grip.add(forward.scale(Math.cos(angle) * radius))
                    .add(side.scale(Math.sin(angle) * radius))
                    .add(up.scale(height));
            level.addParticle(dust(material, age + k), point.x, point.y, point.z, 0, 0, 0);
        }
    }

    /// Samples an oriented ring with full 3D outward velocity so vertical blooms expand evenly.
    private static void ring(ClientLevel level, Vec3 center, Vec3 axis, Vec3 other, double radius,
                             ParticleOptions type, int count, double speed) {
        for (int i = 0; i < count; i++) {
            double angle = 2 * Math.PI * i / count;
            var offset = axis.scale(Math.cos(angle)).add(other.scale(Math.sin(angle)));
            var point = center.add(offset.scale(radius));
            level.addParticle(type, point.x, point.y, point.z,
                    offset.x * speed, offset.y * speed, offset.z * speed);
        }
    }
}
