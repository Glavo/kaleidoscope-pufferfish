// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.duel.DuelBellBlockEntity;
import org.glavo.mcmod.pufferfish.duel.PufferfishDuelGoal;
import org.glavo.mcmod.pufferfish.duel.PufferfishDuelMode;
import org.glavo.mcmod.pufferfish.duel.PufferfishDuelRecord;
import org.glavo.mcmod.pufferfish.duel.PufferfishDuelRegistry;
import org.glavo.mcmod.pufferfish.duel.PufferfishDuels;
import org.jetbrains.annotations.NotNullByDefault;

/// Verifies duel friendly-fire exemptions, non-lethal safety clamps, AI, radiant pulse fixes, sumo ring-outs, wagers and stacking.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class PufferfishDuelGameTests {
    /// Static GameTest entry points only.
    private PufferfishDuelGameTests() {}

    /// Unmatched pufferfish stay peaceful, whereas active duel opponents bypass friendly fire while sparing bystanders.
    @GameTest(template = "chariot_arena")
    public static void defaultPeaceVersusActiveDuelExemption(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(10, 4, 10));
        fillPool(level, origin, 6, 3);

        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var flag = PufferfishDuelRegistry.DUEL_FLAG.toStack();
        player.setItemInHand(InteractionHand.MAIN_HAND, flag);

        var red = PufferfishMobs.VARIANTS.get("diamond_pufferfish").entity().get().create(level);
        var blue = PufferfishMobs.VARIANTS.get("diamond_pufferfish").entity().get().create(level);
        var bystander = EntityType.PUFFERFISH.create(level);
        var cat = EntityType.CAT.create(level);
        helper.assertTrue(red != null && blue != null && bystander != null && cat != null, "Failed to spawn duel fixtures");
        try {
            for (var entity : new net.minecraft.world.entity.Mob[] {red, blue, bystander, cat}) {
                entity.setNoAi(true);
                entity.setPos(origin.getX() + 0.5, origin.getY() + 1.0, origin.getZ() + 0.5);
                level.addFreshEntity(entity);
            }
            blue.setPos(origin.getX() + 2.5, origin.getY() + 1.0, origin.getZ() + 0.5);
            bystander.setPos(origin.getX() + 1.5, origin.getY() + 1.0, origin.getZ() + 1.5);
            cat.setPos(origin.getX() + 1.5, origin.getY() + 1.0, origin.getZ() - 1.5);
            red.baseTick();
            blue.baseTick();

            // Peaceful before duel begins.
            var peacefulHit = new LivingIncomingDamageEvent(blue, new DamageContainer(level.damageSources().mobAttack(red), 4.0F));
            NeoForge.EVENT_BUS.post(peacefulHit);
            helper.assertTrue(peacefulHit.isCanceled() && !red.canFight(blue),
                    "Non-dueling pufferfish must never harm each other");

            // Start duel using the two-step duel flag.
            flag.interactLivingEntity(player, red, InteractionHand.MAIN_HAND);
            flag.interactLivingEntity(player, blue, InteractionHand.MAIN_HAND);
            helper.assertTrue(PufferfishDuels.isDueling(red) && PufferfishDuels.isDueling(blue),
                    "Duel flag must launch a duel between two nearby aquatic adults");

            // Advance 60-tick countdown.
            for (int t = 0; t < 60; t++) {
                tickLevel(level);
            }
            helper.assertTrue(PufferfishDuels.areOpponents(red, blue), "Fighters must become active opponents after countdown");

            var duelHit = new LivingIncomingDamageEvent(blue, new DamageContainer(level.damageSources().mobAttack(red), 4.0F));
            NeoForge.EVENT_BUS.post(duelHit);
            helper.assertTrue(!duelHit.isCanceled() && red.canFight(blue),
                    "Active duel opponents must bypass friendly fire");

            var bystanderHit = new LivingIncomingDamageEvent(bystander, new DamageContainer(level.damageSources().mobAttack(red), 4.0F));
            NeoForge.EVENT_BUS.post(bystanderHit);
            var catHit = new LivingIncomingDamageEvent(cat, new DamageContainer(level.damageSources().mobAttack(red), 4.0F));
            NeoForge.EVENT_BUS.post(catHit);
            helper.assertTrue(bystanderHit.isCanceled() && catHit.isCanceled(),
                    "Active duels must keep bystanders and cats immune");
            PufferfishDuels.stopDuel(level, red, true);
        } finally {
            red.discard();
            blue.discard();
            bystander.discard();
            cat.discard();
        }
        helper.succeed();
    }

    /// Non-lethal sparring clamps fatal hits to 1 HP, clears poison, recovers health after stun and updates records.
    @GameTest(template = "chariot_arena")
    public static void nonLethalSparringClampsHealthClearsDebuffsAndUpdatesRecords(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(10, 4, 10));
        fillPool(level, origin, 5, 3);

        var champion = PufferfishMobs.VARIANTS.get("netherite_pufferfish").entity().get().create(level);
        var novice = EntityType.PUFFERFISH.create(level);
        helper.assertTrue(champion != null && novice != null, "Failed to create sparring fixtures");
        try {
            champion.setNoAi(true);
            novice.setNoAi(true);
            champion.setPos(origin.getX() + 0.5, origin.getY() + 1.0, origin.getZ() + 0.5);
            novice.setPos(origin.getX() + 2.5, origin.getY() + 1.0, origin.getZ() + 0.5);
            level.addFreshEntity(champion);
            level.addFreshEntity(novice);
            float startHealth = novice.getHealth();

            helper.assertTrue(PufferfishDuels.startDuel(level, champion, novice, PufferfishDuelMode.COMBAT, false, null),
                    "Failed to start sparring duel");
            for (int t = 0; t < 60; t++) tickLevel(level);

            novice.addEffect(new MobEffectInstance(MobEffects.POISON, 200, 1));
            var container = new DamageContainer(level.damageSources().mobAttack(champion), 99.0F);
            var pre = new LivingDamageEvent.Pre(novice, container);
            NeoForge.EVENT_BUS.post(pre);
            helper.assertTrue(novice.isAlive() && novice.getHealth() == 1.0F && pre.getNewDamage() == 0.0F,
                    "Fatal sparring hit must clamp to 1 HP without killing loser");
            helper.assertTrue(!novice.hasEffect(MobEffects.POISON),
                    "Finishing a sparring duel must clear lingering poison");
            helper.assertTrue(PufferfishDuels.state(novice).isStunned(),
                    "Loser must enter post-match stun window");

            for (int t = 0; t < 61; t++) {
                novice.tickCount++;
                NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(novice));
            }
            helper.assertTrue(Math.abs(novice.getHealth() - startHealth) < 0.01F,
                    "Loser must recover pre-match health after stun window");

            var winRec = PufferfishDuelRecord.of(PufferfishData.stored(champion));
            var lossRec = PufferfishDuelRecord.of(PufferfishData.stored(novice));
            helper.assertTrue(winRec.wins() == 1 && winRec.streak() == 1 && lossRec.losses() == 1 && lossRec.streak() == 0,
                    "Duel records did not update correctly");
        } finally {
            champion.discard();
            novice.discard();
        }
        helper.succeed();
    }

    /// Ordinary dyed pufferfish chase and damage their duel opponent through PufferfishDuelGoal.
    @GameTest(template = "chariot_arena")
    public static void ordinaryDyedPufferfishFightViaDuelGoal(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(10, 4, 10));
        fillPool(level, origin, 5, 3);

        var red = EntityType.PUFFERFISH.create(level);
        var blue = EntityType.PUFFERFISH.create(level);
        helper.assertTrue(red != null && blue != null, "Failed to spawn dyed pufferfish");
        try {
            PufferfishColors.set(red, DyeColor.RED);
            PufferfishColors.set(blue, DyeColor.BLUE);
            red.setPos(origin.getX() + 0.5, origin.getY() + 1.0, origin.getZ() + 0.5);
            blue.setPos(origin.getX() + 1.4, origin.getY() + 1.0, origin.getZ() + 0.5);
            level.addFreshEntity(red);
            level.addFreshEntity(blue);
            red.baseTick();
            blue.baseTick();
            helper.assertTrue(PufferfishDuels.startDuel(level, red, blue, PufferfishDuelMode.COMBAT, false, null),
                    "Failed to start dyed pufferfish duel");
            for (int t = 0; t < 60; t++) tickLevel(level);

            var goal = new PufferfishDuelGoal(red);
            helper.assertTrue(goal.canUse(), "Ordinary dyed pufferfish duel goal must activate during live duels");
            goal.start();
            float before = blue.getHealth();
            for (int t = 0; t < 25; t++) {
                red.setPos(blue.getX() - 0.6, blue.getY(), blue.getZ());
                goal.tick();
                if (blue.getHealth() < before || PufferfishDuels.state(blue).isStunned()) break;
            }
            helper.assertTrue(blue.getHealth() < before || PufferfishDuels.state(blue).isStunned(),
                    "Ordinary dyed pufferfish duel goal did not damage opponent");
            PufferfishDuels.stopDuel(level, red, true);
        } finally {
            red.discard();
            blue.discard();
        }
        helper.succeed();
    }

    /// Radiant pufferfish pulse damages its duel opponent without healing it and never calls reinforcements.
    @GameTest(template = "chariot_arena")
    public static void radiantPulseNeverHealsOpponentOrCallsReinforcements(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(10, 4, 10));
        fillPool(level, origin, 5, 3);

        var radiant = PufferfishMobs.VARIANTS.get("radiant_pufferfish").entity().get().create(level);
        var opp = PufferfishMobs.VARIANTS.get("diamond_pufferfish").entity().get().create(level);
        helper.assertTrue(radiant != null && opp != null, "Failed to spawn radiant duel fixtures");
        try {
            radiant.setNoAi(true);
            opp.setNoAi(true);
            radiant.setPos(origin.getX() + 0.5, origin.getY() + 1.0, origin.getZ() + 0.5);
            opp.setPos(origin.getX() + 1.8, origin.getY() + 1.0, origin.getZ() + 0.5);
            level.addFreshEntity(radiant);
            level.addFreshEntity(opp);
            opp.setHealth(15.0F);
            int fishCountBefore = level.getEntitiesOfClass(org.glavo.mcmod.pufferfish.entity.MaterialPufferfish.class,
                    new AABB(origin).inflate(10)).size();

            helper.assertTrue(PufferfishDuels.startDuel(level, radiant, opp, PufferfishDuelMode.COMBAT, false, null),
                    "Failed to start radiant duel");
            for (int t = 0; t < 60; t++) tickLevel(level);

            radiant.pulse();
            helper.assertTrue(opp.getHealth() < 15.0F,
                    "Radiant pulse must damage opponent instead of healing it (got " + opp.getHealth() + ")");

            for (int i = 0; i < 10; i++) {
                radiant.hurt(level.damageSources().mobAttack(opp), 1.0F);
            }
            int fishCountAfter = level.getEntitiesOfClass(org.glavo.mcmod.pufferfish.entity.MaterialPufferfish.class,
                    new AABB(origin).inflate(10)).size();
            helper.assertTrue(fishCountAfter == fishCountBefore,
                    "Dueling radiant pufferfish must never summon wild reinforcements");
            PufferfishDuels.stopDuel(level, radiant, true);
        } finally {
            radiant.discard();
            opp.discard();
        }
        helper.succeed();
    }

    /// Sumo mode drastically reduces damage and eliminates a fighter staying outside the boundary for 10 ticks.
    @GameTest(template = "chariot_arena")
    public static void sumoModeScalesDamageAndEliminatesRingOuts(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(10, 4, 10));
        fillPool(level, origin, 6, 3);

        var red = PufferfishMobs.VARIANTS.get("diamond_pufferfish").entity().get().create(level);
        var blue = PufferfishMobs.VARIANTS.get("diamond_pufferfish").entity().get().create(level);
        helper.assertTrue(red != null && blue != null, "Failed to spawn sumo fixtures");
        try {
            red.setNoAi(true);
            blue.setNoAi(true);
            red.setPos(origin.getX() + 0.5, origin.getY() + 1.0, origin.getZ() + 0.5);
            blue.setPos(origin.getX() + 2.5, origin.getY() + 1.0, origin.getZ() + 0.5);
            level.addFreshEntity(red);
            level.addFreshEntity(blue);
            red.baseTick();
            blue.baseTick();
            helper.assertTrue(PufferfishDuels.startDuel(level, red, blue, PufferfishDuelMode.SUMO, false, null),
                    "Failed to start sumo duel");
            for (int t = 0; t < 60; t++) tickLevel(level);

            var pre = new LivingDamageEvent.Pre(blue, new DamageContainer(level.damageSources().mobAttack(red), 20.0F));
            NeoForge.EVENT_BUS.post(pre);
            helper.assertTrue(pre.getNewDamage() <= 3.01F, "Sumo damage must scale down to 15%");

            // Push blue outside the 5.5 block ring for 10 consecutive ticks.
            blue.setPos(origin.getX() + 9.0, origin.getY() + 1.0, origin.getZ() + 0.5);
            for (int t = 0; t < 11; t++) tickLevel(level);
            helper.assertTrue(PufferfishDuelRecord.of(PufferfishData.stored(red)).wins() == 1
                    && PufferfishDuelRecord.of(PufferfishData.stored(blue)).losses() == 1,
                    "Ring-out must immediately award victory to remaining sumo fighter");
        } finally {
            red.discard();
            blue.discard();
        }
        helper.succeed();
    }

    /// Duel bells pay out both wagered items on a win, keep wagers on aborts, and block XP farming during cooldown.
    @GameTest(template = "chariot_arena")
    public static void bellWagersPayOutAndCooldownBlocksXpFarming(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(10, 4, 10));
        fillPool(level, origin, 5, 3);
        var bellPos = origin.offset(0, 2, 0);
        level.setBlockAndUpdate(bellPos, PufferfishDuelRegistry.DUEL_BELL.get().defaultBlockState());
        var bell = (DuelBellBlockEntity) level.getBlockEntity(bellPos);
        helper.assertTrue(bell != null, "Missing duel bell entity");

        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var wagerA = new ItemStack(Items.GOLD_INGOT);
        var wagerB = new ItemStack(Items.EMERALD);
        helper.assertTrue(bell.depositWager(wagerA, player) && bell.depositWager(wagerB, player),
                "Bell must accept two wagers");

        var red = PufferfishMobs.VARIANTS.get("netherite_pufferfish").entity().get().create(level);
        var blue = EntityType.PUFFERFISH.create(level);
        helper.assertTrue(red != null && blue != null, "Failed to spawn bell duel fighters");
        try {
            var redStack = PufferfishItems.NETHERITE.toStack();
            redStack.set(PufferfishPlease.CULTIVATION.get(), new PufferfishCultivation(PufferfishLevel.LEVEL_1, 0.5, 0, 0));
            red.setFish(redStack);
            red.setNoAi(true);
            blue.setNoAi(true);
            red.setPos(origin.getX() + 0.5, origin.getY() + 1.0, origin.getZ() + 0.5);
            blue.setPos(origin.getX() + 2.5, origin.getY() + 1.0, origin.getZ() + 0.5);
            level.addFreshEntity(red);
            level.addFreshEntity(blue);
            red.baseTick();
            blue.baseTick();

            // Abort retains wagers safely.
            helper.assertTrue(bell.ring(level, player), "Bell should launch match with nearby fighters");
            PufferfishDuels.stopDuel(level, red, true);
            helper.assertTrue(!bell.redWager().isEmpty() && !bell.blueWager().isEmpty(),
                    "Aborting a match must retain wager items safely");

            // Decisive win pays out both wagers and grants XP once.
            helper.assertTrue(bell.ring(level, player), "Bell should launch rematch");
            for (int t = 0; t < 60; t++) tickLevel(level);
            var hit1 = new LivingDamageEvent.Pre(blue, new DamageContainer(level.damageSources().mobAttack(red), 99.0F));
            NeoForge.EVENT_BUS.post(hit1);
            var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(bellPos).inflate(3));
            helper.assertTrue(drops.size() >= 2 && bell.redWager().isEmpty() && bell.blueWager().isEmpty(),
                    "Decisive win must pay out both wagers");
            long xpAfterFirst = PufferfishData.stored(red).get(PufferfishPlease.CULTIVATION.get()).experience();
            helper.assertTrue(xpAfterFirst >= 18, "First duel win must grant cultivation XP");

            // Immediate rematch inside cooldown must not grant duplicate XP.
            for (int t = 0; t < 61; t++) {
                blue.tickCount++;
                NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(blue));
            }
            helper.assertTrue(bell.ring(level, player), "Bell should launch second rematch");
            for (int t = 0; t < 60; t++) tickLevel(level);
            var hit2 = new LivingDamageEvent.Pre(blue, new DamageContainer(level.damageSources().mobAttack(red), 99.0F));
            NeoForge.EVENT_BUS.post(hit2);
            long xpAfterSecond = PufferfishData.stored(red).get(PufferfishPlease.CULTIVATION.get()).experience();
            helper.assertTrue(xpAfterSecond == xpAfterFirst,
                    "Immediate rematch within cooldown must not farm extra cultivation XP");
            drops.forEach(ItemEntity::discard);
        } finally {
            red.discard();
            blue.discard();
        }
        helper.succeed();
    }

    /// Unplayed pufferfish omit the DUEL_RECORD component and preserve vanilla 64 stacking.
    @GameTest(template = "empty")
    public static void unplayedFishOmitsDuelRecordAndKeepsStacking(GameTestHelper helper) {
        var fish = new ItemStack(Items.PUFFERFISH, 64);
        PufferfishDuelRecord.set(fish, PufferfishDuelRecord.EMPTY);
        helper.assertTrue(!fish.has(PufferfishPlease.DUEL_RECORD.get()) && fish.getMaxStackSize() == 64 && fish.getCount() == 64,
                "Unplayed pufferfish must omit DUEL_RECORD and keep 64 stacking");
        helper.succeed();
    }

    /// Posts a single server level post-tick to advance duel referees.
    private static void tickLevel(net.minecraft.server.level.ServerLevel level) {
        NeoForge.EVENT_BUS.post(new LevelTickEvent.Post(() -> true, level));
    }

    /// Carves a submerged test pool around center.
    private static void fillPool(net.minecraft.server.level.ServerLevel level, BlockPos center, int radius, int height) {
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dy = 0; dy < height; dy++) {
                    level.setBlock(center.offset(dx, dy, dz), Blocks.WATER.defaultBlockState(), 2);
                }
            }
        }
    }
}
