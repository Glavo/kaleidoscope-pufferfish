// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import com.mojang.authlib.GameProfile;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.phys.Vec3;
import org.glavo.mcmod.pufferfish.umbrella.UmbrellaSwingPayload;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaBehavior;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeather;
import org.glavo.mcmod.pufferfish.weather.RainPufferfish;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGenes;
import org.glavo.mcmod.pufferfish.genetics.PufferfishTrait;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaCombat;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaItem;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaState;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellas;
import org.jetbrains.annotations.NotNullByDefault;

/// Exercises umbrella crafting, controls and material effects.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class PufferfishUmbrellaGameTests {
    /// Tests only.
    private PufferfishUmbrellaGameTests() {}

    /// All skins have shaped recipes with independent tier and thick hide inheritance.
    @GameTest(template = "empty")
    public static void umbrellaRecipes(GameTestHelper helper) {
        var level = helper.getLevel();
        var enchantments = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        helper.assertTrue(PufferfishUmbrellas.VARIANTS.size() == PufferfishVariant.ALL.size(), "Missing umbrellas");
        for (var variant : PufferfishVariant.ALL) {
            var tier = new ItemStack(variant.skin());
            tier.set(PufferfishPlease.SKIN_LEVEL.get(), PufferfishLevel.LEVEL_10);
            var thick = new ItemStack(variant.skin());
            PufferfishGenes.set(thick, PufferfishGenes.DEFAULT.withTrait(PufferfishTrait.THICK_SKINNED, 2));
            var input = CraftingInput.of(3, 3, List.of(tier, thick, new ItemStack(variant.skin()),
                    ItemStack.EMPTY, new ItemStack(Items.STICK), ItemStack.EMPTY,
                    ItemStack.EMPTY, new ItemStack(Items.STICK), ItemStack.EMPTY));
            var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow();
            var result = recipe.value().assemble(input, level.registryAccess());
            int base = PufferfishUmbrellas.VARIANTS.get(variant).toStack().getMaxDamage();
            helper.assertTrue(PufferfishVariant.of(result) == variant && PufferfishUmbrellaItem.tier(result) == 10
                    && PufferfishGenes.traitGrade(result, PufferfishTrait.THICK_SKINNED) == 2
                    && result.getMaxDamage() == Math.round(Math.round(base * 1.1) * 1.3)
                    && !result.has(PufferfishPlease.UMBRELLA_STATE), "Invalid umbrella for " + variant);
            for (var key : List.of(Enchantments.SHARPNESS, Enchantments.IMPALING, Enchantments.UNBREAKING,
                    Enchantments.MENDING, Enchantments.THORNS, Enchantments.DENSITY, Enchantments.WIND_BURST)) {
                boolean heavyOnly = key == Enchantments.DENSITY || key == Enchantments.WIND_BURST;
                helper.assertTrue(result.supportsEnchantment(enchantments.getHolderOrThrow(key))
                        == (!heavyOnly || variant == PufferfishVariant.HEAVY), "Invalid enchantment " + key + " for " + variant);
            }
        }
        helper.succeed();
    }

    /// Supplies an open offhand canopy.
    private static ItemStack equip(Player player, PufferfishVariant variant) {
        var stack = PufferfishUmbrellas.VARIANTS.get(variant).toStack();
        new PufferfishUmbrellaState(true, 0).store(stack);
        player.setItemInHand(InteractionHand.OFF_HAND, stack);
        return stack;
    }

    /// Verifies glide priority, the heavy slam and pet immunity.
    @GameTest(template = "chariot_arena")
    public static void umbrellaLanding(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absolutePos(new BlockPos(5, 5, 5)).getCenter());
        player.setOnGround(false);
        for (var variant : List.of(PufferfishVariant.NORMAL, PufferfishVariant.RADIANT, PufferfishVariant.VOID, PufferfishVariant.HEAVY)) {
            equip(player, variant);
            player.fallDistance = 9;
            player.setDeltaMovement(0, -1, 0);
            PufferfishUmbrellaBehavior.move(player);
            double expected = variant == PufferfishVariant.HEAVY ? -1.06 : variant == PufferfishVariant.RADIANT || variant == PufferfishVariant.VOID ? -0.12 : -0.16;
            helper.assertTrue(Math.abs(player.getDeltaMovement().y - expected) < 0.001
                    && player.fallDistance == (variant == PufferfishVariant.HEAVY ? 9 : 0), "Wrong glide for " + variant);
        }
        var cat = helper.spawn(EntityType.CAT, new BlockPos(4, 5, 5));
        var enemy = helper.spawn(EntityType.ZOMBIE, new BlockPos(6, 5, 5));
        float hp = cat.getHealth();
        var fall = new LivingFallEvent(player, 9, 1);
        PufferfishUmbrellaBehavior.fall(fall);
        helper.assertTrue(fall.getDamageMultiplier() < 1 && enemy.getHealth() < enemy.getMaxHealth()
                && cat.getHealth() == hp, "Heavy landing failed");
        helper.succeed();
    }

    /// One canopy blocks rain and incoming arrows, with no wear on obsidian.
    @GameTest(template = "chariot_arena")
    public static void umbrellaShelter(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absolutePos(new BlockPos(5, 3, 5)).getCenter());
        level.addFreshEntity(player);
        float hp = player.getHealth();
        try {
            for (var variant : List.of(PufferfishVariant.NORMAL, PufferfishVariant.STURDY)) {
                var stack = equip(player, variant);
                var drop = new RainPufferfish(PufferfishWeather.RAIN_PUFFERFISH.get(), level);
                drop.setPos(player.position().add(0.5, 0, 0));
                drop.setVolatile(true);
                drop.resolveImpact(level, false);
                var ordinary = new RainPufferfish(PufferfishWeather.RAIN_PUFFERFISH.get(), level);
                ordinary.setPos(player.getEyePosition().add(0, 0.8, 0));
                ordinary.setDeltaMovement(0, -0.8, 0);
                ordinary.tick();
                helper.assertTrue(ordinary.isRemoved() && player.getHealth() == hp && player.getActiveEffects().isEmpty()
                        && stack.getDamageValue() == (variant == PufferfishVariant.STURDY ? 0 : 2), "Failed rain shield " + variant);
                var arrow = new Arrow(EntityType.ARROW, level);
                arrow.setPos(player.getEyePosition().add(0, 1, 0));
                arrow.setDeltaMovement(0, -1, 0);
                var impact = new ProjectileImpactEvent(arrow, new EntityHitResult(player, player.getEyePosition()));
                NeoForge.EVENT_BUS.post(impact);
                helper.assertTrue(impact.isCanceled() && arrow.getDeltaMovement().y > 0
                        && stack.getDamageValue() == (variant == PufferfishVariant.STURDY ? 0 : 3), "Arrow deflection failed");
            }
        } finally {
            player.discard();
        }
        helper.succeed();
    }

    /// An aerial stab follows the reticle through the first target, but not through walls or into adjacent lanes.
    @GameTest(template = "chariot_arena")
    public static void umbrellaPiercing(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var pos = helper.absolutePos(new BlockPos(5, 3, 5));
        player.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(pos));
        player.setYRot(0);
        player.setXRot(0);
        player.setNoGravity(true);
        var stack = PufferfishUmbrellas.VARIANTS.get(PufferfishVariant.NORMAL).toStack();
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        for (int i = 0; i < 24; i++) player.tick();
        var first = helper.spawn(EntityType.CREEPER, new BlockPos(5, 3, 6));
        var behind = helper.spawn(EntityType.CREEPER, new BlockPos(5, 3, 8));
        var side = helper.spawn(EntityType.CREEPER, new BlockPos(6, 3, 8));
        var far = helper.spawn(EntityType.CREEPER, new BlockPos(5, 3, 10));
        player.attack(first);
        helper.assertTrue(behind.getHealth() < behind.getMaxHealth() && behind.hasEffect(MobEffects.POISON)
                && side.getHealth() == side.getMaxHealth() && far.getHealth() == far.getMaxHealth()
                && stack.getDamageValue() == 1, "Invalid piercing hit, health=" + behind.getHealth() + ", effects="
                        + behind.getActiveEffects() + ", wear=" + stack.getDamageValue());
        player.setDeltaMovement(Vec3.ZERO);
        behind.setHealth(behind.getMaxHealth());
        behind.invulnerableTime = first.invulnerableTime = 0;
        helper.getLevel().setBlockAndUpdate(pos.offset(0, 1, 2), Blocks.STONE.defaultBlockState());
        for (int i = 0; i < 24; i++) player.tick();
        player.attack(first);
        helper.assertTrue(behind.getHealth() == behind.getMaxHealth() && stack.getDamageValue() == 2, "Stab crossed a wall");
        helper.succeed();
    }

    /// A full sprint thrust applies poison and a forward step only after successful damage.
    @GameTest(template = "chariot_arena")
    public static void umbrellaLunge(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absolutePos(new BlockPos(5, 3, 5)).getCenter());
        player.setNoGravity(true);
        player.setYRot(0);
        var stack = PufferfishUmbrellas.VARIANTS.get(PufferfishVariant.NORMAL).toStack();
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        for (int i = 0; i < 24; i++) player.tick();
        for (int z = 5; z <= 7; z++) helper.setBlock(new BlockPos(5, 2, z), Blocks.STONE);
        var enemy = helper.spawn(EntityType.VILLAGER, new BlockPos(5, 3, 7));
        float hp = enemy.getHealth();
        player.setOnGround(true);
        player.setSprinting(true);
        player.attack(enemy);
        helper.assertTrue(Math.abs(hp - enemy.getHealth() - 6.25F) < 0.01 && enemy.hasEffect(MobEffects.POISON)
                && player.getDeltaMovement().z > 0, "Incorrect spear hit: " + (hp - enemy.getHealth()) + ", " + player.getDeltaMovement());
        new PufferfishUmbrellaState(true, 0).store(stack);
        for (int i = 0; i < 24; i++) player.tick();
        var other = helper.spawn(EntityType.VILLAGER, new BlockPos(5, 3, 7));
        player.setSprinting(false);
        player.attack(other);
        helper.assertTrue(Math.abs(hp - other.getHealth() - 2.75F) < 0.01 && other.getDeltaMovement().horizontalDistance() > 0.8,
                "Open slap did not trade damage for knockback");
        helper.succeed();
    }

    /// Creates a raised training platform with a five-block drop behind the last row.
    private static Player fighter(GameTestHelper helper, PufferfishVariant variant) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        for (int x = 3; x <= 9; x++) {
            for (int z = 4; z <= 9; z++) helper.setBlock(new BlockPos(x, 5, z), Blocks.STONE);
        }
        player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(6, 6, 6))));
        player.setNoGravity(true);
        player.setYRot(0);
        player.setXRot(0);
        player.setItemInHand(InteractionHand.MAIN_HAND, PufferfishUmbrellas.VARIANTS.get(variant).toStack());
        return player;
    }

    /// Recharge without letting movement from the previous strike alter the next aim ray.
    private static void draw(Player player) {
        player.setDeltaMovement(Vec3.ZERO);
        for (int i = 0; i < 26; i++) player.tick();
        player.setOnGround(true);
    }

    /// Checks both opener (0.80) and mid-retraction follow-up (0.70 / 0.75) charge thresholds.
    @GameTest(template = "chariot_arena")
    public static void umbrellaFollowUpTiming(GameTestHelper helper) {
        for (var variant : List.of(PufferfishVariant.NORMAL, PufferfishVariant.AMETHYST,
                PufferfishVariant.VOID, PufferfishVariant.HEAVY)) {
            var style = org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle.of(variant.material());
            var player = fighter(helper, variant);
            draw(player);
            player.resetAttackStrengthTicker();
            int openerTick = switch (variant.material()) {
                case HEAVY -> 14;
                case AMETHYST, VOID -> 9;
                default -> 8;
            };
            int followUpTick = switch (variant.material()) {
                case HEAVY -> 13;
                case AMETHYST, VOID -> 8;
                default -> 7;
            };
            for (int tick = 1; tick < followUpTick; tick++) player.tick();
            helper.assertTrue(!org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove.charged(
                    player, style, org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove.COMBO_2),
                    "Early follow-up: " + variant);
            player.tick();
            helper.assertTrue(org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove.charged(
                    player, style, org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove.COMBO_2),
                    "Late follow-up: " + variant);
            if (openerTick > followUpTick) {
                helper.assertTrue(!org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove.charged(player),
                        "Early opener: " + variant);
                player.tick();
            }
            helper.assertTrue(org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove.charged(player),
                    "Late opener: " + variant);
        }
        helper.succeed();
    }

    /// Waiting past the 22-tick retraction window must expire both a real opener and an empty practice stroke.
    @GameTest(template = "chariot_arena", timeoutTicks = 120)
    public static void umbrellaComboExpiry(GameTestHelper helper) {
        var player = fighter(helper, PufferfishVariant.NORMAL);
        var target = helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 7));
        var side = helper.spawn(EntityType.CREEPER, new BlockPos(7, 6, 7));
        target.setNoAi(true);
        side.setNoAi(true);
        draw(player);
        PufferfishUmbrellaCombat.swing(player, (byte) UmbrellaSwingPayload.AIR);
        helper.runAfterDelay(22, () -> {
            draw(player);
            player.attack(target);
            helper.assertTrue(side.getHealth() == 20, "Expired practice stroke led into a sweep");
            helper.runAfterDelay(22, () -> {
                draw(player);
                player.attack(helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 7)));
                helper.assertTrue(side.getHealth() == 20, "Expired opener led into a sweep");
                helper.runAfterDelay(21, () -> {
                    draw(player);
                    player.attack(helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 7)));
                    helper.assertTrue(side.getHealth() < 20, "Last valid follow-up missed its sweep");
                    helper.succeed();
                });
            });
        });
    }

    /// A target standing ahead must never block forward footwork, while solid walls and cliffs still do.
    @GameTest(template = "chariot_arena")
    public static void umbrellaForwardFootworkThroughTarget(GameTestHelper helper) {
        var player = fighter(helper, PufferfishVariant.NORMAL);
        var front = helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 7));
        front.setNoAi(true);
        draw(player);
        player.setSprinting(true);
        PufferfishUmbrellaCombat.swing(player, (byte) UmbrellaSwingPayload.FORWARD);
        player.attack(front);
        helper.assertTrue(player.getDeltaMovement().z > 0.15,
                "Sprint lunge was blocked by target: " + player.getDeltaMovement());
        player.setSprinting(false);
        draw(player);
        front.invulnerableTime = 0;
        front.setHealth(20);
        player.attack(front);
        draw(player);
        front.invulnerableTime = 0;
        front.setHealth(20);
        PufferfishUmbrellaCombat.swing(player, (byte) UmbrellaSwingPayload.FORWARD);
        player.attack(front);
        helper.assertTrue(player.getDeltaMovement().z > 0.25,
                "Finisher forward step was blocked by target: " + player.getDeltaMovement());

        // A solid wall immediately ahead must still stop forward movement.
        var wallPlayer = fighter(helper, PufferfishVariant.NORMAL);
        var wallTarget = helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 7));
        wallTarget.setNoAi(true);
        helper.setBlock(new BlockPos(6, 6, 8), Blocks.STONE);
        helper.setBlock(new BlockPos(6, 7, 8), Blocks.STONE);
        draw(wallPlayer);
        wallPlayer.setSprinting(true);
        PufferfishUmbrellaCombat.swing(wallPlayer, (byte) UmbrellaSwingPayload.FORWARD);
        wallPlayer.attack(wallTarget);
        helper.assertTrue(wallPlayer.getDeltaMovement().z == 0,
                "Forward lunge ignored a solid wall: " + wallPlayer.getDeltaMovement());

        // Removing the floor ahead must still prevent stepping off a cliff.
        var cliffPlayer = fighter(helper, PufferfishVariant.NORMAL);
        cliffPlayer.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(6, 6, 8))));
        var cliffTarget = helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 9));
        cliffTarget.setNoAi(true);
        for (int z = 9; z <= 11; z++) helper.setBlock(new BlockPos(6, 5, z), Blocks.AIR);
        draw(cliffPlayer);
        cliffPlayer.setSprinting(true);
        PufferfishUmbrellaCombat.swing(cliffPlayer, (byte) UmbrellaSwingPayload.FORWARD);
        cliffPlayer.attack(cliffTarget);
        helper.assertTrue(cliffPlayer.getDeltaMovement().z == 0,
                "Forward lunge stepped off a cliff: " + cliffPlayer.getDeltaMovement());
        helper.succeed();
    }

    /// Mid-retraction pauses chain with relaxed charge, early pokes preserve progress, and post-retraction resets.
    @GameTest(template = "chariot_arena", timeoutTicks = 120)
    public static void umbrellaGenerousComboAndLightPoke(GameTestHelper helper) {
        var player = fighter(helper, PufferfishVariant.NORMAL);
        var front = helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 7));
        var side = helper.spawn(EntityType.CREEPER, new BlockPos(7, 6, 7));
        var rear = helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 10));
        var pokeDummy = helper.spawn(EntityType.CREEPER, new BlockPos(5, 6, 7));
        front.setNoAi(true);
        side.setNoAi(true);
        rear.setNoAi(true);
        pokeDummy.setNoAi(true);
        draw(player);
        player.attack(front);
        helper.assertTrue(side.getHealth() == 20 && rear.getHealth() == 20, "Opener hit extra targets");
        // Insert an uncharged light poke (< 0.70) without disturbing the pending COMBO_2.
        player.resetAttackStrengthTicker();
        player.attack(pokeDummy);
        helper.assertTrue(side.getHealth() == 20, "Light poke triggered a sweep");
        helper.runAfterDelay(12, () -> {
            // Advance exactly 7 ticks to reach the 0.70 follow-up threshold (below 0.80 opener charge).
            player.resetAttackStrengthTicker();
            for (int i = 0; i < 7; i++) player.tick();
            player.setDeltaMovement(Vec3.ZERO);
            player.setOnGround(true);
            front.invulnerableTime = 0;
            front.setHealth(20);
            player.attack(front);
            helper.assertTrue(side.getHealth() < 20 && rear.getHealth() == 20,
                    "COMBO_2 did not trigger at tick 12 with 0.70 follow-up charge");
            helper.runAfterDelay(18, () -> {
                draw(player);
                front.invulnerableTime = 0;
                front.setHealth(20);
                player.attack(front);
                helper.assertTrue(rear.getHealth() < 20,
                        "COMBO_3 did not trigger at tick 18 mid-retraction");
                // Clear poison from COMBO_2 before verifying that a fresh opener expires back to COMBO_1.
                draw(player);
                front.invulnerableTime = 0;
                front.setHealth(20);
                side.removeAllEffects();
                side.invulnerableTime = 0;
                side.setHealth(20);
                player.attack(front);
                helper.runAfterDelay(23, () -> {
                    draw(player);
                    front.invulnerableTime = 0;
                    front.setHealth(20);
                    player.attack(front);
                    helper.assertTrue(side.getHealth() == 20,
                            "Combo persisted after umbrella finished retracting");
                    helper.succeed();
                });
            });
        });
    }

    /// A light poke cannot skip the arc, and only the finisher pierces the far target.
    @GameTest(template = "chariot_arena")
    public static void umbrellaRangerCombo(GameTestHelper helper) {
        var player = fighter(helper, PufferfishVariant.NORMAL);
        var front = helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 7));
        var side = helper.spawn(EntityType.CREEPER, new BlockPos(7, 6, 7));
        var rear = helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 10));
        var flank = helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 5));
        var cat = helper.spawn(EntityType.CAT, new BlockPos(6, 6, 8));
        var pet = helper.spawn(EntityType.WOLF, new BlockPos(7, 6, 8));
        pet.setTame(true, true);
        var fish = helper.spawn(EntityType.PUFFERFISH, new BlockPos(6, 6, 8));
        draw(player);
        player.attack(front);
        helper.assertTrue(front.getHealth() == 15 && side.getHealth() == 20 && rear.getHealth() == 20, "Opener was not single-target");
        player.attack(helper.spawn(EntityType.CREEPER, new BlockPos(5, 6, 8)));
        draw(player);
        front.invulnerableTime = 0;
        PufferfishUmbrellaCombat.swing(player, (byte) (UmbrellaSwingPayload.LEFT | UmbrellaSwingPayload.SEQUENCE));
        player.attack(front);
        helper.assertTrue(Math.abs(side.getHealth() - 17.25F) < 0.01 && side.hasEffect(MobEffects.POISON)
                && player.getDeltaMovement().x > 0.24 && rear.getHealth() == 20, "Invalid second arc or strafe");
        draw(player);
        front.invulnerableTime = 0;
        PufferfishUmbrellaCombat.swing(player, (byte) UmbrellaSwingPayload.BACK);
        player.attack(front);
        helper.assertTrue(Math.abs(rear.getHealth() - 17) < 0.01 && flank.getDeltaMovement().z < 0
                && player.getDeltaMovement().z < -0.35 && player.getDeltaMovement().y > 0.1,
                "Invalid finisher: rear=" + rear.getHealth() + ", step=" + player.getDeltaMovement());
        for (var friend : List.of(cat, pet, fish)) {
            player.attack(friend);
            helper.assertTrue(friend.getHealth() == friend.getMaxHealth() && friend.getActiveEffects().isEmpty(),
                    "Friendly umbrella damage to " + friend);
        }
        helper.succeed();
    }

    /// Air practice advances without damage or wear. A real finisher may not push the wielder off a cliff.
    @GameTest(template = "chariot_arena")
    public static void umbrellaPracticeAndCliff(GameTestHelper helper) {
        var player = fighter(helper, PufferfishVariant.NORMAL);
        player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(6, 6, 4))));
        var target = helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 5));
        var side = helper.spawn(EntityType.CREEPER, new BlockPos(7, 6, 5));
        draw(player);
        PufferfishUmbrellaCombat.swing(player, (byte) (UmbrellaSwingPayload.AIR | UmbrellaSwingPayload.BACK));
        helper.assertTrue(player.getMainHandItem().getDamageValue() == 0 && target.getHealth() == 20
                && player.getDeltaMovement().horizontalDistance() == 0, "Practice caused gameplay effects");
        draw(player);
        player.attack(target);
        helper.assertTrue(side.getHealth() < 20, "Practice did not advance to the arc");
        draw(player);
        target.invulnerableTime = 0;
        PufferfishUmbrellaCombat.swing(player, (byte) UmbrellaSwingPayload.BACK);
        player.attack(target);
        helper.assertTrue(player.getDeltaMovement().horizontalDistance() == 0 && player.getDeltaMovement().y <= 0,
                "Unsafe backward step");
        helper.succeed();
    }

    /// Aerial rebounds are limited to two between landings.
    @GameTest(template = "chariot_arena")
    public static void umbrellaVault(GameTestHelper helper) {
        var player = fighter(helper, PufferfishVariant.NORMAL);
        var target = helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 7));
        for (int i = 0; i < 4; i++) {
            draw(player);
            if (i == 3) NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            target.invulnerableTime = 0;
            target.setHealth(20);
            player.setOnGround(false);
            player.fallDistance = 4;
            player.setDeltaMovement(0, -0.6, 0);
            player.attack(target);
            helper.assertTrue((player.getDeltaMovement().y >= 0.34 && player.fallDistance == 0) == (i != 2),
                    "Unexpected vault " + i + ": " + player.getDeltaMovement());
        }
        helper.succeed();
    }

    /// The heavy second cut catches wider angles and the third shockwave reaches multiple enemies.
    @GameTest(template = "chariot_arena")
    public static void umbrellaTitanCombo(GameTestHelper helper) {
        var player = fighter(helper, PufferfishVariant.HEAVY);
        var side = helper.spawn(EntityType.CREEPER, new BlockPos(8, 6, 7));
        for (int i = 0; i < 3; i++) {
            var front = helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 7));
            draw(player);
            side.invulnerableTime = 0;
            player.attack(front);
            if (i == 0) helper.assertTrue(front.getDeltaMovement().z >= 0.75 && side.getHealth() == 20, "Heavy opener");
            if (i == 1) helper.assertTrue(Math.abs(side.getHealth() - 13.175) < 0.01, "Heavy arc: " + side.getHealth());
        }
        helper.assertTrue(side.getHealth() < 8 && side.getDeltaMovement().horizontalDistance() > 1, "Missing heavy wave");
        draw(player);
        player.setOnGround(false);
        player.fallDistance = 8;
        var victim = helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 7));
        player.attack(victim);
        helper.assertTrue(!victim.isAlive() && player.fallDistance == 0, "Heavy smash was replaced by a vault");
        helper.succeed();
    }

    /// Phantom opens with a single-target thrust, sweeps cleanly on the second cut, and pierces on the third.
    @GameTest(template = "chariot_arena")
    public static void umbrellaPhantomCrossCuts(GameTestHelper helper) {
        var player = fighter(helper, PufferfishVariant.RADIANT);
        var side = helper.spawn(EntityType.CREEPER, new BlockPos(7, 6, 8));
        var wide = helper.spawn(EntityType.CREEPER, new BlockPos(8, 6, 7));
        var behind = helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 5));
        var rear = helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 10));
        var friend = helper.spawn(EntityType.CAT, new BlockPos(5, 6, 8));
        side.setNoAi(true);
        wide.setNoAi(true);
        behind.setNoAi(true);
        rear.setNoAi(true);
        friend.setNoAi(true);
        for (int index = 0; index < 3; index++) {
            draw(player);
            var front = helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 7));
            side.invulnerableTime = 0;
            side.setDeltaMovement(Vec3.ZERO);
            player.attack(front);
            if (index == 0) {
                helper.assertTrue(side.getHealth() == 20 && rear.getHealth() == 20,
                        "Phantom opener was not single-target");
            } else if (index == 1) {
                float expected = 20 - 8.5F * 0.55F;
                helper.assertTrue(Math.abs(side.getHealth() - expected) < 0.01F && side.hasEffect(MobEffects.GLOWING),
                        "Phantom sweep damage: " + side.getHealth());
                boolean right = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
                int direction = right ? 1 : -1;
                var motion = side.getDeltaMovement();
                // Vanilla hurt pushes radially. Remove its lateral component for the force check only.
                double radialX = motion.z * (side.getX() - player.getX()) / (side.getZ() - player.getZ());
                helper.assertTrue(direction * motion.x > 0 && Math.abs(motion.x - radialX - direction * 0.35) < 0.001,
                        "Wrong phantom sweep impulse: " + motion);
                helper.assertTrue(Math.abs(front.getHealth() - 11.5F) < 0.01F, "Primary target hit twice");
            } else {
                helper.assertTrue(rear.getHealth() < 20, "Phantom finisher did not pierce");
            }
            helper.assertTrue(behind.getHealth() == 20 && wide.getHealth() == 20 && friend.getHealth() == friend.getMaxHealth(),
                    "Phantom arc reached outside its cone or hit a companion");
        }
        helper.succeed();
    }

    /// Charged releases prime one counter, with extra reach and lingering effects for radiant attacks.
    @GameTest(template = "chariot_arena")
    public static void umbrellaRadiantCounter(GameTestHelper helper) {
        var player = fighter(helper, PufferfishVariant.RADIANT);
        var stack = player.getMainHandItem();
        stack.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        for (int i = 0; i < 16; i++) player.tick();
        player.releaseUsingItem();
        stack.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        player.releaseUsingItem();
        var front = helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 7));
        var far = helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 11));
        draw(player);
        player.attack(front);
        helper.assertTrue(!PufferfishUmbrellaCombat.hasMomentum(player) && Math.abs(front.getHealth() - 8.95) < 0.01
                && far.hasEffect(MobEffects.WITHER) && far.hasEffect(MobEffects.GLOWING) && far.getHealth() < 20,
                "Missing radiant riposte: " + front.getHealth() + ", " + far.getHealth());
        player.setDeltaMovement(Vec3.ZERO);
        stack.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        for (int i = 0; i < 16; i++) player.tick();
        player.releaseUsingItem();
        helper.assertTrue(!PufferfishUmbrellaCombat.hasMomentum(player), "A second charge bypassed wind recovery");
        helper.succeed();
    }

    /// Equipping a different weapon and returning to the original stack must break the sequence.
    @GameTest(template = "chariot_arena")
    public static void umbrellaInterruptedSequence(GameTestHelper helper) {
        var player = fighter(helper, PufferfishVariant.NORMAL);
        var stack = player.getMainHandItem();
        var side = helper.spawn(EntityType.CREEPER, new BlockPos(7, 6, 7));
        draw(player);
        player.attack(helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 7)));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        player.tick();
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        draw(player);
        player.attack(helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 7)));
        helper.assertTrue(side.getHealth() == 20, "Switching weapons retained the second strike");
        var canopy = PufferfishUmbrellas.VARIANTS.get(PufferfishVariant.NORMAL).toStack();
        player.setItemInHand(InteractionHand.OFF_HAND, canopy);
        player.setYRot(180);
        canopy.use(helper.getLevel(), player, InteractionHand.OFF_HAND);
        player.releaseUsingItem();
        // Keep the gust facing away until the strike so it cannot damage the witness.
        draw(player);
        helper.assertTrue(side.getHealth() == 20, "The opening gust reached behind the player");
        player.setYRot(0);
        player.attack(helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 7)));
        helper.assertTrue(side.getHealth() == 20, "Opening a canopy retained the second strike");
        helper.succeed();
    }

    /// Charged copper chains through the first two cuts and discharges only at the finish.
    @GameTest(template = "chariot_arena")
    public static void umbrellaCopperDischarge(GameTestHelper helper) {
        var player = fighter(helper, PufferfishVariant.COPPER.getFirst());
        var stack = player.getMainHandItem();
        new PufferfishUmbrellaState(false, PufferfishUmbrellaState.CHARGE).store(stack);
        var behind = helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 5));
        for (int index = 1; index <= 3; index++) {
            var primary = helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 7));
            draw(player);
            player.attack(primary);
            if (index < 3) {
                helper.assertTrue(PufferfishUmbrellaState.of(stack).lightningChargeTicks() > 0
                        && behind.getHealth() == 20, "Copper discharged early");
            } else {
                helper.assertTrue(!stack.has(PufferfishPlease.UMBRELLA_STATE)
                        && Math.abs(primary.getHealth() - 10.25) < 0.01 && behind.getHealth() == 18.5F,
                        "Invalid lightning strike or secondary arc");
            }
        }
        helper.succeed();
    }

    /// A spin strengthens a heavy landing without extending the ordinary slam radius.
    @GameTest(template = "chariot_arena")
    public static void umbrellaHeavySpinLanding(GameTestHelper helper) {
        var player = fighter(helper, PufferfishVariant.HEAVY);
        var stack = equip(player, PufferfishVariant.HEAVY);
        var enemy = helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 10));
        PufferfishUmbrellaBehavior.fall(new LivingFallEvent(player, 5, 1));
        helper.assertTrue(enemy.getHealth() == 20, "Ordinary slam reached a distant mob");
        stack.use(helper.getLevel(), player, InteractionHand.OFF_HAND);
        for (int tick = 0; tick < 6; tick++) player.tick();
        player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(6, 6, 6))));
        PufferfishUmbrellaBehavior.fall(new LivingFallEvent(player, 5, 1));
        helper.assertTrue(Math.abs(enemy.getHealth() - 11) < 0.01, "Spin did not strengthen and widen the slam");
        player.releaseUsingItem();
        helper.succeed();
    }

    /// The radiant third cut pierces past ordinary reach without spending a parry.
    @GameTest(template = "chariot_arena")
    public static void umbrellaRadiantPierce(GameTestHelper helper) {
        var player = fighter(helper, PufferfishVariant.RADIANT);
        var far = helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 11));
        for (int index = 1; index <= 3; index++) {
            draw(player);
            player.attack(helper.spawn(EntityType.CREEPER, new BlockPos(6, 6, 7)));
            helper.assertTrue(far.hasEffect(MobEffects.GLOWING) == (index == 3)
                    && far.hasEffect(MobEffects.WITHER) == (index == 3), "Radiant reach on strike " + index);
        }
        helper.succeed();
    }

    /// Front-facing gusts spare cats and enemies behind the player.
    @GameTest(template = "chariot_arena")
    public static void umbrellaGust(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absolutePos(new BlockPos(5, 3, 5)).getCenter());
        player.setYRot(0);
        player.setXRot(0);
        var stack = equip(player, PufferfishVariant.NORMAL);
        var front = helper.spawn(EntityType.ZOMBIE, new BlockPos(5, 3, 7));
        var back = helper.spawn(EntityType.ZOMBIE, new BlockPos(5, 3, 3));
        var cat = helper.spawn(EntityType.CAT, new BlockPos(5, 3, 6));
        float health = cat.getHealth();
        PufferfishUmbrellaState.CLOSED.store(stack);
        stack.use(helper.getLevel(), player, InteractionHand.OFF_HAND);
        helper.assertTrue(front.getDeltaMovement().z > 0 && front.getHealth() < front.getMaxHealth()
                && back.getHealth() == back.getMaxHealth() && cat.getHealth() == health && cat.getActiveEffects().isEmpty(),
                "Incorrect gust targets");
        player.releaseUsingItem();
        var second = helper.spawn(EntityType.ZOMBIE, new BlockPos(6, 3, 6));
        stack.use(helper.getLevel(), player, InteractionHand.OFF_HAND);
        helper.assertTrue(second.getHealth() == second.getMaxHealth(), "Repeated gust bypassed cooldown");
        equip(player, PufferfishVariant.SCULK);
        player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 100));
        helper.assertTrue(!player.hasEffect(MobEffects.DARKNESS), "Sculk umbrella allowed Darkness");
        helper.succeed();
    }

    /// A low frontal arrow grants momentum while a rear arrow passes the guard.
    @GameTest(template = "chariot_arena")
    public static void umbrellaSpinGuard(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absolutePos(new BlockPos(5, 3, 5)).getCenter());
        player.setNoGravity(true);
        player.setYRot(0);
        var stack = equip(player, PufferfishVariant.NORMAL);
        stack.use(helper.getLevel(), player, InteractionHand.OFF_HAND);
        for (int i = 0; i < 6; i++) player.tick();
        for (int sign : new int[] {-1, 1}) {
            var shot = new Arrow(EntityType.ARROW, helper.getLevel());
            shot.setPos(player.position().add(0, 0.2, sign));
            shot.setDeltaMovement(0, 0, -sign);
            var hit = new ProjectileImpactEvent(shot, new EntityHitResult(player, player.position().add(0, 0.2, 0)));
            NeoForge.EVENT_BUS.post(hit);
            helper.assertTrue(hit.isCanceled() == (sign > 0) && (shot.getOwner() == player) == (sign > 0),
                    "Incorrect spin sector for arrow from " + sign);
        }
        helper.assertTrue(stack.getDamageValue() == 1 && PufferfishUmbrellaCombat.hasMomentum(player), "Missing guard reward");
        player.setDeltaMovement(0, -1, 0);
        PufferfishUmbrellaBehavior.move(player);
        helper.assertTrue(Math.abs(player.getDeltaMovement().y + 0.12) < 0.001, "Spin glide failed");
        player.releaseUsingItem();
        helper.succeed();
    }

    /// Timed light releases grant wind while a grounded heavy release spends two durability.
    @GameTest(template = "chariot_arena")
    public static void umbrellaChargedRelease(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absolutePos(new BlockPos(5, 3, 5)).getCenter());
        player.setYRot(0);
        player.setNoGravity(true);
        var stack = equip(player, PufferfishVariant.NORMAL);
        stack.use(helper.getLevel(), player, InteractionHand.OFF_HAND);
        for (int i = 0; i < 16; i++) player.tick();
        helper.assertTrue(!PufferfishUmbrellaCombat.hasMomentum(player), "Charge rewarded before release");
        player.releaseUsingItem();
        helper.assertTrue(PufferfishUmbrellaCombat.hasMomentum(player), "Charged release did not grant wind");
        var heavy = equip(player, PufferfishVariant.HEAVY);
        heavy.use(helper.getLevel(), player, InteractionHand.OFF_HAND);
        for (int i = 0; i < 20; i++) {
            player.setOnGround(true);
            player.tick();
        }
        player.setOnGround(true);
        player.setPos(helper.absolutePos(new BlockPos(5, 3, 5)).getCenter());
        player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        var front = helper.spawn(EntityType.CREEPER, new BlockPos(5, 3, 7));
        var back = helper.spawn(EntityType.CREEPER, new BlockPos(5, 3, 3));
        player.releaseUsingItem();
        helper.assertTrue(heavy.getDamageValue() == 2 && front.getDeltaMovement().z > 1
                && front.getHealth() < 12 && back.getHealth() == back.getMaxHealth(),
                "Invalid heavy release: wear=" + heavy.getDamageValue() + ", hp=" + front.getHealth()
                        + ", velocity=" + front.getDeltaMovement() + ", relative=" + front.position().subtract(player.position()));
        helper.succeed();
    }

    /// Tests the Nether updraft both with and without a solid ceiling over the lava.
    @GameTest(template = "empty")
    public static void umbrellaThermal(GameTestHelper helper) {
        var nether = Objects.requireNonNull(helper.getLevel().getServer().getLevel(Level.NETHER));
        var player = new FakePlayer(nether, new GameProfile(UUID.randomUUID(), "UmbrellaTest"));
        var lava = new BlockPos(8, 200, 8);
        var original = nether.getBlockState(lava);
        var ceiling = nether.getBlockState(lava.above());
        try {
            nether.setBlock(lava, Blocks.LAVA.defaultBlockState(), Block.UPDATE_CLIENTS);
            player.setPos(lava.above(5).getCenter());
            player.setOnGround(false);
            equip(player, PufferfishVariant.NETHERITE);
            player.setDeltaMovement(0, -0.8, 0);
            PufferfishUmbrellaBehavior.move(player);
            helper.assertTrue(player.getDeltaMovement().y == 0.1, "Missing lava updraft");
            nether.setBlock(lava.above(), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            player.setDeltaMovement(0, -0.8, 0);
            PufferfishUmbrellaBehavior.move(player);
            helper.assertTrue(player.getDeltaMovement().y == -0.14, "Updraft crossed solid ceiling");
        } finally {
            nether.setBlock(lava.above(), ceiling, Block.UPDATE_CLIENTS);
            nether.setBlock(lava, original, Block.UPDATE_CLIENTS);
        }
        helper.succeed();
    }

    /// Exercises through-wall sonar, radiant vision, and copper charge expiration.
    @GameTest(template = "chariot_arena")
    public static void umbrellaMaterials(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absolutePos(new BlockPos(5, 3, 5)).getCenter());
        var enemy = helper.spawn(EntityType.ZOMBIE, new BlockPos(5, 3, 12));
        helper.setBlock(new BlockPos(5, 4, 8), Blocks.STONE);
        player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 200));
        equip(player, PufferfishVariant.SCULK);
        player.tickCount = 100;
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
        helper.assertTrue(enemy.hasEffect(MobEffects.GLOWING) && !player.hasEffect(MobEffects.DARKNESS), "Sculk pulse failed");
        equip(player, PufferfishVariant.RADIANT);
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
        helper.assertTrue(player.hasEffect(MobEffects.NIGHT_VISION), "Radiant canopy did not give night vision");
        var copper = equip(player, PufferfishVariant.COPPER.getFirst());
        new PufferfishUmbrellaState(true, 1).store(copper);
        copper.inventoryTick(helper.getLevel(), player, 0, false);
        helper.assertTrue(PufferfishUmbrellaState.of(copper).equals(new PufferfishUmbrellaState(true, 0)),
                "Charge did not expire independently of canopy position");
        helper.succeed();
    }

    /// Resonance reaches beyond the forward cone when an amethyst gust succeeds.
    @GameTest(template = "chariot_arena")
    public static void umbrellaResonance(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absolutePos(new BlockPos(5, 3, 5)).getCenter());
        player.setYRot(0);
        player.setXRot(0);
        var stack = equip(player, PufferfishVariant.AMETHYST);
        helper.spawn(EntityType.ZOMBIE, new BlockPos(5, 3, 7));
        var echo = helper.spawn(EntityType.ZOMBIE, new BlockPos(5, 3, 4));
        var cat = helper.spawn(EntityType.CAT, new BlockPos(4, 3, 6));
        float hp = cat.getHealth();
        PufferfishUmbrellaState.CLOSED.store(stack);
        stack.use(helper.getLevel(), player, InteractionHand.OFF_HAND);
        helper.assertTrue(echo.getHealth() < echo.getMaxHealth() && cat.getHealth() == hp, "Invalid crystal shockwave");
        helper.succeed();
    }

    /// Reads the range modifier applied in the main hand.
    private static double reach(ItemStack stack) {
        var total = new java.util.concurrent.atomic.DoubleAdder();
        stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.equals(Attributes.ENTITY_INTERACTION_RANGE)) total.add(modifier.amount());
        });
        return total.sum();
    }

    /// Tapping toggles, while a six-tick hold always leaves the active canopy open.
    @GameTest(template = "chariot_arena")
    public static void umbrellaControls(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absolutePos(new BlockPos(5, 3, 5)).getCenter());
        player.setNoGravity(true);
        for (var hand : InteractionHand.values()) {
            var stack = PufferfishUmbrellas.VARIANTS.get(PufferfishVariant.NORMAL).toStack();
            player.setItemInHand(hand, stack);
            helper.assertTrue(reach(stack) == 1.25, "Missing spear reach");
            stack.use(helper.getLevel(), player, hand);
            helper.assertTrue(player.isUsingItem() && PufferfishUmbrellaState.of(stack).open()
                    && reach(stack) == 0, "Opening was not immediate");
            player.releaseUsingItem();
            helper.assertTrue(!player.isUsingItem() && PufferfishUmbrellaState.of(stack).open(), "First tap folded");
            player.setShiftKeyDown(true);
            stack.use(helper.getLevel(), player, hand);
            for (int i = 0; i < 5; i++) player.tick();
            helper.assertTrue(!PufferfishUmbrellaItem.isSpinning(player, stack), "Spin began too early");
            player.releaseUsingItem();
            helper.assertTrue(!stack.has(PufferfishPlease.UMBRELLA_STATE) && reach(stack) == 1.25, "Tap did not fold");
            for (int press = 0; press < 2; press++) {
                player.setShiftKeyDown(press == 0);
                stack.use(helper.getLevel(), player, hand);
                for (int i = 0; i < 6; i++) player.tick();
                helper.assertTrue(PufferfishUmbrellaItem.isSpinning(player, stack)
                        && !PufferfishUmbrellaItem.isSpinning(player, stack.copy()), "Wrong spinning hand");
                player.releaseUsingItem();
                helper.assertTrue(!player.isUsingItem() && PufferfishUmbrellaState.of(stack).open(), "Hold folded");
            }
            stack.use(helper.getLevel(), player, hand);
            player.stopUsingItem();
            helper.assertTrue(PufferfishUmbrellaState.of(stack).open(), "Interruption folded");
        }
        helper.succeed();
    }
}
