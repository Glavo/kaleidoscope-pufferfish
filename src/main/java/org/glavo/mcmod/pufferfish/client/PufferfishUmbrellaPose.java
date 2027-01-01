// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.EnumMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaConfig;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaItem;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaState;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle;
import org.glavo.mcmod.pufferfish.umbrella.UmbrellaActionPayload;
import org.glavo.mcmod.pufferfish.umbrella.UmbrellaSwingPayload;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Per-player strike playback and per-hand canopy transitions shared by both camera views.
@NotNullByDefault
public final class PufferfishUmbrellaPose {
    /// Visual predictions are created only for a local player who actually clicks.
    private static final Map<Player, UmbrellaPrediction> PREDICTIONS = new WeakHashMap<>();
    /// Current attack, independent of vanilla's fixed swing duration.
    private static final Map<Player, Action> ACTIONS = new WeakHashMap<>();
    /// Hand transitions survive stack replacement during component synchronization.
    private static final Map<Player, Map<HumanoidArm, Motion>> HANDS = new WeakHashMap<>();
    /// The item layer receives a stack without its wielder.
    private static final Map<ItemStack, UmbrellaMotionSample> FRAMES = new WeakHashMap<>();

    /// Attack time is measured in the animated player's own ticks.
    @NotNullByDefault
    record Action(Item item, UmbrellaActionPayload cue, int startTick, int durationTicks,
                  @Nullable UmbrellaGrip entryGrip, float entrySpin, int nudgeTick) {
        /// Ends cleanly at the stroke duration without an extra stalled hold window.
        boolean finished(int tick) {
            return tick - startTick >= durationTicks;
        }

        /// Records an early uncharged poke without restarting the active retraction.
        Action withNudge(int tick) {
            return new Action(item, cue, startTick, durationTicks, entryGrip, entrySpin, tick);
        }
    }

    /// Smoothed canopy opening, guard blend, residual shaft spin and latest sampled frame.
    @NotNullByDefault
    private record Motion(float time, float open, float guard, float spin, @Nullable UmbrellaMotionSample lastFrame) {}

    /// Client-side animation hooks only.
    private PufferfishUmbrellaPose() {}

    /// Discards old animations on reload or disconnect.
    static void reset() {
        PREDICTIONS.clear();
        ACTIONS.clear();
        HANDS.clear();
        FRAMES.clear();
        PufferfishUmbrellaGlide.reset();
    }

    /// Resolves the entity in the current world without retaining stale network ids.
    static void receive(UmbrellaActionPayload cue) {
        @Nullable var level = Minecraft.getInstance().level;
        if (level != null && level.getEntity(cue.entityId()) instanceof Player player) play(player, cue);
    }

    /// Captures the live mid-retraction pose so a follow-up flows out without snapping back to idle.
    private static UmbrellaMotionSample captureEntry(Player player, Action prev) {
        @Nullable var hands = HANDS.get(player);
        @Nullable var motion = hands == null ? null : hands.get(player.getMainArm());
        if (motion != null && motion.lastFrame != null && Math.abs(player.tickCount - motion.time) <= 1.0F) {
            return motion.lastFrame;
        }
        float progress = Mth.clamp((float) (player.tickCount - prev.startTick) / prev.durationTicks, 0.0F, 1.0F);
        return UmbrellaMotionSample.frame(0.0F, prev.cue.style(), prev.cue.move(), progress,
                0.0F, 0.0F, prev.entryGrip, prev.entrySpin);
    }

    /// Whether {@code move} should continue seamlessly from an active retracting strike.
    private static boolean chainsFrom(@Nullable Action prev, PufferfishUmbrellaMove move) {
        return prev != null && (move == PufferfishUmbrellaMove.COMBO_2
                || move == PufferfishUmbrellaMove.COMBO_3 || move == PufferfishUmbrellaMove.RIPOSTE);
    }

    /// Whether an early poke should only nudge an active chain retraction instead of replacing it.
    private static boolean isChainRetracting(@Nullable Action prev) {
        return prev != null && (prev.cue.move() == PufferfishUmbrellaMove.COMBO_1
                || prev.cue.move() == PufferfishUmbrellaMove.COMBO_2);
    }

    /// Begins a local attack before the network round trip. The request carries no move or damage.
    public static UmbrellaSwingPayload predict(Player player, int input) {
        var item = (PufferfishUmbrellaItem) player.getMainHandItem().getItem();
        var prediction = PREDICTIONS.computeIfAbsent(player, ignored -> new UmbrellaPrediction());
        var cue = prediction.begin(player, item, input);
        @Nullable var prev = action(player);
        if (cue.move() == PufferfishUmbrellaMove.LIGHT_POKE && isChainRetracting(prev)) {
            ACTIONS.put(player, prev.withNudge(player.tickCount));
        } else if (chainsFrom(prev, cue.move())) {
            var entry = captureEntry(player, prev);
            ACTIONS.put(player, new Action(item, cue, player.tickCount, cue.move().duration(cue.style()),
                    entry.grip(), entry.spinAngleDeg() % 360F, Integer.MIN_VALUE));
        } else {
            ACTIONS.put(player, new Action(item, cue, player.tickCount, cue.move().duration(cue.style()),
                    null, 0F, Integer.MIN_VALUE));
        }
        return new UmbrellaSwingPayload(cue.dirBits());
    }

