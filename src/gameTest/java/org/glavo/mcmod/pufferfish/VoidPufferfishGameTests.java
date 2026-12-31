// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.entity.ThrownPufferfish;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGenes;
import org.glavo.mcmod.pufferfish.genetics.PufferfishTrait;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaCombat;
import org.glavo.mcmod.pufferfish.umbrella.UmbrellaSwingPayload;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaState;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellas;
import org.jetbrains.annotations.NotNullByDefault;

/// Checks the dragon egg upgrade and its acquisition constraints.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class VoidPufferfishGameTests {
    /// Static tests only.
    private VoidPufferfishGameTests() {}

    /// Verifies template-gated smithing, preserved components, ingredient consumption, and wear.
    @GameTest(template = "empty")
    public static void dragonEggUpgradesOneNetheriteFish(GameTestHelper helper) {
        var level = helper.getLevel();
        var base = new ItemStack(PufferfishItems.NETHERITE.get());
        base.set(DataComponents.CUSTOM_NAME, Component.literal("Abyss"));
        var density = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.DENSITY);
        EnchantmentHelper.updateEnchantments(base, entries -> entries.set(density, 5));
        var genes = PufferfishGenes.DEFAULT.withTrait(PufferfishTrait.SWIFT, 1);
        PufferfishGenes.set(base, genes);
        var rank = new PufferfishCultivation(PufferfishLevel.LEVEL_2, 0.25, 0, 0);
        base.set(PufferfishPlease.CULTIVATION.get(), rank);
        PufferfishDurability.activate(base);
        base.setDamageValue(100);
        var input = new SmithingRecipeInput(PufferfishItems.UPGRADE_TEMPLATE.toStack(2), base, new ItemStack(Items.DRAGON_EGG, 2));
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.SMITHING, input, level).orElseThrow().value();
        var output = recipe.assemble(input, level.registryAccess());
        helper.assertTrue(output.is(PufferfishItems.VOID.get()) && output.getCount() == 1
                && output.getHoverName().getString().equals("Abyss") && output.getEnchantmentLevel(density) == 5
                && rank.equals(output.get(PufferfishPlease.CULTIVATION.get())) && genes.equals(PufferfishGenes.of(output))
                && output.getDamageValue() == 100 && output.getMaxDamage() == base.getMaxDamage()
                && base.getCount() == 1 && !output.isStackable() && output.has(DataComponents.FIRE_RESISTANT), "Upgrade lost identity, components, or input counts");
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var menu = new SmithingMenu(1, player.getInventory());
        helper.assertTrue(menu.getSlot(0).mayPlace(input.template()) && menu.getSlot(1).mayPlace(base) && menu.getSlot(2).mayPlace(input.addition()), "Smithing slots rejected upgrade ingredients");
        menu.getSlot(0).set(input.template().copy());
        menu.getSlot(1).set(base.copy());
        menu.getSlot(2).set(input.addition().copy());
        menu.createResult();
        var result = menu.getSlot(3);
        helper.assertTrue(result.mayPickup(player) && ItemStack.matches(output, result.getItem()), "Smithing table rejected the pufferfish upgrade template");
        var taken = result.remove(1);
        result.onTake(player, taken);
        helper.assertTrue(menu.getSlot(0).getItem().getCount() == 1 && menu.getSlot(1).getItem().isEmpty()
                && menu.getSlot(2).getItem().getCount() == 1, "Upgrade did not consume exactly one template, one fish and one egg");
        helper.succeed();
    }

    /// Natural placement and weighted selection must exclude the relic.
    @GameTest(template = "empty")
    public static void noNaturalRelics(GameTestHelper helper) {
        var level = helper.getLevel();
        var type = PufferfishMobs.VARIANTS.get("void_pufferfish").entity().get();
        var pos = helper.absolutePos(new net.minecraft.core.BlockPos(2, 2, 2));
        var random = net.minecraft.util.RandomSource.create(42);
        helper.assertTrue(!SpawnPlacements.checkSpawnRules(type, level, MobSpawnType.NATURAL, pos, random),
                "Void fish must reject natural placement");
        for (int i = 0; i < 512; i++) {
            helper.assertTrue(!PufferfishItems.isVoid(PufferfishMobs.naturalFish(level.registryAccess(), random)),
                    "A dragon egg entered a natural selection pool");
        }
        helper.succeed();
    }

    /// Exhausted relics survive oversized wear and resume their abilities after pumping.
    @GameTest(template = "empty")
    public static void relicWearAndRecovery(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var pos = helper.absolutePos(new BlockPos(2, 2, 2));
        for (var item : java.util.List.of(PufferfishItems.VOID, PufferfishItems.VOID_FLAIL)) {
            var weapon = item.toStack();
            PufferfishDurability.activate(weapon);
            weapon.hurtAndBreak(3000, level, player, ignored -> {});
            helper.assertTrue(!weapon.isEmpty() && VoidPufferfishBehavior.exhausted(weapon)
                    && weapon.getDamageValue() == 2030, "Relic broke or kept charging");
            level.setBlockAndUpdate(pos, PufferfishBlocks.PUMP.get().defaultBlockState());
            var pump = (PufferfishPumpBlockEntity) java.util.Objects.requireNonNull(level.getBlockEntity(pos));
            pump.setFish(weapon);
            helper.assertTrue(pump.press(player), "Pump rejected the worn relic");
            var repaired = pump.removeFish();
            helper.assertTrue(repaired.is(weapon.getItem()) && !VoidPufferfishBehavior.exhausted(repaired)
                    && repaired.getDamageValue() < 2030, "Pumping did not recharge the relic");
            level.removeBlock(pos, false);
            var drop = new ItemEntity(level, pos.getX(), level.getMinBuildHeight() - 3, pos.getZ(), weapon);
            helper.assertTrue(!drop.hurt(level.damageSources().cactus(), 10) && !drop.hurt(level.damageSources().lava(), 10)
                    && !drop.hurt(level.damageSources().explosion(null, null), 10), "Environmental damage destroyed the relic");
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(drop));
            helper.assertTrue(drop.isAlive() && drop.isNoGravity() && drop.getY() == level.getMinBuildHeight() + 64,
                    "Dropped relic did not hover above the void");
        }
        helper.succeed();
    }

    /// Checks the rescue threshold, source selection, mounted rescue and cooldown.
    @GameTest(template = "chariot_arena")
    public static void rescueSources(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(6, 3, 6));
        double bottom = level.getMinBuildHeight() - 5;
        for (int i = 0; i < 6; i++) {
            var player = helper.makeMockPlayer(GameType.SURVIVAL);
            player.setPos(pos.getCenter());
            Entity root = player;
            switch (i) {
                case 0 -> player.setItemSlot(EquipmentSlot.HEAD, PufferfishItems.VOID.toStack());
                case 1 -> player.setItemSlot(EquipmentSlot.MAINHAND, PufferfishItems.VOID.toStack());
                case 2 -> player.setItemSlot(EquipmentSlot.OFFHAND, PufferfishItems.VOID.toStack());
                case 3 -> {
                    var canopy = PufferfishUmbrellas.VARIANTS.get(PufferfishVariant.VOID).toStack();
                    new PufferfishUmbrellaState(true, 0).store(canopy);
                    player.setItemSlot(EquipmentSlot.OFFHAND, canopy);
                }
                case 4 -> {
                    var balloon = java.util.Objects.requireNonNull(PufferfishBalloons.ENTITY.get().create(level));
                    balloon.setBalloonFish(PufferfishItems.VOID.toStack());
                    balloon.setPos(player.position());
                    helper.assertTrue(player.startRiding(balloon, true), "Cannot mount balloon");
                    root = balloon;
                }
                case 5 -> {
                    player.setItemSlot(EquipmentSlot.CHEST, PufferfishArmor.VARIANTS.get("void_pufferfish_skin_chestplate").toStack());
                    player.setItemSlot(EquipmentSlot.FEET, PufferfishArmor.VARIANTS.get("void_pufferfish_skin_boots").toStack());
                }
            }
            root.teleportTo(pos.getX(), bottom, pos.getZ());
            root.setDeltaMovement(0, -3, 0);
            root.fallDistance = 70;
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(root));
            helper.assertTrue(root.getY() >= level.getMinBuildHeight() && root.fallDistance == 0
                    && root.getDeltaMovement().equals(Vec3.ZERO) && player.hasEffect(MobEffects.SLOW_FALLING)
                    && player.getRootVehicle() == root && player.getY() >= level.getMinBuildHeight(), "Missing rescue " + i);
            root.teleportTo(pos.getX(), bottom, pos.getZ());
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(root));
            helper.assertTrue(root.getY() == bottom, "Rescue ignored cooldown");
            if (root != player) root.discard();
        }
        helper.succeed();
    }

    /// Both masks block breath, and sneak recovery preserves a blinking display's components.
    @GameTest(template = "chariot_arena")
    public static void affinityAndBlinkingDisplay(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var enderman = java.util.Objects.requireNonNull(EntityType.ENDERMAN.create(level));
        var fish = PufferfishItems.VOID.toStack();
        fish.set(DataComponents.CUSTOM_NAME, Component.literal("Marked"));
        for (var head : java.util.List.of(fish, PufferfishArmor.VARIANTS.get("void_pufferfish_skin_helmet").toStack())) {
            player.setItemSlot(EquipmentSlot.HEAD, head);
            helper.assertTrue(head.getItem().isEnderMask(head, player, enderman)
                    && !player.hurt(level.damageSources().dragonBreath(), 4), "Missing mask protection");
        }
        var origin = helper.absolutePos(new BlockPos(6, 4, 6));
        var start = origin.offset(-3, 0, -3);
        var end = origin.offset(3, 0, 3);
        for (var pos : BlockPos.betweenClosed(start, end)) {
            level.setBlockAndUpdate(pos.below(), Blocks.OBSIDIAN.defaultBlockState());
        }
        level.setBlockAndUpdate(origin, PufferfishBlocks.PLACED_FISH.get().defaultBlockState());
        var display = (PlacedPufferfishBlockEntity) java.util.Objects.requireNonNull(level.getBlockEntity(origin));
        display.setFish(fish);
        helper.assertTrue(display.lightEmission() == 9 && display.hasObsidianShell(), "Missing protection or light");
        level.getBlockState(origin).useWithoutItem(level, player, new BlockHitResult(origin.getCenter(), Direction.UP, origin, false));
        helper.assertTrue(level.isEmptyBlock(origin), "Display did not blink");
        player.setShiftKeyDown(true);
        for (var pos : BlockPos.betweenClosed(start, end)) {
            if (level.getBlockEntity(pos) instanceof PlacedPufferfishBlockEntity moved) {
                helper.assertTrue(pos.distSqr(origin) <= 9 && ItemStack.matches(moved.fish(), fish), "Display lost its identity");
                level.getBlockState(pos).useWithoutItem(level, player, new BlockHitResult(pos.getCenter(), Direction.UP, pos, false));
                helper.assertTrue(level.isEmptyBlock(pos), "Sneaking did not recover the display");
            }
        }
        helper.assertTrue(ItemStack.matches(player.getMainHandItem(), fish), "Recovery lost components");
        helper.succeed();
    }

    /// A recovered projectile leaves a cloud that hurts hostile bystanders but spares cats.
    @GameTest(template = "chariot_arena")
    public static void thrownBreath(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var start = helper.absolutePos(new BlockPos(5, 3, 5)).getCenter();
        player.setPos(start);
        player.setItemInHand(InteractionHand.MAIN_HAND, PufferfishItems.VOID.toStack());
        NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(player, InteractionHand.MAIN_HAND));
        var shot = level.getEntitiesOfClass(ThrownPufferfish.class, player.getBoundingBox().inflate(3)).getFirst();
        var victim = helper.spawn(EntityType.COW, new BlockPos(8, 3, 5));
        victim.setNoAi(true);
        shot.setPos(victim.getX() - 1, victim.getY() + 0.5, victim.getZ());
        shot.setDeltaMovement(2, 0, 0);
        shot.tick();
        helper.assertTrue(shot.isRemoved() && player.position().equals(start)
                && level.getEntitiesOfClass(ItemEntity.class, victim.getBoundingBox().inflate(3),
                drop -> PufferfishItems.isVoid(drop.getItem())).size() == 1, "Throw moved the player or lost the fish");
        var mob = helper.spawn(EntityType.CREEPER, new BlockPos(8, 3, 6));
        var cat = helper.spawn(EntityType.CAT, new BlockPos(8, 3, 4));
        for (var entity : java.util.List.of(mob, cat)) {
            entity.setNoAi(true);
            entity.setNoGravity(true);
        }
        helper.runAfterDelay(12, () -> {
            helper.assertTrue(mob.getHealth() == mob.getMaxHealth() - 2 && cat.getHealth() == cat.getMaxHealth(),
                    "Incorrect dragon breath pulse or friendly fire");
            helper.succeed();
        });
    }

    /// The third void attack can sidestep, while a spinning release primes a full counter blink.
    @GameTest(template = "chariot_arena")
    public static void umbrellaShadowSteps(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var start = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(4, 3, 5)));
        for (int x = 4; x <= 7; x++) helper.setBlock(new BlockPos(x, 2, 5), Blocks.STONE);
        for (int z = 5; z <= 11; z++) helper.setBlock(new BlockPos(7, 2, z), Blocks.STONE);
        player.setPos(start);
        player.setNoGravity(true);
        player.setYRot(0);
        var stack = PufferfishUmbrellas.VARIANTS.get(PufferfishVariant.VOID).toStack();
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 24; j++) player.tick();
            player.setOnGround(true);
            if (i == 2) PufferfishUmbrellaCombat.swing(player, (byte) UmbrellaSwingPayload.LEFT);
            player.attack(helper.spawn(EntityType.CREEPER, new BlockPos(4, 3, 7)));
        }
        helper.assertTrue(player.position().distanceTo(start.add(2.5, 0, 0)) < 0.01, "Missing void sidestep");
        stack.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        for (int i = 0; i < 6; i++) player.tick();
        player.releaseUsingItem();
        helper.assertTrue(PufferfishUmbrellaCombat.hasMomentum(player), "Void spin did not grant wind");
        stack.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        player.releaseUsingItem();
        for (int i = 0; i < 24; i++) player.tick();
        player.setOnGround(true);
        player.attack(helper.spawn(EntityType.CREEPER, new BlockPos(7, 3, 7)));
        helper.assertTrue(player.position().distanceTo(start.add(2.5, 0, 6)) < 0.01, "Missing full void counter blink");
        helper.succeed();
    }

    /// A gap before the destination stops a thrust even when there is safe floor beyond it.
    @GameTest(template = "chariot_arena")
    public static void umbrellaVoidCliff(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var start = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(4, 6, 5)));
        helper.setBlock(new BlockPos(4, 5, 5), Blocks.STONE);
        helper.setBlock(new BlockPos(4, 5, 11), Blocks.STONE);
        player.setPos(start);
        player.setYRot(0);
        var target = helper.spawn(EntityType.CREEPER, new BlockPos(4, 6, 6));
        VoidPufferfishBehavior.thrust(helper.getLevel(), player, target);
        helper.assertTrue(player.position().distanceTo(start) < 0.5, "Void thrust crossed an unsupported ledge");
        helper.succeed();
    }

    /// A spinning void guard returns a shot towards its actual owner rather than along its incident ray.
    @GameTest(template = "chariot_arena")
    public static void umbrellaVoidReflection(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absolutePos(new BlockPos(5, 3, 5)).getCenter());
        player.setNoGravity(true);
        player.setYRot(0);
        var stack = PufferfishUmbrellas.VARIANTS.get(PufferfishVariant.VOID).toStack();
        new PufferfishUmbrellaState(true, 0).store(stack);
        player.setItemInHand(InteractionHand.OFF_HAND, stack);
        stack.use(helper.getLevel(), player, InteractionHand.OFF_HAND);
        for (int tick = 0; tick < 6; tick++) player.tick();
        var shooter = helper.spawn(EntityType.SKELETON, new BlockPos(8, 3, 9));
        var arrow = new net.minecraft.world.entity.projectile.Arrow(EntityType.ARROW, helper.getLevel());
        arrow.setOwner(shooter);
        arrow.setPos(player.position().add(0, 0.3, 0.5));
        arrow.setDeltaMovement(0, 0, -1);
        var impact = new net.neoforged.neoforge.event.entity.ProjectileImpactEvent(arrow,
                new net.minecraft.world.phys.EntityHitResult(player, arrow.position()));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(impact);
        var expected = shooter.getBoundingBox().getCenter().subtract(arrow.position()).normalize();
        helper.assertTrue(impact.isCanceled() && arrow.getOwner() == player && arrow.getDeltaMovement().dot(expected) > 0.99
                && PufferfishUmbrellaCombat.hasMomentum(player), "Void deflection missed the shooter");
        player.releaseUsingItem();
        helper.succeed();
    }

    /// The full sprint blink requires a charged hit and continuous safe footing.
    @GameTest(template = "chariot_arena")
    public static void blinkThrust(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        for (int z = 5; z <= 11; z++) helper.setBlock(new BlockPos(4, 2, z), Blocks.STONE);
        var start = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(4, 3, 5)));
        player.setPos(start);
        player.setNoGravity(true);
        player.setYRot(0);
        player.setItemInHand(InteractionHand.MAIN_HAND, PufferfishUmbrellas.VARIANTS.get(PufferfishVariant.VOID).toStack());
        for (int i = 0; i < 24; i++) player.tick();
        var target = helper.spawn(EntityType.CREEPER, new BlockPos(4, 3, 7));
        player.setOnGround(true);
        player.setSprinting(true);
        player.attack(target);
        helper.assertTrue(target.getHealth() < target.getMaxHealth() && player.position().distanceTo(start.add(0, 0, 6)) < 0.01,
                "A sprint thrust did not blink six blocks");
        player.setPos(start);
        for (int i = 0; i < 24; i++) player.tick();
        player.setOnGround(true);
        player.setSprinting(true);
        target.invulnerableTime = 0;
        player.attack(target);
        helper.assertTrue(player.position().distanceTo(start) < 0.01, "A second thrust ignored its cooldown");
        helper.succeed();
    }

    /// Verifies successful close blocks and leash recovery before vanilla distance checks.
    @GameTest(template = "chariot_arena")
    public static void repelAndFollow(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(5, 3, 6));
        player.setPos(Vec3.atBottomCenterOf(pos));
        player.setNoGravity(true);
        player.setYRot(0);
        var shield = PufferfishShields.VARIANTS.get("void_pufferfish_skin_shield").toStack();
        player.setItemInHand(InteractionHand.MAIN_HAND, shield);
        shield.use(level, player, InteractionHand.MAIN_HAND);
        for (int i = 0; i < 6; i++) player.tick();
        var attacker = helper.spawn(EntityType.VILLAGER, new BlockPos(5, 3, 8));
        var from = attacker.position();
        level.setBlockAndUpdate(BlockPos.containing(from.add(0, -1, 2.5)), Blocks.STONE.defaultBlockState());
        player.hurt(level.damageSources().mobAttack(attacker), 4);
        helper.assertTrue(Math.abs(attacker.getZ() - from.z - 2.5) < 0.01 && player.getHealth() == 20,
                "The shield did not displace its attacker");
        var fish = java.util.Objects.requireNonNull(PufferfishMobs.VARIANTS.get("void_pufferfish").entity().get().create(level));
        fish.setPos(player.position().add(0, 0, 12));
        fish.setLeashedTo(player, false);
        NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(fish));
        helper.assertTrue(fish.isLeashed() && fish.distanceTo(player) < 3 && fish.getZ() < player.getZ(),
                "Leashed void fish failed to blink behind the handler");
        helper.succeed();
    }

    /// A charged wheel crosses a low obstacle and catches hostile mobs in the path.
    @GameTest(template = "chariot_arena")
    public static void spatialBoost(GameTestHelper helper) {
        var level = helper.getLevel();
        var cart = java.util.Objects.requireNonNull(PufferfishChariots.ENTITY.get().create(level));
        var pos = helper.absolutePos(new BlockPos(6, 3, 6));
        cart.setPos(Vec3.atBottomCenterOf(pos));
        cart.setYRot(0);
        for (int i = 0; i < 4; i++) cart.setWheel(i, PufferfishItems.VOID.toStack());
        level.setBlockAndUpdate(pos.offset(0, 0, 2), Blocks.STONE.defaultBlockState());
        var enemy = helper.spawn(EntityType.CREEPER, new BlockPos(6, 3, 9));
        helper.assertTrue(cart.triggerBoost() && Math.abs(cart.getZ() - pos.getZ() - 5.5) < 0.01
                && enemy.getHealth() < enemy.getMaxHealth() && !cart.triggerBoost(), "Invalid chariot blink or ram");
        helper.succeed();
    }

    /// Every registered derivative must remain identifiable, epic and fireproof.
    @GameTest(template = "empty")
    public static void familyProtection(GameTestHelper helper) {
        int checked = 0;
        for (var item : BuiltInRegistries.ITEM) {
            var id = BuiltInRegistries.ITEM.getKey(item);
            if (!id.getNamespace().equals(PufferfishPlease.MODID) || !id.getPath().startsWith("void_pufferfish")) continue;
            var stack = new ItemStack(item);
            helper.assertTrue(PufferfishItems.isVoid(stack) && stack.has(DataComponents.FIRE_RESISTANT)
                    && stack.getRarity() == Rarity.EPIC, "Unprotected void derivative " + id);
            checked++;
        }
        helper.assertTrue(checked == 14, "Incomplete void item family: " + checked);
        helper.succeed();
    }

    /// A real grounded sample takes precedence over the emergency fallback.
    @GameTest(template = "chariot_arena")
    public static void groundedRescue(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var floor = helper.absolutePos(new BlockPos(6, 3, 6));
        var anchor = Vec3.atBottomCenterOf(floor.above());
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        player.setPos(anchor);
        player.setOnGround(true);
        helper.runAfterDelay(20 - level.getGameTime() % 20, () -> {
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(player));
            var relic = PufferfishItems.VOID.toStack();
            player.setItemSlot(EquipmentSlot.MAINHAND, relic);
            player.setOnGround(false);
            player.setPos(anchor.x + 5, level.getMinBuildHeight() - 5, anchor.z);
            PufferfishDurability.activate(relic);
            relic.setDamageValue(relic.getMaxDamage() - 1);
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(player));
            helper.assertTrue(player.getY() < level.getMinBuildHeight(), "Spent fish still triggered a portal");
            relic.setDamageValue(0);
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(player));
            helper.assertTrue(player.position().distanceToSqr(anchor) < 0.001 && player.hasEffect(MobEffects.SLOW_FALLING),
                    "Rescue lost the last grounded position");
            helper.succeed();
        });
    }

    /// Two pieces of armor enable a safe evasion and suppress repeated rolls during cooldown.
    @GameTest(template = "chariot_arena")
    public static void projectileEvasion(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var floor = helper.absolutePos(new BlockPos(6, 3, 6));
        for (var pos : BlockPos.betweenClosed(floor.offset(-4, 0, -4), floor.offset(4, 0, 4))) {
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        var start = Vec3.atBottomCenterOf(floor.above());
        player.setPos(start);
        player.setItemSlot(EquipmentSlot.CHEST, PufferfishArmor.VARIANTS.get("void_pufferfish_skin_chestplate").toStack());
        player.setItemSlot(EquipmentSlot.FEET, PufferfishArmor.VARIANTS.get("void_pufferfish_skin_boots").toStack());
        player.getRandom().setSeed(42);
        var arrow = java.util.Objects.requireNonNull(EntityType.ARROW.create(level));
        for (int i = 0; i < 50 && player.position().equals(start); i++) {
            var impact = NeoForge.EVENT_BUS.post(new ProjectileImpactEvent(arrow, new EntityHitResult(player)));
            helper.assertTrue(impact.isCanceled() == !player.position().equals(start), "Incorrect impact cancellation");
        }
        var end = player.position();
        helper.assertTrue(Math.abs(start.distanceTo(end) - 3) < 0.01 && level.noCollision(player), "No safe dodge");
        for (int i = 0; i < 50; i++) {
            var impact = NeoForge.EVENT_BUS.post(new ProjectileImpactEvent(arrow, new EntityHitResult(player)));
            helper.assertTrue(!impact.isCanceled() && player.position().equals(end), "Repeated dodge during cooldown");
        }
        helper.succeed();
    }

    /// Body armor rescues cats without requiring an owner to be present.
    @GameTest(template = "empty")
    public static void armoredCatRescue(GameTestHelper helper) {
        var level = helper.getLevel();
        var cat = java.util.Objects.requireNonNull(EntityType.CAT.create(level));
        cat.setBodyArmorItem(PufferfishCatArmor.VARIANTS.get("void_pufferfish_skin_cat_armor").toStack());
        helper.assertTrue(cat.getBodyArmorItem().getMaxDamage() == 450 && !cat.hurt(level.damageSources().dragonBreath(), 2),
                "Missing cat armor protection");
        var pos = helper.absolutePos(new BlockPos(2, 2, 2));
        cat.setPos(pos.getX(), level.getMinBuildHeight() - 5, pos.getZ());
        NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(cat));
        helper.assertTrue(cat.getY() >= level.getMinBuildHeight() && cat.hasEffect(MobEffects.SLOW_FALLING),
                "The armored cat was stranded in the void");
        helper.succeed();
    }
}
