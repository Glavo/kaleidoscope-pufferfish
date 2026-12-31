// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import java.util.ArrayList;
import java.util.Collection;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Pufferfish;
import org.glavo.mcmod.pufferfish.duel.PufferfishDuelMode;
import org.glavo.mcmod.pufferfish.duel.PufferfishDuelRecord;
import org.glavo.mcmod.pufferfish.duel.PufferfishDuels;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Operator subcommands for starting, stopping, and managing pufferfish duel records.
@NotNullByDefault
final class DuelCommands {
    /// Static command builder only.
    private DuelCommands() {}

    /// Attaches the `/pufferfish duel` subtree to the root command literal.
    static void register(LiteralArgumentBuilder<CommandSourceStack> root) {
        root.then(Commands.literal("duel")
                .then(Commands.literal("start")
                        .then(Commands.argument("red", EntityArgument.entity())
                                .then(Commands.argument("blue", EntityArgument.entity())
                                        .executes(context -> duelStart(context.getSource(),
                                                EntityArgument.getEntity(context, "red"),
                                                EntityArgument.getEntity(context, "blue"),
                                                PufferfishDuelMode.COMBAT))
                                        .then(Commands.argument("mode", StringArgumentType.word())
                                                .suggests((context, builder) -> {
                                                    for (var mode : PufferfishDuelMode.values()) {
                                                        if (mode.getSerializedName().startsWith(builder.getRemaining())) {
                                                            builder.suggest(mode.getSerializedName(), mode.displayName());
                                                        }
                                                    }
                                                    return builder.buildFuture();
                                                })
                                                .executes(context -> {
                                                    String modeName = StringArgumentType.getString(context, "mode");
                                                    @Nullable var mode = PufferfishDuelMode.byName(modeName);
                                                    if (mode == null) {
                                                        throw new DynamicCommandExceptionType(id ->
                                                                Component.translatable("commands.pufferfish_please.duel.unknown_mode", id))
                                                                .create(modeName);
                                                    }
                                                    return duelStart(context.getSource(),
                                                            EntityArgument.getEntity(context, "red"),
                                                            EntityArgument.getEntity(context, "blue"),
                                                            mode);
                                                })))))
                .then(Commands.literal("stop")
                        .then(Commands.argument("target", EntityArgument.entity())
                                .executes(context -> duelStop(context.getSource(), EntityArgument.getEntity(context, "target")))))
                .then(Commands.literal("record")
                        .then(Commands.literal("query")
                                .then(Commands.argument("target", EntityArgument.entity())
                                        .executes(context -> duelRecordQuery(context.getSource(),
                                                EntityArgument.getEntity(context, "target")))))
                        .then(Commands.literal("clear")
                                .then(Commands.argument("targets", EntityArgument.entities())
                                        .executes(context -> duelRecordClear(context.getSource(),
                                                EntityArgument.getEntities(context, "targets")))))));
    }

    /// Starts a non-lethal duel between two distinct living pufferfish entities.
    private static int duelStart(CommandSourceStack source, Entity redEntity, Entity blueEntity,
                                 PufferfishDuelMode mode) throws CommandSyntaxException {
        if (!(redEntity instanceof Pufferfish red)) throw PufferfishCommands.UNSUPPORTED_ENTITY.create(redEntity.getDisplayName());
        if (!(blueEntity instanceof Pufferfish blue)) throw PufferfishCommands.UNSUPPORTED_ENTITY.create(blueEntity.getDisplayName());
        if (!PufferfishDuels.startDuel(source.getLevel(), red, blue, mode, false, null)) {
            throw new SimpleCommandExceptionType(
                    Component.translatable("message.pufferfish_please.duel_invalid_fighter")).create();
        }
        source.sendSuccess(() -> Component.translatable("commands.pufferfish_please.duel.started",
                red.getDisplayName(), blue.getDisplayName(), mode.displayName()), true);
        return 1;
    }

    /// Stops any active duel involving the specified pufferfish entity.
    private static int duelStop(CommandSourceStack source, Entity entity) throws CommandSyntaxException {
        if (!(entity instanceof Pufferfish fish)) throw PufferfishCommands.UNSUPPORTED_ENTITY.create(entity.getDisplayName());
        boolean stopped = PufferfishDuels.stopDuel(source.getLevel(), fish, true);
        source.sendSuccess(() -> Component.translatable(stopped
                ? "commands.pufferfish_please.duel.stopped"
                : "commands.pufferfish_please.duel.not_dueling", fish.getDisplayName()), true);
        return stopped ? 1 : 0;
    }

    /// Queries the persistent duel win/loss/streak record on a live or held pufferfish.
    private static int duelRecordQuery(CommandSourceStack source, Entity entity) throws CommandSyntaxException {
        var target = PufferfishCommands.Target.read(entity);
        var record = PufferfishDuelRecord.of(target.fish());
        source.sendSuccess(() -> Component.translatable("commands.pufferfish_please.duel.record_query",
                target.description(), record.wins(), record.losses(), record.streak(), record.bestStreak()), false);
        return record.wins();
    }

    /// Clears duel records across all selected pufferfish targets.
    private static int duelRecordClear(CommandSourceStack source, Collection<? extends Entity> entities)
            throws CommandSyntaxException {
        var edits = new ArrayList<PufferfishCommands.Target>();
        for (var entity : entities) {
            var target = PufferfishCommands.Target.read(entity);
            if (target.item().getCount() != 1) throw PufferfishCommands.STACKED_ITEM.create(entity.getDisplayName());
            PufferfishDuelRecord.set(target.fish(), PufferfishDuelRecord.EMPTY);
            edits.add(target);
        }
        edits.forEach(PufferfishCommands.Target::apply);
        source.sendSuccess(() -> Component.translatable("commands.pufferfish_please.duel.record_clear", edits.size()), true);
        return edits.size();
    }
}
