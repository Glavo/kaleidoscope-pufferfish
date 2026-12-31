// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.duel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.phys.Vec3;
import org.glavo.mcmod.pufferfish.PufferfishData;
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

        DuelHud.updateBossBars(level, match, red, blue);
        DuelHud.broadcastNearby(level, center, Component.translatable("message.pufferfish_please.duel_start",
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
                DuelHud.updateBossBars(level, match, red, blue);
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
            DuelHud.updateBossBars(level, match, red, blue);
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

        DuelSettlement.clearCombatDebuffs(red);
        DuelSettlement.clearCombatDebuffs(blue);

        long now = level.getGameTime();
        long rewardCooldown = PufferfishDuelConfig.value(PufferfishDuelConfig.REWARD_COOLDOWN_TICKS);

        if (!aborted && winner != null && loser != null) {
            var winnerStack = PufferfishData.copy(winner);
            var loserStack = PufferfishData.copy(loser);
            PufferfishDuelRecord.set(winnerStack, PufferfishDuelRecord.of(winnerStack).recordWin());
            PufferfishDuelRecord.set(loserStack, PufferfishDuelRecord.of(loserStack).recordLoss());
            PufferfishData.set(winner, winnerStack);
            PufferfishData.set(loser, loserStack);

            DuelSettlement.awardDuelXp(level, winner, loser, true, now);
            DuelSettlement.awardDuelXp(level, loser, winner, false, now);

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
                DuelSettlement.clearMembership(loser);
            }
            var winnerPrev = PufferfishDuels.state(winner);
            PufferfishDuels.setState(winner, new PufferfishDuelState(null, 0, null, 0, false, 0, 0,
                    Math.max(winnerPrev.nextRewardGameTime(), now + rewardCooldown), 0.0F));

            DuelHud.broadcastNearby(level, match.center, Component.translatable("message.pufferfish_please.duel_winner",
                    winner.getDisplayName(), loser.getDisplayName()));
        } else {
            if (!match.lethal) {
                if (red != null && red.isAlive()) red.setHealth(Math.max(1.0F, Math.min(red.getMaxHealth(), match.redStartHealth)));
                if (blue != null && blue.isAlive()) blue.setHealth(Math.max(1.0F, Math.min(blue.getMaxHealth(), match.blueStartHealth)));
            }
            DuelSettlement.clearMembership(red);
            DuelSettlement.clearMembership(blue);
            DuelHud.broadcastNearby(level, match.center, Component.translatable(aborted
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
            DuelSettlement.clearMembership(fish);
            return false;
        }
        finish(level, match, null, null, aborted);
        return true;
    }

    /// Restores saved pre-match health from entity duel state once a defeated fish finishes dizziness.
    static void completeStunRestore(Pufferfish fish, float restoreHealth) {
        DuelSettlement.completeStunRestore(fish, restoreHealth);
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
