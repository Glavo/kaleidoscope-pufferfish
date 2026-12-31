// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.weather;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.SleepFinishedTimeEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.glavo.mcmod.pufferfish.PufferfishColors;
import org.glavo.mcmod.pufferfish.PufferfishCultivation;
import org.glavo.mcmod.pufferfish.PufferfishDurability;
import org.glavo.mcmod.pufferfish.PufferfishItems;
import org.glavo.mcmod.pufferfish.PufferfishLevel;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.shoal.PelagicShoal;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Coordinates custom weather overlays, networking, rain spawning, fishing bonuses, and gameplay modifiers.
@NotNullByDefault
public final class PufferfishWeather {
    /// Entity registry holder for falling rain pufferfish.
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, PufferfishPlease.MODID);
    /// Damage type key for volatile Pufferfish Rain bursts.
    public static final ResourceKey<DamageType> RAIN_BURST_DAMAGE_TYPE =
            ResourceKey.create(Registries.DAMAGE_TYPE, PufferfishPlease.id("pufferfish_rain_burst"));
    /// Entity type for falling pufferfish drops spawned by Pufferfish Rain.
    public static final DeferredHolder<EntityType<?>, EntityType<RainPufferfish>> RAIN_PUFFERFISH =
            ENTITIES.register("rain_pufferfish", () -> EntityType.Builder.<RainPufferfish>of(
                    RainPufferfish::new, MobCategory.MISC)
                    .sized(0.55F, 0.55F)
                    .clientTrackingRange(6)
                    .updateInterval(2)
                    .noSave()
                    .build(PufferfishPlease.id("rain_pufferfish").toString()));

    /// Client-side lookup installed during client init to query interpolated state without dist coupling.
    private static Function<ResourceKey<Level>, PufferfishWeatherType> clientActiveLookup = ignored -> PufferfishWeatherType.NONE;
    /// Client-side lookup returning current display weather intensity.
    private static Function<ResourceKey<Level>, Float> clientIntensityLookup = ignored -> 0.0F;

    /// Prevents instantiation of the weather manager.
    private PufferfishWeather() {}

    /// Registers entities, payload handlers, and server weather event listeners.
    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
        bus.addListener(WeatherSyncPayload::register);
        NeoForge.EVENT_BUS.addListener(PufferfishWeather::tickLevel);
        NeoForge.EVENT_BUS.addListener(PufferfishWeather::sleepFinished);
        NeoForge.EVENT_BUS.addListener(PufferfishWeather::playerLoggedIn);
        NeoForge.EVENT_BUS.addListener(PufferfishWeather::playerChangedDimension);
        NeoForge.EVENT_BUS.addListener(PufferfishWeather::playerRespawn);
        NeoForge.EVENT_BUS.addListener(PufferfishWeather::itemFished);
    }

    /// Installs client-side state queries during client initialization.
    public static void setClientStateLookups(
            Function<ResourceKey<Level>, PufferfishWeatherType> activeLookup,
            Function<ResourceKey<Level>, Float> intensityLookup) {
        clientActiveLookup = activeLookup;
        clientIntensityLookup = intensityLookup;
    }

    /// Returns whether this dimension participates in custom weather overlays.
    public static boolean isManagedDimension(ResourceKey<Level> dimension) {
        return dimension == Level.OVERWORLD || dimension == PelagicShoal.LEVEL;
    }

    /// Shared horizontal gust for gliders during a squall.
    public static Vec3 squallWind(Level level) {
        if (!isActive(level, PufferfishWeatherType.ABYSSAL_SQUALL)) return Vec3.ZERO;
        long time = level.getGameTime();
        return new Vec3(Math.sin(time * 0.04) * 0.025, 0, Math.cos(time * 0.03) * 0.018);
    }

    /// Returns whether the specified custom weather is currently active in the given level.
    public static boolean isActive(Level level, PufferfishWeatherType type) {
        if (type == PufferfishWeatherType.NONE) return false;
        if (!isManagedDimension(level.dimension())) return false;
        if (level instanceof ServerLevel server) {
            return PufferfishWeatherData.get(server).activeType() == type;
        }
        return clientActiveLookup.apply(level.dimension()) == type;
    }

    /// Returns the currently active weather type in the supplied level.
    public static PufferfishWeatherType activeType(Level level) {
        if (!isManagedDimension(level.dimension())) return PufferfishWeatherType.NONE;
        if (level instanceof ServerLevel server) {
            return PufferfishWeatherData.get(server).activeType();
        }
        return clientActiveLookup.apply(level.dimension());
    }

    /// Returns the current overlay transition intensity (0..1) in the supplied level.
    public static float intensity(Level level) {
        if (!isManagedDimension(level.dimension())) return 0.0F;
        if (level instanceof ServerLevel server) {
            return PufferfishWeatherData.get(server).intensity();
        }
        return clientIntensityLookup.apply(level.dimension());
    }

    /// Returns whether the given position is open to the sky using the immediate motion-blocking heightmap.
    public static boolean isSkyExposed(Level level, BlockPos pos) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) <= pos.getY() + 1;
    }

    /// Returns the copper oxidation speed multiplier at the given exposed position.
    public static float oxidationMultiplier(Level level, BlockPos pos) {
        if (!isSkyExposed(level, pos)) return 1.0F;
        var active = activeType(level);
        if (active == PufferfishWeatherType.PUFFERFISH_RAIN) return 2.5F;
        if (active == PufferfishWeatherType.BRINE_MIST) return 2.0F;
        return 1.0F;
    }

    /// Returns the chariot tire-wear distance multiplier at the given position (0.7x during sky-exposed Brine Mist).
    public static float tireWearMultiplier(Level level, BlockPos pos) {
        return isActive(level, PufferfishWeatherType.BRINE_MIST) && isSkyExposed(level, pos) ? 0.70F : 1.0F;
    }

    /// Returns whether Channeling may trigger unconditionally during this level's weather.
    public static boolean allowsChanneling(ServerLevel level) {
        return level.isThundering() || isActive(level, PufferfishWeatherType.ABYSSAL_SQUALL);
    }

    /// Returns the cultivation and awakening bonus multiplier for the given level.
    public static double cultivationMultiplier(Level level) {
        return isActive(level, PufferfishWeatherType.STARLIGHT_TIDE) ? 1.5 : 1.0;
    }

    /// Returns the material-fish rarity divisor (2x faster spawns during Brine Mist or Abyssal Squall).
    public static int rarityDivisor(Level level) {
        var active = activeType(level);
        return (active == PufferfishWeatherType.BRINE_MIST || active == PufferfishWeatherType.ABYSSAL_SQUALL) ? 2 : 1;
    }

    /// Returns the natural cultivation-rank roll multiplier during Brine Mist or Starlight Tide.
    public static double naturalTraitMultiplier(Level level) {
        var active = activeType(level);
        return (active == PufferfishWeatherType.BRINE_MIST || active == PufferfishWeatherType.STARLIGHT_TIDE) ? 1.5 : 1.0;
    }

    /// Sets the weather overlay on a server level, optionally forcing vanilla rain for Pufferfish Rain.
    public static void setWeather(ServerLevel level, PufferfishWeatherType type, int durationTicks) {
        var data = PufferfishWeatherData.get(level);
        data.start(type, durationTicks);
        if (type == PufferfishWeatherType.PUFFERFISH_RAIN && level.dimension() == Level.OVERWORLD && !level.isRaining()) {
            level.setWeatherParameters(0, Math.max(durationTicks, 600), true, false);
        }
        broadcast(level, data);
    }

    /// Clears the active weather overlay on a server level and starts fading out.
    public static void clearWeather(ServerLevel level) {
        var data = PufferfishWeatherData.get(level);
        data.clear();
        data.beginCooldown(level.random);
        broadcast(level, data);
    }

    /// Constructs the damage source used by falling rain pufferfish bursts and bonks.
    public static DamageSource rainDamageSource(ServerLevel server, Vec3 center) {
        return new DamageSource(
                server.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(RAIN_BURST_DAMAGE_TYPE),
                null, null, center);
    }

    /// Advances the dimension weather state machine and schedules falling rain fish drops.
    private static void tickLevel(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (!isManagedDimension(level.dimension())) return;
        var data = PufferfishWeatherData.get(level);
        if (data.tick(level)) {
            broadcast(level, data);
        }
        if (data.activeType() == PufferfishWeatherType.PUFFERFISH_RAIN
                && level.dimension() == Level.OVERWORLD
                && level.getGameTime() % 20L == 0L) {
            spawnRainDrops(level);
        }
    }

    /// Spawns falling pufferfish around deduplicated eligible players without exceeding the local entity cap.
    private static void spawnRainDrops(ServerLevel level) {
        int cap = PufferfishWeatherConfig.value(PufferfishWeatherConfig.RAIN_ENTITY_CAP);
        double spawnChance = PufferfishWeatherConfig.value(PufferfishWeatherConfig.RAIN_SPAWN_CHANCE);
        double volatileChance = PufferfishWeatherConfig.value(PufferfishWeatherConfig.RAIN_VOLATILE_CHANCE);
        List<ServerPlayer> anchors = new ArrayList<>();
        for (var player : level.players()) {
            if (player.isSpectator()) continue;
            // Deduplicate players standing within 48 blocks so crowds do not multiply drop density.
            boolean clustered = anchors.stream().anyMatch(other -> other.distanceToSqr(player) <= 48.0 * 48.0);
            if (!clustered) anchors.add(player);
        }
        for (var anchor : anchors) {
            if (level.random.nextDouble() >= spawnChance) continue;
            if (countNearbyFish(level, anchor.position(), 48.0) >= cap) continue;
            double angle = level.random.nextDouble() * Math.PI * 2.0;
            double dist = 8.0 + level.random.nextDouble() * 24.0;
            int x = (int) Math.floor(anchor.getX() + Math.cos(angle) * dist);
            int z = (int) Math.floor(anchor.getZ() + Math.sin(angle) * dist);
            int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            var groundPos = new BlockPos(x, groundY, z);
            if (!level.canSeeSky(groundPos)) continue;
            if (level.getBiome(groundPos).value().getPrecipitationAt(groundPos) != Biome.Precipitation.RAIN) continue;
            double spawnY = Math.min(level.getMaxBuildHeight() - 2.0, anchor.getY() + 24.0 + level.random.nextDouble() * 10.0);
            var drop = RAIN_PUFFERFISH.get().create(level);
            if (drop == null) continue;
            drop.setPos(x + 0.5, spawnY, z + 0.5);
            drop.setDeltaMovement((level.random.nextDouble() - 0.5) * 0.08, -0.1, (level.random.nextDouble() - 0.5) * 0.08);
            drop.setFish(sampleRainFish(level.random));
            drop.setVolatile(level.random.nextDouble() < volatileChance);
            level.addFreshEntity(drop);
        }
    }

    /// Counts live and falling pufferfish within a radius around the given center point.
    public static int countNearbyFish(ServerLevel level, Vec3 center, double radius) {
        var box = new AABB(center, center).inflate(radius);
        int live = level.getEntitiesOfClass(Pufferfish.class, box, Entity -> true).size();
        int falling = level.getEntitiesOfClass(RainPufferfish.class, box, Entity -> true).size();
        return live + falling;
    }

    /// Samples a pufferfish drop using the weighted rain table and natural rank odds.
    public static ItemStack sampleRainFish(RandomSource random) {
        int roll = random.nextInt(100);
        ItemStack stack;
        if (roll < 55) {
            stack = PufferfishColors.dye(new ItemStack(Items.PUFFERFISH), DyeColor.byId(random.nextInt(16)));
        } else if (roll < 75) {
            stack = new ItemStack(Items.PUFFERFISH);
        } else if (roll < 87) {
            stack = new ItemStack(PufferfishItems.COPPER_VARIANTS.get(random.nextInt(3)).get());
        } else if (roll < 94) {
            stack = new ItemStack(PufferfishItems.IRON.get());
        } else if (roll < 98) {
            stack = new ItemStack(PufferfishItems.GOLDEN.get());
        } else {
            stack = new ItemStack(PufferfishItems.DIAMOND.get());
        }
        int rankRoll = random.nextInt(500);
        @Nullable PufferfishLevel rank = rankRoll < 50 ? PufferfishLevel.LEVEL_1
                : rankRoll < 60 ? PufferfishLevel.LEVEL_2
                : rankRoll == 60 ? PufferfishLevel.LEVEL_3 : null;
        if (rank != null) {
            PufferfishDurability.activate(stack);
            stack.set(PufferfishPlease.CULTIVATION.get(), new PufferfishCultivation(rank, random.nextDouble(), 0, 0));
        }
        return stack;
    }

    /// Clears active storms and overnight tides when players skip night by sleeping.
    private static void sleepFinished(SleepFinishedTimeEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (!PufferfishWeatherConfig.value(PufferfishWeatherConfig.CLEAR_ON_SLEEP)) return;
        if (!isManagedDimension(level.dimension())) return;
        var data = PufferfishWeatherData.get(level);
        var active = data.activeType();
        if (active == PufferfishWeatherType.PUFFERFISH_RAIN
                || active == PufferfishWeatherType.ABYSSAL_SQUALL
                || active == PufferfishWeatherType.STARLIGHT_TIDE) {
            clearWeather(level);
        }
    }

    /// Grants bonus dyed, copper, or golden pufferfish catches while fishing during Brine Mist.
    private static void itemFished(ItemFishedEvent event) {
        var player = event.getEntity();
        if (!(player.level() instanceof ServerLevel level)) return;
        if (!isActive(level, PufferfishWeatherType.BRINE_MIST)) return;
        double bonus = PufferfishWeatherConfig.value(PufferfishWeatherConfig.BRINE_MIST_FISHING_BONUS);
        if (level.random.nextDouble() >= bonus) return;
        int roll = level.random.nextInt(20);
        var catchStack = roll < 15
                ? PufferfishColors.dye(new ItemStack(Items.PUFFERFISH), DyeColor.byId(level.random.nextInt(16)))
                : roll < 18
                ? new ItemStack(PufferfishItems.COPPER.get())
                : new ItemStack(PufferfishItems.GOLDEN.get());
        var item = new ItemEntity(level, player.getX(), player.getY() + 0.5, player.getZ(), catchStack);
        item.setNoPickUpDelay();
        level.addFreshEntity(item);
    }

    /// Synchronizes current weather state when a player logs in.
    private static void playerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) syncTo(player);
    }

    /// Synchronizes current weather state when a player changes dimension.
    private static void playerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) syncTo(player);
    }

    /// Synchronizes current weather state after player respawn.
    private static void playerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) syncTo(player);
    }

    /// Sends the player's current dimension weather state to that client.
    public static void syncTo(ServerPlayer player) {
        var level = player.serverLevel();
        var payload = isManagedDimension(level.dimension())
                ? PufferfishWeatherData.get(level).toPayload(level)
                : new WeatherSyncPayload(level.dimension(), PufferfishWeatherType.NONE, PufferfishWeatherType.NONE, 0.0F, 0);
        PacketDistributor.sendToPlayer(player, payload);
    }

    /// Broadcasts the dimension's weather overlay state to all players inside that dimension.
    public static void broadcast(ServerLevel level, PufferfishWeatherData data) {
        PacketDistributor.sendToPlayersInDimension(level, data.toPayload(level));
    }
}
