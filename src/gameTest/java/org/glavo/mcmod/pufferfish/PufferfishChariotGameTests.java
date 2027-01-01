// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.entity.PufferfishChariot;
import org.glavo.mcmod.pufferfish.entity.ThrownPufferfish;
import org.jetbrains.annotations.Nullable;

/// Server-side GameTest suite verifying wheel management, physics, combat, pumping, and block crushing.
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class PufferfishChariotGameTests {
    /// Prevents instantiation of the test holder.
    private PufferfishChariotGameTests() {}

    /// Creates a chariot positioned on the relative block position and adds it to the test level.
    private static PufferfishChariot spawnChariot(GameTestHelper helper, BlockPos relative) {
        var pos = helper.absolutePos(relative);
        var chariot = PufferfishChariots.ENTITY.get().create(helper.getLevel());
        if (chariot == null) throw new IllegalStateException("Failed to create chariot");
        chariot.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        chariot.setYRot(0.0F);
        helper.getLevel().addFreshEntity(chariot);
        return chariot;
    }

    /// Fills a flat stone floor across the arena to stabilize ground physics tests.
    private static void fillFloor(GameTestHelper helper, int minX, int minZ, int maxX, int maxZ) {
        for (var pos : BlockPos.betweenClosed(minX, 1, minZ, maxX, 1, maxZ)) {
            helper.setBlock(pos, Blocks.STONE);
        }
    }

    /// Creates a fish stack enchanted with the given enchantment and level.
    private static ItemStack enchantedFish(GameTestHelper helper, ItemStack fish,
            net.minecraft.resources.ResourceKey<net.minecraft.world.item.enchantment.Enchantment> key, int level) {
        var holder = helper.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(key);
        fish.enchant(holder, level);
        return fish;
    }

    /// Verifies exact quadrant wheel installation, NBT persistence, Binding Curse removal guard, and full drops.
    @GameTest(template = "chariot_arena")
    public static void wheelInstallSwapPersistAndDrop(GameTestHelper helper) {
        var level = helper.getLevel();
        fillFloor(helper, 0, 0, 6, 6);
        var chariot = spawnChariot(helper, new BlockPos(3, 2, 3));
        chariot.setCustomName(Component.literal("Chariot"));
        chariot.setSkin(PufferfishBlocks.skin(DyeColor.CYAN));
        var player = helper.makeMockPlayer(GameType.SURVIVAL);

        var frontLeft = PufferfishColors.dye(new ItemStack(Items.PUFFERFISH), DyeColor.RED);
        var frontRight = enchantedFish(helper, new ItemStack(PufferfishItems.IRON.get()), Enchantments.BINDING_CURSE, 1);
        var rearLeft = new ItemStack(PufferfishItems.GOLDEN.get());
        rearLeft.set(PufferfishPlease.CULTIVATION.get(), new PufferfishCultivation(PufferfishLevel.LEVEL_4, 0.5, 100, 100));
        var rearRight = new ItemStack(PufferfishItems.DIAMOND.get());

        // Install into exact quadrants matching local (+Z front, -X left, +X right).
        Vec3[] hits = {
                new Vec3(-1.3, 0.75, 1.08),
                new Vec3(1.3, 0.75, 1.08),
                new Vec3(-1.3, 0.75, -1.08),
                new Vec3(1.3, 0.75, -1.08)
        };
        ItemStack[] expected = {frontLeft, frontRight, rearLeft, rearRight};
        for (int i = 0; i < 4; i++) {
            player.setItemInHand(InteractionHand.MAIN_HAND, expected[i].copy());
            var result = chariot.interactAt(player, hits[i], InteractionHand.MAIN_HAND);
            helper.assertTrue(result.consumesAction(), "Failed to install wheel in slot " + i);
            helper.assertTrue(player.getItemInHand(InteractionHand.MAIN_HAND).isEmpty(), "Installing wheel did not consume fish");
        }

        helper.assertTrue(PufferfishColors.get(chariot.wheel(PufferfishChariot.FRONT_LEFT)) == DyeColor.RED,
                "Front-left wheel did not match red dyed fish");
        helper.assertTrue(chariot.wheel(PufferfishChariot.FRONT_RIGHT).is(PufferfishItems.IRON.get()),
                "Front-right wheel did not match iron fish");
        helper.assertTrue(chariot.wheel(PufferfishChariot.REAR_LEFT).is(PufferfishItems.GOLDEN.get())
                        && chariot.wheel(PufferfishChariot.REAR_LEFT).has(PufferfishPlease.CULTIVATION.get()),
                "Rear-left wheel lost cultivation data");
        helper.assertTrue(chariot.wheel(PufferfishChariot.REAR_RIGHT).is(PufferfishItems.DIAMOND.get()),
                "Rear-right wheel did not match diamond fish");

        // Save and reload NBT and verify all four wheel stacks remain intact.
        var saved = new CompoundTag();
        chariot.save(saved);
        var restored = java.util.Objects.requireNonNull((PufferfishChariot) EntityType.loadEntityRecursive(saved, level, e -> e));
        helper.assertTrue(restored.specs().wheelCount() == 4, "Restored chariot lost wheel count");
        helper.assertTrue(restored.skin() == PufferfishBlocks.skin(DyeColor.CYAN)
                && PufferfishChariotItem.skin(restored.getPickResult()) == restored.skin(), "Save or pick block lost the chassis skin");
        saved.remove("Skin");
        @Nullable var legacy = (PufferfishChariot) EntityType.loadEntityRecursive(saved, level, e -> e);
        helper.assertTrue(legacy != null && legacy.skin() == PufferfishBlocks.skin(null), "Old chariot did not use the plain skin");
        helper.assertTrue(PufferfishColors.get(restored.wheel(0)) == DyeColor.RED
                        && restored.wheel(1).is(PufferfishItems.IRON.get())
                        && restored.wheel(2).is(PufferfishItems.GOLDEN.get())
                        && restored.wheel(2).get(PufferfishPlease.CULTIVATION.get()).level() == PufferfishLevel.LEVEL_4
                        && restored.wheel(3).is(PufferfishItems.DIAMOND.get()),
                "Restored chariot altered wheel slots or components");

        // Survival sneak-right-click refuses to remove a Binding Curse wheel.
        player.setShiftKeyDown(true);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        chariot.interactAt(player, hits[1], InteractionHand.MAIN_HAND);
        helper.assertTrue(chariot.wheel(1).is(PufferfishItems.IRON.get()), "Survival player removed a Binding Curse wheel");

        // Survival sneak-right-click removes an unbound wheel and returns it intact.
        chariot.interactAt(player, hits[0], InteractionHand.MAIN_HAND);
        helper.assertTrue(chariot.wheel(0).isEmpty(), "Failed to remove unbound wheel");
        helper.assertTrue(player.getInventory().contains(stack -> PufferfishColors.get(stack) == DyeColor.RED),
                "Removed wheel was not returned to inventory");

        // Destroying the chariot drops the chassis plus all three remaining wheels.
        chariot.destroy(chariot.getDropItem());
        var drops = level.getEntitiesOfClass(ItemEntity.class, chariot.getBoundingBox().inflate(3.0));
        helper.assertTrue(drops.size() == 4, "Expected chassis + 3 wheels on destroy, got " + drops.size());
        helper.assertTrue(drops.stream().anyMatch(e -> e.getItem().is(PufferfishChariots.ITEM.get())
                        && PufferfishChariotItem.skin(e.getItem()) == PufferfishBlocks.skin(DyeColor.CYAN)
                        && e.getItem().getHoverName().getString().equals("Chariot")),
                "Destroy drop lost chassis, skin or custom name");
        drops.forEach(ItemEntity::discard);

        // Creative hit discards without dropping items.
        var creative = helper.makeMockPlayer(GameType.CREATIVE);
        creative.getAbilities().instabuild = true;
        var second = spawnChariot(helper, new BlockPos(3, 2, 3));
        second.setWheel(0, new ItemStack(Items.PUFFERFISH));
        second.hurt(level.damageSources().playerAttack(creative), 1.0F);
        var creativeDrops = level.getEntitiesOfClass(ItemEntity.class, second.getBoundingBox().inflate(3.0));
        helper.assertTrue(second.isRemoved() && creativeDrops.isEmpty(), "Creative hit did not discard cleanly without drops");
        helper.succeed();
    }

    /// A real fish impact must leave the wheels installed even when the thrower has creative privileges.
    @GameTest(template = "chariot_arena")
    public static void thrownFishLeaveChariotIntact(GameTestHelper helper) {
        var level = helper.getLevel();
        var chariot = spawnChariot(helper, new BlockPos(4, 2, 6));
        chariot.setWheel(0, new ItemStack(PufferfishItems.IRON.get()));
        for (var mode : List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
            var player = helper.makeMockPlayer(mode);
            player.getAbilities().instabuild = mode == GameType.CREATIVE;
            var projectile = new ThrownPufferfish(level, player);
            projectile.setItem(new ItemStack(PufferfishItems.HEAVY.get()));
            projectile.setPos(chariot.position().add(0, 0.75, -3));
            projectile.setDeltaMovement(0, 0, 4);
            level.addFreshEntity(projectile);
            projectile.tick();
            helper.assertTrue(projectile.isRemoved(), "Fish missed the chariot");
            helper.assertTrue(!chariot.isRemoved() && chariot.getDamage() == 0 && chariot.getHurtTime() == 0
                    && chariot.wheel(0).is(PufferfishItems.IRON.get()), "Thrown fish damaged the chariot in " + mode);
        }
        helper.succeed();
    }

    /// The chassis withstands stray damage but remains recoverable through repeated direct strikes.
    @GameTest(template = "chariot_arena")
    public static void chariotResistsStrayHitsAndCanBeDismantled(GameTestHelper helper) {
        var level = helper.getLevel();
        var chariot = spawnChariot(helper, new BlockPos(4, 2, 4));
        chariot.hurt(level.damageSources().generic(), 12.0F);
        helper.assertTrue(!chariot.isRemoved() && chariot.getDamage() > 0, "Chassis did not absorb a stray hit");
        chariot.setDamage(0);
        var attack = level.damageSources().playerAttack(helper.makeMockPlayer(GameType.SURVIVAL));
        chariot.hurt(attack, 10.0F);
        chariot.hurt(attack, 10.0F);
        helper.assertTrue(!chariot.isRemoved(), "Chariot broke after two melee hits");
        chariot.hurt(attack, 10.0F);
        helper.assertTrue(chariot.isRemoved() && level.getEntitiesOfClass(ItemEntity.class, chariot.getBoundingBox().inflate(2),
                item -> item.getItem().is(PufferfishChariots.ITEM.get())).size() == 1, "Repeated strikes did not drop the chassis");
        helper.succeed();
    }

    /// Assembles a chassis through the actual data pack recipe.
    private static ItemStack craftChariot(GameTestHelper helper, PufferfishSkinBlock skin) {
        var level = helper.getLevel();
        var copper = new ItemStack(Items.COPPER_INGOT);
        var brick = new ItemStack(Items.PRISMARINE_BRICKS);
        var input = CraftingInput.of(3, 3, List.of(copper, new ItemStack(skin), copper,
                brick, new ItemStack(Items.OAK_PLANKS), brick, copper, new ItemStack(Items.CHAIN), copper));
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow().value();
        return recipe.assemble(input, level.registryAccess());
    }

    /// All colored and material hides survive crafting, including the separate waxed copper stages.
    @GameTest(template = "chariot_arena")
    public static void chariotKeepsCraftingSkin(GameTestHelper helper) {
        for (var variant : PufferfishVariant.ALL) {
            var crafted = craftChariot(helper, variant.skin());
            helper.assertTrue(crafted.is(PufferfishChariots.ITEM.get()) && crafted.getMaxStackSize() == 1
                            && PufferfishChariotItem.skin(crafted) == variant.skin(),
                    "Wrong chassis for " + variant.skinName());
        }

        fillFloor(helper, 0, 0, 8, 8);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absolutePos(new BlockPos(4, 2, 1)).getBottomCenter());
        player.setYRot(0);
        player.setXRot(30);
        var stack = craftChariot(helper, PufferfishVariant.RADIANT.skin());
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        var placed = helper.getLevel().getEntitiesOfClass(PufferfishChariot.class, player.getBoundingBox().inflate(5));
        helper.assertTrue(stack.isEmpty() && placed.size() == 1 && placed.getFirst().skin() == PufferfishVariant.RADIANT.skin(),
                "Player placement lost the crafted skin");
        helper.succeed();
    }

    /// Both deployment and blocked dispenser fallback must preserve the input skin.
    @GameTest(template = "chariot_arena")
    public static void craftingRecipeAndDispenser(GameTestHelper helper) {
        var level = helper.getLevel();
        var skin = PufferfishVariant.COPPER.get(7).skin();
        var relative = new BlockPos(2, 2, 2);
        var pos = helper.absolutePos(relative);
        var state = Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.SOUTH);
        helper.setBlock(relative, state);
        var source = new BlockSource(level, pos, state, (DispenserBlockEntity) level.getBlockEntity(pos));
        var stack = craftChariot(helper, skin);
        new PufferfishChariotItem.Dispenser().execute(source, stack);
        var spawned = level.getEntitiesOfClass(PufferfishChariot.class, new AABB(pos).inflate(4.0));
        helper.assertTrue(stack.isEmpty() && spawned.size() == 1 && spawned.getFirst().skin() == skin,
                "Dispenser did not preserve the waxed chassis");
        spawned.forEach(PufferfishChariot::discard);

        // Blocked exit drops the item instead of consuming into a wall.
        helper.setBlock(relative.south(), Blocks.STONE);
        var blockedStack = craftChariot(helper, skin);
        new PufferfishChariotItem.Dispenser().execute(source, blockedStack);
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(4.0));
        helper.assertTrue(blockedStack.isEmpty() && drops.size() == 1
                        && drops.getFirst().getItem().is(PufferfishChariots.ITEM.get())
                        && PufferfishChariotItem.skin(drops.getFirst().getItem()) == skin,
                "Blocked dispenser did not drop chariot item");
        drops.forEach(ItemEntity::discard);
        helper.succeed();
    }

    /// Verifies speed ordering across empty, partial, normal, and golden wheel loadouts and golden wear rate.
    @GameTest(template = "chariot_arena", timeoutTicks = 120)
    public static void materialSpeedAndMissingWheelPenalties(GameTestHelper helper) {
        fillFloor(helper, 0, 0, 20, 40);
        var empty = spawnChariot(helper, new BlockPos(2, 2, 2));
        var twoWheel = spawnChariot(helper, new BlockPos(6, 2, 2));
        var normal = spawnChariot(helper, new BlockPos(10, 2, 2));
        var golden = spawnChariot(helper, new BlockPos(14, 2, 2));

        for (int i = 0; i < 2; i++) twoWheel.setWheel(i, new ItemStack(Items.PUFFERFISH));
        for (int i = 0; i < 4; i++) {
            normal.setWheel(i, new ItemStack(Items.PUFFERFISH));
            var goldWheel = new ItemStack(PufferfishItems.GOLDEN.get());
            PufferfishDurability.activate(goldWheel);
            golden.setWheel(i, goldWheel);
        }

        // Mock drivers keep each chariot active.
        var chariots = List.of(empty, twoWheel, normal, golden);
        for (var chariot : chariots) {
            var driver = helper.makeMockPlayer(GameType.SURVIVAL);
            driver.startRiding(chariot, true);
        }

        double[] startZ = chariots.stream().mapToDouble(PufferfishChariot::getZ).toArray();
        helper.runAtTickTime(50, () -> {
            double emptyDist = empty.getZ() - startZ[0];
            double twoDist = twoWheel.getZ() - startZ[1];
            double normalDist = normal.getZ() - startZ[2];
            double goldDist = golden.getZ() - startZ[3];
            helper.assertTrue(Math.abs(emptyDist) < 0.05, "Empty chariot moved: " + emptyDist);
            helper.assertTrue(twoDist > 1.0 && twoDist < normalDist,
                    "Two-wheel penalty failed: two=" + twoDist + ", normal=" + normalDist);
            helper.assertTrue(goldDist > normalDist * 1.2,
                    "Golden wheels were not faster than normal wheels: gold=" + goldDist + ", normal=" + normalDist);
            helper.succeed();
        });
        for (int tick = 1; tick < 50; tick++) {
            helper.runAtTickTime(tick, () -> {
                for (var chariot : chariots) chariot.setInput(true, false, false, false);
            });
        }
    }

    /// Verifies heavy wheels sink underwater while normal wheels float, and netherite wheels survive lava.
    @GameTest(template = "chariot_arena", timeoutTicks = 160)
    public static void fluidBehaviorWaterAndLava(GameTestHelper helper) {
        // Water pool on the west side.
        for (var pos : BlockPos.betweenClosed(0, 0, 0, 8, 5, 6)) {
            boolean wall = pos.getY() == 0 || pos.getX() == 0 || pos.getX() == 8 || pos.getZ() == 0 || pos.getZ() == 6;
            helper.setBlock(pos, wall ? Blocks.STONE : Blocks.WATER);
        }
        // Lava pool on the east side.
        for (var pos : BlockPos.betweenClosed(10, 0, 0, 16, 3, 6)) {
            boolean wall = pos.getY() == 0 || pos.getX() == 10 || pos.getX() == 16 || pos.getZ() == 0 || pos.getZ() == 6;
            helper.setBlock(pos, wall ? Blocks.OBSIDIAN : Blocks.LAVA);
        }

        var origin = helper.absolutePos(BlockPos.ZERO);
        var heavy = spawnChariot(helper, new BlockPos(2, 5, 3));
        var normal = spawnChariot(helper, new BlockPos(6, 5, 3));
        var netherite = spawnChariot(helper, new BlockPos(13, 3, 3));
        for (int i = 0; i < 4; i++) {
            heavy.setWheel(i, new ItemStack(PufferfishItems.HEAVY.get()));
            normal.setWheel(i, new ItemStack(Items.PUFFERFISH));
            netherite.setWheel(i, new ItemStack(PufferfishItems.NETHERITE.get()));
        }

        helper.runAtTickTime(100, () -> {
            helper.assertTrue(heavy.getY() < origin.getY() + 2.2,
                    "Heavy chariot did not sink underwater: y=" + heavy.getY() + ", base=" + origin.getY());
            helper.assertTrue(normal.getY() > origin.getY() + 4.0,
                    "Normal chariot did not float on water: y=" + normal.getY() + ", base=" + origin.getY());
            helper.assertTrue(netherite.fireImmune() && !netherite.isRemoved() && !netherite.isOnFire()
                            && netherite.getY() > origin.getY() + 2.0,
                    "Netherite chariot did not safely float on lava: y=" + netherite.getY());
            helper.succeed();
        });
    }

    /// Verifies sturdy wheels grant explosion immunity to the chassis and blast reduction to riders.
    @GameTest(template = "chariot_arena")
    public static void sturdyWheelsProvideBlastProtection(GameTestHelper helper) {
        var level = helper.getLevel();
        fillFloor(helper, 0, 0, 8, 8);
        var chariot = spawnChariot(helper, new BlockPos(4, 2, 4));
        for (int i = 0; i < 4; i++) {
            chariot.setWheel(i, new ItemStack(PufferfishItems.STURDY.get()));
        }
        var rider = helper.spawn(EntityType.ZOMBIE, new BlockPos(4, 3, 4));
        rider.setNoAi(true);
        rider.startRiding(chariot, true);
        var baseline = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 2, 4));
        baseline.setNoAi(true);

        var source = level.damageSources().explosion(null, null);
        float beforePosY = (float) chariot.getY();
        boolean hurt = chariot.hurt(source, 50.0F);
        helper.assertTrue(!hurt && !chariot.isRemoved() && chariot.getDamage() == 0.0F
                        && Math.abs(chariot.getY() - beforePosY) < 0.01F,
                "Full sturdy chariot was not immune to explosion damage");

        float riderStart = rider.getHealth();
        float baseStart = baseline.getHealth();
        rider.hurt(source, 10.0F);
        baseline.hurt(source, 10.0F);
        float riderTaken = riderStart - rider.getHealth();
        float baseTaken = baseStart - baseline.getHealth();
        helper.assertTrue(Math.abs(riderTaken - baseTaken * 0.4F) < 0.1F,
                "Expected 60% rider blast reduction, rider=" + riderTaken + ", base=" + baseTaken);
        helper.succeed();
    }

    /// Wheel vision is infinite until the rider leaves or the last radiant wheel is removed.
    @GameTest(template = "chariot_arena", timeoutTicks = 180)
    public static void radiantWheelsKeepNightVisionSteady(GameTestHelper helper) {
        fillFloor(helper, 0, 0, 6, 6);
        var chariot = spawnChariot(helper, new BlockPos(3, 2, 3));
        chariot.setWheel(0, new ItemStack(PufferfishItems.RADIANT.get()));
        var rider = helper.spawn(EntityType.PIG, new BlockPos(3, 3, 3));
        rider.setNoAi(true);
        helper.assertTrue(rider.startRiding(chariot, true), "Passenger could not board");
        @Nullable var grant = rider.getEffect(MobEffects.NIGHT_VISION);
        helper.assertTrue(grant != null && grant.isInfiniteDuration() && grant.showIcon(), "No infinite vision on boarding");
        chariot.setWheel(1, PufferfishItems.RADIANT.toStack());
        chariot.setWheel(0, ItemStack.EMPTY);
        helper.assertTrue(rider.getEffect(MobEffects.NIGHT_VISION) == grant, "Removing one wheel interrupted vision");
        chariot.setWheel(1, ItemStack.EMPTY);
        helper.assertTrue(!rider.hasEffect(MobEffects.NIGHT_VISION), "Last wheel left night vision active");
        chariot.setWheel(0, PufferfishItems.RADIANT.toStack());
        helper.assertTrue(rider.hasEffect(MobEffects.NIGHT_VISION), "New wheel did not grant vision to the rider");
        for (int tick = 2; tick <= 130; tick++) {
            helper.runAtTickTime(tick, () -> {
                @Nullable var vision = rider.getEffect(MobEffects.NIGHT_VISION);
                helper.assertTrue(vision != null && vision.isInfiniteDuration(), "Radiant night vision became finite");
            });
        }
        helper.runAtTickTime(131, () -> {
            rider.stopRiding();
            helper.assertTrue(!rider.hasEffect(MobEffects.NIGHT_VISION), "Dismounting left night vision active");
        });
        helper.runAtTickTime(135, () -> {
            helper.assertTrue(!rider.hasEffect(MobEffects.NIGHT_VISION), "Dismounted passenger regained night vision");
            helper.succeed();
        });
    }

    /// Ordinary wheels clear a full block and larger wheels retain their extra clearance.
    @GameTest(template = "chariot_arena")
    public static void cultivationRankRaisesStepHeight(GameTestHelper helper) {
        var low = spawnChariot(helper, new BlockPos(2, 2, 2));
        var high = spawnChariot(helper, new BlockPos(5, 2, 2));
        for (int i = 0; i < 4; i++) {
            low.setWheel(i, new ItemStack(Items.PUFFERFISH));
            var wheel = new ItemStack(Items.PUFFERFISH);
            wheel.set(PufferfishPlease.CULTIVATION.get(), new PufferfishCultivation(PufferfishLevel.LEVEL_7, 0.5, 0, 0));
            high.setWheel(i, wheel);
        }
        helper.assertTrue(low.maxUpStep() == 1.0F, "Unexpected base step height: " + low.maxUpStep());
        helper.assertTrue(high.maxUpStep() >= 1.05F, "Level 7 wheels did not raise step height over 1 block: " + high.maxUpStep());
        helper.succeed();
    }

    /// Drives over a raised stretch without boosting and stops at a two-block wall.
    @GameTest(template = "chariot_arena")
    public static void ordinaryWheelsFollowOneBlockSteps(GameTestHelper helper) {
        fillFloor(helper, 0, 0, 6, 22);
        for (var pos : BlockPos.betweenClosed(0, 2, 6, 6, 2, 11)) helper.setBlock(pos, Blocks.STONE);
        for (var pos : BlockPos.betweenClosed(0, 2, 20, 6, 3, 20)) helper.setBlock(pos, Blocks.STONE);

        var chariot = spawnChariot(helper, new BlockPos(3, 2, 2));
        for (int i = 0; i < 4; i++) chariot.setWheel(i, new ItemStack(Items.PUFFERFISH));
        helper.makeMockPlayer(GameType.SURVIVAL).startRiding(chariot, true);
        double startY = chariot.getY();
        double startZ = chariot.getZ();
        for (int tick = 1; tick < 60; tick++) {
            helper.runAtTickTime(tick, () -> {
                chariot.setInput(true, false, false, false);
                double distance = chariot.getZ() - startZ;
                if (distance > 5 && distance < 9) {
                    helper.assertTrue(chariot.onGround() && chariot.getY() == startY + 1, "Failed to climb the step");
                } else if (distance > 11.5 && distance < 15) {
                    helper.assertTrue(chariot.onGround() && chariot.getY() == startY, "Lost contact on the descent");
                }
            });
        }
        helper.runAtTickTime(60, () -> {
            double distance = chariot.getZ() - startZ;
            helper.assertTrue(distance > 16 && distance < 17 && chariot.getY() == startY,
                    "Expected to stop at the two-block wall, traveled " + distance);
            helper.succeed();
        });
    }

    /// Verifies pump repair on worn wheels and overpressure bursting on full wheels with cat immunity.
    @GameTest(template = "chariot_arena", timeoutTicks = 120)
    public static void pumpReinflatesAndOverpressureBursts(GameTestHelper helper) {
        fillFloor(helper, 0, 0, 8, 8);
        var level = helper.getLevel();
        var chariot = spawnChariot(helper, new BlockPos(4, 2, 4));
        var worn = new ItemStack(Items.PUFFERFISH);
        PufferfishDurability.activate(worn);
        worn.setDamageValue(30);
        chariot.setWheel(0, worn);

        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, PufferfishItems.PUMP.toStack());
        helper.assertTrue(chariot.pumpWheel(0, player), "Pump failed to repair worn wheel");
        helper.assertTrue(chariot.wheel(0).getDamageValue() < 30 && chariot.pressure(0) == 0,
                "Pump did not restore durability on worn wheel");

        // Switch to a full-durability wheel and pump five times respecting the rebound cooldown.
        var fresh = new ItemStack(Items.PUFFERFISH);
        PufferfishDurability.activate(fresh);
        chariot.setWheel(1, fresh);
        var cat = helper.spawn(EntityType.CAT, new BlockPos(5, 2, 4));
        cat.setNoAi(true);
        var zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(5, 2, 4));
        zombie.setNoAi(true);
        float catHealth = cat.getHealth();
        float zombieHealth = zombie.getHealth();

        for (int press = 0; press < PufferfishChariot.BURST_PRESSURE; press++) {
            int tick = 10 + press * (PufferfishPumpBlockEntity.REBOUND_TICKS + 1);
            helper.runAtTickTime(tick, () -> chariot.pumpWheel(1, player));
        }

        helper.runAtTickTime(48, () -> {
            helper.assertTrue(chariot.wheel(1).isEmpty(), "Overpressurized wheel did not burst and clear slot");
            helper.assertTrue(cat.getHealth() == catHealth && cat.getActiveEffects().isEmpty(),
                    "Tire burst harmed or poisoned a cat: hp=" + cat.getHealth() + "/" + catHealth
                            + ", effects=" + cat.getActiveEffects() + ", last=" + cat.getLastDamageSource());
            helper.assertTrue(zombie.getHealth() < zombieHealth, "Tire burst did not hurt nearby zombie");
            var drops = level.getEntitiesOfClass(ItemEntity.class, chariot.getBoundingBox().inflate(8.0));
            helper.assertTrue(drops.stream().anyMatch(e -> e.getItem().is(Items.PUFFERFISH)
                            && e.getItem().getDamageValue() >= e.getItem().getMaxDamage() - Math.max(1, e.getItem().getMaxDamage() / 10)),
                    "Burst wheel did not drop near breakage: drops=" + drops.stream().map(e -> e.getItem().toString()).toList());
            helper.succeed();
        });
    }

    /// A driver's boost packet must start cooldown without sending stale velocity back after a U-turn.
    @GameTest(template = "chariot_arena")
    public static void boostAfterTurnUsesOnlyDriverMotion(GameTestHelper helper) {
        var simulated = spawnChariot(helper, new BlockPos(3, 2, 3));
        var tracked = spawnChariot(helper, new BlockPos(9, 2, 3));
        for (int i = 0; i < 4; i++) {
            simulated.setWheel(i, PufferfishItems.RADIANT.toStack());
            tracked.setWheel(i, PufferfishItems.RADIANT.toStack());
        }
        simulated.setYRot(180.0F);
        tracked.setYRot(180.0F);
        var staleVelocity = new Vec3(0.0, 0.0, 0.64);
        tracked.setDeltaMovement(staleVelocity);
        tracked.hasImpulse = false;

        helper.assertTrue(simulated.triggerBoost() && simulated.getDeltaMovement().z < 0.0,
                "Boost did not follow the new heading");
        tracked.applyClientInput(false, false, false, false, true);
        helper.assertTrue(tracked.boostCooldown() > 0 && tracked.boostTicks() > 0 && !tracked.triggerBoost(),
                "Server did not enforce boost cooldown");
        helper.assertTrue(!tracked.hasImpulse && tracked.getDeltaMovement().equals(staleVelocity),
                "Boost packet applied a second impulse to stale server motion");
        helper.succeed();
    }

    /// Verifies high-speed ramming damage, poison, knockback, boost cooldown, and friendly-fire immunity.
    @GameTest(template = "chariot_arena", timeoutTicks = 100)
    public static void rammingCombatBoostAndFriendlyFire(GameTestHelper helper) {
        fillFloor(helper, 0, 0, 12, 20);
        var chariot = spawnChariot(helper, new BlockPos(6, 2, 3));
        var wheel = enchantedFish(helper, new ItemStack(PufferfishItems.DIAMOND.get()), Enchantments.PUNCH, 2);
        for (int i = 0; i < 4; i++) chariot.setWheel(i, wheel.copy());

        var cat = helper.spawn(EntityType.CAT, new BlockPos(6, 2, 7));
        cat.setNoAi(true);
        var fish = helper.spawn(EntityType.PUFFERFISH, new BlockPos(6, 2, 7));
        fish.setNoAi(true);
        var target = helper.spawn(EntityType.VILLAGER, new BlockPos(6, 2, 6));
        target.setNoAi(true);
        float catHp = cat.getHealth();
        float fishHp = fish.getHealth();
        float targetHp = target.getHealth();

        var driver = helper.makeMockPlayer(GameType.SURVIVAL);
        driver.startRiding(chariot, true);

        // Boost fires once and then enters cooldown.
        helper.assertTrue(chariot.triggerBoost(), "Initial boost did not trigger");
        helper.assertTrue(!chariot.triggerBoost() && chariot.boostCooldown() > 0, "Boost ignored cooldown");

        for (int tick = 1; tick < 35; tick++) {
            helper.runAtTickTime(tick, () -> chariot.setInput(true, false, false, false));
        }
        helper.runAtTickTime(40, () -> {
            helper.assertTrue(target.getHealth() < targetHp, "High-speed chariot did not damage target");
            helper.assertTrue(target.hasEffect(MobEffects.POISON) || target.hasEffect(PufferfishEffects.LETHAL_TOXIN),
                    "Ramming did not apply poison/toxin: effects=" + target.getActiveEffects());
            helper.assertTrue(cat.getHealth() == catHp && cat.getActiveEffects().isEmpty(),
                    "Chariot damaged or poisoned a cat: hp=" + cat.getHealth() + "/" + catHp
                            + ", effects=" + cat.getActiveEffects());
            helper.assertTrue(fish.getHealth() == fishHp, "Chariot damaged a living pufferfish: hp=" + fish.getHealth() + "/" + fishHp);
            helper.succeed();
        });
    }

    /// Verifies Channeling wheels summon lightning during a thunderstorm while sparing cats.
    @GameTest(template = "chariot_arena", batch = "chariot_weather", timeoutTicks = 100)
    public static void channelingWheelSummonsLightning(GameTestHelper helper) {
        var level = helper.getLevel();
        fillFloor(helper, 0, 0, 12, 20);
        float prevRain = level.getRainLevel(1.0F);
        float prevThunder = level.getThunderLevel(1.0F);
        level.setWeatherParameters(0, 2000, true, true);
        level.setRainLevel(1.0F);
        level.setThunderLevel(1.0F);
        var chariot = spawnChariot(helper, new BlockPos(6, 2, 3));
        var wheel = enchantedFish(helper, new ItemStack(PufferfishItems.DIAMOND.get()), Enchantments.CHANNELING, 1);
        for (int i = 0; i < 4; i++) chariot.setWheel(i, wheel.copy());
        var target = helper.spawn(EntityType.VILLAGER, new BlockPos(6, 2, 6));
        target.setNoAi(true);
        var cat = helper.spawn(EntityType.CAT, new BlockPos(6, 2, 7));
        cat.setNoAi(true);
        float catHp = cat.getHealth();
        var driver = helper.makeMockPlayer(GameType.SURVIVAL);
        driver.startRiding(chariot, true);
        chariot.triggerBoost();
        boolean[] summoned = {false};
        for (int tick = 1; tick < 30; tick++) {
            helper.runAtTickTime(tick, () -> {
                chariot.setInput(true, false, false, false);
                var bolts = level.getEntitiesOfClass(LightningBolt.class, chariot.getBoundingBox().inflate(12.0));
                if (bolts.stream().anyMatch(bolt -> bolt.getPersistentData().getBoolean(PufferfishChanneling.LIGHTNING_MARKER))) {
                    summoned[0] = true;
                }
            });
        }
        helper.runAtTickTime(35, () -> {
            var bolts = level.getEntitiesOfClass(LightningBolt.class, chariot.getBoundingBox().inflate(12.0));
            if (bolts.stream().anyMatch(bolt -> bolt.getPersistentData().getBoolean(PufferfishChanneling.LIGHTNING_MARKER))) {
                summoned[0] = true;
            }
            boolean isThundering = level.isThundering();
            boolean canSeeSky = level.canSeeSky(target.blockPosition());
            level.setWeatherParameters(6000, 0, false, false);
            level.setRainLevel(prevRain);
            level.setThunderLevel(prevThunder);
            helper.assertTrue(summoned[0],
                    "Channeling wheel did not summon lightning (thundering=" + isThundering + ", canSeeSky=" + canSeeSky
                            + ", targetHp=" + target.getHealth() + ", chariotZ=" + chariot.getZ() + ")");
            helper.assertTrue(cat.getHealth() == catHp, "Channeling lightning harmed a cat");
            helper.succeed();
        });
    }

    /// Verifies heavy landing shockwaves fire without hurting riders or cats.
    @GameTest(template = "chariot_arena", timeoutTicks = 80)
    public static void heavyLandingCreatesShockwave(GameTestHelper helper) {
        fillFloor(helper, 0, 0, 8, 8);
        var chariot = spawnChariot(helper, new BlockPos(4, 8, 4));
        for (int i = 0; i < 4; i++) chariot.setWheel(i, new ItemStack(PufferfishItems.HEAVY.get()));
        var zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(5, 2, 4));
        zombie.setNoAi(true);
        var cat = helper.spawn(EntityType.CAT, new BlockPos(5, 2, 5));
        cat.setNoAi(true);
        float zombieHp = zombie.getHealth();
        float catHp = cat.getHealth();
        helper.runAtTickTime(45, () -> {
            helper.assertTrue(zombie.getHealth() < zombieHp, "Heavy landing shockwave did not damage nearby zombie");
            helper.assertTrue(cat.getHealth() == catHp,
                    "Heavy landing shockwave harmed a cat: hp=" + cat.getHealth() + "/" + catHp
                            + ", last=" + cat.getLastDamageSource());
            helper.succeed();
        });
    }

    /// Verifies weak-block crushing destroys tagged blocks with reinforced wheels while protecting solid blocks and obeying config.
    @GameTest(template = "chariot_arena", timeoutTicks = 120)
    public static void weakBlockCrushingAndSafetyGuards(GameTestHelper helper) {
        fillFloor(helper, 0, 0, 12, 20);
        var grassPos = new BlockPos(4, 2, 6);
        var chestPos = new BlockPos(4, 2, 10);
        var normalGrassPos = new BlockPos(8, 2, 6);
        helper.setBlock(grassPos, Blocks.SHORT_GRASS);
        helper.setBlock(chestPos, Blocks.CHEST);
        helper.setBlock(normalGrassPos, Blocks.SHORT_GRASS);

        var ironChariot = spawnChariot(helper, new BlockPos(4, 2, 2));
        var normalChariot = spawnChariot(helper, new BlockPos(8, 2, 2));
        for (int i = 0; i < 4; i++) {
            ironChariot.setWheel(i, new ItemStack(PufferfishItems.IRON.get()));
            normalChariot.setWheel(i, new ItemStack(Items.PUFFERFISH));
        }
        var d1 = helper.makeMockPlayer(GameType.SURVIVAL);
        d1.startRiding(ironChariot, true);
        var d2 = helper.makeMockPlayer(GameType.SURVIVAL);
        d2.startRiding(normalChariot, true);

        for (int tick = 1; tick < 35; tick++) {
            helper.runAtTickTime(tick, () -> {
                ironChariot.setInput(true, false, false, false);
                normalChariot.setInput(true, false, false, false);
            });
        }
        helper.runAtTickTime(45, () -> {
            helper.assertTrue(helper.getBlockState(grassPos).isAir(), "Iron-wheeled chariot failed to crush grass");
            helper.assertTrue(helper.getBlockState(chestPos).is(Blocks.CHEST), "Chariot destroyed a chest block entity");
            helper.assertTrue(helper.getBlockState(normalGrassPos).is(Blocks.SHORT_GRASS),
                    "Normal-wheeled chariot crushed grass without reinforced wheels");
            helper.succeed();
        });
    }

    /// Verifies disabling crushWeakBlocks completely prevents reinforced wheels from breaking crushable blocks.
    @GameTest(template = "chariot_arena", timeoutTicks = 100)
    public static void disabledCrushConfigProtectsWeakBlocks(GameTestHelper helper) {
        fillFloor(helper, 0, 0, 8, 16);
        var grassPos = new BlockPos(4, 2, 6);
        helper.setBlock(grassPos, Blocks.SHORT_GRASS);
        var chariot = spawnChariot(helper, new BlockPos(4, 2, 2));
        for (int i = 0; i < 4; i++) chariot.setWheel(i, new ItemStack(PufferfishItems.IRON.get()));
        var driver = helper.makeMockPlayer(GameType.SURVIVAL);
        driver.startRiding(chariot, true);

        boolean loaded = PufferfishChariotConfig.SPEC.isLoaded();
        boolean previous = loaded ? PufferfishChariotConfig.CRUSH_WEAK_BLOCKS.get() : true;
        if (loaded) PufferfishChariotConfig.CRUSH_WEAK_BLOCKS.set(false);
        for (int tick = 1; tick < 35; tick++) {
            helper.runAtTickTime(tick, () -> chariot.setInput(true, false, false, false));
        }
        helper.runAtTickTime(45, () -> {
            boolean intact = helper.getBlockState(grassPos).is(Blocks.SHORT_GRASS);
            if (loaded) PufferfishChariotConfig.CRUSH_WEAK_BLOCKS.set(previous);
            if (loaded) {
                helper.assertTrue(intact, "Chariot crushed grass while crushWeakBlocks was disabled");
            }
            helper.succeed();
        });
    }
}
