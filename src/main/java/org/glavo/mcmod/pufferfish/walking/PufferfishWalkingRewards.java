// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.walking;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.glavo.mcmod.pufferfish.PufferfishAdvancements;
import org.glavo.mcmod.pufferfish.PufferfishCultivation;
import org.glavo.mcmod.pufferfish.PufferfishData;
import org.glavo.mcmod.pufferfish.PufferfishDurability;
import org.glavo.mcmod.pufferfish.PufferfishLevel;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.genetics.PufferfishBreeding;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeather;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Cultivation milestone rewards, breeding cooldown reduction, and lucky foraging drops for walked pufferfish.
@NotNullByDefault
final class PufferfishWalkingRewards {
    /// Breeding cooldown reduction in ticks awarded per completed walk reward cycle.
    private static final int COOLDOWN_REDUCTION_TICKS = 600;

    /// Static walking reward helpers only.
    private PufferfishWalkingRewards() {}

    /// Grants cultivation XP (or a rare awakening), shortens breeding cooldown and plays happy visuals.
    static void awardWalkMilestone(ServerLevel server, Pufferfish fish, Player player) {
        server.sendParticles(ParticleTypes.HEART, fish.getX(), fish.getY() + fish.getBbHeight() + 0.15, fish.getZ(),
                4, 0.25, 0.15, 0.25, 0.02);
        server.sendParticles(ParticleTypes.BUBBLE_POP, fish.getX(), fish.getY(0.5), fish.getZ(), 6, 0.25, 0.2, 0.25, 0.03);
        server.playSound(null, fish.blockPosition(), SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.NEUTRAL, 0.65F, 1.35F);

        var stack = PufferfishData.copy(fish);
        @Nullable var cultivation = stack.get(PufferfishPlease.CULTIVATION.get());
        if (cultivation != null) {
            int baseXp = PufferfishWalkingConfig.value(PufferfishWalkingConfig.WALK_CULTIVATION_XP);
            double mult = PufferfishGeneEffects.cultivationMultiplier(stack) * PufferfishWeather.cultivationMultiplier(server);
            int awarded = (int) Math.max(0L, Math.round(baseXp * mult));
            if (awarded > 0) {
                var updated = cultivation.addExperience(awarded);
                stack.set(PufferfishPlease.CULTIVATION.get(), updated);
                PufferfishData.set(fish, stack);
                if (player instanceof ServerPlayer serverPlayer) {
                    PufferfishCultivation.announcePromotion(serverPlayer, stack, cultivation.level());
                }
            }
        } else if (fish.getRandom().nextDouble() < 0.05) {
            PufferfishDurability.activate(stack);
            stack.set(PufferfishPlease.CULTIVATION.get(), new PufferfishCultivation(PufferfishLevel.LEVEL_1, fish.getRandom().nextDouble(), 0, 0));
            PufferfishData.set(fish, stack);
            if (player instanceof ServerPlayer serverPlayer) {
                PufferfishAdvancements.promoted(serverPlayer, PufferfishLevel.LEVEL_0, PufferfishLevel.LEVEL_1);
            }
        }

        var breeding = PufferfishBreeding.state(fish);
        if (breeding.onCooldown()) {
            PufferfishBreeding.setState(fish, new PufferfishBreeding.State(
                    breeding.loveTicks(),
                    Math.max(0, breeding.cooldownTicks() - COOLDOWN_REDUCTION_TICKS),
                    breeding.juvenileTicks(),
                    breeding.gourmetBonus()));
        }
        player.displayClientMessage(Component.translatable("message.pufferfish_please.walk_reward", fish.getDisplayName()), true);
    }

    /// Rolls the lucky walk foraging loot table and spawns one ocean treasure beside the fish.
    static void dropLuckyForage(ServerLevel server, Pufferfish fish, Player player, int luckyGrade) {
        var table = server.getServer().reloadableRegistries().getLootTable(PufferfishWalking.FORAGE_LOOT_TABLE);
        var params = new LootParams.Builder(server)
                .withParameter(LootContextParams.ORIGIN, fish.position())
                .withParameter(LootContextParams.THIS_ENTITY, fish)
                .withLuck(luckyGrade)
                .create(LootContextParamSets.GIFT);
        var drops = table.getRandomItems(params);
        if (drops.isEmpty()) return;
        var chosen = drops.getFirst();
        var itemEntity = new ItemEntity(server, fish.getX(), fish.getY() + 0.15, fish.getZ(), chosen);
        itemEntity.setDefaultPickUpDelay();
        server.addFreshEntity(itemEntity);
        server.sendParticles(ParticleTypes.HAPPY_VILLAGER, fish.getX(), fish.getY(0.5), fish.getZ(), 8, 0.3, 0.2, 0.3, 0.04);
        server.sendParticles(ParticleTypes.END_ROD, fish.getX(), fish.getY(0.5), fish.getZ(), 4, 0.2, 0.2, 0.2, 0.02);
        server.playSound(null, fish.blockPosition(), SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.NEUTRAL, 0.85F, 1.4F);
        player.displayClientMessage(Component.translatable("message.pufferfish_please.walk_forage",
                fish.getDisplayName(), chosen.getHoverName()), true);
    }
}
