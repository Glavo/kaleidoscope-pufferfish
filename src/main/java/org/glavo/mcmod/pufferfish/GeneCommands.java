// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.Dynamic2CommandExceptionType;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.util.ArrayList;
import java.util.Collection;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntFunction;
import java.util.function.UnaryOperator;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.world.entity.Entity;
import org.glavo.mcmod.pufferfish.genetics.PufferfishBodyGene;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGenes;
import org.glavo.mcmod.pufferfish.genetics.PufferfishTrait;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Operator subcommands for inspecting and editing pufferfish genomes.
@NotNullByDefault
final class GeneCommands {
    /// Static command builder only.
    private GeneCommands() {}

    /// Attaches the `/pufferfish gene` subtree to the root command literal.
    static void register(LiteralArgumentBuilder<CommandSourceStack> root) {
        root.then(Commands.literal("gene")
                .then(Commands.literal("query").then(Commands.argument("target", EntityArgument.entity())
                        .executes(context -> geneQuery(context.getSource(), EntityArgument.getEntity(context, "target")))))
                .then(Commands.literal("clear").then(Commands.argument("targets", EntityArgument.entities())
                        .executes(context -> geneClear(context.getSource(), EntityArgument.getEntities(context, "targets")))))
                .then(Commands.literal("reveal").then(Commands.argument("targets", EntityArgument.entities())
                        .executes(context -> geneReveal(context.getSource(), EntityArgument.getEntities(context, "targets")))))
                .then(Commands.literal("lock").then(Commands.argument("targets", EntityArgument.entities())
                        .then(Commands.argument("locked", BoolArgumentType.bool())
                                .executes(context -> geneLock(context.getSource(),
                                        EntityArgument.getEntities(context, "targets"),
                                        BoolArgumentType.getBool(context, "locked"))))))
                .then(Commands.literal("set").then(Commands.argument("targets", EntityArgument.entities())
                        .then(Commands.literal("body").then(Commands.argument("body", StringArgumentType.word())
                                .suggests((context, builder) -> {
                                    for (var body : PufferfishBodyGene.values()) {
                                        if (body.getSerializedName().startsWith(builder.getRemaining())) {
                                            builder.suggest(body.getSerializedName(), body.displayName());
                                        }
                                    }
                                    return builder.buildFuture();
                                })
                                .executes(context -> geneSetBody(context.getSource(),
                                        EntityArgument.getEntities(context, "targets"),
                                        StringArgumentType.getString(context, "body")))))
                        .then(Commands.literal("recessive").then(Commands.argument("trait", StringArgumentType.word())
                                .suggests(GeneCommands::suggestTraits)
                                .executes(context -> geneSetRecessive(context.getSource(),
                                        EntityArgument.getEntities(context, "targets"),
                                        StringArgumentType.getString(context, "trait")))))))
                .then(Commands.literal("add").then(Commands.argument("targets", EntityArgument.entities())
                        .then(Commands.argument("trait", StringArgumentType.word())
                                .suggests(GeneCommands::suggestTraits)
                                .executes(context -> geneAddTrait(context.getSource(),
                                        EntityArgument.getEntities(context, "targets"),
                                        StringArgumentType.getString(context, "trait"), 1))
                                .then(Commands.argument("grade", IntegerArgumentType.integer(1, 2))
                                        .executes(context -> geneAddTrait(context.getSource(),
                                                EntityArgument.getEntities(context, "targets"),
                                                StringArgumentType.getString(context, "trait"),
                                                IntegerArgumentType.getInteger(context, "grade")))))))
                .then(Commands.literal("remove").then(Commands.argument("targets", EntityArgument.entities())
                        .then(Commands.argument("trait", StringArgumentType.word())
                                .suggests(GeneCommands::suggestTraits)
                                .executes(context -> geneRemoveTrait(context.getSource(),
                                        EntityArgument.getEntities(context, "targets"),
                                        StringArgumentType.getString(context, "trait")))))));
    }

    /// Suggests all registered functional pufferfish gene trait IDs.
    private static CompletableFuture<Suggestions> suggestTraits(CommandContext<CommandSourceStack> context,
                                                              SuggestionsBuilder builder) {
        for (var trait : PufferfishTrait.values()) {
            if (trait.getSerializedName().startsWith(builder.getRemaining())) {
                builder.suggest(trait.getSerializedName(), trait.displayName());
            }
        }
        return builder.buildFuture();
    }

    /// Queries the full genome of a live pufferfish or held pufferfish item.
    private static int geneQuery(CommandSourceStack source, Entity entity) throws CommandSyntaxException {
        var target = PufferfishCommands.Target.read(entity);
        var genes = PufferfishGenes.of(target.fish());
        var parts = new ArrayList<Component>();
        parts.add(genes.body().displayName());
        for (var allele : genes.traits()) {
            parts.add(allele.trait().displayName(allele.grade()));
        }
        if (genes.recessive() != null) {
            parts.add(Component.translatable("commands.pufferfish_please.gene.recessive", genes.recessive().displayName()));
        }
        if (genes.lineageLocked()) parts.add(Component.translatable("tooltip.pufferfish_please.gene_locked"));
        var summary = ComponentUtils.formatList(parts, Component.literal(" | "));
        source.sendSuccess(() -> Component.translatable("commands.pufferfish_please.gene.query",
                target.description(), summary), false);
        return 1;
    }

