// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.Collection;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.NotNullByDefault;

/// Operator subcommands for querying and updating cultivation rank and experience.
@NotNullByDefault
final class CultivationCommands {
    /// Static command builder only.
    private CultivationCommands() {}

    /// Attaches `level` and `experience` command branches to the root `/pufferfish` literal.
    static void register(LiteralArgumentBuilder<CommandSourceStack> root) {
        for (var property : Property.values()) {
            var value = property == Property.LEVEL
                    ? Commands.argument("value", IntegerArgumentType.integer(0, 10))
                    : Commands.argument("value", LongArgumentType.longArg(0));
            if (property == Property.LEVEL) value.suggests((context, builder) -> {
                for (var level : PufferfishLevel.values()) {
                    String number = Integer.toString(level.number());
                    if (number.startsWith(builder.getRemaining())) builder.suggest(number, level.displayName());
                }
                return builder.buildFuture();
            });
            root.then(Commands.literal(property.key)
                    .then(Commands.literal("set").then(Commands.argument("targets", EntityArgument.entities())
                            .then(value.executes(context -> set(context.getSource(), EntityArgument.getEntities(context, "targets"),
                                    property, context.getArgument("value", Number.class).longValue())))))
                    .then(Commands.literal("query").then(Commands.argument("target", EntityArgument.entity())
                            .executes(context -> query(context.getSource(), EntityArgument.getEntity(context, "target"), property)))));
        }
    }

    /// Queries the cultivation rank or experience value of a live or held pufferfish.
    private static int query(CommandSourceStack source, Entity entity, Property property) throws CommandSyntaxException {
        var target = PufferfishCommands.Target.read(entity);
        var cultivation = target.fish().get(PufferfishPlease.CULTIVATION.get());
        long value = cultivation == null ? 0 : property == Property.LEVEL ? cultivation.level().number() : cultivation.experience();
        if (PufferfishSkinBlock.isSkin(target.fish())) {
            if (property == Property.EXPERIENCE) throw PufferfishCommands.RANK_ONLY.create(target.description());
            value = target.fish().getOrDefault(PufferfishPlease.SKIN_LEVEL.get(), PufferfishLevel.LEVEL_0).number();
        }
        long result = value;
        source.sendSuccess(() -> Component.translatable("commands.pufferfish_please.query." + property.key,
                target.description(), result, property.display(result)), false);
        return (int) Math.min(Integer.MAX_VALUE, value);
    }

    /// Sets the cultivation rank or experience across all validated targets.
    private static int set(CommandSourceStack source, Collection<? extends Entity> entities, Property property, long value)
            throws CommandSyntaxException {
        var edits = new ArrayList<PufferfishCommands.Target>();
        for (var entity : entities) {
            var target = PufferfishCommands.Target.read(entity);
            if (target.item().getCount() != 1) throw PufferfishCommands.STACKED_ITEM.create(entity.getDisplayName());
            if (PufferfishSkinBlock.isSkin(target.fish())) {
                if (property == Property.EXPERIENCE) throw PufferfishCommands.RANK_ONLY.create(target.description());
                PufferfishSkinBlock.setLevel(target.fish(), PufferfishLevel.values()[(int) value]);
                edits.add(target);
                continue;
            }
            var previous = target.fish().get(PufferfishPlease.CULTIVATION.get());
            if (property == Property.LEVEL) {
                var level = PufferfishLevel.values()[(int) value];
                if (level == PufferfishLevel.LEVEL_0) {
                    target.fish().remove(PufferfishPlease.CULTIVATION.get());
                } else {
                    target.fish().set(PufferfishPlease.CULTIVATION.get(), new PufferfishCultivation(level,
                            previous == null ? 0.5 : previous.talent(), previous == null ? 0 : previous.experience(),
                            previous == null ? 0 : previous.totalExperience()));
                }
                PufferfishDurability.activate(target.fish());
            } else {
                if (previous == null) throw PufferfishCommands.UNAWAKENED_EXPERIENCE.create(target.description());
                target.fish().set(PufferfishPlease.CULTIVATION.get(), new PufferfishCultivation(
                        previous.level(), previous.talent(), value, previous.totalExperience()));
            }
            edits.add(target);
        }
        // Validate every target before changing any item or entity.
        edits.forEach(PufferfishCommands.Target::apply);
        if (edits.size() == 1) {
            source.sendSuccess(() -> Component.translatable("commands.pufferfish_please.set." + property.key + ".single",
                    edits.getFirst().description(), property.display(value)), true);
        } else {
            source.sendSuccess(() -> Component.translatable("commands.pufferfish_please.set." + property.key + ".multiple",
                    edits.size(), property.display(value)), true);
        }
        return edits.size();
    }

    /// Supported cultivation properties addressable by `/pufferfish`.
    private enum Property {
        /// Cultivation rank (0 to 10).
        LEVEL("level"),
        /// Current rank experience points.
        EXPERIENCE("experience");

        /// Literal command segment for this property.
        private final String key;

        /// Creates a command property key.
        Property(String key) {
            this.key = key;
        }

        /// Formats a property value for command feedback.
        Component display(long value) {
            return this == LEVEL ? PufferfishLevel.values()[(int) value].displayName() : Component.literal(Long.toString(value));
        }
    }
}