    /// Keep camera-independent history while a player changes weapons or lands between clicks.
    static void tick(Player player) {
        @Nullable var prediction = PREDICTIONS.get(player);
        if (prediction != null) prediction.tick(player);
    }

    /// Wind cues leave the current strike intact.
    public static void play(Player player, UmbrellaActionPayload cue) {
        @Nullable var prediction = PREDICTIONS.get(player);
        if (cue.move() == PufferfishUmbrellaMove.WIND_READY) {
            if (player.isLocalPlayer()) PREDICTIONS.computeIfAbsent(player, ignored -> new UmbrellaPrediction()).confirm(player, cue);
            PufferfishUmbrellaEffects.wind(player);
            return;
        }
        var item = player.getMainHandItem().getItem();
        if (!(item instanceof PufferfishUmbrellaItem umbrella) || umbrella.style() != cue.style()) return;
        int start = prediction == null ? player.tickCount : prediction.confirm(player, cue);
        int duration = cue.move().duration(cue.style());
        if (start < 0 || player.tickCount - start >= duration) return;
        @Nullable var prev = action(player);
        if (cue.move() == PufferfishUmbrellaMove.LIGHT_POKE && isChainRetracting(prev)) {
            if (prev.nudgeTick != start) ACTIONS.put(player, prev.withNudge(start));
            return;
        }
        if (prev != null && prev.startTick == start) {
            ACTIONS.put(player, new Action(item, cue, start, duration, prev.entryGrip, prev.entrySpin, prev.nudgeTick));
        } else if (chainsFrom(prev, cue.move())) {
            var entry = captureEntry(player, prev);
            ACTIONS.put(player, new Action(item, cue, start, duration,
                    entry.grip(), entry.spinAngleDeg() % 360F, Integer.MIN_VALUE));
        } else {
            ACTIONS.put(player, new Action(item, cue, start, duration, null, 0F, Integer.MIN_VALUE));
        }
    }

    /// Stops an attack on a weapon change or use, even if a stack copy is still rendering.
    static @Nullable Action action(Player player) {
        @Nullable var action = ACTIONS.get(player);
        if (action != null && (action.finished(player.tickCount)
                || !player.getMainHandItem().is(action.item)
                || player.isUsingItem() && player.getUsedItemHand() == InteractionHand.MAIN_HAND)) {
            ACTIONS.remove(player);
            return null;
        }
        return action;
    }

    /// Blends over four ticks and derives sustained spin from vanilla use time on both clients.
    static UmbrellaMotionSample sample(Player player, HumanoidArm arm, ItemStack stack, float partial, float swing) {
        var item = (PufferfishUmbrellaItem) stack.getItem();
        boolean main = arm == player.getMainArm();
        var hand = main ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        float now = player.tickCount + partial;
        var hands = HANDS.computeIfAbsent(player, ignored -> new EnumMap<>(HumanoidArm.class));
        @Nullable var prior = hands.get(arm);
        boolean open = PufferfishUmbrellaItem.isEffectivelyOpen(player, stack);
        boolean spinning = player.getUsedItemHand() == hand && PufferfishUmbrellaItem.isSpinning(player, player.getItemInHand(hand));
        float dt = prior == null || now < prior.time ? 4 : now - prior.time;
        float fold = Mth.approach(prior == null ? 0 : prior.open, open ? 1 : 0, dt * 0.25F);
        @Nullable var action = main ? action(player) : null;
        float guard = Mth.approach(prior == null ? 0 : prior.guard, spinning ? 1 : 0,
                dt * (action == null ? 0.25F : 0.48F));
        float rate = item.style() == PufferfishUmbrellaStyle.TITAN ? 16 : 28;
        float spin = spinning ? rate * (player.getTicksUsingItem() + partial
                - PufferfishUmbrellaConfig.value(PufferfishUmbrellaConfig.SPIN_HOLD_TICKS)) % 360
                : prior == null || guard == 0 ? 0 : Mth.rotLerp(1 - guard / prior.guard, prior.spin, 0);
        var move = open ? PufferfishUmbrellaMove.OPEN_SWEEP : PufferfishUmbrellaMove.COMBO_1;
        // Only an untracked swing (e.g. mining) may use vanilla's six-tick animation.
        float progress = main && !player.isUsingItem() && !open ? swing : 0;
        if (action != null) {
            move = action.cue.move();
            progress = Mth.clamp((now - action.startTick) / action.durationTicks, 0, 1);
        }
        var frame = UmbrellaMotionSample.frame(UmbrellaMotionSample.ease(fold, 0, 1), item.style(), move, progress,
                UmbrellaMotionSample.ease(guard, 0, 1), spin,
                action != null ? action.entryGrip : null,
                action != null ? action.entrySpin : 0F);
        if (action != null && action.nudgeTick != Integer.MIN_VALUE) {
            float nudgeAge = now - action.nudgeTick;
            if (nudgeAge >= 0 && nudgeAge < 3.0F) {
                frame = frame.withNudge(Mth.sin(Mth.PI * nudgeAge / 3.0F));
            }
        }
        hands.put(arm, new Motion(now, fold, guard, spin, frame));
        FRAMES.put(stack, frame);
        return frame;
    }