    /// Updates the body gene across all selected pufferfish targets.
    private static int geneSetBody(CommandSourceStack source, Collection<? extends Entity> entities, String bodyName)
            throws CommandSyntaxException {
        @Nullable var body = PufferfishBodyGene.byName(bodyName);
        if (body == null) {
            throw new DynamicCommandExceptionType(id ->
                    Component.translatable("commands.pufferfish_please.gene.unknown_body", id)).create(bodyName);
        }
        return editGenes(source, entities, genes -> genes.withBody(body),
                count -> Component.translatable("commands.pufferfish_please.gene.set_body", count, body.displayName()));
    }

    /// Inserts or upgrades a dominant trait without slot caps, rejecting mutually exclusive conflicts.
    private static int geneAddTrait(CommandSourceStack source, Collection<? extends Entity> entities,
                                    String traitName, int grade) throws CommandSyntaxException {
        @Nullable var trait = PufferfishTrait.byName(traitName);
        if (trait == null) {
            throw new DynamicCommandExceptionType(id ->
                    Component.translatable("commands.pufferfish_please.gene.unknown_trait", id)).create(traitName);
        }
        var edits = new ArrayList<PufferfishCommands.Target>();
        for (var entity : entities) {
            var target = PufferfishCommands.Target.read(entity);
            if (target.item().getCount() != 1) throw PufferfishCommands.STACKED_ITEM.create(entity.getDisplayName());
            var current = PufferfishGenes.of(target.fish());
            @Nullable var conflict = current.conflictingTrait(trait);
            if (conflict != null) {
                throw new Dynamic2CommandExceptionType((a, b) ->
                        Component.translatable("commands.pufferfish_please.gene.conflict", a, b))
                        .create(trait.displayName(), conflict.displayName());
            }
            @Nullable var updated = current.tryAddTrait(trait, grade);
            if (updated == null) {
                throw new SimpleCommandExceptionType(
                        Component.translatable("commands.pufferfish_please.gene.unknown_trait", traitName)).create();
            }
            PufferfishGenes.set(target.fish(), updated);
            edits.add(target);
        }
        edits.forEach(PufferfishCommands.Target::apply);
        source.sendSuccess(() -> Component.translatable("commands.pufferfish_please.gene.add_trait",
                edits.size(), trait.displayName(grade)), true);
        return edits.size();
    }

    /// Removes the specified dominant trait from all selected pufferfish targets.
    private static int geneRemoveTrait(CommandSourceStack source, Collection<? extends Entity> entities,
                                       String traitName) throws CommandSyntaxException {
        @Nullable var trait = PufferfishTrait.byName(traitName);
        if (trait == null) {
            throw new DynamicCommandExceptionType(id ->
                    Component.translatable("commands.pufferfish_please.gene.unknown_trait", id)).create(traitName);
        }
        return editGenes(source, entities, genes -> genes.withoutTrait(trait),
                count -> Component.translatable("commands.pufferfish_please.gene.remove_trait", count, trait.displayName()));
    }

    /// Assigns a revealed recessive trait across selected pufferfish targets.
    private static int geneSetRecessive(CommandSourceStack source, Collection<? extends Entity> entities,
                                        String traitName) throws CommandSyntaxException {
        @Nullable var trait = PufferfishTrait.byName(traitName);
        if (trait == null) {
            throw new DynamicCommandExceptionType(id ->
                    Component.translatable("commands.pufferfish_please.gene.unknown_trait", id)).create(traitName);
        }
        return editGenes(source, entities, genes -> genes.withRecessive(trait, true),
                count -> Component.translatable("commands.pufferfish_please.gene.set_recessive", count, trait.displayName()));
    }

    /// Reveals hidden recessive traits across selected targets.
    private static int geneReveal(CommandSourceStack source, Collection<? extends Entity> entities)
            throws CommandSyntaxException {
        return editGenes(source, entities, PufferfishGenes::revealed,
                count -> Component.translatable("commands.pufferfish_please.gene.reveal", count));
    }

    /// Sets or clears the ancient-pearl lineage lock across selected targets.
    private static int geneLock(CommandSourceStack source, Collection<? extends Entity> entities, boolean locked)
            throws CommandSyntaxException {
        return editGenes(source, entities, genes -> genes.withLineageLocked(locked),
                count -> Component.translatable("commands.pufferfish_please.gene.lock", count, Boolean.toString(locked)));
    }

    /// Clears all non-default genes across selected targets.
    private static int geneClear(CommandSourceStack source, Collection<? extends Entity> entities)
            throws CommandSyntaxException {
        return editGenes(source, entities, ignored -> PufferfishGenes.DEFAULT,
                count -> Component.translatable("commands.pufferfish_please.gene.clear", count));
    }

    /// Validates all targets before mutating genomes in place.
    private static int editGenes(CommandSourceStack source, Collection<? extends Entity> entities,
                                 UnaryOperator<PufferfishGenes> mutator,
                                 IntFunction<Component> message) throws CommandSyntaxException {
        var edits = new ArrayList<PufferfishCommands.Target>();
        for (var entity : entities) {
            var target = PufferfishCommands.Target.read(entity);
            if (target.item().getCount() != 1) throw PufferfishCommands.STACKED_ITEM.create(entity.getDisplayName());
            var updated = mutator.apply(PufferfishGenes.of(target.fish()));
            PufferfishGenes.set(target.fish(), updated);
            edits.add(target);
        }
        edits.forEach(PufferfishCommands.Target::apply);
        source.sendSuccess(() -> message.apply(edits.size()), true);
        return edits.size();
    }
}
