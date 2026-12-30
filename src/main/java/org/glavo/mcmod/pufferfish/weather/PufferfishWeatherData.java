// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.weather;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import org.glavo.mcmod.pufferfish.shoal.PelagicShoal;
import org.jetbrains.annotations.NotNullByDefault;

/// Persistent per-dimension weather overlay state machine with smooth fade-in and fade-out transitions.
@NotNullByDefault
public final class PufferfishWeatherData extends SavedData {
    /// SavedData file identifier inside each dimension's data directory.
    public static final String DATA_NAME = "pufferfish_please_weather";
    /// Smooth transition rate per tick (full fade over 100 ticks / 5 seconds).
    public static final float INTENSITY_STEP = 0.01F;
    /// Factory binding deserialization to SavedData storage.
    private static final SavedData.Factory<PufferfishWeatherData> FACTORY =
            new SavedData.Factory<>(PufferfishWeatherData::new, PufferfishWeatherData::load);

    /// Target active weather type (NONE when fading out or clear).
    private PufferfishWeatherType activeType = PufferfishWeatherType.NONE;
    /// Visual weather type retained until intensity reaches zero.
    private PufferfishWeatherType displayType = PufferfishWeatherType.NONE;
    /// Remaining duration ticks for the active weather overlay.
    private int remainingTicks;
    /// Cooldown ticks before natural weather selection may trigger again.
    private int cooldownTicks;
    /// Normalized transition intensity in range 0..1.
    private float intensity;
    /// Last observed vanilla rain state for rising-edge storm detection.
    private boolean wasRaining;
    /// Tracks whether the Pelagic Shoal was already in the dusk window on the previous tick.
    private boolean wasDusk;
    /// Game-tick counter controlling periodic sync heartbeats.
    private int ticksSinceSync;

    /// Creates a clear weather state.
    public PufferfishWeatherData() {}

    /// Fetches or initializes the saved weather state for the given server level.
    public static PufferfishWeatherData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    /// Restores persisted weather state from NBT.
    public static PufferfishWeatherData load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new PufferfishWeatherData();
        var active = PufferfishWeatherType.byName(tag.getString("ActiveType"));
        var display = PufferfishWeatherType.byName(tag.getString("DisplayType"));
        data.activeType = active == null ? PufferfishWeatherType.NONE : active;
        data.displayType = display == null ? data.activeType : display;
        data.remainingTicks = Math.max(0, tag.getInt("RemainingTicks"));
        data.cooldownTicks = Math.max(0, tag.getInt("CooldownTicks"));
        data.intensity = Mth.clamp(tag.getFloat("Intensity"), 0.0F, 1.0F);
        data.wasRaining = tag.getBoolean("WasRaining");
        data.wasDusk = tag.getBoolean("WasDusk");
        if (data.activeType == PufferfishWeatherType.NONE && data.intensity <= 0.0F) {
            data.displayType = PufferfishWeatherType.NONE;
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putString("ActiveType", activeType.getSerializedName());
        tag.putString("DisplayType", displayType.getSerializedName());
        tag.putInt("RemainingTicks", remainingTicks);
        tag.putInt("CooldownTicks", cooldownTicks);
        tag.putFloat("Intensity", intensity);
        tag.putBoolean("WasRaining", wasRaining);
        tag.putBoolean("WasDusk", wasDusk);
        return tag;
    }

    /// Returns the active target weather type.
    public PufferfishWeatherType activeType() {
        return activeType;
    }

    /// Returns the visual weather type currently fading or displayed.
    public PufferfishWeatherType displayType() {
        return displayType;
    }

    /// Returns remaining active duration ticks.
    public int remainingTicks() {
        return remainingTicks;
    }

    /// Returns remaining natural trigger cooldown ticks.
    public int cooldownTicks() {
        return cooldownTicks;
    }

    /// Returns current normalized intensity (0..1).
    public float intensity() {
        return intensity;
    }

    /// Forces a weather transition immediately (used by commands, tests, and natural triggers).
    public void start(PufferfishWeatherType type, int durationTicks) {
        if (type == PufferfishWeatherType.NONE) {
            clear();
            return;
        }
        if (displayType != type) {
            intensity = 0.0F;
        }
        activeType = type;
        displayType = type;
        remainingTicks = Math.max(1, durationTicks);
        setDirty();
    }

    /// Begins smoothly fading out the active weather overlay.
    public void clear() {
        if (activeType == PufferfishWeatherType.NONE) return;
        activeType = PufferfishWeatherType.NONE;
        remainingTicks = 0;
        setDirty();
    }

