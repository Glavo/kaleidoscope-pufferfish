// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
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
    record Action(Item item, UmbrellaActionPayload cue, int startTick, int durationTicks) {}

    /// Linear transition weights and residual shaft rotation at the last rendered time.
    @NotNullByDefault
    private record Motion(float time, float open, float guard, float spin, @Nullable Action action,
                          UmbrellaMotionSample frame, @Nullable Transition transition) {}

    /// The last wrist position before a cut was interrupted or corrected.
    @NotNullByDefault
    private record Transition(float time, UmbrellaMotionSample from) {}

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

    /// Begins a local attack before the network round trip. The request carries no move or damage.
    public static UmbrellaSwingPayload predict(Player player, int input) {
        var item = (PufferfishUmbrellaItem) player.getMainHandItem().getItem();
        var prediction = PREDICTIONS.computeIfAbsent(player, ignored -> new UmbrellaPrediction());
        var cue = prediction.begin(player, item, input);
        ACTIONS.put(player, new Action(item, cue, player.tickCount, cue.move().duration(cue.style())));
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
        ACTIONS.put(player, new Action(item, cue, start, duration));
    }

    /// Stops an attack on a weapon change or use, even if a stack copy is still rendering.
    static @Nullable Action action(Player player) {
        @Nullable var action = ACTIONS.get(player);
        if (action != null && (player.tickCount - action.startTick >= action.durationTicks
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
        float rate = item.style() == PufferfishUmbrellaStyle.TITAN ? 20 : 36;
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
                UmbrellaMotionSample.ease(guard, 0, 1), spin);
        @Nullable Transition transition = prior == null || dt > 2 ? null : prior.transition;
        if (prior != null && dt <= 2 && !Objects.equals(prior.action, action) && prior.frame.swingProgress() > 0) {
            transition = new Transition(prior.time, prior.frame);
        }
        if (transition != null) {
            float weight = UmbrellaMotionSample.ease(now - transition.time, 0, 1.7F);
            if (weight < 1) frame = frame.blendFrom(transition.from, weight);
            else transition = null;
        }
        hands.put(arm, new Motion(now, fold, guard, spin, action, frame, transition));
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
            float sign = right ? -1 : 1;
            float reach = frame.reach();
            float guard = frame.guard();
            float aim = Mth.clamp(model.head.xRot, -1.25F, 1.25F);
            float rest = -0.94F + 0.1F * Mth.cos(player.walkAnimation.position(partial)) * player.walkAnimation.speed(partial);
            float open = frame.open();
            float base = Mth.lerp(open, rest, -1.84F - 0.25F * glide);
            float target = Mth.lerp(open, aim - Mth.HALF_PI, 0.35F * aim - 1.37F);
            float arc = frame.sweep();
            float turn = model.body.yRot;
            if (hand == InteractionHand.MAIN_HAND && (frame.swingProgress() > 0 || player.swingingArm == hand)) {
                // Rotate both shoulder pivots with the waist instead of pulling the sword arm out of its socket.
                turn = -sign * (0.39F * arc + 0.12F * frame.windup() - 0.24F * reach);
                model.body.yRot = turn;
                model.rightArm.x = -5 * Mth.cos(turn);
                model.rightArm.z = 5 * Mth.sin(turn);
                model.leftArm.x = -model.rightArm.x;
                model.leftArm.z = -model.rightArm.z;
            }
            arm.xRot = Mth.lerp(guard, Mth.lerp(reach, base, target) - 0.55F * frame.lift(),
                    aim * 0.72F - 1.52F);
            arm.yRot = Mth.lerp(guard, turn + sign * (0.10F + 0.12F * open + 0.06F * reach - 0.7F * arc),
                    sign * 0.19F);
            arm.zRot = sign * (0.23F * arc + 0.12F * guard);
            if (hand == InteractionHand.MAIN_HAND && player.getOffhandItem().isEmpty()) {
                var free = right ? model.leftArm : model.rightArm;
                float balance = Math.max(guard, Math.min(1, frame.strike() + frame.windup() + 0.52F * Math.abs(arc)));
                boolean heavy = frame.style() == PufferfishUmbrellaStyle.TITAN;
                free.xRot = Mth.lerp(balance, free.xRot, heavy ? -1.28F : -0.45F - 0.62F * arc + 0.31F * reach);
                free.yRot = Mth.lerp(balance, free.yRot, turn + sign * (heavy ? -0.52F : 0.48F));
                free.zRot = Mth.lerp(balance, free.zRot, sign * (heavy ? 0.18F : 0.76F + 0.36F * reach));
            }
        }
    }
}
