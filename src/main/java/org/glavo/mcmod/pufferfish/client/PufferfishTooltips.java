// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ShieldItem;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import org.glavo.mcmod.pufferfish.PufferfishBoatItem;
import org.glavo.mcmod.pufferfish.PufferfishCatArmorItem;
import org.glavo.mcmod.pufferfish.PufferfishCultivation;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.PufferfishVariant;
import org.jetbrains.annotations.Nullable;

/// Shows cultivation ranks and blast protection while hiding redundant tooltip lines.
public final class PufferfishTooltips {
    private PufferfishTooltips() {}

    /// Removes empty food descriptions and appends equipment traits and cultivation ranks.
    public static void details(ItemTooltipEvent event) {
        var stack = event.getItemStack();
        if (stack.has(DataComponents.FOOD)
                && BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals(PufferfishPlease.MODID)) {
            var lines = event.getToolTip();
            while (lines.size() > 1 && lines.get(1).getString().isBlank()) lines.remove(1);
        }
        if (PufferfishVariant.of(stack) == PufferfishVariant.STURDY) {
            @Nullable String key = switch (stack.getItem()) {
                case PufferfishCatArmorItem ignored -> "tooltip.pufferfish_please.sturdy_cat_armor";
                case ArmorItem ignored -> "tooltip.pufferfish_please.sturdy_armor";
                case ShieldItem ignored -> "tooltip.pufferfish_please.sturdy_shield";
                case PufferfishBoatItem ignored -> "tooltip.pufferfish_please.sturdy_boat";
                default -> null;
            };
            if (key != null) event.getToolTip().add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        }
        @Nullable var name = PufferfishCultivation.visibleName(stack);
        if (name != null) event.getToolTip().add(Component.translatable("tooltip.pufferfish_please.level", name)
                .withStyle(ChatFormatting.GRAY));
    }

    public static void hideCreativeCategory(RenderTooltipEvent.GatherComponents event) {
        if (event.getItemStack().isEmpty()) return;
        var lines = event.getTooltipElements();
        for (int index = lines.size() - 1; index > 0; index--) {
            var text = lines.get(index).left().orElse(null);
            if (text instanceof Component component
                    && component.getContents() instanceof TranslatableContents translation
                    && translation.getKey().equals("itemGroup.pufferfish_please")
                    && TextColor.fromLegacyFormat(ChatFormatting.BLUE).equals(component.getStyle().getColor())
                    && !component.getStyle().isItalic()) {
                lines.remove(index);
            }
        }
    }
}