    /// Advances active timers, intensity interpolation, and natural weather rules; returns true when clients should sync.
    public boolean tick(ServerLevel level) {
        boolean shouldSync = false;
        float prevIntensity = intensity;
        var prevActive = activeType;
        var prevDisplay = displayType;

        if (cooldownTicks > 0) {
            cooldownTicks--;
        }

        if (activeType != PufferfishWeatherType.NONE) {
            // Stop Overworld Pufferfish Rain promptly if vanilla rain is cleared externally.
            if (activeType == PufferfishWeatherType.PUFFERFISH_RAIN
                    && level.dimension() == Level.OVERWORLD && !level.isRaining()) {
                beginCooldown(level.random);
                clear();
            } else if (--remainingTicks <= 0) {
                beginCooldown(level.random);
                clear();
            }
        }

        if (activeType != PufferfishWeatherType.NONE) {
            if (displayType != activeType) {
                displayType = activeType;
                intensity = 0.0F;
            }
            intensity = Math.min(1.0F, intensity + INTENSITY_STEP);
        } else {
            intensity = Math.max(0.0F, intensity - INTENSITY_STEP);
            if (intensity <= 0.0F) {
                displayType = PufferfishWeatherType.NONE;
            }
        }

        if (activeType == PufferfishWeatherType.NONE && cooldownTicks <= 0) {
            evaluateNaturalTriggers(level);
        }
        wasRaining = level.isRaining();
        long dayTime = Math.floorMod(level.getDayTime(), 24000L);
        wasDusk = dayTime >= 13000L && dayTime < 14000L;

        boolean thresholdCrossed = (prevIntensity == 0.0F && intensity > 0.0F)
                || (prevIntensity > 0.0F && intensity == 0.0F)
                || (prevIntensity < 1.0F && intensity >= 1.0F)
                || (prevIntensity >= 1.0F && intensity < 1.0F);
        if (activeType != prevActive || displayType != prevDisplay || thresholdCrossed) {
            shouldSync = true;
            ticksSinceSync = 0;
            setDirty();
        } else if (activeType != PufferfishWeatherType.NONE || displayType != PufferfishWeatherType.NONE) {
            if (++ticksSinceSync >= 40) {
                ticksSinceSync = 0;
                shouldSync = true;
            }
        }
        return shouldSync;
    }

    /// Evaluates natural weather triggers for the Overworld and Pelagic Shoal.
    private void evaluateNaturalTriggers(ServerLevel level) {
        if (level.players().isEmpty()) return;
        var dimension = level.dimension();
        var random = level.random;
        long dayTime = Math.floorMod(level.getDayTime(), 24000L);

        if (dimension == Level.OVERWORLD) {
            boolean raining = level.isRaining();
            if (!wasRaining && raining && PufferfishWeatherConfig.value(PufferfishWeatherConfig.PUFFERFISH_RAIN_ENABLED)
                    && random.nextDouble() < PufferfishWeatherConfig.value(PufferfishWeatherConfig.PUFFERFISH_RAIN_CHANCE)) {
                start(PufferfishWeatherType.PUFFERFISH_RAIN, 3600 + random.nextInt(3601));
                return;
            }
            boolean mistWindow = !raining && (dayTime >= 23000L || dayTime < 2000L || (dayTime >= 11500L && dayTime < 13800L));
            if (mistWindow && level.getGameTime() % 200L == 0L
                    && PufferfishWeatherConfig.value(PufferfishWeatherConfig.BRINE_MIST_ENABLED)
                    && random.nextDouble() < PufferfishWeatherConfig.value(PufferfishWeatherConfig.BRINE_MIST_CHANCE)) {
                start(PufferfishWeatherType.BRINE_MIST, 4800 + random.nextInt(4801));
            }
        } else if (dimension == PelagicShoal.LEVEL) {
            boolean dusk = dayTime >= 13000L && dayTime < 14000L;
            if (!wasDusk && dusk && PufferfishWeatherConfig.value(PufferfishWeatherConfig.STARLIGHT_TIDE_ENABLED)
                    && random.nextDouble() < PufferfishWeatherConfig.value(PufferfishWeatherConfig.STARLIGHT_TIDE_CHANCE)) {
                start(PufferfishWeatherType.STARLIGHT_TIDE, 6000 + random.nextInt(3601));
                return;
            }
            if (level.getGameTime() % 600L == 0L
                    && PufferfishWeatherConfig.value(PufferfishWeatherConfig.ABYSSAL_SQUALL_ENABLED)
                    && random.nextDouble() < PufferfishWeatherConfig.value(PufferfishWeatherConfig.ABYSSAL_SQUALL_CHANCE)) {
                start(PufferfishWeatherType.ABYSSAL_SQUALL, 3600 + random.nextInt(2401));
            }
        }
    }

    /// Assigns a randomized natural cooldown after a weather event ends.
    public void beginCooldown(RandomSource random) {
        int min = PufferfishWeatherConfig.value(PufferfishWeatherConfig.COOLDOWN_MIN_TICKS);
        int max = Math.max(min, PufferfishWeatherConfig.value(PufferfishWeatherConfig.COOLDOWN_MAX_TICKS));
        cooldownTicks = max > min ? min + random.nextInt(max - min + 1) : min;
        setDirty();
    }

    /// Creates a network payload snapshot for the supplied dimension.
    public WeatherSyncPayload toPayload(ServerLevel level) {
        return new WeatherSyncPayload(level.dimension(), activeType, displayType, intensity, remainingTicks);
    }

    /// Resets the cooldown timer directly (used by administrative commands or tests).
    public void resetCooldown() {
        cooldownTicks = 0;
        setDirty();
    }
}
