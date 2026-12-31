// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeather;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeatherData;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Operator subcommands for querying, starting, and clearing custom pufferfish weather.
@NotNullByDefault
final class WeatherCommands {
    /// Static command builder only.
    private WeatherCommands() {}

    /// Attaches the `/pufferfish weather` subtree to the root command literal.
    static void register(LiteralArgumentBuilder<CommandSourceStack> root) {
        root.then(Commands.literal("weather")
                .then(Commands.literal("query").executes(context -> weatherQuery(context.getSource())))
                .then(Commands.literal("clear").executes(context -> weatherClear(context.getSource())))
                .then(Commands.literal("set").then(Commands.argument("type", StringArgumentType.word())
                        .suggests((context, builder) -> {
                            for (var type : PufferfishWeatherType.values()) {
                                if (type == PufferfishWeatherType.NONE) continue;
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
    }

    /// Reports the currently active weather type, intensity percentage, and remaining duration.
    private static int weatherQuery(CommandSourceStack source) {
        var level = source.getLevel();
        var data = PufferfishWeatherData.get(level);
        int seconds = data.remainingTicks() / 20;
        int percent = Math.round(data.intensity() * 100.0F);
        source.sendSuccess(() -> Component.translatable("commands.pufferfish_please.weather.query",
                data.activeType().displayName(), percent, seconds), false);
        return seconds;
    }

    /// Starts the specified custom weather event for the given duration in seconds.
    private static int weatherSet(CommandSourceStack source, String name, int durationSeconds) throws CommandSyntaxException {
        @Nullable var type = PufferfishWeatherType.byName(name);
        if (type == null || type == PufferfishWeatherType.NONE) {
            throw new DynamicCommandExceptionType(id ->
                    Component.translatable("commands.pufferfish_please.weather.unknown", id)).create(name);
        }
        PufferfishWeather.setWeather(source.getLevel(), type, durationSeconds * 20);
        source.sendSuccess(() -> Component.translatable("commands.pufferfish_please.weather.set",
                type.displayName(), durationSeconds), true);
        return durationSeconds;
    }

    /// Clears any active custom weather event in the source level.
    private static int weatherClear(CommandSourceStack source) {
        PufferfishWeather.clearWeather(source.getLevel());
        source.sendSuccess(() -> Component.translatable("commands.pufferfish_please.weather.clear"), true);
        return 1;
    }
}
