// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import com.mojang.authlib.GameProfile;
import java.util.HashSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MobBucketItem;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.entity.MaterialPufferfish;
import org.glavo.mcmod.pufferfish.test.TestEffects;

@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class PufferfishMobCombatGameTests {
    private static void pool(GameTestHelper helper) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 0; y < 8; y++) {
            boolean wall = x == 0 || z == 0 || x == 15 || z == 15 || y == 0 || y == 7;
            helper.setBlock(new BlockPos(x, y, z), wall ? Blocks.GLASS : Blocks.WATER);
        }
    }

    private static MaterialPufferfish fish(GameTestHelper helper, String name) {
        var fish = PufferfishMobs.VARIANTS.get(name + "_pufferfish").entity().get().create(helper.getLevel());
        var pos = helper.absolutePos(new BlockPos(5, 3, 7));
        fish.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        return fish;
    }

    @GameTest(template = "empty")
    public static void livingFishUseVariantDeathMessagesAndRetainDamageAttribution(GameTestHelper helper) {
        for (var variant : PufferfishMobs.VARIANTS.values()) {
            for (boolean contact : new boolean[]{false, true}) {
                var fish = variant.entity().get().create(helper.getLevel());
                Component[] deathMessage = new Component[1];
                var victim = new net.minecraft.world.entity.animal.Cow(EntityType.COW, helper.getLevel()) {
                    @Override
                    public void die(net.minecraft.world.damagesource.DamageSource source) {
                        deathMessage[0] = getCombatTracker().getDeathMessage();
                        super.die(source);
                    }
                };
                victim.setPos(helper.absolutePos(new BlockPos(2, 2, 2)).getCenter());
                fish.setPos(victim.position());
                victim.setCustomName(Component.literal("Test victim"));
                victim.setHealth(1);
                if (contact) {
                    fish.setPuffState(2);
                    fish.sting(victim);
                } else fish.strike(victim, 0, fish.attackInterval());
                helper.assertTrue(victim.isDeadOrDying(), "Fish attack did not kill the victim");
                var source = victim.getLastDamageSource();
                helper.assertTrue(source != null && source.is(net.minecraft.world.damagesource.DamageTypes.MOB_ATTACK)
                        && source.getEntity() == fish && source.getDirectEntity() == fish, "Custom death message changed damage attribution");
                @org.jetbrains.annotations.Nullable String key = switch (fish.kind()) {
                    case COPPER, IRON -> "tetanus";
                    case DIAMOND -> "diamond_pufferfish";
                    case STURDY -> "sturdy_pufferfish";
                    case REDSTONE -> "redstone_pufferfish";
                    case AMETHYST -> "amethyst_pufferfish";
                    case SCULK -> "sculk_pufferfish";
                    case NETHERITE -> "netherite_pufferfish";
                    case RADIANT -> "radiant_pufferfish";
                    case VOID -> "void_pufferfish";
                    case HEAVY -> "heavy_pufferfish";
                    case GOLDEN, NORMAL -> null;
                };
                var message = (net.minecraft.network.chat.contents.TranslatableContents) deathMessage[0].getContents();
                helper.assertTrue(message.getKey().equals(key == null ? "death.attack.mob" : "death.attack.pufferfish_please." + key)
                        && message.getArgs()[0].equals(victim.getDisplayName()), "Incorrect variant death message or victim name");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void materialFishRejectPoisonAndRadiantRejectsWither(GameTestHelper helper) {
        for (var variant : PufferfishMobs.VARIANTS.values()) {
            var fish = variant.entity().get().create(helper.getLevel());
            helper.assertTrue(!fish.addEffect(new MobEffectInstance(MobEffects.POISON, 200, 1))
                    && !TestEffects.hasPoison(fish), "Material fish accepted poison: " + variant.fish().getId());
            boolean wither = fish.addEffect(new MobEffectInstance(MobEffects.WITHER, 200, 1));
            helper.assertTrue(wither == (fish.kind() != PufferfishMaterial.RADIANT), "Incorrect wither immunity");
            helper.assertTrue(fish.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 200)), "Immunity blocked a beneficial effect");
        }
        helper.succeed();
    }

    @GameTest(template = "combat_pool")
    public static void headgearSuppressesProximityInflationOnly(GameTestHelper helper) {
        pool(helper);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var fishPos = helper.absolutePos(new BlockPos(5, 3, 7)).getCenter();
        player.setPos(fishPos.add(1.5, 0, 0));
        player.setNoGravity(true);
        player.tick();
        helper.getLevel().addFreshEntity(player);
        var fishes = new java.util.ArrayList<net.minecraft.world.entity.animal.Pufferfish>();
        fishes.add(EntityType.PUFFERFISH.create(helper.getLevel()));
        for (var color : net.minecraft.world.item.DyeColor.values()) {
            var fish = EntityType.PUFFERFISH.create(helper.getLevel());
            PufferfishColors.set(fish, color);
            fishes.add(fish);
        }
        for (var variant : PufferfishMobs.VARIANTS.values()) fishes.add(variant.entity().get().create(helper.getLevel()));
        try {
            for (var fish : fishes) {
                var headgear = fish instanceof MaterialPufferfish material ? material.fish().copy() : new ItemStack(Items.PUFFERFISH);
                if (PufferfishColors.get(fish) != null) PufferfishColors.dye(headgear, PufferfishColors.get(fish));
                player.setItemSlot(EquipmentSlot.HEAD, headgear);
                fish.setNoGravity(true);
                for (int tick = 0; tick < 60; tick++) {
                    fish.setPos(fishPos);
                    fish.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                    fish.tick();
                    helper.assertTrue(fish.getPuffState() == 0, "Headgear wearer triggered inflation: " + fish.getType());
                }
                player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
                boolean inflated = false;
                for (int tick = 0; tick < 60; tick++) {
                    fish.setPos(fishPos);
                    fish.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                    fish.tick();
                    inflated |= fish.getPuffState() > 0;
                }
                helper.assertTrue(inflated, "Removing headgear did not restore inflation: " + fish.getType());
                fish.discard();
            }
        } finally { player.discard(); fishes.forEach(net.minecraft.world.entity.Entity::discard); }
        helper.succeed();
    }

    @GameTest(template = "combat_pool")
    public static void materialFishHuntHostilesExceptCreepersAndDrowned(GameTestHelper helper) {
        pool(helper);
        var creeper = helper.spawn(EntityType.CREEPER, new BlockPos(6, 3, 7));
        var drowned = helper.spawn(EntityType.DROWNED, new BlockPos(6, 3, 8));
        for (var mob : java.util.List.of(creeper, drowned)) { mob.setNoAi(true); mob.setNoGravity(true); mob.tick(); }
        try {
            for (var type : java.util.List.of(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.SPIDER, EntityType.SLIME)) {
                var target = helper.spawn(type, new BlockPos(9, 3, 7));
                target.setNoAi(true);
                target.setNoGravity(true);
                target.tick();
                try {
                    for (var variant : PufferfishMobs.VARIANTS.values()) {
                        var fish = variant.entity().get().create(helper.getLevel());
                        fish.setPos(helper.absolutePos(new BlockPos(5, 3, 7)).getCenter());
                        helper.assertTrue(fish.findCombatTarget() == (fish.kind() == PufferfishMaterial.GOLDEN ? null : target),
                                "Incorrect hostile target: " + variant.fish().getId() + " / " + type);
                    }
                } finally { target.discard(); }
            }
            for (var variant : PufferfishMobs.VARIANTS.values()) {
                var fish = variant.entity().get().create(helper.getLevel());
                fish.setPos(helper.absolutePos(new BlockPos(5, 3, 7)).getCenter());
                helper.assertTrue(fish.findCombatTarget() == null, "Fish proactively targeted a creeper or drowned");
            }
        } finally { creeper.discard(); drowned.discard(); }
        helper.succeed();
    }

    @GameTest(template = "combat_pool")
    public static void copperRushesHostilesButDoesNotHuntPlayers(GameTestHelper helper) {
        pool(helper);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absolutePos(new BlockPos(7, 3, 7)).getCenter());
        player.setNoGravity(true);
        player.tick();
        helper.getLevel().addFreshEntity(player);
        var fish = fish(helper, "copper");
        var target = helper.spawn(EntityType.ZOMBIE, new BlockPos(9, 3, 7));
        target.setNoAi(true);
        target.setNoGravity(true);
        target.tick();
        try {
            helper.assertTrue(!fish.validTarget(player) && fish.findCombatTarget() == target, "Copper fish hunted a nearby player");
            player.discard();
            boolean windup = false, rush = false;
            for (int tick = 0; tick < 130; tick++) {
                fish.tick();
                windup |= fish.attackPhase() == MaterialPufferfish.WINDUP;
                rush |= fish.attackPhase() == MaterialPufferfish.RUSH;
            }
            helper.assertTrue(windup && rush && target.getHealth() < target.getMaxHealth(), "Copper fish did not attack a hostile mob");
        } finally { player.discard(); fish.discard(); target.discard(); }
        helper.succeed();
    }

    /// Unprovoked sturdy fish ignore players, but retaliate with short-range rushes once attacked.
    @GameTest(template = "combat_pool")
    public static void sturdyFishRetaliateOnlyWhenProvokedAndUseShortRushes(GameTestHelper helper) {
        pool(helper);
        var playerPos = helper.absolutePos(new BlockPos(9, 3, 7)).getCenter();
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(playerPos);
        player.setNoGravity(true);
        player.tick();
        helper.getLevel().addFreshEntity(player);
        var fish = fish(helper, "sturdy");
        try {
            helper.assertTrue(!fish.isHostileToPlayers() && fish.findCombatTarget() == null,
                    "Unprovoked sturdy fish targeted a nearby player");
            for (int tick = 0; tick < 20; tick++) {
                fish.tick();
                helper.assertTrue(fish.getTarget() == null && fish.attackPhase() == MaterialPufferfish.IDLE,
                        "Unprovoked sturdy fish pursued a nearby player");
            }
            fish.hurt(helper.getLevel().damageSources().playerAttack(player), 0.1F);
            helper.assertTrue(fish.isAngryAt(player) && fish.findCombatTarget() == player,
                    "Provoked sturdy fish did not target its attacker");
            var phases = new HashSet<Integer>();
            int previousPhase = MaterialPufferfish.IDLE;
            int firstWindupTicks = 0;
            boolean finishedFirstWindup = false;
            boolean damaged = false;
            for (int tick = 0; tick < 160; tick++) {
                player.setPos(playerPos);
                player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                player.setAirSupply(player.getMaxAirSupply());
                player.invulnerableTime = 0;
                player.setHealth(player.getMaxHealth());
                double distanceBeforeTickSqr = fish.distanceToSqr(player);
                fish.tick();
                int phase = fish.attackPhase();
                phases.add(phase);
                if (previousPhase == MaterialPufferfish.IDLE && phase == MaterialPufferfish.WINDUP) {
                    helper.assertTrue(distanceBeforeTickSqr <= 6.25,
                            "Sturdy fish started a rush outside short-range reach");
                }
                if (!finishedFirstWindup) {
                    if (phase == MaterialPufferfish.WINDUP) firstWindupTicks++;
                    else if (firstWindupTicks > 0) finishedFirstWindup = true;
                }
                if (player.getHealth() < player.getMaxHealth()) damaged = true;
                previousPhase = phase;
            }
            helper.assertTrue(phases.contains(MaterialPufferfish.WINDUP) && phases.contains(MaterialPufferfish.RUSH)
                    && phases.contains(MaterialPufferfish.REST) && firstWindupTicks == 8 && damaged,
                    "Provoked sturdy fish did not retaliate with a short-tier rush: phases=" + phases
                            + ", windupTicks=" + firstWindupTicks + ", damaged=" + damaged);
        } finally { player.discard(); fish.discard(); }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void mobProfilesAreIndependentOfItemDamageAndPreservedOnLoad(GameTestHelper helper) {
        for (var variant : PufferfishMobs.VARIANTS.values()) {
            var fish = variant.entity().get().create(helper.getLevel());
            double[] expected = switch (fish.kind()) {
                case COPPER -> new double[]{16, 4, 2};
                case IRON -> new double[]{20, 5, 4};
                case GOLDEN -> new double[]{30, 3, 2};
                case DIAMOND -> new double[]{40, 8, 8};
                case STURDY -> new double[]{20, 8, 8};
                case REDSTONE -> new double[]{22, 5, 4};
                case AMETHYST -> new double[]{28, 6, 6};
                case SCULK -> new double[]{45, 9, 8};
                case NETHERITE -> new double[]{60, 10, 12};
                case HEAVY -> new double[]{80, 12, 16};
                case RADIANT -> new double[]{60, 8, 8};
                case VOID -> new double[]{80, 12, 12};
                case NORMAL -> throw new AssertionError("Unexpected normal material");
            };
            double resistance = fish.kind() == PufferfishMaterial.HEAVY ? 0.75
                    : fish.kind() == PufferfishMaterial.SCULK ? 0.25 : 0;
            helper.assertTrue(fish.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) == resistance,
                    "Incorrect living fish knockback resistance: " + variant.fish().getId());
            helper.assertTrue(fish.getMaxHealth() == expected[0] && fish.getHealth() == expected[0]
                    && fish.getAttributeValue(Attributes.ATTACK_DAMAGE) == expected[1]
                    && fish.getArmorValue() == expected[2], "Incorrect living fish profile: " + variant.fish().getId());
            var item = fish.fish().copy();
            item.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.DENSITY), 5);
            fish.setFish(item);
            helper.assertTrue(fish.getAttributeValue(Attributes.ATTACK_DAMAGE) == expected[1], "Item enchantments changed mob damage");
            fish.setHealth(7);
            var data = new net.minecraft.nbt.CompoundTag();
            fish.saveWithoutId(data);
            var restored = variant.entity().get().create(helper.getLevel());
            restored.load(data);
            helper.assertTrue(restored.getMaxHealth() == expected[0] && restored.getHealth() == 7
                    && restored.getArmorValue() == expected[2]
                    && restored.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) == resistance, "Reloading changed mob balance or healed the fish");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void knockbackResistanceFollowsInflationAndSurvivesReload(GameTestHelper helper) {
        for (var variant : PufferfishMobs.VARIANTS.values()) {
            var fish = variant.entity().get().create(helper.getLevel());
            double inflated = switch (fish.kind()) {
                case COPPER, IRON, GOLDEN, STURDY, REDSTONE -> 0.3;
                case AMETHYST -> 0.4;
                case DIAMOND, SCULK, RADIANT, VOID -> 0.5;
                case NETHERITE -> 0.75;
                case HEAVY -> 1.0;
                case NORMAL -> 0.0;
            };
            for (int state : new int[]{0, 1, 2, 1, 0}) {
                fish.setPuffState(state);
                double expected = state > 0 ? inflated : fish.kind() == PufferfishMaterial.HEAVY ? 0.75
                        : fish.kind() == PufferfishMaterial.SCULK ? 0.25 : 0;
                helper.assertTrue(fish.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) == expected,
                        "Incorrect resistance after puff state transition: " + variant.fish().getId() + " / " + state);
                fish.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                fish.knockback(1, 1, 0);
                helper.assertTrue(Math.abs(fish.getDeltaMovement().horizontalDistance() - (1 - expected)) < 0.0001,
                        "Inflation did not reduce actual knockback by the expected amount");
                var data = new net.minecraft.nbt.CompoundTag();
                fish.saveWithoutId(data);
                var restored = variant.entity().get().create(helper.getLevel());
                restored.load(data);
                helper.assertTrue(restored.getPuffState() == state
                        && restored.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) == expected,
                        "Reloading lost inflation-dependent resistance");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void bucketCaptureUsesInclusiveHealthLimitsAndPreservesHealth(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "fish-capture-test"));
        player.setGameMode(GameType.SURVIVAL);
        var pos = helper.absolutePos(new BlockPos(2, 2, 2));
        for (var variant : PufferfishMobs.VARIANTS.values()) {
            var fish = variant.entity().get().create(level);
            fish.setNoAi(true);
            fish.setPos(pos.getX(), pos.getY(), pos.getZ());
            var stack = fish.fish().copy();
            stack.set(DataComponents.CUSTOM_NAME, Component.literal("Captured elite"));
            fish.setFish(stack);
            level.addFreshEntity(fish);
            float limit = switch (fish.kind()) {
                case AMETHYST -> 21;
                case DIAMOND -> 20;
                case SCULK -> 22.5F;
                case NETHERITE, RADIANT -> 15;
                case VOID -> 40;
                case HEAVY -> 20;
                default -> fish.getMaxHealth();
            };
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
            if (limit < fish.getMaxHealth()) {
                fish.setHealth(limit + 0.25F);
                helper.assertTrue(!fish.interact(player, InteractionHand.MAIN_HAND).consumesAction() && !fish.isRemoved()
                        && player.getMainHandItem().is(Items.WATER_BUCKET), "Healthy rare fish was captured or consumed the bucket");
            }
            fish.setHealth(limit);
            fish.interact(player, InteractionHand.MAIN_HAND);
            var bucket = player.getMainHandItem().copy();
            helper.assertTrue(fish.isRemoved() && bucket.is(variant.bucket().get()), "Capture failed at the inclusive health boundary");
            ((MobBucketItem) bucket.getItem()).checkExtraContent(null, level, bucket, pos);
            var released = level.getEntitiesOfClass(MaterialPufferfish.class, new AABB(pos).inflate(2));
            helper.assertTrue(released.size() == 1 && released.getFirst().getHealth() == limit
                    && ItemStack.isSameItemSameComponents(released.getFirst().fish(), stack), "Bucket release lost health or fish components");
            released.forEach(MaterialPufferfish::discard);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void contactAndActiveAttacksShareCooldown(GameTestHelper helper) {
        var target = helper.spawn(EntityType.COW, new BlockPos(2, 2, 2));
        target.setNoAi(true);
        for (var variant : PufferfishMobs.VARIANTS.values()) {
            var fish = variant.entity().get().create(helper.getLevel());
            fish.setNoAi(true);
            fish.setPuffState(2);
            fish.setPos(target.position());
            target.removeAllEffects();
            target.setHealth(target.getMaxHealth());
            target.invulnerableTime = 0;
            fish.sting(target);
            float health = target.getHealth();
            helper.assertTrue(health < target.getMaxHealth(), "Contact attack did no damage");
            target.invulnerableTime = 0;
            fish.sting(target);
            helper.assertTrue(!fish.strike(target, 1, fish.attackInterval()) && target.getHealth() == health,
                    "Contact and deliberate attacks dealt duplicate damage during cooldown");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void disguiseDoesNotPreventStingsOrRetaliation(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setNoGravity(true);
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.PUFFERFISH));
        player.setPos(helper.absolutePos(new BlockPos(2, 2, 2)).getCenter());
        var fish = fish(helper, "diamond");
        fish.setPos(player.position());
        fish.setPuffState(2);
        helper.assertTrue(fish.isDisguisedFrom(player), "Headgear was not recognized before contact");
        fish.sting(player);
        helper.assertTrue(player.getHealth() < player.getMaxHealth(), "Headgear prevented contact damage from an inflated material fish");
        fish.hurt(level.damageSources().playerAttack(player), 1);
        helper.assertTrue(!fish.isDisguisedFrom(player) && fish.isAngryAt(player), "Attacking did not break disguise");
        player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        helper.succeed();
    }

    @GameTest(template = "combat_pool")
    public static void activeFishRecognizeDisguiseWaterAndLineOfSight(GameTestHelper helper) {
        pool(helper);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setNoGravity(true);
        player.setPos(helper.absolutePos(new BlockPos(9, 3, 7)).getCenter());
        player.tick();
        helper.getLevel().addFreshEntity(player);
        var fish = fish(helper, "iron");
        try {
            helper.assertTrue(fish.findCombatTarget() == player, "Active fish did not acquire an unprovoked nearby player");
            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.PUFFERFISH));
            helper.assertTrue(fish.findCombatTarget() == null, "Disguised player attracted an unprovoked attack");
            fish.hurt(helper.getLevel().damageSources().playerAttack(player), 0.1F);
            helper.assertTrue(fish.findCombatTarget() == player, "Angry fish did not pursue the disguised attacker");
            for (int y = 1; y <= 6; y++) for (int z = 1; z <= 14; z++) helper.setBlock(new BlockPos(7, y, z), Blocks.STONE);
            helper.assertTrue(fish.findCombatTarget() == null, "Fish acquired a target through a wall");
            fish.setNoAi(true);
            fish.setPuffState(2);
            fish.tick();
            helper.assertTrue(Math.abs(fish.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) - 0.3) < 0.0001,
                    "Inflated iron fish did not gain 30 percent knockback resistance");
            fish.setPuffState(0);
            fish.tick();
            helper.assertTrue(fish.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) == 0,
                    "Deflated iron fish retained knockback resistance");
        } finally { player.discard(); fish.discard(); }
        helper.succeed();
    }

    @GameTest(template = "combat_pool")
    public static void neutralFishNeverPursueAndActiveFishPerformTelegraphedRushes(GameTestHelper helper) {
        pool(helper);
        var target = helper.spawn(EntityType.COW, new BlockPos(9, 3, 7));
        target.setNoAi(true);
        target.setNoGravity(true);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        target.setHealth(1000);
        target.tick();
        for (String kind : java.util.List.of("copper", "golden", "iron", "diamond", "netherite", "heavy", "radiant")) {
            var fish = fish(helper, kind);
            fish.getRandom().setSeed(514);
            fish.hurt(helper.getLevel().damageSources().mobAttack(target), 0.1F);
            var phases = new HashSet<Integer>();
            double closest = Double.MAX_VALUE;
            for (int tick = 0; tick < (kind.equals("radiant") ? 320 : 130); tick++) {
                fish.tick();
                phases.add(fish.attackPhase());
                if (fish.attackPhase() == MaterialPufferfish.REST) helper.assertTrue(fish.getPuffState() == 1,
                        "Normal attack recovery did not stay half inflated: " + kind);
                closest = Math.min(closest, fish.distanceToSqr(target));
                target.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                target.invulnerableTime = 0;
                if (!fish.isHostileToPlayers()) helper.assertTrue(fish.getTarget() == null && fish.attackPhase() == MaterialPufferfish.IDLE,
                        "Neutral fish pursued its attacker: " + kind);
            }
            if (fish.isHostileToPlayers()) helper.assertTrue(phases.contains(MaterialPufferfish.WINDUP) && phases.contains(MaterialPufferfish.RUSH)
                    && (phases.contains(MaterialPufferfish.REST) || phases.contains(MaterialPufferfish.RECOVERY)) && closest < 9,
                    "Active fish did not pursue, telegraph, rush and recover: " + kind + " " + phases);
            if (kind.equals("radiant")) helper.assertTrue(phases.contains(MaterialPufferfish.PULSE), "Radiant fish never telegraphed its pulse");
            fish.discard();
        }
        target.discard();
        helper.succeed();
    }

    @GameTest(template = "combat_pool")
    public static void heavyMissExposesArmorAndNetheriteCanChainRushes(GameTestHelper helper) {
        pool(helper);
        var target = helper.spawn(EntityType.COW, new BlockPos(9, 3, 7));
        target.setNoAi(true);
        target.setNoGravity(true);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        target.setHealth(1000);
        target.tick();
        var heavy = fish(helper, "heavy");
        heavy.hurt(helper.getLevel().damageSources().mobAttack(target), 0.1F);
        boolean dodged = false, exposed = false, recovered = false;
        for (int tick = 0; tick < 120; tick++) {
            heavy.tick();
            if (!dodged && heavy.attackPhase() == MaterialPufferfish.RUSH) {
                var pos = helper.absolutePos(new BlockPos(9, 3, 11));
                target.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
                target.tick();
                dodged = true;
            }
            if (heavy.attackPhase() == MaterialPufferfish.RECOVERY) {
                exposed = true;
                helper.assertTrue(heavy.getArmorValue() == 8 && heavy.getPuffState() == 0, "Heavy miss did not expose its armor");
            } else if (exposed && heavy.getArmorValue() == 16) recovered = true;
        }
        helper.assertTrue(dodged && exposed && recovered, "Heavy rush did not commit its direction and recover after a miss");
        heavy.discard();
        target.setPos(helper.absolutePos(new BlockPos(9, 3, 7)).getCenter());
        target.tick();
        var netherite = fish(helper, "netherite");
        netherite.getRandom().setSeed(29);
        netherite.hurt(helper.getLevel().damageSources().mobAttack(target), 0.1F);
        boolean gap = false, secondRush = false;
        for (int tick = 0; tick < 700; tick++) {
            netherite.tick();
            target.invulnerableTime = 0;
            target.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            if (netherite.attackPhase() == MaterialPufferfish.COMBO_GAP) gap = true;
            if (gap && netherite.attackPhase() == MaterialPufferfish.RUSH) { secondRush = true; break; }
        }
        helper.assertTrue(gap && secondRush, "Netherite never performed a telegraphed second rush");
        netherite.discard();
        target.discard();
        helper.succeed();
    }

    @GameTest(template = "combat_pool")
    public static void radiantMobAttacksStackWitherLikeWeapons(GameTestHelper helper) {
        pool(helper);
        var target = helper.spawn(EntityType.COW, new BlockPos(6, 3, 7));
        target.setNoAi(true);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        target.setHealth(1000);
        var weaponTarget = EntityType.COW.create(helper.getLevel());
        try {
            for (int hit = 0; hit < 12; hit++) {
                var attacker = fish(helper, "radiant");
                int puff = hit % 2 + 1;
                attacker.setPuffState(puff);
                target.invulnerableTime = 0;
                long seed = 4096L + hit * 98171L;
                for (var victim : java.util.List.of(target, weaponTarget)) {
                    var wither = victim.getEffect(MobEffects.WITHER);
                    victim.removeAllEffects();
                    if (wither != null) victim.addEffect(new MobEffectInstance(MobEffects.WITHER, 20, wither.getAmplifier()));
                }
                attacker.getRandom().setSeed(seed);
                switch (hit % 3) {
                    case 0 -> attacker.sting(target);
                    case 1 -> helper.assertTrue(attacker.strike(target, 0, attacker.attackInterval()), "Radiant direct attack missed");
                    case 2 -> attacker.pulse();
                }
                attacker.getRandom().setSeed(seed);
                PufferfishCombat.hitEffects(attacker.fish(), weaponTarget, attacker, net.minecraft.world.phys.Vec3.ZERO);
                for (var effect : java.util.List.of(MobEffects.WITHER, MobEffects.GLOWING, MobEffects.BLINDNESS,
                        MobEffects.DARKNESS, MobEffects.HUNGER, MobEffects.WEAKNESS)) {
                    var actual = target.getEffect(effect);
                    var expected = weaponTarget.getEffect(effect);
                    helper.assertTrue(actual == null ? expected == null : expected != null
                                    && actual.getAmplifier() == expected.getAmplifier()
                                    && actual.getDuration() == (effect.equals(MobEffects.WITHER) ? puff * 60 : expected.getDuration()),
                            "Living radiant fish effects diverged from weapon effects");
                }
                attacker.discard();
            }
            target.removeAllEffects();
            var attacker = fish(helper, "radiant");
            attacker.setPuffState(2);
            target.setInvulnerable(true);
            target.invulnerableTime = 0;
            helper.assertTrue(!attacker.strike(target, 0, 0) && !target.hasEffect(MobEffects.WITHER), "Failed attack applied wither");
            target.setInvulnerable(false);
            TestEffects.prepareWitherHit(target, attacker, 4096);
            helper.assertTrue(attacker.strike(target, 0, 0), "Radiant attack failed after invulnerability ended");
            TestEffects.assertWitherHit(helper, target, -1, 4096);
            attacker.discard();
        } finally { target.discard(); }
        helper.succeed();
    }

    @GameTest(template = "combat_pool")
    public static void radiantPulseHealsEveryFishVariantAndItselfOnlyOnce(GameTestHelper helper) {
        pool(helper);
        var caster = fish(helper, "radiant");
        caster.setNoAi(true);
        caster.setHealth(5);
        helper.getLevel().addFreshEntity(caster);
        var targets = new java.util.ArrayList<net.minecraft.world.entity.animal.Pufferfish>();
        targets.add(EntityType.PUFFERFISH.create(helper.getLevel()));
        for (var color : net.minecraft.world.item.DyeColor.values()) {
            var target = EntityType.PUFFERFISH.create(helper.getLevel());
            PufferfishColors.set(target, color);
            targets.add(target);
        }
        for (var variant : PufferfishMobs.VARIANTS.values()) targets.add(variant.entity().get().create(helper.getLevel()));
        try {
            for (var target : targets) {
                target.setNoAi(true);
                target.setHealth(1);
                target.setPos(caster.position().add(1, 0, 0));
                helper.getLevel().addFreshEntity(target);
            }
            caster.pulse();
            helper.assertTrue(caster.getHealth() == 25, "Pulse did not heal its caster by exactly twenty health");
            for (var target : targets) {
                helper.assertTrue(target.getHealth() == Math.min(target.getMaxHealth(), 21),
                        "Pulse failed to heal a fish variant or exceeded its maximum health");
                helper.assertTrue(!target.hasEffect(MobEffects.WITHER) && !target.hasEffect(MobEffects.GLOWING),
                        "Healing pulse applied hostile effects to a fish");
            }
            caster.pulse();
            helper.assertTrue(caster.getHealth() == 25, "Pulse healed again during cooldown");
            for (var target : targets) helper.assertTrue(target.getHealth() == Math.min(target.getMaxHealth(), 21),
                    "Pulse healed a nearby fish again during cooldown");
        } finally { targets.forEach(net.minecraft.world.entity.Entity::discard); caster.discard(); }
        helper.succeed();
    }

    @GameTest(template = "combat_pool")
    public static void radiantHealingUsesSphericalRangeIncludesCoveredFishAndDoesNotRevive(GameTestHelper helper) {
        pool(helper);
        var caster = fish(helper, "radiant");
        caster.setHealth(caster.getMaxHealth() - 1);
        var edge = fish(helper, "heavy");
        var outside = fish(helper, "heavy");
        var covered = fish(helper, "heavy");
        var dead = fish(helper, "heavy");
        edge.setPos(caster.position().add(3, 0, 0));
        outside.setPos(caster.position().add(3.01, 0, 0));
        covered.setPos(caster.position().add(0, 0, 2));
        dead.setPos(caster.position().add(1, 0, 0));
        var targets = java.util.List.of(edge, outside, covered, dead);
        try {
            for (var target : targets) {
                target.setNoAi(true);
                target.setHealth(target == dead ? 0 : 10);
                helper.getLevel().addFreshEntity(target);
            }
            for (int x = 4; x <= 6; x++) for (int y = 2; y <= 5; y++) helper.setBlock(new BlockPos(x, y, 8), Blocks.STONE);
            caster.pulse();
            helper.assertTrue(caster.getHealth() == caster.getMaxHealth(), "Self-healing exceeded maximum health");
            helper.assertTrue(edge.getHealth() == 30 && covered.getHealth() == 30, "Healing missed a fish at the radius boundary or behind cover");
            helper.assertTrue(outside.getHealth() == 10 && dead.getHealth() == 0, "Healing exceeded its range or revived a dead fish");
        } finally { targets.forEach(MaterialPufferfish::discard); caster.discard(); }
        helper.succeed();
    }

    @GameTest(template = "combat_pool")
    public static void radiantPulseHasRangeCoverAndSharedAttackCooldown(GameTestHelper helper) {
        pool(helper);
        var fish = fish(helper, "radiant");
        fish.setPuffState(2);
        var near = helper.spawn(EntityType.COW, new BlockPos(7, 3, 7));
        var far = helper.spawn(EntityType.COW, new BlockPos(10, 3, 7));
        var covered = helper.spawn(EntityType.COW, new BlockPos(5, 3, 9));
        for (var target : java.util.List.of(near, far, covered)) { target.setNoAi(true); target.setNoGravity(true); }
        for (int x = 4; x <= 6; x++) for (int y = 2; y <= 5; y++) helper.setBlock(new BlockPos(x, y, 8), Blocks.STONE);
        fish.getRandom().setSeed(4096);
        fish.pulse();
        helper.assertTrue(near.getLastDamageSource().getLocalizedDeathMessage(near).getContents()
                        instanceof net.minecraft.network.chat.contents.TranslatableContents message
                        && message.getKey().equals("death.attack.pufferfish_please.radiant_pufferfish"),
                "Radiant pulse did not use its variant death message");
        helper.assertTrue(near.getHealth() < near.getMaxHealth() && near.hasEffect(MobEffects.GLOWING)
                && near.getEffect(MobEffects.WITHER).getAmplifier() == 0 && near.getEffect(MobEffects.WITHER).getDuration() == 120,
                "Radiant pulse did not apply initial Wither I and glowing");
        helper.assertTrue(far.getHealth() == far.getMaxHealth() && covered.getHealth() == covered.getMaxHealth(),
                "Pulse passed through cover or exceeded its radius");
        float health = near.getHealth();
        near.invulnerableTime = 0;
        fish.pulse();
        fish.sting(near);
        helper.assertTrue(near.getHealth() == health && near.getEffect(MobEffects.WITHER).getAmplifier() == 0
                && !near.hasEffect(MobEffects.BLINDNESS), "Pulse duplicated damage or stacked effects during cooldown");
        fish.discard();
        helper.succeed();
    }
}
