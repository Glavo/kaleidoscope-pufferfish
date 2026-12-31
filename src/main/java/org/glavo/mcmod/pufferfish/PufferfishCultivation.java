// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;

/// Post-awakening state. Total experience is a lifetime statistic, independent of unspent progress.
public record PufferfishCultivation(PufferfishLevel level, double talent, long experience, long totalExperience) {
    private static final long EXPERIENCE_PER_STAR = 10_000_000;

    private static final Codec<PufferfishLevel> AWAKENED_LEVEL_CODEC = PufferfishLevel.CODEC.validate(level ->
            level == PufferfishLevel.LEVEL_0 ? DataResult.error(() -> "Level zero has no cultivation data") : DataResult.success(level));
    private static final Codec<Double> TALENT_CODEC = Codec.DOUBLE.validate(talent ->
            Double.isFinite(talent) && talent >= 0 && talent <= 1
                    ? DataResult.success(talent) : DataResult.error(() -> "Talent must be finite and between zero and one"));
    private static final Codec<Long> EXPERIENCE_CODEC = Codec.LONG.validate(experience -> experience >= 0
            ? DataResult.success(experience) : DataResult.error(() -> "Experience must not be negative"));
    public static final Codec<PufferfishCultivation> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            AWAKENED_LEVEL_CODEC.fieldOf("level").forGetter(PufferfishCultivation::level),
            TALENT_CODEC.fieldOf("talent").forGetter(PufferfishCultivation::talent),
            EXPERIENCE_CODEC.fieldOf("experience").forGetter(PufferfishCultivation::experience),
            EXPERIENCE_CODEC.fieldOf("total_experience").forGetter(PufferfishCultivation::totalExperience)
    ).apply(instance, PufferfishCultivation::new));
    public static final StreamCodec<ByteBuf, PufferfishCultivation> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.fromCodec(AWAKENED_LEVEL_CODEC), PufferfishCultivation::level,
            ByteBufCodecs.DOUBLE, PufferfishCultivation::talent,
            ByteBufCodecs.VAR_LONG, PufferfishCultivation::experience,
            ByteBufCodecs.VAR_LONG, PufferfishCultivation::totalExperience,
            PufferfishCultivation::new);

    public PufferfishCultivation {
        if (level == null || level == PufferfishLevel.LEVEL_0) throw new IllegalArgumentException("Cultivation requires an awakened level");
        if (!Double.isFinite(talent) || talent < 0 || talent > 1) throw new IllegalArgumentException("Talent must be finite and between zero and one");
        if (experience < 0) throw new IllegalArgumentException("Experience must not be negative");
        if (totalExperience < 0) throw new IllegalArgumentException("Total experience must not be negative");
    }

    /// The next breakthrough's unspent experience cost; zero at the highest level.
    public long requiredExperience() {
        return requiredExperience(level);
    }

    private long requiredExperience(PufferfishLevel rank) {
        return (long) Math.ceil(rank.baseExperienceRequired() * Math.pow(2, 1 - 2 * talent));
    }

    /// Returns a quarter of the current XP and the talent-adjusted cost of reaching this rank, rounded down.
    public long downgradeRefund() {
        long threshold = requiredExperience(PufferfishLevel.values()[level.number() - 1]);
        return experience / 4 + threshold / 4 + (experience % 4 + threshold % 4) / 4;
    }

    /// Checks only experience readiness, not breakthrough conditions; the highest level returns false.
    public boolean isExperienceComplete() {
        long required = requiredExperience();
        return required > 0 && experience >= required;
    }

    /// Positive awards advance unrestricted ranks, preserving talent, surplus XP and lifetime totals.
    public PufferfishCultivation addExperience(int amount) {
        if (amount <= 0) return this;
        return new PufferfishCultivation(level, talent,
                experience + Math.min((long) amount, Long.MAX_VALUE - experience),
                totalExperience + Math.min((long) amount, Long.MAX_VALUE - totalExperience)).advanceAutomatically();
    }

    private PufferfishCultivation advanceAutomatically() {
        var result = this;
        while (result.isExperienceComplete()) {
            var next = result.level().automaticSuccessor();
            if (next == null) break;
            result = new PufferfishCultivation(next, talent, result.experience() - result.requiredExperience(), result.totalExperience());
        }
        return result;
    }

    /// Applies the conduit requirement without awarding experience or repeating a completed breakthrough.
    public PufferfishCultivation advanceAtConduit() {
        if (level != PufferfishLevel.LEVEL_4 || !isExperienceComplete()) return this;
        return new PufferfishCultivation(PufferfishLevel.LEVEL_5, talent, experience - requiredExperience(), totalExperience)
                .advanceAutomatically();
    }

    static boolean advanceAtConduit(ItemStack stack) {
        var cultivation = stack.get(PufferfishPlease.CULTIVATION.get());
        if (stack.getCount() != 1 || cultivation == null) return false;
        var updated = cultivation.advanceAtConduit();
        if (updated == cultivation) return false;
        stack.set(PufferfishPlease.CULTIVATION.get(), updated);
        return true;
    }

    static void advanceAtConduit(LivingEntity target) {
        if (target instanceof Player player) {
            for (var slot : List.of(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD)) {
                var stack = player.getItemBySlot(slot);
                var previous = stack.get(PufferfishPlease.CULTIVATION.get());
                if (advanceAtConduit(stack)) announcePromotion(player, stack, previous.level());
            }
        } else if (target instanceof Pufferfish fish) {
            if (!PufferfishData.stored(fish).has(PufferfishPlease.CULTIVATION.get())) return;
            var stack = PufferfishData.copy(fish);
            if (advanceAtConduit(stack)) PufferfishData.set(fish, stack);
        }
    }

    /// Highest-rank stars reflect current experience only, without spending it or applying talent.
    public long stars() {
        return level == PufferfishLevel.LEVEL_10 ? experience / EXPERIENCE_PER_STAR : 0;
    }

    public Component displayName() {
        if (isExperienceComplete()) return Component.translatable("level.pufferfish_please.ready", level.displayName());
        long stars = stars();
        return stars == 0 ? level.displayName()
                : Component.translatable("level.pufferfish_please.starred", stars, level.displayName());
    }

    /// Awards the full orb value to each equipped awakened weapon, including XP consumed by Mending.
    public static void pickupExperience(PlayerXpEvent.PickupXp event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player)) return;
        int amount = event.getOrb().getValue();
        if (amount <= 0) return;
        var recipients = new ArrayList<ItemStack>(3);
        for (var slot : List.of(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD)) {
            var stack = player.getItemBySlot(slot);
            if (stack.getCount() == 1 && PufferfishItems.isWeapon(stack) && stack.has(PufferfishPlease.CULTIVATION.get())) {
                recipients.add(stack);
            }
        }
        if (recipients.isEmpty()) return;
        // Wait for all pickup listeners, including later cancellation, while retaining the original recipients.
        player.server.tell(new TickTask(player.server.getTickCount(), () -> {
            if (event.isCanceled()) return;
            boolean inConduitRange = PufferfishConduitSpawning.isInRange(player.level(), player.blockPosition());
            int awarded = (int) Math.min(Integer.MAX_VALUE,
                    Math.round(amount * org.glavo.mcmod.pufferfish.weather.PufferfishWeather.cultivationMultiplier(player.level())));
            for (var stack : recipients) {
                @Nullable var cultivation = stack.get(PufferfishPlease.CULTIVATION.get());
                if (!stack.isEmpty() && cultivation != null) {
                    int stackAward = (int) Math.min(Integer.MAX_VALUE,
                            Math.round(awarded * org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects.cultivationMultiplier(stack)));
                    var updated = cultivation.addExperience(stackAward);
                    if (inConduitRange) updated = updated.advanceAtConduit();
                    stack.set(PufferfishPlease.CULTIVATION.get(), updated);
                    announcePromotion(player, stack, cultivation.level());
                }
            }
        }));
    }

    public static void announcePromotion(Player player, ItemStack stack, PufferfishLevel previous) {
        var current = stack.get(PufferfishPlease.CULTIVATION.get());
        if (current == null || current.level().compareTo(previous) <= 0) return;
        if (player instanceof ServerPlayer serverPlayer) PufferfishAdvancements.promoted(serverPlayer, previous, current.level());
        player.displayClientMessage(Component.translatable("message.pufferfish_please.rank_up", stack.getHoverName(), current.displayName()), true);
    }

    /// Reading a level never creates cultivation data or changes stacking.
    @Nullable
    public static Component visibleName(ItemStack stack) {
        if (PufferfishSkinBlock.isSkin(stack)) {
            var skinLevel = stack.get(PufferfishPlease.SKIN_LEVEL.get());
            return skinLevel == null ? null : skinLevel.displayName();
        }
        var cultivation = stack.get(PufferfishPlease.CULTIVATION.get());
        if (cultivation != null) return cultivation.displayName();
        return PufferfishItems.isWeapon(stack) && stack.has(DataComponents.MAX_DAMAGE) ? PufferfishLevel.LEVEL_0.displayName() : null;
    }
}
