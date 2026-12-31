// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import java.util.ArrayList;
import java.util.Collection;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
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

/// Operator commands for live pufferfish or players' main-hand cultivation data.
public final class PufferfishCommands {
    private static final DynamicCommandExceptionType UNSUPPORTED_ITEM = error("unsupported_item");
    private static final DynamicCommandExceptionType UNSUPPORTED_ENTITY = error("unsupported_entity");
    private static final DynamicCommandExceptionType INVALID_BUCKET = error("invalid_bucket");
    private static final DynamicCommandExceptionType STACKED_ITEM = error("stacked_item");
    private static final DynamicCommandExceptionType UNAWAKENED_EXPERIENCE = error("unawakened_experience");
    private static final DynamicCommandExceptionType RANK_ONLY = error("rank_only");

    private PufferfishCommands() {}

    private static DynamicCommandExceptionType error(String name) {
        return new DynamicCommandExceptionType(player -> Component.translatable("commands.pufferfish_please." + name, player));
    }

    public static void register(RegisterCommandsEvent event) {
        var root = Commands.literal("pufferfish").requires(source -> source.hasPermission(2));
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
        root.then(Commands.literal("weather")
                .then(Commands.literal("query").executes(context -> weatherQuery(context.getSource())))
                .then(Commands.literal("clear").executes(context -> weatherClear(context.getSource())))
                .then(Commands.literal("set").then(Commands.argument("type", StringArgumentType.word())
                        .suggests((context, builder) -> {
                            for (var type : org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType.values()) {
                                if (type == org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType.NONE) continue;
                                if (type.getSerializedName().startsWith(builder.getRemaining())) {
                                    builder.suggest(type.getSerializedName(), type.displayName());
                                }
                            }
                            return builder.buildFuture();
                        })
                        .executes(context -> weatherSet(context.getSource(), StringArgumentType.getString(context, "type"), 300))
                        .then(Commands.argument("durationSeconds", IntegerArgumentType.integer(1, 36000))
                                .executes(context -> weatherSet(context.getSource(),
                                        StringArgumentType.getString(context, "type"),
                                        IntegerArgumentType.getInteger(context, "durationSeconds")))))));
        root.then(Commands.literal("gene")
                .then(Commands.literal("query").then(Commands.argument("target", EntityArgument.entity())
                        .executes(context -> geneQuery(context.getSource(), EntityArgument.getEntity(context, "target")))))
                .then(Commands.literal("clear").then(Commands.argument("targets", EntityArgument.entities())
                        .executes(context -> geneClear(context.getSource(), EntityArgument.getEntities(context, "targets")))))
                .then(Commands.literal("reveal").then(Commands.argument("targets", EntityArgument.entities())
                        .executes(context -> geneReveal(context.getSource(), EntityArgument.getEntities(context, "targets")))))
                .then(Commands.literal("lock").then(Commands.argument("targets", EntityArgument.entities())
                        .then(Commands.argument("locked", com.mojang.brigadier.arguments.BoolArgumentType.bool())
                                .executes(context -> geneLock(context.getSource(),
                                        EntityArgument.getEntities(context, "targets"),
                                        com.mojang.brigadier.arguments.BoolArgumentType.getBool(context, "locked"))))))
                .then(Commands.literal("set").then(Commands.argument("targets", EntityArgument.entities())
                        .then(Commands.literal("body").then(Commands.argument("body", StringArgumentType.word())
                                .suggests((context, builder) -> {
                                    for (var body : org.glavo.mcmod.pufferfish.genetics.PufferfishBodyGene.values()) {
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
                                .suggests(PufferfishCommands::suggestTraits)
                                .executes(context -> geneSetRecessive(context.getSource(),
                                        EntityArgument.getEntities(context, "targets"),
                                        StringArgumentType.getString(context, "trait")))))))
                .then(Commands.literal("add").then(Commands.argument("targets", EntityArgument.entities())
                        .then(Commands.argument("trait", StringArgumentType.word())
                                .suggests(PufferfishCommands::suggestTraits)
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
                                .suggests(PufferfishCommands::suggestTraits)
                                .executes(context -> geneRemoveTrait(context.getSource(),
                                        EntityArgument.getEntities(context, "targets"),
                                        StringArgumentType.getString(context, "trait")))))));
        root.then(Commands.literal("duel")
                .then(Commands.literal("start")
                        .then(Commands.argument("red", EntityArgument.entity())
                                .then(Commands.argument("blue", EntityArgument.entity())
                                        .executes(context -> duelStart(context.getSource(),
                                                EntityArgument.getEntity(context, "red"),
                                                EntityArgument.getEntity(context, "blue"),
                                                org.glavo.mcmod.pufferfish.duel.PufferfishDuelMode.COMBAT))
                                        .then(Commands.argument("mode", StringArgumentType.word())
                                                .suggests((context, builder) -> {
                                                    for (var mode : org.glavo.mcmod.pufferfish.duel.PufferfishDuelMode.values()) {
                                                        if (mode.getSerializedName().startsWith(builder.getRemaining())) {
                                                            builder.suggest(mode.getSerializedName(), mode.displayName());
                                                        }
                                                    }
                                                    return builder.buildFuture();
                                                })
                                                .executes(context -> {
                                                    String modeName = StringArgumentType.getString(context, "mode");
                                                    var mode = org.glavo.mcmod.pufferfish.duel.PufferfishDuelMode.byName(modeName);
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
        event.getDispatcher().register(root);
    }

    /// Starts a non-lethal duel between two distinct living pufferfish entities.
    private static int duelStart(CommandSourceStack source, Entity redEntity, Entity blueEntity,
                                 org.glavo.mcmod.pufferfish.duel.PufferfishDuelMode mode) throws CommandSyntaxException {
        if (!(redEntity instanceof Pufferfish red)) throw UNSUPPORTED_ENTITY.create(redEntity.getDisplayName());
        if (!(blueEntity instanceof Pufferfish blue)) throw UNSUPPORTED_ENTITY.create(blueEntity.getDisplayName());
        if (!org.glavo.mcmod.pufferfish.duel.PufferfishDuels.startDuel(source.getLevel(), red, blue, mode, false, null)) {
            throw new com.mojang.brigadier.exceptions.SimpleCommandExceptionType(
                    Component.translatable("message.pufferfish_please.duel_invalid_fighter")).create();
        }
        source.sendSuccess(() -> Component.translatable("commands.pufferfish_please.duel.started",
                red.getDisplayName(), blue.getDisplayName(), mode.displayName()), true);
        return 1;
    }

    /// Stops any active duel involving the specified pufferfish entity.
    private static int duelStop(CommandSourceStack source, Entity entity) throws CommandSyntaxException {
        if (!(entity instanceof Pufferfish fish)) throw UNSUPPORTED_ENTITY.create(entity.getDisplayName());
        boolean stopped = org.glavo.mcmod.pufferfish.duel.PufferfishDuels.stopDuel(source.getLevel(), fish, true);
        source.sendSuccess(() -> Component.translatable(stopped
                ? "commands.pufferfish_please.duel.stopped"
                : "commands.pufferfish_please.duel.not_dueling", fish.getDisplayName()), true);
        return stopped ? 1 : 0;
    }

    /// Queries the persistent duel win/loss/streak record on a live or held pufferfish.
    private static int duelRecordQuery(CommandSourceStack source, Entity entity) throws CommandSyntaxException {
        var target = Target.read(entity);
        var record = org.glavo.mcmod.pufferfish.duel.PufferfishDuelRecord.of(target.fish);
        source.sendSuccess(() -> Component.translatable("commands.pufferfish_please.duel.record_query",
                target.description(), record.wins(), record.losses(), record.streak(), record.bestStreak()), false);
        return record.wins();
    }

    /// Clears duel records across all selected pufferfish targets.
    private static int duelRecordClear(CommandSourceStack source, Collection<? extends Entity> entities)
            throws CommandSyntaxException {
        var edits = new ArrayList<Target>();
        for (var entity : entities) {
            var target = Target.read(entity);
            if (target.item.getCount() != 1) throw STACKED_ITEM.create(entity.getDisplayName());
            org.glavo.mcmod.pufferfish.duel.PufferfishDuelRecord.set(target.fish,
                    org.glavo.mcmod.pufferfish.duel.PufferfishDuelRecord.EMPTY);
            edits.add(target);
        }
        edits.forEach(Target::apply);
        source.sendSuccess(() -> Component.translatable("commands.pufferfish_please.duel.record_clear", edits.size()), true);
        return edits.size();
    }

    /// Suggests all registered functional pufferfish gene trait IDs.
    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggestTraits(
            com.mojang.brigadier.context.CommandContext<CommandSourceStack> context,
            com.mojang.brigadier.suggestion.SuggestionsBuilder builder) {
        for (var trait : org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.values()) {
            if (trait.getSerializedName().startsWith(builder.getRemaining())) {
                builder.suggest(trait.getSerializedName(), trait.displayName());
            }
        }
        return builder.buildFuture();
    }

    /// Queries the full genome of a live pufferfish or held pufferfish item.
    private static int geneQuery(CommandSourceStack source, Entity entity) throws CommandSyntaxException {
        var target = Target.read(entity);
        var genes = org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.of(target.fish);
        var parts = new ArrayList<Component>();
        parts.add(genes.body().displayName());
        for (var allele : genes.traits()) {
            parts.add(allele.trait().displayName(allele.grade()));
        }
        if (genes.recessive() != null) {
            parts.add(Component.translatable("commands.pufferfish_please.gene.recessive", genes.recessive().displayName()));
        }
        if (genes.lineageLocked()) parts.add(Component.translatable("tooltip.pufferfish_please.gene_locked"));
        var summary = net.minecraft.network.chat.ComponentUtils.formatList(parts, Component.literal(" | "));
        source.sendSuccess(() -> Component.translatable("commands.pufferfish_please.gene.query",
                target.description(), summary), false);
        return 1;
    }

    /// Updates the body gene across all selected pufferfish targets.
    private static int geneSetBody(CommandSourceStack source, Collection<? extends Entity> entities, String bodyName)
            throws CommandSyntaxException {
        var body = org.glavo.mcmod.pufferfish.genetics.PufferfishBodyGene.byName(bodyName);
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
        var trait = org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.byName(traitName);
        if (trait == null) {
            throw new DynamicCommandExceptionType(id ->
                    Component.translatable("commands.pufferfish_please.gene.unknown_trait", id)).create(traitName);
        }
        var edits = new ArrayList<Target>();
        for (var entity : entities) {
            var target = Target.read(entity);
            if (target.item.getCount() != 1) throw STACKED_ITEM.create(entity.getDisplayName());
            var current = org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.of(target.fish);
            var conflict = current.conflictingTrait(trait);
            if (conflict != null) {
                throw new com.mojang.brigadier.exceptions.Dynamic2CommandExceptionType((a, b) ->
                        Component.translatable("commands.pufferfish_please.gene.conflict", a, b))
                        .create(trait.displayName(), conflict.displayName());
            }
            var updated = current.tryAddTrait(trait, grade);
            if (updated == null) {
                throw new com.mojang.brigadier.exceptions.SimpleCommandExceptionType(
                        Component.translatable("commands.pufferfish_please.gene.unknown_trait", traitName)).create();
            }
            org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.set(target.fish, updated);
            edits.add(target);
        }
        edits.forEach(Target::apply);
        source.sendSuccess(() -> Component.translatable("commands.pufferfish_please.gene.add_trait",
                edits.size(), trait.displayName(grade)), true);
        return edits.size();
    }

    /// Removes the specified dominant trait from all selected pufferfish targets.
    private static int geneRemoveTrait(CommandSourceStack source, Collection<? extends Entity> entities,
                                       String traitName) throws CommandSyntaxException {
        var trait = org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.byName(traitName);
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
        var trait = org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.byName(traitName);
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
        return editGenes(source, entities, org.glavo.mcmod.pufferfish.genetics.PufferfishGenes::revealed,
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
        return editGenes(source, entities, ignored -> org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.DEFAULT,
                count -> Component.translatable("commands.pufferfish_please.gene.clear", count));
    }

    /// Validates all targets before mutating genomes in place.
    private static int editGenes(CommandSourceStack source, Collection<? extends Entity> entities,
                                 java.util.function.UnaryOperator<org.glavo.mcmod.pufferfish.genetics.PufferfishGenes> mutator,
                                 java.util.function.IntFunction<Component> message) throws CommandSyntaxException {
        var edits = new ArrayList<Target>();
        for (var entity : entities) {
            var target = Target.read(entity);
            if (target.item.getCount() != 1) throw STACKED_ITEM.create(entity.getDisplayName());
            var updated = mutator.apply(org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.of(target.fish));
            org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.set(target.fish, updated);
            edits.add(target);
        }
        edits.forEach(Target::apply);
        source.sendSuccess(() -> message.apply(edits.size()), true);
        return edits.size();
    }

    private static int weatherQuery(CommandSourceStack source) {
        var level = source.getLevel();
        var data = org.glavo.mcmod.pufferfish.weather.PufferfishWeatherData.get(level);
        int seconds = data.remainingTicks() / 20;
        int percent = Math.round(data.intensity() * 100.0F);
        source.sendSuccess(() -> Component.translatable("commands.pufferfish_please.weather.query",
                data.activeType().displayName(), percent, seconds), false);
        return seconds;
    }

    private static int weatherSet(CommandSourceStack source, String name, int durationSeconds) throws CommandSyntaxException {
        var type = org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType.byName(name);
        if (type == null || type == org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType.NONE) {
            throw new DynamicCommandExceptionType(id ->
                    Component.translatable("commands.pufferfish_please.weather.unknown", id)).create(name);
        }
        var level = source.getLevel();
        org.glavo.mcmod.pufferfish.weather.PufferfishWeather.setWeather(level, type, durationSeconds * 20);
        source.sendSuccess(() -> Component.translatable("commands.pufferfish_please.weather.set",
                type.displayName(), durationSeconds), true);
        return durationSeconds;
    }

    private static int weatherClear(CommandSourceStack source) {
        var level = source.getLevel();
        org.glavo.mcmod.pufferfish.weather.PufferfishWeather.clearWeather(level);
        source.sendSuccess(() -> Component.translatable("commands.pufferfish_please.weather.clear"), true);
        return 1;
    }

    private static int query(CommandSourceStack source, Entity entity, Property property) throws CommandSyntaxException {
        var target = Target.read(entity);
        var cultivation = target.fish.get(PufferfishPlease.CULTIVATION.get());
        long value = cultivation == null ? 0 : property == Property.LEVEL ? cultivation.level().number() : cultivation.experience();
        if (PufferfishSkinBlock.isSkin(target.fish)) {
            if (property == Property.EXPERIENCE) throw RANK_ONLY.create(target.description());
            value = target.fish.getOrDefault(PufferfishPlease.SKIN_LEVEL.get(), PufferfishLevel.LEVEL_0).number();
        }
        long result = value;
        source.sendSuccess(() -> Component.translatable("commands.pufferfish_please.query." + property.key,
                target.description(), result, property.display(result)), false);
        return (int) Math.min(Integer.MAX_VALUE, value);
    }

    private static int set(CommandSourceStack source, Collection<? extends Entity> entities, Property property, long value) throws CommandSyntaxException {
        var edits = new ArrayList<Target>();
        for (var entity : entities) {
            var target = Target.read(entity);
            if (target.item.getCount() != 1) throw STACKED_ITEM.create(entity.getDisplayName());
            if (PufferfishSkinBlock.isSkin(target.fish)) {
                if (property == Property.EXPERIENCE) throw RANK_ONLY.create(target.description());
                PufferfishSkinBlock.setLevel(target.fish, PufferfishLevel.values()[(int) value]);
                edits.add(target);
                continue;
            }
            var previous = target.fish.get(PufferfishPlease.CULTIVATION.get());
            if (property == Property.LEVEL) {
                var level = PufferfishLevel.values()[(int) value];
                if (level == PufferfishLevel.LEVEL_0) {
                    target.fish.remove(PufferfishPlease.CULTIVATION.get());
                } else {
                    target.fish.set(PufferfishPlease.CULTIVATION.get(), new PufferfishCultivation(level,
                            previous == null ? 0.5 : previous.talent(), previous == null ? 0 : previous.experience(),
                            previous == null ? 0 : previous.totalExperience()));
                }
                PufferfishDurability.activate(target.fish);
            } else {
                if (previous == null) throw UNAWAKENED_EXPERIENCE.create(target.description());
                target.fish.set(PufferfishPlease.CULTIVATION.get(), new PufferfishCultivation(
                        previous.level(), previous.talent(), value, previous.totalExperience()));
            }
            edits.add(target);
        }
        // Validate every target before changing any item or entity.
        edits.forEach(Target::apply);
        if (edits.size() == 1) {
            source.sendSuccess(() -> Component.translatable("commands.pufferfish_please.set." + property.key + ".single",
                    edits.getFirst().description(), property.display(value)), true);
        } else {
            source.sendSuccess(() -> Component.translatable("commands.pufferfish_please.set." + property.key + ".multiple",
                    edits.size(), property.display(value)), true);
        }
        return edits.size();
    }

    private enum Property {
        LEVEL("level"), EXPERIENCE("experience");

        private final String key;

        Property(String key) { this.key = key; }

        Component display(long value) {
            return this == LEVEL ? PufferfishLevel.values()[(int) value].displayName() : Component.literal(Long.toString(value));
        }
    }

    private record Target(Entity entity, ItemStack item, ItemStack fish) {
        static Target read(Entity entity) throws CommandSyntaxException {
            if (entity instanceof Pufferfish live) {
                var fish = PufferfishData.copy(live);
                return new Target(live, fish, fish);
            }
            if (!(entity instanceof ServerPlayer player)) throw UNSUPPORTED_ENTITY.create(entity.getDisplayName());
            var item = player.getMainHandItem().copy();
            var variant = PufferfishVariant.of(item);
            if (item.isEmpty() || variant == null || item.getItem() instanceof SpawnEggItem) throw UNSUPPORTED_ITEM.create(player.getDisplayName());
            var fish = item;
            if (item.getItem() instanceof MobBucketItem) {
                var data = item.getOrDefault(DataComponents.BUCKET_ENTITY_DATA, CustomData.EMPTY).copyTag();
                fish = data.contains("Fish") ? ItemStack.parse(player.registryAccess(), data.get("Fish")).orElse(ItemStack.EMPTY) : variant.fish();
                if (fish.isEmpty() || !fish.is(variant.fishItem()) || fish.getCount() != 1) throw INVALID_BUCKET.create(player.getDisplayName());
            }
            return new Target(player, item, fish);
        }

        Component description() {
            return entity instanceof ServerPlayer
                    ? Component.translatable("commands.pufferfish_please.target.held", entity.getDisplayName(), item.getHoverName())
                    : Component.translatable("commands.pufferfish_please.target.entity", entity.getDisplayName());
        }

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