    /// Ground and inventory displays always use the persistent state without transient flashes.
    static UmbrellaMotionSample frame(ItemStack stack, boolean held) {
        @Nullable var cached = held ? FRAMES.get(stack) : null;
        if (cached != null) return cached;
        var style = ((PufferfishUmbrellaItem) stack.getItem()).style();
        return UmbrellaMotionSample.frame(PufferfishUmbrellaState.of(stack).open() ? 1 : 0,
                style, PufferfishUmbrellaMove.LIGHT_POKE, 0, 0, 0);
    }

    /// Shift the center of gravity into the leading foot without changing collision or camera orientation.
    public static void stance(Player player, PoseStack pose, float partial) {
        if (!player.onGround() || player.isPassenger() || player.isCrouching() || player.isSwimming()
                || player.isFallFlying() || player.isSleeping() || player.getAbilities().flying) return;
        @Nullable var attack = action(player);
        if (attack == null) return;
        var frame = sample(player, player.getMainArm(), player.getMainHandItem(), partial, 0);
        float side = player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        pose.mulPose(Axis.ZP.rotation(-side * 0.042F * frame.sweep()));
        pose.mulPose(Axis.XP.rotation(0.028F * frame.windup() - 0.068F * frame.reach()));
    }

    /// Animates the wielding arm, and uses a free off hand only for balance.
    public static void poseArm(HumanoidModel<?> model, Player player, float partial) {
        float glide = PufferfishUmbrellaGlide.suspend(model, player, partial);
        for (var hand : InteractionHand.values()) {
            var stack = player.getItemInHand(hand);
            if (!(stack.getItem() instanceof PufferfishUmbrellaItem)) continue;
            var side = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
            boolean right = side == HumanoidArm.RIGHT;
            var arm = right ? model.rightArm : model.leftArm;
            float swing = player.swingingArm == hand ? player.getAttackAnim(partial) : 0;
            var frame = sample(player, side, stack, partial, swing);
            float mirror = right ? 1 : -1;
            float reach = frame.reach();
            float guard = frame.guard();
            float aim = Mth.clamp(model.head.xRot, -1.25F, 1.25F);
            float gait = 0.14F * Mth.cos(player.walkAnimation.position(partial)) * player.walkAnimation.speed(partial);
            float arc = frame.sweep();
            float turn = frame.turn(mirror);
            if (hand == InteractionHand.MAIN_HAND && (frame.swingProgress() > 0 || player.swingingArm == hand)) {
                model.body.yRot = turn;
                model.rightArm.x = -5 * Mth.cos(turn);
                model.rightArm.z = 5 * Mth.sin(turn);
                model.leftArm.x = -model.rightArm.x;
                model.leftArm.z = -model.rightArm.z;
            }
            arm.xRot = frame.armPitch(aim, gait, glide);
            arm.yRot = frame.armYaw(mirror);
            arm.zRot = frame.armRoll(mirror);
            if (hand == InteractionHand.MAIN_HAND && player.getOffhandItem().isEmpty()) {
                var free = right ? model.leftArm : model.rightArm;
                float balance = Math.max(guard, Math.min(1, frame.strike() + 0.45F * frame.windup() + 0.32F * Math.abs(arc)));
                boolean heavy = frame.style() == PufferfishUmbrellaStyle.TITAN;
                float pitch = switch (frame.style()) {
                    case RANGER -> 0.55F * reach + 0.20F * Math.abs(arc) - 0.35F * guard;
                    case PHANTOM -> 0.45F * reach + 0.25F * Math.abs(arc) + 0.18F * frame.lift() - 0.35F * guard;
                    case TITAN -> arm.xRot + 0.10F;
                };
                free.xRot = Mth.lerp(balance, free.xRot, pitch);
                free.yRot = Mth.lerp(balance, free.yRot, heavy ? arm.yRot + mirror * 0.72F : turn - mirror * 0.28F);
                free.zRot = Mth.lerp(balance, free.zRot, -mirror * (heavy ? 0.12F : 0.38F + 0.28F * reach));
            }
        }
    }
}
