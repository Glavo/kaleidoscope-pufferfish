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
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaItem;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaState;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Shows cultivation ranks and blast protection while hiding redundant tooltip lines.
@NotNullByDefault
public final class PufferfishTooltips {
    /// Tooltip event handlers only.
    private PufferfishTooltips() {}

    /// Removes empty food descriptions and appends equipment traits and cultivation ranks.
    public static void details(ItemTooltipEvent event) {
        var stack = event.getItemStack();
        if (org.glavo.mcmod.pufferfish.VoidPufferfishBehavior.exhausted(stack)) {
            event.getToolTip().add(Component.translatable("tooltip.pufferfish_please.void_exhausted").withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        if (stack.has(DataComponents.FOOD)
                && BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals(PufferfishPlease.MODID)) {
            var lines = event.getToolTip();
            while (lines.size() > 1 && lines.get(1).getString().isBlank()) lines.remove(1);
        }
        if (stack.getItem() instanceof PufferfishUmbrellaItem item) {
            var state = PufferfishUmbrellaState.of(stack);
            var lines = event.getToolTip();
            String prefix = "tooltip.pufferfish_please.umbrella.";
            var style = item.style();
            var school = switch (style) {
                case RANGER -> "style.ranger";
                case TITAN -> "style.titan";
                case PHANTOM -> "style.phantom";
            };
            lines.add(Component.translatable(prefix + school).withStyle(switch (style) {
                case RANGER -> ChatFormatting.GREEN;
                case TITAN -> ChatFormatting.GOLD;
                case PHANTOM -> ChatFormatting.LIGHT_PURPLE;
            }));
            lines.add(Component.translatable(prefix + (state.open() ? "open" : "closed"),
                    PufferfishUmbrellaItem.tier(stack)).withStyle(ChatFormatting.AQUA));
            if (state.lightningChargeTicks() > 0) {
                lines.add(Component.translatable(prefix + "charged", (state.lightningChargeTicks() + 19) / 20)
                        .withStyle(ChatFormatting.YELLOW));
            }
            if (event.getFlags().hasShiftDown()) {
                lines.add(Component.translatable(prefix + "controls").withStyle(ChatFormatting.GRAY));
                lines.add(Component.translatable(prefix + "combat").withStyle(ChatFormatting.GRAY));
                boolean heavy = style == PufferfishUmbrellaStyle.TITAN;
                var technique = switch (style) {
                    case RANGER -> "ranger";
                    case TITAN -> "titan";
                    case PHANTOM -> "phantom";
                };
                lines.add(Component.translatable(prefix + technique).withStyle(ChatFormatting.GRAY));
                lines.add(Component.translatable(prefix + (heavy ? "bracing" : "momentum")).withStyle(ChatFormatting.GRAY));
                lines.add(Component.translatable(prefix + (heavy ? "heavy" : "glide")).withStyle(ChatFormatting.GRAY));
                @Nullable String element = switch (item.variant.material()) {
                    case RADIANT -> "radiant";
                    case VOID -> "void";
                    case COPPER -> "copper";
                    case REDSTONE -> "redstone";
                    case AMETHYST -> "amethyst";
                    case SCULK -> "sculk";
                    default -> null;
                };
                if (element != null) lines.add(Component.translatable(prefix + element).withStyle(ChatFormatting.GRAY));
            } else lines.add(Component.translatable(prefix + "hint").withStyle(ChatFormatting.DARK_GRAY));
        }
        if (PufferfishVariant.of(stack) == PufferfishVariant.STURDY) {
            @Nullable String key = switch (stack.getItem()) {
                case PufferfishCatArmorItem ignored -> "tooltip.pufferfish_please.sturdy_cat_armor";
                case ArmorItem ignored -> "tooltip.pufferfish_please.sturdy_armor";
                case ShieldItem ignored -> "tooltip.pufferfish_please.sturdy_shield";
                case PufferfishUmbrellaItem ignored -> "tooltip.pufferfish_please.umbrella.sturdy";
                case PufferfishBoatItem ignored -> "tooltip.pufferfish_please.sturdy_boat";
                default -> null;
            };
            if (key != null) event.getToolTip().add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        }
        @Nullable var name = PufferfishCultivation.visibleName(stack);
        if (name != null) event.getToolTip().add(Component.translatable("tooltip.pufferfish_please.level", name)
                .withStyle(ChatFormatting.GRAY));
        var duelRecord = org.glavo.mcmod.pufferfish.duel.PufferfishDuelRecord.of(stack);
        if (!duelRecord.isEmpty()) event.getToolTip().add(duelRecord.displayText());
        appendGeneLines(stack, event.getToolTip(), event.getFlags().hasShiftDown());
    }

    /// Appends body gene, expressed traits, privacy-safe recessive hints and optional Shift trade-off details.
    public static void appendGeneLines(net.minecraft.world.item.ItemStack stack, java.util.List<Component> lines, boolean expanded) {
        var genes = org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.of(stack);
        if (genes.isDefault()) return;
        if (genes.body() != org.glavo.mcmod.pufferfish.genetics.PufferfishBodyGene.NORMAL) {
            lines.add(Component.translatable("tooltip.pufferfish_please.gene_body", genes.body().displayName())
                    .withStyle(ChatFormatting.GRAY));
        }
        var traits = genes.traits();
        if (traits.size() <= 2) {
            for (var allele : traits) {
                lines.add(Component.translatable("tooltip.pufferfish_please.gene_trait",
                        allele.trait().displayName(allele.grade())).withStyle(ChatFormatting.GRAY));
            }
        } else {
            // Wrap dominant trait badges at up to three entries per row for compact multi-trait cards.
            for (int start = 0; start < traits.size(); start += 3) {
                int end = Math.min(traits.size(), start + 3);
                var row = new java.util.ArrayList<Component>(end - start);
                for (int i = start; i < end; i++) {
                    var allele = traits.get(i);
                    row.add(allele.trait().displayName(allele.grade()));
                }
                var formatted = net.minecraft.network.chat.ComponentUtils.formatList(row, Component.literal(" · "));
                lines.add(start == 0
                        ? Component.translatable("tooltip.pufferfish_please.gene_traits_line", formatted).withStyle(ChatFormatting.GRAY)
                        : Component.literal("  ").append(formatted).withStyle(ChatFormatting.GRAY));
            }
        }
        if (genes.recessive() != null) {
            lines.add(genes.recessiveRevealed()
                    ? Component.translatable("tooltip.pufferfish_please.gene_recessive_revealed", genes.recessive().displayName())
                            .withStyle(ChatFormatting.DARK_AQUA)
                    : Component.translatable("tooltip.pufferfish_please.gene_recessive_hidden")
                            .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        }
        if (genes.lineageLocked()) {
            lines.add(Component.translatable("tooltip.pufferfish_please.gene_locked")
                    .withStyle(ChatFormatting.AQUA));
        }
        if (expanded) {
            if (genes.body() != org.glavo.mcmod.pufferfish.genetics.PufferfishBodyGene.NORMAL) {
                lines.add(Component.translatable(genes.body().summaryKey()).withStyle(ChatFormatting.DARK_GRAY));
            }
            for (var allele : traits) {
                var detail = Component.translatable(allele.trait().summaryKey()).copy().withStyle(ChatFormatting.DARK_GRAY);
                @Nullable var rival = allele.trait().rival();
                if (rival != null) {
                    detail.append(Component.translatable("tooltip.pufferfish_please.gene_conflict_hint", rival.displayName())
                            .withStyle(ChatFormatting.DARK_GRAY));
                }
                lines.add(detail);
            }
        } else {
            lines.add(Component.translatable("tooltip.pufferfish_please.gene_shift_hint")
                    .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        }
    }

    public static void hideCreativeCategory(RenderTooltipEvent.GatherComponents event) {
        if (event.getItemStack().isEmpty()) return;
        var lines = event.getTooltipElements();
        for (int index = lines.size() - 1; index > 0; index--) {
            @Nullable var text = lines.get(index).left().orElse(null);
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
