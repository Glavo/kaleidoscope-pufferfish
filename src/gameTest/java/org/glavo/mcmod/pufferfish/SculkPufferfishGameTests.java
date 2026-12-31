// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.entity.PufferfishChariot;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeather;
import org.jetbrains.annotations.NotNullByDefault;

/// Verifies sculk pufferfish through-wall sonar, darkness immunity, soul devouring and Silent Trench spawns.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class SculkPufferfishGameTests {
    /// Static GameTest entry points only.
    private SculkPufferfishGameTests() {}

    /// Sonar pulses mark enemies behind solid walls up to 20 blocks away while sparing cats and out-of-range targets.
    @GameTest(template = "chariot_arena")
    public static void sonarMarksEnemiesThroughWallsAndSparesCats(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(10, 2, 6));
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = 0; dy <= 3; dy++) {
                level.setBlockAndUpdate(origin.offset(dx, dy, 4), Blocks.STONE.defaultBlockState());
            }
        }

        var behindWall = EntityType.ZOMBIE.create(level);
        var cat = EntityType.CAT.create(level);
        var farEnemy = EntityType.ZOMBIE.create(level);
        helper.assertTrue(behindWall != null && cat != null && farEnemy != null, "Failed to spawn sonar test entities");
        behindWall.setNoAi(true);
        cat.setNoAi(true);
        farEnemy.setNoAi(true);
        behindWall.setPos(origin.getX() + 0.5, origin.getY(), origin.getZ() + 16.0);
        cat.setPos(origin.getX() + 0.5, origin.getY(), origin.getZ() + 2.0);
        farEnemy.setPos(origin.getX() + 0.5, origin.getY(), origin.getZ() + 24.0);
        level.addFreshEntity(behindWall);
        level.addFreshEntity(cat);
        level.addFreshEntity(farEnemy);

        int marked = SculkPufferfishBehavior.sonarPulse(level, origin, null, SculkPufferfishBehavior.DEFAULT_SONAR_RADIUS);
        helper.assertTrue(marked >= 1, "Sonar should mark at least one enemy behind the wall");
        helper.assertTrue(behindWall.hasEffect(MobEffects.GLOWING), "Enemy 16 blocks behind wall should receive Glowing");
        helper.assertTrue(!cat.hasEffect(MobEffects.GLOWING), "Cats must not be highlighted by sonar");
        helper.assertTrue(!farEnemy.hasEffect(MobEffects.GLOWING), "Enemy beyond 20 blocks should remain unmarked");

        behindWall.discard();
        cat.discard();
        farEnemy.discard();
        helper.succeed();
    }

    /// Wearing a sculk fish on the head or at least two pieces of sculk armor grants Darkness immunity.
    @GameTest(template = "empty")
    public static void headgearAndTwoSculkArmorPiecesBlockDarkness(GameTestHelper helper) {
        var headPlayer = helper.makeMockPlayer(GameType.SURVIVAL);
        headPlayer.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 200));
        helper.assertTrue(headPlayer.hasEffect(MobEffects.DARKNESS), "Unprotected player should receive Darkness");

        headPlayer.setItemSlot(EquipmentSlot.HEAD, PufferfishItems.SCULK.toStack());
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(headPlayer));
        helper.assertTrue(!headPlayer.hasEffect(MobEffects.DARKNESS), "Equipping sculk headgear should clear existing Darkness");
        helper.assertTrue(!headPlayer.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 200)),
                "Sculk headgear should block new Darkness applications");

        var armorPlayer = helper.makeMockPlayer(GameType.SURVIVAL);
        var chest = new ItemStack(PufferfishArmor.VARIANTS.get("sculk_pufferfish_skin_chestplate").get());
        var legs = new ItemStack(PufferfishArmor.VARIANTS.get("sculk_pufferfish_skin_leggings").get());
        armorPlayer.setItemSlot(EquipmentSlot.CHEST, chest);
        helper.assertTrue(armorPlayer.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 200)),
                "One sculk armor piece should not block Darkness");
        armorPlayer.setItemSlot(EquipmentSlot.LEGS, legs);
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(armorPlayer));
        helper.assertTrue(!armorPlayer.hasEffect(MobEffects.DARKNESS), "Two sculk armor pieces should clear Darkness");
        helper.assertTrue(!armorPlayer.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 200)),
                "Two sculk armor pieces should block new Darkness applications");
        helper.succeed();
    }

    /// Nearby dying mobs feed half their experience into living sculk fish, held sculk weapons and sculk chariot wheels.
    @GameTest(template = "chariot_arena")
    public static void dyingMobsFeedSculkFishWeaponsAndChariotWheels(GameTestHelper helper) {
        var level = helper.getLevel();
        var center = helper.absolutePos(new BlockPos(10, 2, 12));
        var killer = helper.makeMockPlayer(GameType.SURVIVAL);
        killer.setPos(Vec3.atBottomCenterOf(center));
        level.addFreshEntity(killer);
        var held = PufferfishItems.SCULK.toStack();
        held.set(PufferfishPlease.CULTIVATION.get(), new PufferfishCultivation(PufferfishLevel.LEVEL_1, 0.5, 0, 0));
        killer.setItemSlot(EquipmentSlot.MAINHAND, held);

        var livingFish = PufferfishMobs.VARIANTS.get("sculk_pufferfish").entity().get().create(level);
        helper.assertTrue(livingFish != null, "Failed to create living sculk pufferfish");
        var livingStack = PufferfishItems.SCULK.toStack();
        livingStack.set(PufferfishPlease.CULTIVATION.get(), new PufferfishCultivation(PufferfishLevel.LEVEL_1, 0.5, 0, 0));
        livingFish.setFish(livingStack);
        livingFish.setNoAi(true);
        livingFish.setPos(center.getX() + 1.5, center.getY(), center.getZ() + 0.5);
        level.addFreshEntity(livingFish);

        var victim1 = EntityType.ZOMBIE.create(level);
        helper.assertTrue(victim1 != null, "Failed to spawn first zombie");
        victim1.setNoAi(true);
        victim1.setPos(center.getX() + 0.5, center.getY(), center.getZ() + 1.0);
        level.addFreshEntity(victim1);

        int baseAward = Math.max(1, victim1.getExperienceReward(level, killer) / 2);
        long expected = Math.round(baseAward * PufferfishWeather.cultivationMultiplier(level));
        victim1.hurt(level.damageSources().playerAttack(killer), 100.0F);

        var heldAfter = held.get(PufferfishPlease.CULTIVATION.get());
        var livingAfter = livingFish.fish().get(PufferfishPlease.CULTIVATION.get());
        helper.assertTrue(heldAfter != null && heldAfter.totalExperience() == expected,
                "Held sculk fish expected " + expected + " soul XP, got " + (heldAfter == null ? -1 : heldAfter.totalExperience()));
        helper.assertTrue(livingAfter != null && livingAfter.totalExperience() == expected,
                "Living sculk fish expected " + expected + " soul XP, got " + (livingAfter == null ? -1 : livingAfter.totalExperience()));
        livingFish.discard();
        killer.discard();

        var chariotCenter = helper.absolutePos(new BlockPos(10, 2, 26));
        var chariot = PufferfishChariots.ENTITY.get().create(level);
        helper.assertTrue(chariot != null, "Failed to spawn chariot");
        var wheel = PufferfishItems.SCULK.toStack();
        wheel.set(PufferfishPlease.CULTIVATION.get(), new PufferfishCultivation(PufferfishLevel.LEVEL_1, 0.5, 0, 0));
        chariot.setWheel(PufferfishChariot.FRONT_LEFT, wheel);
        chariot.setPos(Vec3.atBottomCenterOf(chariotCenter));
        level.addFreshEntity(chariot);

        var victim2 = EntityType.ZOMBIE.create(level);
        helper.assertTrue(victim2 != null, "Failed to spawn second zombie");
        victim2.setNoAi(true);
        victim2.setPos(chariotCenter.getX() + 0.5, chariotCenter.getY(), chariotCenter.getZ() + 1.5);
        level.addFreshEntity(victim2);
        var remoteKiller = helper.makeMockPlayer(GameType.SURVIVAL);
        remoteKiller.setPos(chariotCenter.getX() + 20.0, chariotCenter.getY(), chariotCenter.getZ());
        victim2.hurt(level.damageSources().playerAttack(remoteKiller), 100.0F);

        var wheelAfter = chariot.wheel(PufferfishChariot.FRONT_LEFT).get(PufferfishPlease.CULTIVATION.get());
        helper.assertTrue(wheelAfter != null && wheelAfter.totalExperience() == expected,
                "Sculk chariot wheel expected " + expected + " soul XP, got " + (wheelAfter == null ? -1 : wheelAfter.totalExperience()));
        chariot.discard();
        helper.succeed();
    }

    /// Silent Trench and Mirror Sea biome spawners register sculk and amethyst pufferfish with planned weights.
    @GameTest(template = "empty")
    public static void pelagicShoalBiomesSpawnNewVariants(GameTestHelper helper) {
        var biomes = helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        var mirror = biomes.getOrThrow(ResourceKey.create(Registries.BIOME, PufferfishPlease.id("mirror_sea")));
        var trench = biomes.getOrThrow(ResourceKey.create(Registries.BIOME, PufferfishPlease.id("silent_trench")));
        boolean hasAmethyst = mirror.getMobSettings().getMobs(MobCategory.WATER_AMBIENT).unwrap().stream()
                .anyMatch(entry -> entry.type == PufferfishMobs.VARIANTS.get("amethyst_pufferfish").entity().get()
                        && entry.getWeight().asInt() == 14);
        boolean hasSculk = trench.getMobSettings().getMobs(MobCategory.WATER_AMBIENT).unwrap().stream()
                .anyMatch(entry -> entry.type == PufferfishMobs.VARIANTS.get("sculk_pufferfish").entity().get()
                        && entry.getWeight().asInt() == 12);
        helper.assertTrue(hasAmethyst, "Mirror Sea should spawn amethyst pufferfish (weight 14)");
        helper.assertTrue(hasSculk, "Silent Trench should spawn sculk pufferfish (weight 12)");
        helper.succeed();
    }
}
