// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.duel;

import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import org.glavo.mcmod.pufferfish.genetics.PufferfishBreeding;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Handheld banner selecting two nearby adult pufferfish to start an instant sparring match or register on a bell.
@NotNullByDefault
public final class PufferfishDuelFlagItem extends Item {
    /// Custom-data key storing the provisionally selected red corner UUID.
    private static final String RED_ID_TAG = "RedId";
    /// Custom-data key storing the dimension ID of the selected red corner fighter.
    private static final String RED_DIM_TAG = "RedDim";
    /// Maximum allowed distance between red and blue fighters when starting directly with the flag.
    private static final double MAX_PAIR_DISTANCE_SQ = 256.0;

    /// Constructs a duel flag item.
    public PufferfishDuelFlagItem(Properties properties) {
        super(properties);
    }

    /// Reads the currently selected red fighter UUID if present on the flag stack.
    @Nullable
    public static UUID selectedRedId(ItemStack stack) {
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return data.hasUUID(RED_ID_TAG) ? data.getUUID(RED_ID_TAG) : null;
    }

    /// Reads the dimension key string of the currently selected red fighter.
    @Nullable
    public static String selectedRedDimension(ItemStack stack) {
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return data.contains(RED_DIM_TAG) ? data.getString(RED_DIM_TAG) : null;
    }

    /// Clears any provisionally selected fighter from the flag stack.
    public static void clearSelection(ItemStack stack) {
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (!data.hasUUID(RED_ID_TAG) && !data.contains(RED_DIM_TAG)) return;
        data.remove(RED_ID_TAG);
        data.remove(RED_DIM_TAG);
        if (data.isEmpty()) {
            stack.remove(DataComponents.CUSTOM_DATA);
        } else {
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        }
    }

    /// Stores the red corner selection onto the flag stack.
    private static void setSelection(ItemStack stack, Pufferfish fish, Level level) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.putUUID(RED_ID_TAG, fish.getUUID());
            tag.putString(RED_DIM_TAG, level.dimension().location().toString());
        });
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (!(target instanceof Pufferfish fish)) return InteractionResult.PASS;
        var level = player.level();
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.FAIL;

        if (!PufferfishDuelConfig.value(PufferfishDuelConfig.ENABLED)) {
            return InteractionResult.FAIL;
        }
        if (PufferfishBreeding.isJuvenile(fish) || PufferfishDuels.isDueling(fish) || !fish.isAlive()) {
            player.displayClientMessage(Component.translatable("message.pufferfish_please.duel_invalid_fighter"), true);
            return InteractionResult.FAIL;
        }

        // Mutate the player's actual held stack so selection persists outside creative copies.
        var held = player.getItemInHand(hand);
        @Nullable var redId = selectedRedId(held);
        @Nullable var redDim = selectedRedDimension(held);
        String currentDim = server.dimension().location().toString();
        if (redId == null || !currentDim.equals(redDim) || redId.equals(fish.getUUID())) {
            setSelection(held, fish, server);
            server.sendParticles(DustParticleOptions.REDSTONE,
                    fish.getX(), fish.getY(0.6), fish.getZ(), 10, 0.3, 0.25, 0.3, 0.02);
            server.playSound(null, fish.blockPosition(), SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.PLAYERS, 0.7F, 1.0F);
            player.displayClientMessage(Component.translatable("message.pufferfish_please.duel_flag_red",
                    fish.getDisplayName()), true);
            return InteractionResult.SUCCESS;
        }

        @Nullable var red = server.getEntity(redId) instanceof Pufferfish r ? r : null;
        if (red == null || !red.isAlive() || PufferfishDuels.isDueling(red)
                || !red.isInWaterOrBubble() || !fish.isInWaterOrBubble()
                || red.distanceToSqr(fish) > MAX_PAIR_DISTANCE_SQ) {
            setSelection(held, fish, server);
            player.displayClientMessage(Component.translatable("message.pufferfish_please.duel_flag_reselected",
                    fish.getDisplayName()), true);
            return InteractionResult.FAIL;
        }

        clearSelection(held);
        if (PufferfishDuels.startDuel(server, red, fish, PufferfishDuelMode.COMBAT, false, null)) {
            return InteractionResult.SUCCESS;
        }
        player.displayClientMessage(Component.translatable("message.pufferfish_please.duel_invalid_fighter"), true);
        return InteractionResult.FAIL;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown() && selectedRedId(stack) != null) {
            if (!level.isClientSide()) {
                clearSelection(stack);
                player.displayClientMessage(Component.translatable("message.pufferfish_please.duel_flag_cleared"), true);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
        }
        return InteractionResultHolder.pass(stack);
    }
}
