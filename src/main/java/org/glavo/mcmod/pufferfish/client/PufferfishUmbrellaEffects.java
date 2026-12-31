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
import org.glavo.mcmod.pufferfish.PufferfishMaterial;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaItem;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaState;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle;
import org.glavo.mcmod.pufferfish.umbrella.UmbrellaActionPayload;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove.*;

/// Generates local, aim-relative trails once per game tick, independently of frame rate and camera view.
@NotNullByDefault
final class PufferfishUmbrellaEffects {
    /// A thin ivory wake for oil paper.
    private static final DustParticleOptions WIND = new DustParticleOptions(new Vector3f(0.77F, 0.91F, 0.95F), 0.53F);
    /// Cool iron filings on heavy swings.
    private static final DustParticleOptions IRON = new DustParticleOptions(new Vector3f(0.52F, 0.61F, 0.68F), 0.88F);
    /// Gold edge of a radiant canopy.
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(1, 0.73F, 0.17F), 0.68F);

    /// Client-side particle hooks only.
    private PufferfishUmbrellaEffects() {}

    /// A waist-high ring signals a newly available counter, without cancelling a running animation.
    static void wind(Player player) {
        if (player.level() instanceof ClientLevel level) {
            ring(level, player.position().add(0, 0.9, 0), new Vec3(1, 0, 0), new Vec3(0, 0.3, 1), 1, WIND, 18);
        }
    }

    /// Animates every nearby wielder using only the action cue and vanilla item use.
    static void tick(PlayerTickEvent.Post event) {
        var player = event.getEntity();
        if (!(player.level() instanceof ClientLevel level) || !player.isAlive() || player.isSpectator()) return;
        PufferfishUmbrellaPose.tick(player);
        @Nullable var action = PufferfishUmbrellaPose.action(player);
        var held = player.getUseItem();
        boolean spinning = PufferfishUmbrellaItem.isSpinning(player, held);
        if (action == null && !spinning) return;
        @Nullable var viewer = Minecraft.getInstance().player;
        if (viewer == null || viewer.distanceToSqr(player) > 48 * 48 || player.isInvisibleTo(viewer)) return;
        var forward = player.getLookAngle();
        var right = Vec3.directionFromRotation(0, player.getYRot() + 90);
        var up = right.cross(forward).normalize();
        var grip = player.getEyePosition().add(0, -0.32, 0);
        if (spinning && held.getItem() instanceof PufferfishUmbrellaItem item) {
            spin(level, player, item, grip.add(forward.scale(1.25)), right, up);
        }
        if (action != null) {
            int age = player.tickCount - action.startTick();
            int side = player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
            trail(level, player, action, age, grip, forward, right.scale(side), up);
        }
    }

    /// Chooses a primary wake and occasional brighter highlights for each material.
    private static ParticleOptions dust(PufferfishMaterial material, int index) {
        return switch (material) {
            case VOID -> index % 3 == 0 ? ParticleTypes.PORTAL : ParticleTypes.REVERSE_PORTAL;
            case RADIANT -> index % 3 == 0 ? ParticleTypes.END_ROD : GOLD;
            case AMETHYST -> org.glavo.mcmod.pufferfish.AmethystResonance.AMETHYST_DUST;
            case SCULK -> ParticleTypes.SCULK_SOUL;
            case REDSTONE -> DustParticleOptions.REDSTONE;
            case HEAVY -> IRON;
            default -> WIND;
        };
    }

    /// Draws two revolving tips, a low-frequency rustle and a bright point once charge is ready.
    private static void spin(ClientLevel level, Player player, PufferfishUmbrellaItem item, Vec3 center, Vec3 right, Vec3 up) {
        int ticks = player.getTicksUsingItem();
        boolean heavy = item.style() == PufferfishUmbrellaStyle.TITAN;
        boolean submerged = heavy && player.isInWater();
        var material = item.variant.material();
        double turn = Math.toRadians((heavy ? 20 : 36) * ticks);
        for (int i = 0; i < 2; i++) {
            double angle = turn + i * Math.PI;
            var offset = right.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
            var point = center.add(offset.scale(PufferfishUmbrellaModel.RADIUS + 0.05));
            var type = submerged ? ParticleTypes.BUBBLE : dust(material, ticks + i);
            level.addParticle(type, point.x, point.y, point.z, offset.x * 0.02, offset.y * 0.02, offset.z * 0.02);
        }
        if (ticks % 14 == 6) level.playLocalSound(player, SoundEvents.BREEZE_WHIRL, SoundSource.PLAYERS,
                0.22F, heavy ? 0.65F : 1.3F);
        if (ticks % 2 == 0 && ticks >= item.style().chargeTicks()) {
            var tip = center.add(player.getLookAngle().scale(0.28));
            level.addParticle(material == PufferfishMaterial.VOID ? ParticleTypes.REVERSE_PORTAL : ParticleTypes.END_ROD,
                    tip.x, tip.y, tip.z, 0, 0.012, 0);
        }
        if (material == PufferfishMaterial.RADIANT && ticks % 20 == 0) ring(level, center, right, up, PufferfishUmbrellaModel.RADIUS + 0.09, GOLD, 16);
    }

    /// Only the moving frame and air are audible on a predicted strike. Vanilla supplies hit sounds.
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

    /// The first-person ribbon replaces world-space trails in front of the wielder's own camera.
    private static void trail(ClientLevel level, Player player, PufferfishUmbrellaPose.Action action, int age,
                              Vec3 grip, Vec3 forward, Vec3 side, Vec3 up) {
        var cue = action.cue();
        var move = cue.move();
        var material = ((PufferfishUmbrellaItem) action.item()).variant.material();
        boolean heavy = cue.style() == PufferfishUmbrellaStyle.TITAN;
        boolean phantom = cue.style() == PufferfishUmbrellaStyle.PHANTOM;
        int apex = Math.max(1, Math.round(UmbrellaMotionSample.apex(cue.style()) * action.durationTicks()));
        swing(level, player, cue, age, apex);
        var client = Minecraft.getInstance();
        if (client.getCameraEntity() == player && client.options.getCameraType().isFirstPerson()) return;
        boolean slam = heavy && (move.finisher() || move == AIR_VAULT);
        if (age == apex) {
            if (move == AIR_VAULT && !heavy) {
                ring(level, player.position(), new Vec3(1, 0, 0), new Vec3(0, 0, 1), 0.73, ParticleTypes.CLOUD, 12);
            }
            if (move.finisher() && !heavy) {
                var center = grip.add(forward.scale(1.8));
                ring(level, center, side, up, 0.69, dust(material, 0), 10);
                if (cue.empowered()) ring(level, center, side, up, 0.99, WIND, 14);
            }
            if (slam) {
                var impact = player.position().add(forward.scale(1.7));
                level.addParticle(ParticleTypes.SMALL_GUST, impact.x, impact.y + 0.35, impact.z, 0, 0, 0);
            }
        }
        boolean raised = move == OPEN_SWEEP || move == LIGHT_POKE && PufferfishUmbrellaState.of(player.getMainHandItem()).open();
        int begin = Math.max(1, apex - 2);
        if (age < begin || age >= apex + 2) return;
        if (move == LIGHT_POKE && !raised) return;
        int samples = raised ? 3 : cue.empowered() ? 4 : 2;
        for (int k = 0; k < samples; k++) {
            double t = (age - begin + (double) k / samples) / (apex + 2 - begin);
            Vec3 offset;
            if (raised || move == COMBO_2 || phantom && move == COMBO_1 || move == AIR_VAULT && !heavy) {
                double sweep = raised ? (move == LIGHT_POKE ? 44 : 140) : heavy ? 150 : 120;
                boolean reverse = heavy || move == AIR_VAULT || phantom && move == COMBO_2;
                boolean descending = heavy || phantom && move == COMBO_1;
                double angle = Math.toRadians((0.5 - t) * sweep) * (reverse ? -1 : 1);
                double height = raised ? 0.50 - 0.32 * Math.sin(Math.PI * t)
                        : (t - 0.5) * (move == AIR_VAULT ? 1.7 : 1.15) * (descending ? -1 : 1);
                double radius = raised ? 1.85 : 2.25;
                offset = forward.scale(Math.cos(angle) * radius).add(side.scale(Math.sin(angle) * radius))
                        .add(up.scale(height));
            } else if (slam) {
                offset = forward.scale(0.8 + t * 1.5).add(up.scale(1.15 - 2.3 * t));
            } else if (heavy) {
                offset = forward.scale(0.8 + t * 1.6).add(side.scale(k == 0 ? -0.16 : 0.16));
            } else {
                double angle = Math.PI * t * (cue.empowered() || phantom ? 3 : 2);
                double radius = move.finisher() ? (cue.empowered() ? 0.54 : 0.35) * Math.sin(t * Math.PI) : 0;
                offset = forward.scale(0.75 + t * 2.5)
                        .add(side.scale(Math.cos(angle) * radius)).add(up.scale(Math.sin(angle) * radius + 0.3 * t));
            }
            var point = grip.add(offset);
            level.addParticle(dust(material, k), point.x, point.y, point.z, 0, 0, 0);
            if (move == RIPOSTE && !heavy) {
                var other = point.add(side.scale(-2 * offset.dot(side)));
                level.addParticle(WIND, other.x, other.y + 0.13, other.z, 0, 0, 0);
            }
        }
    }

    /// Samples an oriented ring in the supplied plane.
    private static void ring(ClientLevel level, Vec3 center, Vec3 axis, Vec3 other, double radius,
                             ParticleOptions type, int count) {
        for (int i = 0; i < count; i++) {
            double angle = 2 * Math.PI * i / count;
            var offset = axis.scale(Math.cos(angle)).add(other.scale(Math.sin(angle)));
            var point = center.add(offset.scale(radius));
            level.addParticle(type, point.x, point.y, point.z, offset.x * 0.025, 0.01, offset.z * 0.025);
        }
    }
}
