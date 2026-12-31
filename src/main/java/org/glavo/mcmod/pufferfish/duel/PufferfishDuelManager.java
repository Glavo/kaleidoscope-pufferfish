// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.duel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.phys.Vec3;
import org.glavo.mcmod.pufferfish.PufferfishCultivation;
import org.glavo.mcmod.pufferfish.PufferfishData;
import org.glavo.mcmod.pufferfish.PufferfishDurability;
import org.glavo.mcmod.pufferfish.PufferfishEffects;
import org.glavo.mcmod.pufferfish.PufferfishLevel;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.entity.MaterialPufferfish;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGenes;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeather;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Per-level referee state machine governing countdowns, sumo boundaries, boss bars, outcomes and recovery.
@NotNullByDefault
public final class PufferfishDuelManager {
    /// Countdown ticks before combat opens (3 seconds).
    public static final int COUNTDOWN_TICKS = 60;
    /// Dizzy knockout recovery duration in ticks for defeated non-lethal fighters (3 seconds).
    public static final int STUN_TICKS = 60;
    /// Consecutive out-of-ring or out-of-water ticks required to lose a sumo bout.
    public static final int SUMO_OUT_TICKS = 10;
    /// Maximum combat drift distance from arena center before forfeiting.
    private static final double COMBAT_FORFEIT_RADIUS_SQ = 400.0;

    /// Active matches keyed per ServerLevel and match UUID.
    private static final Map<ServerLevel, Map<UUID, DuelMatch>> MATCHES = new WeakHashMap<>();
    /// Optional bell notification listener invoked when a bound match finishes or aborts.
    @Nullable
    private static MatchOutcomeListener outcomeListener;

    /// Removes active matches and clears boss bars when a server level unloads.
    public static void clearLevel(ServerLevel level) {
        @Nullable var map = MATCHES.remove(level);
        if (map == null) return;
        for (var match : map.values()) {
            match.redBar.removeAllPlayers();
            match.blueBar.removeAllPlayers();
        }
    }

    /// Removes all active matches and detaches all spectator boss bars on server shutdown.
    public static void clearAll() {
        for (var map : MATCHES.values()) {
            for (var match : map.values()) {
                match.redBar.removeAllPlayers();
                match.blueBar.removeAllPlayers();
            }
        }
        MATCHES.clear();
    }

    /// Static referee coordinator.
    private PufferfishDuelManager() {}

    /// Registers the bell callback receiving match results without creating package cycles.
    public static void setOutcomeListener(@Nullable MatchOutcomeListener listener) {
        outcomeListener = listener;
    }

    /// Returns the active match for the given ID in the level, or null if absent.
    @Nullable
    static DuelMatch match(ServerLevel level, @Nullable UUID matchId) {
        if (matchId == null) return null;
        @Nullable var map = MATCHES.get(level);
        return map == null ? null : map.get(matchId);
    }

