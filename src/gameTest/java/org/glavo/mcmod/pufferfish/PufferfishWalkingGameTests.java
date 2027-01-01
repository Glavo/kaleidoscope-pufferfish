// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.genetics.PufferfishBreeding;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGenes;
import org.glavo.mcmod.pufferfish.genetics.PufferfishTrait;
import org.glavo.mcmod.pufferfish.test.TestPlayers;
import org.glavo.mcmod.pufferfish.walking.PufferfishWalking;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Verifies lead permissions, floating vs heavy-drag physics, auras, guards, fence knots and walk milestones.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class PufferfishWalkingGameTests {
    /// Static GameTest entry points only.
    private PufferfishWalkingGameTests() {}

    /// Ordinary and friendly material pufferfish float inflated on dry land without drowning or stinging their handler.
    @GameTest(template = "chariot_arena")
    public static void ordinaryAndFriendlyFishFloatOnLandWithoutDrowning(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(10, 2, 10));
        var player = TestPlayers.serverPlayer(helper);
        player.setPos(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);
        level.addNewPlayer(player);

        var ordinary = EntityType.PUFFERFISH.create(level);
        var iron = PufferfishMobs.VARIANTS.get("iron_pufferfish").entity().get().create(level);
        helper.assertTrue(ordinary != null && iron != null, "Failed to create pufferfish fixtures");
        try {
            ordinary.setNoAi(true);
            iron.setNoAi(true);
            ordinary.setPos(origin.getX() + 1.5, origin.getY(), origin.getZ() + 1.5);
            iron.setPos(origin.getX() + 2.5, origin.getY(), origin.getZ() + 1.5);
            level.addFreshEntity(ordinary);
            level.addFreshEntity(iron);

            helper.assertTrue(ordinary.canBeLeashed() && iron.canBeLeashed(), "Pufferfish must allow vanilla leashing");
            ordinary.setLeashedTo(player, false);
            iron.setLeashedTo(player, false);

            for (int tick = 0; tick < 60; tick++) {
                ordinary.tickCount++;
                iron.tickCount++;
                NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(ordinary));
                NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(iron));
            }
            helper.assertTrue(ordinary.isNoGravity() && iron.isNoGravity(),
                    "Leashed non-heavy pufferfish must hover on dry land");
            helper.assertTrue(ordinary.getPuffState() == 2 && iron.getPuffState() == 2,
                    "Floating leashed pufferfish must stay fully inflated");
            helper.assertTrue(ordinary.getAirSupply() == ordinary.getMaxAirSupply()
                    && iron.getAirSupply() == iron.getMaxAirSupply(),
                    "Leashed pufferfish must not suffocate on land");
            helper.assertTrue(PufferfishWalking.protects(ordinary, player) && PufferfishWalking.protects(iron, player),
                    "Leashed pufferfish must protect their handler from stings");
            helper.assertTrue(!iron.canFight(player), "Leashed material pufferfish must refuse to fight handler");
        } finally {
            ordinary.discard();
            iron.discard();
            level.removePlayerImmediately(player, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
        }
        helper.succeed();
    }

    /// Heavy pufferfish stay grounded when leashed and crush grass along their drag path.
    @GameTest(template = "chariot_arena")
    public static void heavyPufferfishDragsOnGroundAndTramplesPlants(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(10, 2, 10));
        var grassPos = origin.offset(1, 0, 0);
        level.setBlockAndUpdate(grassPos, Blocks.SHORT_GRASS.defaultBlockState());

        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(origin.getX() + 5.5, origin.getY(), origin.getZ() + 0.5);
        var heavy = PufferfishMobs.VARIANTS.get("heavy_pufferfish").entity().get().create(level);
        helper.assertTrue(heavy != null, "Failed to create heavy pufferfish");
        try {
            heavy.setNoAi(true);
            heavy.setPos(grassPos.getX() + 0.5, grassPos.getY(), grassPos.getZ() + 0.5);
            heavy.setPersistenceRequired();
            level.addFreshEntity(heavy);
            heavy.setLeashedTo(player, false);

            for (int i = 0; i < 6; i++) {
                heavy.tickCount++;
                NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(heavy));
            }
            helper.assertTrue(!heavy.isNoGravity(), "Heavy pufferfish must never float when leashed on land");
            helper.assertTrue(level.getBlockState(grassPos).isAir(), "Dragging heavy pufferfish must crush short grass");
        } finally {
            heavy.discard();
        }
        helper.succeed();
    }

    /// A handler keeps one infinite effect until the last nearby radiant fish leaves or is released.
    @GameTest(template = "chariot_arena")
    public static void radiantLeashesShareNightVision(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absolutePos(new BlockPos(10, 2, 10)).getCenter());
        var type = PufferfishMobs.VARIANTS.get("radiant_pufferfish").entity().get();
        var first = helper.spawn(type, 11, 2, 10);
        var second = helper.spawn(type, 12, 2, 10);
        first.setLeashedTo(player, false);
        second.setLeashedTo(player, false);
        first.tickCount = second.tickCount = 1;
        NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(first));
        NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(second));
        @Nullable var grant = player.getEffect(MobEffects.NIGHT_VISION);
        helper.assertTrue(grant != null && grant.isInfiniteDuration() && grant.showIcon(), "No infinite vision on leashing");
        first.dropLeash(false, false);
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
        helper.assertTrue(player.getEffect(MobEffects.NIGHT_VISION) == grant, "Releasing one fish interrupted night vision");
        second.dropLeash(false, false);
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
        helper.assertTrue(!player.hasEffect(MobEffects.NIGHT_VISION), "Last released fish left night vision active");

        first.setLeashedTo(player, false);
        NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(first));
        helper.assertTrue(player.hasEffect(MobEffects.NIGHT_VISION), "Reattaching the lead did not restore night vision");
        first.setPos(player.position().add(11, 0, 0));
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
        helper.assertTrue(!player.hasEffect(MobEffects.NIGHT_VISION), "A distant lead left night vision active");
        first.discard();
        second.discard();
        helper.succeed();
    }

    /// Buoyant fish act as a falling parachute and luminous fish grant night vision to their handler.
    @GameTest(template = "chariot_arena")
    public static void buoyantParachuteAndLuminousNightVisionAuras(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(10, 2, 10));
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(origin.getX() + 0.5, origin.getY() + 3.0, origin.getZ() + 0.5);
        player.setOnGround(false);
        player.fallDistance = 2.0F;

        var fish = EntityType.PUFFERFISH.create(level);
        helper.assertTrue(fish != null, "Failed to create gene-walking pufferfish");
        try {
            var stack = new ItemStack(Items.PUFFERFISH);
            PufferfishGenes.set(stack, PufferfishGenes.DEFAULT
                    .withTrait(PufferfishTrait.BUOYANT, 1)
                    .withTrait(PufferfishTrait.LUMINOUS, 1));
            PufferfishData.set(fish, stack);
            fish.setNoAi(true);
            fish.setPos(origin.getX() + 1.5, origin.getY() + 3.0, origin.getZ() + 0.5);
            level.addFreshEntity(fish);
            fish.setLeashedTo(player, false);

            fish.tickCount = 20;
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(fish));
            helper.assertTrue(player.hasEffect(MobEffects.SLOW_FALLING),
                    "Buoyant leashed pufferfish must grant Slow Falling while handler falls");
            @Nullable var vision = player.getEffect(MobEffects.NIGHT_VISION);
            helper.assertTrue(vision != null && vision.getDuration() == 300,
                    "Luminous leashed pufferfish must retain the timed gene aura");
        } finally {
            fish.discard();
        }
        helper.succeed();
    }

    /// Leashed pufferfish strike nearby zombies while sparing cats and ignoring creepers.
    @GameTest(template = "chariot_arena")
    public static void leashedGuardStrikesZombieAndSparesCat(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(10, 2, 10));
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);

        var fish = EntityType.PUFFERFISH.create(level);
        var zombie = EntityType.ZOMBIE.create(level);
        var cat = EntityType.CAT.create(level);
        helper.assertTrue(fish != null && zombie != null && cat != null, "Failed to spawn guard test entities");
        try {
            fish.setNoAi(true);
            zombie.setNoAi(true);
            cat.setNoAi(true);
            fish.setPos(origin.getX() + 1.0, origin.getY() + 1.0, origin.getZ() + 0.5);
            cat.setPos(origin.getX() + 1.5, origin.getY(), origin.getZ() + 0.5);
            zombie.setPos(origin.getX() + 2.5, origin.getY(), origin.getZ() + 0.5);
            level.addFreshEntity(fish);
            level.addFreshEntity(cat);
            level.addFreshEntity(zombie);
            fish.setLeashedTo(player, false);

            float zombieBefore = zombie.getHealth();
            float catBefore = cat.getHealth();
            for (int tick = 1; tick <= 5 && zombie.getHealth() >= zombieBefore; tick++) {
                fish.tickCount = tick;
                NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(fish));
            }
            helper.assertTrue(zombie.getHealth() < zombieBefore, "Leashed guard must strike nearby zombie");
            helper.assertTrue(cat.getHealth() == catBefore, "Leashed guard must never harm cats");
        } finally {
            fish.discard();
            zombie.discard();
            cat.discard();
        }
        helper.succeed();
    }

    /// Fence-tied pufferfish stay floating as sentries and keep drowning immunity during post-release grace ticks.
    @GameTest(template = "chariot_arena")
    public static void fenceKnotWatchAndSafeUnleashGrace(GameTestHelper helper) {
        var level = helper.getLevel();
        var fencePos = helper.absolutePos(new BlockPos(10, 2, 10));
        level.setBlockAndUpdate(fencePos, Blocks.OAK_FENCE.defaultBlockState());
        var knot = LeashFenceKnotEntity.getOrCreateKnot(level, fencePos);
        var fish = EntityType.PUFFERFISH.create(level);
        helper.assertTrue(fish != null, "Failed to create fence sentry pufferfish");
        try {
            fish.setNoAi(true);
            fish.setPos(fencePos.getX() + 0.5, fencePos.getY() + 0.5, fencePos.getZ() + 0.5);
            level.addFreshEntity(fish);
            fish.setLeashedTo(knot, false);

            fish.tickCount = 1;
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(fish));
            helper.assertTrue(fish.isNoGravity(), "Fence-tied pufferfish must float");
            helper.assertTrue("jade.pufferfish_please.walking_guard".equals(PufferfishWalking.jadeStatusKey(fish)),
                    "Fence-tied pufferfish must report guard Jade status");

            fish.dropLeash(true, false);
            fish.tickCount = 2;
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(fish));
            helper.assertTrue(!fish.isNoGravity(), "Unleashing must restore gravity");
            helper.assertTrue(PufferfishWalking.state(fish).unleashGraceTicks() > 0,
                    "Unleashing must start post-release grace ticks");

            var drownEvent = new LivingIncomingDamageEvent(fish,
                    new net.neoforged.neoforge.common.damagesource.DamageContainer(level.damageSources().drown(), 2.0F));
            NeoForge.EVENT_BUS.post(drownEvent);
            helper.assertTrue(drownEvent.isCanceled(), "Grace period must block drowning damage");
        } finally {
            fish.discard();
            knot.discard();
        }
        helper.succeed();
    }

    /// Guarded hostile material pufferfish reject leads unless the player wears pufferfish headgear disguise.
    @GameTest(template = "chariot_arena")
    public static void wildGuardRefusesLeadUntilDisguised(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(10, 2, 10));
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.LEAD));

        var diamond = PufferfishMobs.VARIANTS.get("diamond_pufferfish").entity().get().create(level);
        helper.assertTrue(diamond != null, "Failed to create diamond guard fish");
        try {
            diamond.guard(origin);
            diamond.setPos(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);
            level.addFreshEntity(diamond);

            var rejected = new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, diamond);
            NeoForge.EVENT_BUS.post(rejected);
            helper.assertTrue(rejected.isCanceled(), "Guarded diamond fish must refuse lead without disguise");

            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.PUFFERFISH));
            var allowed = new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, diamond);
            NeoForge.EVENT_BUS.post(allowed);
            helper.assertTrue(!allowed.isCanceled(), "Disguised player must be allowed to leash guarded fish");
        } finally {
            diamond.discard();
        }
        helper.succeed();
    }

    /// Walking 50 blocks awards cultivation XP to awakened fish and trims active breeding cooldown by 600 ticks.
    @GameTest(template = "chariot_arena")
    public static void walkMilestoneGrantsXpAndShortensBreedingCooldown(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(10, 2, 10));
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);

        var fish = EntityType.PUFFERFISH.create(level);
        helper.assertTrue(fish != null, "Failed to create walking reward fish");
        try {
            var stack = new ItemStack(Items.PUFFERFISH);
            stack.set(PufferfishPlease.CULTIVATION.get(), new PufferfishCultivation(PufferfishLevel.LEVEL_1, 0.5, 0, 0));
            PufferfishData.set(fish, stack);
            PufferfishBreeding.setState(fish, new PufferfishBreeding.State(0, 1200, 0, false));
            fish.setNoAi(true);
            fish.setPos(origin.getX() + 0.5, origin.getY() + 1.0, origin.getZ() + 0.5);
            level.addFreshEntity(fish);
            fish.setLeashedTo(player, false);

            // Step 0.8 blocks per tick across 65 ticks -> 52 blocks walked (> 50 block milestone).
            for (int i = 0; i < 65; i++) {
                double x = origin.getX() + 0.5 + i * 0.8;
                fish.setPos(x, origin.getY() + 1.0, origin.getZ() + 0.5);
                player.setPos(x, origin.getY(), origin.getZ() + 0.5);
                fish.tickCount++;
                NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(fish));
            }
            var afterXp = PufferfishData.stored(fish).get(PufferfishPlease.CULTIVATION.get());
            helper.assertTrue(afterXp != null && afterXp.experience() >= 10,
                    "Walking 50 blocks must award cultivation XP");
            helper.assertTrue(PufferfishBreeding.state(fish).cooldownTicks() <= 600,
                    "Walking 50 blocks must trim breeding cooldown by 600 ticks");
        } finally {
            fish.discard();
        }
        helper.succeed();
    }
}
