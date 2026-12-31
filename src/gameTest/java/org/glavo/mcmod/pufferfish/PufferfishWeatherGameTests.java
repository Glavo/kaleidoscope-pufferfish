// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.entity.ThrownPufferfish;
import org.glavo.mcmod.pufferfish.shoal.PelagicShoal;
import org.glavo.mcmod.pufferfish.shoal.TidalBlocks;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeather;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeatherData;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType;
import org.glavo.mcmod.pufferfish.weather.RainPufferfish;
import org.jetbrains.annotations.NotNullByDefault;

/// Server-side GameTests for weather state transitions, falling rain fish branches, and dimension bonuses.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class PufferfishWeatherGameTests {
    /// Prevents instantiation of the test holder.
    private PufferfishWeatherGameTests() {}

    /// Builds a flat stone floor inside the arena.
    private static void fillFloor(GameTestHelper helper, int minX, int minZ, int maxX, int maxZ) {
        for (var pos : BlockPos.betweenClosed(minX, 1, minZ, maxX, 1, maxZ)) {
            helper.setBlock(pos, Blocks.STONE);
        }
    }

    /// Resets a server level's custom weather state back to clear and zero intensity.
    private static void resetWeather(net.minecraft.server.level.ServerLevel level) {
        var data = PufferfishWeatherData.get(level);
        data.clear();
        while (data.intensity() > 0.0F) {
            data.tick(level);
        }
        data.resetCooldown();
    }

    /// Verifies state machine transitions, countdown expiry, SavedData persistence, commands, and dimension isolation.
    @GameTest(template = "empty", batch = "weather_cmd")
    public static void weatherStateMachineCommandsAndPersistence(GameTestHelper helper) {
        var overworld = helper.getLevel();
        var shoal = overworld.getServer().getLevel(PelagicShoal.LEVEL);
        helper.assertTrue(shoal != null, "Missing Pelagic Shoal dimension");
        try {
            resetWeather(overworld);
            resetWeather(shoal);

            // Commands set, query, and clear Overworld weather.
            var stack = overworld.getServer().createCommandSourceStack();
            var dispatcher = overworld.getServer().getCommands().getDispatcher();
            int setRes;
            int queryRes;
            try {
                setRes = dispatcher.execute("pufferfish weather set brine_mist 12", stack);
                queryRes = dispatcher.execute("pufferfish weather query", stack);
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException exception) {
                throw new IllegalStateException("Weather command failed", exception);
            }
            helper.assertTrue(setRes > 0 && PufferfishWeather.isActive(overworld, PufferfishWeatherType.BRINE_MIST),
                    "weather set command did not activate Brine Mist");
            helper.assertTrue(!PufferfishWeather.isActive(shoal, PufferfishWeatherType.BRINE_MIST),
                    "Overworld weather leaked into Pelagic Shoal");
            helper.assertTrue(queryRes == 12, "weather query returned wrong remaining seconds: " + queryRes);

            // Save and reload NBT preserving fields accurately.
            var saved = PufferfishWeatherData.get(overworld).save(new CompoundTag(), overworld.registryAccess());
            var loaded = PufferfishWeatherData.load(saved, overworld.registryAccess());
            helper.assertTrue(loaded.activeType() == PufferfishWeatherType.BRINE_MIST
                            && loaded.displayType() == PufferfishWeatherType.BRINE_MIST
                            && loaded.remainingTicks() == 240,
                    "SavedData lost weather fields during save/load");

            // Countdown expiry transitions back to NONE smoothly while retaining displayType during fade-out.
            resetWeather(overworld);
            PufferfishWeather.setWeather(overworld, PufferfishWeatherType.BRINE_MIST, 5);
            var data = PufferfishWeatherData.get(overworld);
            for (int i = 0; i < 5; i++) data.tick(overworld);
            helper.assertTrue(data.activeType() == PufferfishWeatherType.NONE
                            && data.displayType() == PufferfishWeatherType.BRINE_MIST
                            && data.intensity() > 0.0F,
                    "Expired weather did not fade out smoothly: active=" + data.activeType()
                            + ", display=" + data.displayType() + ", intensity=" + data.intensity());

            // Setting Starlight Tide in the Shoal leaves Overworld unaffected.
            PufferfishWeather.setWeather(shoal, PufferfishWeatherType.STARLIGHT_TIDE, 200);
            helper.assertTrue(PufferfishWeather.isActive(shoal, PufferfishWeatherType.STARLIGHT_TIDE)
                            && !PufferfishWeather.isActive(overworld, PufferfishWeatherType.STARLIGHT_TIDE),
                    "Shoal Starlight Tide did not stay isolated to its dimension");

            overworld.getServer().getCommands().performPrefixedCommand(stack, "pufferfish weather clear");
            helper.assertTrue(!PufferfishWeather.isActive(overworld, PufferfishWeatherType.BRINE_MIST),
                    "weather clear did not stop Overworld weather");
            helper.succeed();
        } finally {
            resetWeather(overworld);
            if (shoal != null) resetWeather(shoal);
        }
    }

    /// Verifies a volatile drop accelerates into shallow water and safely releases its fish.
    @GameTest(template = "chariot_arena", batch = "weather")
    public static void rainPufferfishWaterLandingSavesLiveFish(GameTestHelper helper) {
        var level = helper.getLevel();
        for (var pos : BlockPos.betweenClosed(0, 1, 0, 8, 2, 8)) {
            helper.setBlock(pos, pos.getY() == 1 ? Blocks.STONE : Blocks.WATER);
        }
        var center = helper.absolutePos(new BlockPos(4, 2, 4));
        var fishStack = PufferfishColors.dye(new ItemStack(Items.PUFFERFISH), DyeColor.CYAN);
        fishStack.set(PufferfishPlease.CULTIVATION.get(), new PufferfishCultivation(PufferfishLevel.LEVEL_2, 0.5, 0, 0));

        var drop = new RainPufferfish(PufferfishWeather.RAIN_PUFFERFISH.get(), level);
        drop.setPos(center.getX() + 0.5, center.getY() + 9.0, center.getZ() + 0.5);
        drop.setDeltaMovement(0.0, -0.1, 0.0);
        drop.setFish(fishStack);
        drop.setVolatile(true);
        level.addFreshEntity(drop);

        var bystander = helper.spawn(EntityType.VILLAGER, new BlockPos(5, 2, 4));
        bystander.setNoAi(true);
        float hp = bystander.getHealth();

        // Fall eight blocks into a single layer of water without skipping the surface.
        int ticks = 0;
        while (!drop.isRemoved() && ticks < 17) {
            drop.tick();
            ticks++;
        }
        helper.assertTrue(drop.isRemoved() && ticks >= 14, "Expected water landing in 14–17 ticks, got " + ticks);
        var live = level.getEntitiesOfClass(Pufferfish.class, new AABB(center).inflate(2.0));
        helper.assertTrue(live.size() == 1
                        && PufferfishColors.get(PufferfishData.stored(live.getFirst())) == DyeColor.CYAN
                        && PufferfishData.stored(live.getFirst()).get(PufferfishPlease.CULTIVATION.get()).level() == PufferfishLevel.LEVEL_2,
                "Volatile drop entering water did not turn into a live fish with preserved components");
        helper.assertTrue(bystander.getHealth() == hp && bystander.getActiveEffects().isEmpty(),
                "Water landing triggered explosion damage or poison");
        helper.succeed();
    }

    /// Verifies volatile land bursts damage vulnerable targets while sparing cats, fish, headgear, and fish shields.
    @GameTest(template = "chariot_arena", batch = "weather")
    public static void rainPufferfishVolatileBurstProtectionsAndDrop(GameTestHelper helper) {
        var level = helper.getLevel();
        fillFloor(helper, 0, 0, 10, 10);
        var pos = helper.absolutePos(new BlockPos(5, 2, 5));

        var victim = helper.spawn(EntityType.VILLAGER, new BlockPos(6, 2, 5));
        victim.setNoAi(true);
        var hatted = helper.spawn(EntityType.ZOMBIE, new BlockPos(4, 2, 5));
        hatted.setNoAi(true);
        hatted.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.PUFFERFISH));
        var shielded = helper.makeMockPlayer(GameType.SURVIVAL);
        shielded.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 1.5);
        shielded.setNoGravity(true);
        level.addFreshEntity(shielded);
        var shield = new ItemStack(PufferfishShields.VARIANTS.get("pufferfish_skin_shield").get());
        shielded.setItemInHand(InteractionHand.OFF_HAND, shield);
        shield.use(level, shielded, InteractionHand.OFF_HAND);
        for (int i = 0; i < 6; i++) shielded.tick();
        helper.assertTrue(shielded.isBlocking(), "Mock player did not raise pufferfish skin shield");
        float shieldedHp = shielded.getHealth();
        int shieldBefore = shield.getDamageValue();
        // Verify active blocking absorbs the blast and consumes durability.
        var cat = helper.spawn(EntityType.CAT, new BlockPos(5, 2, 4));
        cat.setNoAi(true);
        var fish = helper.spawn(EntityType.PUFFERFISH, new BlockPos(5, 2, 6));
        fish.setNoAi(true);

        float victimHp = victim.getHealth();
        float hattedHp = hatted.getHealth();
        float catHp = cat.getHealth();
        float fishHp = fish.getHealth();

        var drop = PufferfishWeather.RAIN_PUFFERFISH.get().create(level);
        helper.assertTrue(drop != null, "Failed to create RainPufferfish");
        drop.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        drop.setFish(new ItemStack(PufferfishItems.IRON.get()));
        drop.setVolatile(true);
        level.addFreshEntity(drop);

        drop.resolveImpact(level, false);
        shielded.discard();
        helper.assertTrue(level.getBlockState(pos.below()).is(Blocks.STONE), "Volatile burst broke floor block");
        helper.assertTrue(victim.getHealth() < victimHp
                        && (victim.hasEffect(MobEffects.POISON) || victim.hasEffect(PufferfishEffects.LETHAL_TOXIN)),
                "Volatile burst did not damage and poison vulnerable villager");
        helper.assertTrue(hatted.getHealth() == hattedHp && hatted.getActiveEffects().isEmpty(),
                "Pufferfish headgear failed to protect against volatile rain burst");
        helper.assertTrue(shielded.getHealth() == shieldedHp && shielded.getActiveEffects().isEmpty()
                        && shield.getDamageValue() == shieldBefore + 1,
                "Blocking with pufferfish skin shield failed to absorb rain burst");
        helper.assertTrue(cat.getHealth() == catHp && cat.getActiveEffects().isEmpty(),
                "Volatile rain burst harmed or poisoned a cat");
        helper.assertTrue(fish.getHealth() == fishHp,
                "Volatile rain burst harmed a living pufferfish");

        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(4.0));
        helper.assertTrue(drops.stream().anyMatch(e -> e.getItem().is(PufferfishItems.IRON.get())
                        && e.getItem().getDamageValue() >= e.getItem().getMaxDamage() - Math.max(1, e.getItem().getMaxDamage() / 10)),
                "Volatile burst did not drop fish near breakage");
        helper.succeed();
    }

    /// Verifies non-volatile land drops spawn a flopping live fish preserving data and count toward the nearby cap.
    @GameTest(template = "chariot_arena", batch = "weather")
    public static void rainPufferfishSafeLandFlopAndCap(GameTestHelper helper) {
        var level = helper.getLevel();
        fillFloor(helper, 0, 0, 8, 8);
        var pos = helper.absolutePos(new BlockPos(4, 2, 4));
        var dyed = PufferfishColors.dye(new ItemStack(Items.PUFFERFISH), DyeColor.ORANGE);

        var drop = PufferfishWeather.RAIN_PUFFERFISH.get().create(level);
        helper.assertTrue(drop != null, "Failed to create RainPufferfish");
        drop.setPos(pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5);
        drop.setFish(dyed);
        drop.setVolatile(false);
        level.addFreshEntity(drop);

        drop.resolveImpact(level, false);
        var live = level.getEntitiesOfClass(Pufferfish.class, new AABB(pos).inflate(3.0));
        helper.assertTrue(live.size() == 1 && PufferfishColors.get(PufferfishData.stored(live.getFirst())) == DyeColor.ORANGE,
                "Non-volatile rain fish did not spawn as a live dyed pufferfish");
        helper.assertTrue(PufferfishWeather.countNearbyFish(level, pos.getCenter(), 10.0) >= 1,
                "Nearby fish cap counter missed spawned live fish");
        helper.succeed();
    }

    /// Verifies weather multipliers for oxidation and chariot tire wear respect sky exposure.
    @GameTest(template = "empty", batch = "weather_mod")
    public static void brineMistAndRainModifiers(GameTestHelper helper) {
        var level = helper.getLevel();
        // Place probes above the GameTest enclosure barrier lid and clean up afterwards.
        var exposed = helper.absolutePos(new BlockPos(2, 10, 2));
        var roofed = helper.absolutePos(new BlockPos(0, 10, 0));
        var roofBlock = roofed.above(2);
        var previousRoof = level.getBlockState(roofBlock);
        level.setBlock(roofBlock, Blocks.STONE.defaultBlockState(), 3);
        try {
            PufferfishWeather.setWeather(level, PufferfishWeatherType.BRINE_MIST, 200);
            helper.assertTrue(Math.abs(PufferfishWeather.tireWearMultiplier(level, exposed) - 0.70F) < 0.001F,
                    "Expected 0.70 tire wear multiplier under sky-exposed Brine Mist");
            helper.assertTrue(Math.abs(PufferfishWeather.oxidationMultiplier(level, exposed) - 2.0F) < 0.001F,
                    "Expected 2.0 oxidation multiplier under sky-exposed Brine Mist");
            helper.assertTrue(Math.abs(PufferfishWeather.tireWearMultiplier(level, roofed) - 1.0F) < 0.001F,
                    "Roofed area should not receive Brine Mist tire wear bonus");
            helper.assertTrue(PufferfishWeather.rarityDivisor(level) == 2,
                    "Brine Mist should halve material rarity divisor");

            PufferfishWeather.setWeather(level, PufferfishWeatherType.PUFFERFISH_RAIN, 200);
            helper.assertTrue(Math.abs(PufferfishWeather.oxidationMultiplier(level, exposed) - 2.5F) < 0.001F,
                    "Expected 2.5 oxidation multiplier under sky-exposed Pufferfish Rain");
            helper.assertTrue(Math.abs(PufferfishWeather.oxidationMultiplier(level, roofed) - 1.0F) < 0.001F,
                    "Roofed area should not receive Pufferfish Rain oxidation bonus");
            helper.succeed();
        } finally {
            level.setBlock(roofBlock, previousRoof, 3);
            resetWeather(level);
            level.setWeatherParameters(6000, 0, false, false);
        }
    }

    /// Verifies Starlight Tide cultivation/coral hooks and Abyssal Squall all-weather Channeling protecting cats.
    @GameTest(template = "chariot_arena", batch = "weather_shoal")
    public static void shoalWeatherIntegrations(GameTestHelper helper) {
        var overworld = helper.getLevel();
        var shoal = overworld.getServer().getLevel(PelagicShoal.LEVEL);
        helper.assertTrue(shoal != null, "Missing Pelagic Shoal dimension");
        float prevRain = shoal.getRainLevel(1.0F);
        float prevThunder = shoal.getThunderLevel(1.0F);
        try {
            PufferfishWeather.setWeather(shoal, PufferfishWeatherType.STARLIGHT_TIDE, 200);
            helper.assertTrue(Math.abs(PufferfishWeather.cultivationMultiplier(shoal) - 1.5) < 0.001,
                    "Starlight Tide did not boost cultivation multiplier to 1.5x");

            // Tide fan coral stays open during Starlight Tide even when the tide clock is descending.
            var coralPos = new BlockPos(0, 100, 0);
            var oldFloor = shoal.getBlockState(coralPos.below());
            var oldCoral = shoal.getBlockState(coralPos);
            try {
                shoal.setBlock(coralPos.below(), Blocks.STONE.defaultBlockState(), 3);
                shoal.setBlock(coralPos, TidalBlocks.TIDE_FAN_CORAL.get().defaultBlockState()
                        .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN, false), 3);
                shoal.getBlockState(coralPos).tick(shoal, coralPos, shoal.random);
                helper.assertTrue(shoal.getBlockState(coralPos)
                                .getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN),
                        "Tide fan coral did not stay open during Starlight Tide");
            } finally {
                shoal.setBlock(coralPos, oldCoral, 3);
                shoal.setBlock(coralPos.below(), oldFloor, 3);
            }

            // Abyssal Squall permits Channeling even without vanilla thunderstorms while protecting cats.
            shoal.setRainLevel(0.0F);
            shoal.setThunderLevel(0.0F);
            PufferfishWeather.setWeather(shoal, PufferfishWeatherType.ABYSSAL_SQUALL, 200);
            helper.assertTrue(PufferfishWeather.allowsChanneling(shoal),
                    "Abyssal Squall did not allow Channeling without vanilla thunder");
            helper.assertTrue(PufferfishWeather.rarityDivisor(shoal) == 2,
                    "Abyssal Squall did not halve material rarity divisor");

            var cat = EntityType.CAT.create(shoal);
            var target = EntityType.COW.create(shoal);
            helper.assertTrue(cat != null && target != null, "Failed to create entities");
            var strikePos = new BlockPos(4, 210, 4);
            cat.setPos(strikePos.getX() + 0.5, strikePos.getY(), strikePos.getZ() + 0.5);
            target.setPos(strikePos.getX() + 0.5, strikePos.getY(), strikePos.getZ() + 0.5);
            var projectile = new ThrownPufferfish(shoal, helper.makeMockPlayer(GameType.SURVIVAL));
            var stack = new ItemStack(Items.PUFFERFISH);
            stack.enchant(shoal.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.CHANNELING), 1);
            PufferfishChanneling.hitEntity(projectile, stack, target);
            var bolts = shoal.getEntitiesOfClass(LightningBolt.class, new AABB(strikePos).inflate(3.0));
            helper.assertTrue(!bolts.isEmpty(), "Channeling did not strike during Abyssal Squall");
            bolts.forEach(LightningBolt::discard);
            projectile.discard();
            helper.succeed();
        } finally {
            shoal.setRainLevel(prevRain);
            shoal.setThunderLevel(prevThunder);
            resetWeather(shoal);
        }
    }
}
