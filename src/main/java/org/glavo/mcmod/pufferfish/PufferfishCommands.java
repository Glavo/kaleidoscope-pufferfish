// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MobBucketItem;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Root `/pufferfish` command registration and shared target access helpers.
@NotNullByDefault
public final class PufferfishCommands {
    /// Raised when a player holds an unsupported item for a pufferfish command.
    static final DynamicCommandExceptionType UNSUPPORTED_ITEM = error("unsupported_item");
    /// Raised when a target entity is neither a live pufferfish nor a player holding one.
    static final DynamicCommandExceptionType UNSUPPORTED_ENTITY = error("unsupported_entity");
    /// Raised when a held pufferfish bucket contains missing or mismatched fish data.
    static final DynamicCommandExceptionType INVALID_BUCKET = error("invalid_bucket");
    /// Raised when attempting to mutate a stacked pufferfish item.
    static final DynamicCommandExceptionType STACKED_ITEM = error("stacked_item");
    /// Raised when attempting to edit experience on an unawakened pufferfish.
    static final DynamicCommandExceptionType UNAWAKENED_EXPERIENCE = error("unawakened_experience");
    /// Raised when attempting to edit experience on a rank-only skin item.
    static final DynamicCommandExceptionType RANK_ONLY = error("rank_only");

    /// Static command registration entry point only.
    private PufferfishCommands() {}

    /// Builds a translatable dynamic exception under `commands.pufferfish_please`.
    private static DynamicCommandExceptionType error(String name) {
        return new DynamicCommandExceptionType(target -> Component.translatable("commands.pufferfish_please." + name, target));
    }

    /// Registers the `/pufferfish` command tree and its domain subcommands.
    public static void register(RegisterCommandsEvent event) {
        var root = Commands.literal("pufferfish").requires(source -> source.hasPermission(2));
        CultivationCommands.register(root);
        WeatherCommands.register(root);
        GeneCommands.register(root);
        DuelCommands.register(root);
        event.getDispatcher().register(root);
    }

    /// Mutable view over a live pufferfish entity or a player's main-hand fish, bucket, or skin item.
    record Target(Entity entity, ItemStack item, ItemStack fish) {
        /// Reads and validates a command target entity.
        static Target read(Entity entity) throws CommandSyntaxException {
            if (entity instanceof Pufferfish live) {
                var fish = PufferfishData.copy(live);
                return new Target(live, fish, fish);
            }
            if (!(entity instanceof ServerPlayer player)) throw UNSUPPORTED_ENTITY.create(entity.getDisplayName());
            var item = player.getMainHandItem().copy();
            @Nullable var variant = PufferfishVariant.of(item);
            if (item.isEmpty() || variant == null || item.getItem() instanceof SpawnEggItem) {
                throw UNSUPPORTED_ITEM.create(player.getDisplayName());
            }
            var fish = item;
            if (item.getItem() instanceof MobBucketItem) {
                var data = item.getOrDefault(DataComponents.BUCKET_ENTITY_DATA, CustomData.EMPTY).copyTag();
                fish = data.contains("Fish")
                        ? ItemStack.parse(player.registryAccess(), data.get("Fish")).orElse(ItemStack.EMPTY)
                        : variant.fish();
                if (fish.isEmpty() || !fish.is(variant.fishItem()) || fish.getCount() != 1) {
                    throw INVALID_BUCKET.create(player.getDisplayName());
                }
            }
            return new Target(player, item, fish);
        }

        /// Formats the display label used in command feedback.
        Component description() {
            return entity instanceof ServerPlayer
                    ? Component.translatable("commands.pufferfish_please.target.held", entity.getDisplayName(), item.getHoverName())
                    : Component.translatable("commands.pufferfish_please.target.entity", entity.getDisplayName());
        }

        /// Writes edited fish data back to the entity or player's main hand.
        void apply() {
            if (entity instanceof Pufferfish live) {
                PufferfishData.set(live, fish);
                return;
            }
            var player = (ServerPlayer) entity;
            if (item.getItem() instanceof MobBucketItem) {
                var saved = fish.save(player.registryAccess());
                CustomData.update(DataComponents.BUCKET_ENTITY_DATA, item, data -> data.put("Fish", saved));
            }
            player.setItemInHand(InteractionHand.MAIN_HAND, item);
            player.containerMenu.broadcastChanges();
        }
    }
}