    /// Starts a duel match between two distinct adult pufferfish and opens spectator boss bars.
    @Nullable
    static DuelMatch start(ServerLevel level, Pufferfish red, Pufferfish blue,
                           PufferfishDuelMode mode, boolean lethal, @Nullable BlockPos bellPos) {
        if (!PufferfishDuelConfig.value(PufferfishDuelConfig.ENABLED)) return null;
        if (red == blue || !red.isAlive() || !blue.isAlive()) return null;
        if (PufferfishDuels.isDueling(red) || PufferfishDuels.isDueling(blue)) return null;

        var id = UUID.randomUUID();
        var center = red.position().add(blue.position()).scale(0.5);
        double sumoRadius = PufferfishDuelConfig.value(PufferfishDuelConfig.SUMO_RADIUS);
        var redBar = new ServerBossEvent(
                Component.translatable("bossbar.pufferfish_please.duel_red", red.getDisplayName()),
                BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
        var blueBar = new ServerBossEvent(
                Component.translatable("bossbar.pufferfish_please.duel_blue", blue.getDisplayName()),
                BossEvent.BossBarColor.BLUE, BossEvent.BossBarOverlay.PROGRESS);
        var match = new DuelMatch(id, red.getUUID(), blue.getUUID(), mode, lethal, center, sumoRadius,
                red.getHealth(), blue.getHealth(), COUNTDOWN_TICKS, bellPos == null ? null : bellPos.immutable(),
                redBar, blueBar);

        MATCHES.computeIfAbsent(level, ignored -> new HashMap<>()).put(id, match);
        var redPrev = PufferfishDuels.state(red);
        var bluePrev = PufferfishDuels.state(blue);
        PufferfishDuels.setState(red, new PufferfishDuelState(id, PufferfishDuelState.CORNER_RED, blue.getUUID(),
                mode.ordinal(), lethal, COUNTDOWN_TICKS, 0, redPrev.nextRewardGameTime(), 0.0F));
        PufferfishDuels.setState(blue, new PufferfishDuelState(id, PufferfishDuelState.CORNER_BLUE, red.getUUID(),
                mode.ordinal(), lethal, COUNTDOWN_TICKS, 0, bluePrev.nextRewardGameTime(), 0.0F));
        if (red.isLeashed()) red.dropLeash(true, true);
        if (blue.isLeashed()) blue.dropLeash(true, true);

        updateBossBars(level, match, red, blue);
        broadcastNearby(level, center, Component.translatable("message.pufferfish_please.duel_start",
                red.getDisplayName(), blue.getDisplayName(), mode.displayName()));
        level.playSound(null, BlockPos.containing(center), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 1.0F, 1.0F);
        return match;
    }

    /// Advances all active duels in the supplied ServerLevel.
    static void tickLevel(ServerLevel level) {
        @Nullable var map = MATCHES.get(level);
        if (map == null || map.isEmpty()) return;
        int maxTicks = PufferfishDuelConfig.value(PufferfishDuelConfig.MAX_MATCH_TICKS);
        var finished = new ArrayList<UUID>();

        for (var match : new ArrayList<>(map.values())) {
            @Nullable var red = level.getEntity(match.redId) instanceof Pufferfish r ? r : null;
            @Nullable var blue = level.getEntity(match.blueId) instanceof Pufferfish b ? b : null;

            if (red == null || blue == null || !red.isAlive() || !blue.isAlive()) {
                if (match.lethal && (red != null && red.isAlive() || blue != null && blue.isAlive())) {
                    @Nullable var survivor = red != null && red.isAlive() ? red : blue;
                    finish(level, match, survivor, survivor == red ? blue : red, false);
                } else {
                    finish(level, match, null, null, true);
                }
                finished.add(match.id);
                continue;
            }

            if (match.countdownTicks > 0) {
                match.countdownTicks--;
                holdCountdownPositions(level, match, red, blue);
                syncMemberStates(match, red, blue);
                if (match.countdownTicks == 40 || match.countdownTicks == 20) {
                    level.playSound(null, BlockPos.containing(match.center),
                            SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.BLOCKS, 0.9F, 1.2F);
                } else if (match.countdownTicks == 0) {
                    level.playSound(null, BlockPos.containing(match.center),
                            SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 1.2F, 1.25F);
                }
                updateBossBars(level, match, red, blue);
                continue;
            }

            match.elapsedTicks++;
            if (match.elapsedTicks >= maxTicks) {
                finish(level, match, null, null, false);
                finished.add(match.id);
                continue;
            }

            if (match.mode == PufferfishDuelMode.SUMO) {
                if (match.elapsedTicks % 5 == 0) emitSumoRing(level, match.center, match.sumoRadius);
                boolean redOut = isOutsideSumo(red, match.center, match.sumoRadius);
                boolean blueOut = isOutsideSumo(blue, match.center, match.sumoRadius);
                match.redOutTicks = redOut ? match.redOutTicks + 1 : 0;
                match.blueOutTicks = blueOut ? match.blueOutTicks + 1 : 0;
                if (match.redOutTicks >= SUMO_OUT_TICKS && match.blueOutTicks >= SUMO_OUT_TICKS) {
                    finish(level, match, null, null, false);
                    finished.add(match.id);
                    continue;
                } else if (match.redOutTicks >= SUMO_OUT_TICKS) {
                    finish(level, match, blue, red, false);
                    finished.add(match.id);
                    continue;
                } else if (match.blueOutTicks >= SUMO_OUT_TICKS) {
                    finish(level, match, red, blue, false);
                    finished.add(match.id);
                    continue;
                }
            } else {
                boolean redFar = red.distanceToSqr(match.center) > COMBAT_FORFEIT_RADIUS_SQ;
                boolean blueFar = blue.distanceToSqr(match.center) > COMBAT_FORFEIT_RADIUS_SQ;
                if (redFar && blueFar) {
                    finish(level, match, null, null, true);
                    finished.add(match.id);
                    continue;
                } else if (redFar) {
                    finish(level, match, blue, red, false);
                    finished.add(match.id);
                    continue;
                } else if (blueFar) {
                    finish(level, match, red, blue, false);
                    finished.add(match.id);
                    continue;
                }
            }
            updateBossBars(level, match, red, blue);
        }

        for (var id : finished) {
            map.remove(id);
        }
    }

    /// Concludes a match, clears debuffs, updates records, awards cooldown-gated XP and notifies any bell.
    static void finish(ServerLevel level, DuelMatch match,
                       @Nullable Pufferfish winner, @Nullable Pufferfish loser, boolean aborted) {
        if (match.finished) return;
        match.finished = true;
        match.redBar.removeAllPlayers();
        match.blueBar.removeAllPlayers();
        @Nullable var map = MATCHES.get(level);
        if (map != null) map.remove(match.id);

        @Nullable var red = level.getEntity(match.redId) instanceof Pufferfish r ? r : null;
        @Nullable var blue = level.getEntity(match.blueId) instanceof Pufferfish b ? b : null;

        clearCombatDebuffs(red);
        clearCombatDebuffs(blue);

        long now = level.getGameTime();
        long rewardCooldown = PufferfishDuelConfig.value(PufferfishDuelConfig.REWARD_COOLDOWN_TICKS);

        if (!aborted && winner != null && loser != null) {
            var winnerStack = PufferfishData.copy(winner);
            var loserStack = PufferfishData.copy(loser);
            PufferfishDuelRecord.set(winnerStack, PufferfishDuelRecord.of(winnerStack).recordWin());
            PufferfishDuelRecord.set(loserStack, PufferfishDuelRecord.of(loserStack).recordLoss());
            PufferfishData.set(winner, winnerStack);
            PufferfishData.set(loser, loserStack);

            awardDuelXp(level, winner, loser, true, now, rewardCooldown);
            awardDuelXp(level, loser, winner, false, now, rewardCooldown);

            winner.setPuffState(2);
            level.sendParticles(ParticleTypes.FIREWORK, winner.getX(), winner.getY() + winner.getBbHeight(), winner.getZ(),
                    16, 0.35, 0.25, 0.35, 0.08);
            level.playSound(null, winner.blockPosition(), SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.NEUTRAL, 0.8F, 1.1F);

            if (!match.lethal) {
                float winnerRestore = winner == red ? match.redStartHealth : match.blueStartHealth;
                float loserRestore = loser == red ? match.redStartHealth : match.blueStartHealth;
                winner.setHealth(Math.max(1.0F, Math.min(winner.getMaxHealth(), winnerRestore)));
                loser.setPuffState(0);
                level.sendParticles(ParticleTypes.CRIT, loser.getX(), loser.getY() + loser.getBbHeight() + 0.15, loser.getZ(),
                        10, 0.25, 0.15, 0.25, 0.04);
                var loserPrev = PufferfishDuels.state(loser);
                PufferfishDuels.setState(loser, new PufferfishDuelState(null, 0, null, 0, false, 0, STUN_TICKS,
                        Math.max(loserPrev.nextRewardGameTime(), now + rewardCooldown), loserRestore));
            } else {
                clearMembership(loser);
            }
            var winnerPrev = PufferfishDuels.state(winner);
            PufferfishDuels.setState(winner, new PufferfishDuelState(null, 0, null, 0, false, 0, 0,
                    Math.max(winnerPrev.nextRewardGameTime(), now + rewardCooldown), 0.0F));

            broadcastNearby(level, match.center, Component.translatable("message.pufferfish_please.duel_winner",
                    winner.getDisplayName(), loser.getDisplayName()));
        } else {
            if (!match.lethal) {
                if (red != null && red.isAlive()) red.setHealth(Math.max(1.0F, Math.min(red.getMaxHealth(), match.redStartHealth)));
                if (blue != null && blue.isAlive()) blue.setHealth(Math.max(1.0F, Math.min(blue.getMaxHealth(), match.blueStartHealth)));
            }
            clearMembership(red);
            clearMembership(blue);
            broadcastNearby(level, match.center, Component.translatable(aborted
                    ? "message.pufferfish_please.duel_aborted"
                    : "message.pufferfish_please.duel_draw"));
        }

        if (match.bellPos != null && outcomeListener != null) {
            int winnerCorner = winner == null ? 0 : (winner.getUUID().equals(match.redId)
                    ? PufferfishDuelState.CORNER_RED : PufferfishDuelState.CORNER_BLUE);
            outcomeListener.onFinished(level, match.bellPos, winnerCorner, aborted || winner == null);
        }
    }

    /// Aborts the match containing the given fish, restoring pre-match health and notifying bells.
    static boolean stop(ServerLevel level, Pufferfish fish, boolean aborted) {
        var state = PufferfishDuels.state(fish);
        @Nullable var match = match(level, state.matchId());
        if (match == null) {
            clearMembership(fish);
            return false;
        }
        finish(level, match, null, null, aborted);
        return true;
    }

    /// Restores saved pre-match health from entity duel state once a defeated fish finishes dizziness.
    static void completeStunRestore(Pufferfish fish, float restoreHealth) {
        if (restoreHealth > 0.0F && fish.isAlive()) {
            fish.setHealth(Math.max(1.0F, Math.min(fish.getMaxHealth(), restoreHealth)));
        }
    }

    /// Removes harmful lingering status effects so non-lethal losers cannot die to poison ticks after stopping.
    private static void clearCombatDebuffs(@Nullable Pufferfish fish) {
        if (fish == null) return;
        fish.removeEffect(MobEffects.POISON);
        fish.removeEffect(PufferfishEffects.LETHAL_TOXIN);
        fish.removeEffect(MobEffects.WITHER);
        fish.removeEffect(MobEffects.DARKNESS);
        fish.setTarget(null);
    }

    /// Clears transient duel membership while preserving the anti-farming reward cooldown timestamp.
    private static void clearMembership(@Nullable Pufferfish fish) {
        if (fish == null) return;
        var prev = PufferfishDuels.state(fish);
        PufferfishDuels.setState(fish, new PufferfishDuelState(null, 0, null, 0, false, 0, 0, prev.nextRewardGameTime(), 0.0F));
    }

    /// Keeps both fighters facing each other roughly four blocks apart during the pre-match countdown.
    private static void holdCountdownPositions(ServerLevel level, DuelMatch match, Pufferfish red, Pufferfish blue) {
        red.getNavigation().stop();
        blue.getNavigation().stop();
        red.setDeltaMovement(Vec3.ZERO);
        blue.setDeltaMovement(Vec3.ZERO);
        red.setPuffState(match.countdownTicks % 20 < 10 ? 1 : 2);
        blue.setPuffState(match.countdownTicks % 20 < 10 ? 2 : 1);
        var redTarget = match.center.add(-2.0, 0.0, 0.0);
        var blueTarget = match.center.add(2.0, 0.0, 0.0);
        red.lerpTo(redTarget.x, red.getY(), redTarget.z, 0.0F, 0.0F, 2);
        blue.lerpTo(blueTarget.x, blue.getY(), blueTarget.z, 180.0F, 0.0F, 2);
        red.getLookControl().setLookAt(blue, 90.0F, 90.0F);
        blue.getLookControl().setLookAt(red, 90.0F, 90.0F);
    }

    /// Updates synchronized countdown ticks on both participating pufferfish.
    private static void syncMemberStates(DuelMatch match, Pufferfish red, Pufferfish blue) {
        var rp = PufferfishDuels.state(red);
        var bp = PufferfishDuels.state(blue);
        PufferfishDuels.setState(red, new PufferfishDuelState(match.id, PufferfishDuelState.CORNER_RED, blue.getUUID(),
                match.mode.ordinal(), match.lethal, match.countdownTicks, 0, rp.nextRewardGameTime(), 0.0F));
        PufferfishDuels.setState(blue, new PufferfishDuelState(match.id, PufferfishDuelState.CORNER_BLUE, red.getUUID(),
                match.mode.ordinal(), match.lethal, match.countdownTicks, 0, bp.nextRewardGameTime(), 0.0F));
    }

    /// Checks whether a fighter stepped outside the sumo ring cylinder or left the water.
    private static boolean isOutsideSumo(Pufferfish fish, Vec3 center, double radius) {
        double dx = fish.getX() - center.x;
        double dz = fish.getZ() - center.z;
        return dx * dx + dz * dz > radius * radius || !fish.isInWaterOrBubble();
    }

    /// Renders a golden bubble/end-rod ring marking the sumo arena perimeter.
    private static void emitSumoRing(ServerLevel level, Vec3 center, double radius) {
        int points = 24;
        for (int i = 0; i < points; i++) {
            double angle = (Math.PI * 2.0 * i) / points;
            double x = center.x + Math.cos(angle) * radius;
            double z = center.z + Math.sin(angle) * radius;
            level.sendParticles(i % 2 == 0 ? ParticleTypes.BUBBLE_POP : ParticleTypes.END_ROD,
                    x, center.y + 0.35, z, 1, 0.04, 0.08, 0.04, 0.01);
        }
    }

    /// Awards cooldown-gated cultivation XP scaled by opponent strength, plump genes and active weather.
    private static void awardDuelXp(ServerLevel level, Pufferfish recipient, Pufferfish opponent,
                                    boolean won, long now, long rewardCooldown) {
        var state = PufferfishDuels.state(recipient);
        if (now < state.nextRewardGameTime()) return;
        var stack = PufferfishData.copy(recipient);
        var oppStack = PufferfishData.stored(opponent);
        double powerFactor = opponentPowerFactor(opponent, oppStack);
        int base = won
                ? (int) Math.round(Math.min(80.0, Math.max(18.0, 22.0 * powerFactor)))
                : (int) Math.round(Math.min(20.0, Math.max(6.0, 7.0 * powerFactor)));
        double mult = PufferfishGeneEffects.cultivationMultiplier(stack) * PufferfishWeather.cultivationMultiplier(level);
        int awarded = (int) Math.max(1L, Math.round(base * mult));
        @Nullable var cultivation = stack.get(PufferfishPlease.CULTIVATION.get());
        if (cultivation != null) {
            stack.set(PufferfishPlease.CULTIVATION.get(), cultivation.addExperience(awarded));
            PufferfishData.set(recipient, stack);
        } else if (won && recipient.getRandom().nextDouble() < 0.25) {
            PufferfishDurability.activate(stack);
            stack.set(PufferfishPlease.CULTIVATION.get(),
                    new PufferfishCultivation(PufferfishLevel.LEVEL_1, recipient.getRandom().nextDouble(), 0, 0));
            PufferfishData.set(recipient, stack);
        }
    }

    /// Computes relative strength factor from opponent material, rank and body gene.
    private static double opponentPowerFactor(Pufferfish opponent, net.minecraft.world.item.ItemStack oppStack) {
        double material = 1.0;
        if (opponent instanceof MaterialPufferfish mat) {
            material = switch (mat.kind()) {
                case HEAVY, RADIANT, NETHERITE, VOID -> 2.4;
                case SCULK, DIAMOND -> 1.9;
                case AMETHYST, STURDY -> 1.5;
                case IRON, REDSTONE -> 1.25;
                default -> 1.1;
            };
        }
        @Nullable var cult = oppStack.get(PufferfishPlease.CULTIVATION.get());
        double rank = cult == null ? 1.0 : 1.0 + cult.level().number() * 0.1;
        double body = PufferfishGenes.body(oppStack).scale();
        return Math.max(0.8, Math.min(3.5, material * rank * Math.max(0.8, body)));
    }

    /// Updates health/ring progress bars and manages spectator visibility within configured radius.
    private static void updateBossBars(ServerLevel level, DuelMatch match, Pufferfish red, Pufferfish blue) {
        double radius = PufferfishDuelConfig.value(PufferfishDuelConfig.SPECTATOR_BOSS_BAR_RADIUS);
        double radiusSq = radius * radius;
        float redProgress = match.mode == PufferfishDuelMode.SUMO
                ? (float) Math.max(0.0, 1.0 - Math.hypot(red.getX() - match.center.x, red.getZ() - match.center.z) / match.sumoRadius)
                : Math.max(0.0F, Math.min(1.0F, red.getHealth() / Math.max(1.0F, red.getMaxHealth())));
        float blueProgress = match.mode == PufferfishDuelMode.SUMO
                ? (float) Math.max(0.0, 1.0 - Math.hypot(blue.getX() - match.center.x, blue.getZ() - match.center.z) / match.sumoRadius)
                : Math.max(0.0F, Math.min(1.0F, blue.getHealth() / Math.max(1.0F, blue.getMaxHealth())));
        match.redBar.setProgress(redProgress);
        match.blueBar.setProgress(blueProgress);

        Set<ServerPlayer> desired = new HashSet<>();
        for (var player : level.players()) {
            if (player.distanceToSqr(match.center) <= radiusSq) desired.add(player);
        }
        for (var viewer : new ArrayList<>(match.redBar.getPlayers())) {
            if (!desired.contains(viewer)) {
                match.redBar.removePlayer(viewer);
                match.blueBar.removePlayer(viewer);
            }
        }
        for (var viewer : desired) {
            if (!match.redBar.getPlayers().contains(viewer)) {
                match.redBar.addPlayer(viewer);
                match.blueBar.addPlayer(viewer);
            }
        }
    }

    /// Sends a concise duel announcement to all players within spectator range.
    private static void broadcastNearby(ServerLevel level, Vec3 center, Component message) {
        double radius = PufferfishDuelConfig.value(PufferfishDuelConfig.SPECTATOR_BOSS_BAR_RADIUS);
        double radiusSq = radius * radius;
        for (var player : level.players()) {
            if (player.distanceToSqr(center) <= radiusSq) {
                player.displayClientMessage(message.copy().withStyle(ChatFormatting.GOLD), true);
            }
        }
    }

    /// Callback invoked when a match ends so arena bells can release wagers and update comparator signals.
    @FunctionalInterface
    public interface MatchOutcomeListener {
        /// Handles match termination for a bound duel bell position.
        void onFinished(ServerLevel level, BlockPos bellPos, int winnerCorner, boolean drawOrAborted);
    }

    /// Mutable runtime record for one ongoing duel match.
    static final class DuelMatch {
        /// Unique match identifier.
        final UUID id;
        /// Red corner fighter UUID.
        final UUID redId;
        /// Blue corner fighter UUID.
        final UUID blueId;
        /// Active duel ruleset.
        final PufferfishDuelMode mode;
        /// Whether lethal damage is allowed.
        final boolean lethal;
        /// Arena center point.
        final Vec3 center;
        /// Sumo ring radius in blocks.
        final double sumoRadius;
        /// Pre-match health snapshot for red corner.
        final float redStartHealth;
        /// Pre-match health snapshot for blue corner.
        final float blueStartHealth;
        /// Optional arena bell owning this match.
        @Nullable final BlockPos bellPos;
        /// Boss bar tracking the red fighter.
        final ServerBossEvent redBar;
        /// Boss bar tracking the blue fighter.
        final ServerBossEvent blueBar;
        /// Remaining countdown ticks before live combat begins.
        int countdownTicks;
        /// Active combat ticks elapsed since countdown ended.
        int elapsedTicks;
        /// Consecutive ticks red spent outside the sumo boundary.
        int redOutTicks;
        /// Consecutive ticks blue spent outside the sumo boundary.
        int blueOutTicks;
        /// Guards against double settlement.
        boolean finished;

        /// Creates a new duel match instance.
        DuelMatch(UUID id, UUID redId, UUID blueId, PufferfishDuelMode mode, boolean lethal,
                  Vec3 center, double sumoRadius, float redStartHealth, float blueStartHealth,
                  int countdownTicks, @Nullable BlockPos bellPos, ServerBossEvent redBar, ServerBossEvent blueBar) {
            this.id = id;
            this.redId = redId;
            this.blueId = blueId;
            this.mode = mode;
            this.lethal = lethal;
            this.center = center;
            this.sumoRadius = sumoRadius;
            this.redStartHealth = redStartHealth;
            this.blueStartHealth = blueStartHealth;
            this.countdownTicks = countdownTicks;
            this.bellPos = bellPos;
            this.redBar = redBar;
            this.blueBar = blueBar;
        }
    }
}
