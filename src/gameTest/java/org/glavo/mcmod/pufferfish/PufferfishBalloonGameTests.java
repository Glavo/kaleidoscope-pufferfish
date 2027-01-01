// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.entity.BalloonSpecs;
import org.glavo.mcmod.pufferfish.entity.PufferfishBalloon;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeather;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Server GameTests covering balloon mounting, NBT persistence, flight ceilings, bathyscaphe mode, pump burst and weather.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class PufferfishBalloonGameTests {
    /// GameTest discovers static methods only.
    private PufferfishBalloonGameTests() {}

    /// Spawns a balloon centered inside the arena structure.
    private static PufferfishBalloon spawnBalloon(GameTestHelper helper, double x, double y, double z) {
        var pos = helper.absolutePos(new BlockPos(0, 0, 0));
        var balloon = PufferfishBalloons.ENTITY.get().create(helper.getLevel());
        helper.assertTrue(balloon != null, "Failed to create balloon entity");
        balloon.setPos(pos.getX() + x, pos.getY() + y, pos.getZ() + z);
        helper.getLevel().addFreshEntity(balloon);
        return balloon;
    }

    /// Falls onto a surface using the same collision path as an unmounted player.
    private static void land(GameTestHelper helper, Player player, Vec3 surface) {
        player.setPos(surface.add(0, 0.35, 0));
        player.move(MoverType.SELF, new Vec3(0, -0.7, 0));
        helper.assertTrue(player.onGround() && player.position().distanceToSqr(surface) < 1.0E-8,
                "Expected footing at " + surface + ", landed at " + player.position());
        helper.assertTrue(player.level().noCollision(player, player.getBoundingBox().deflate(1.0E-5)),
                "Standing player intersects the balloon at " + surface);
    }

    /// Changing the envelope or leaving the basket releases only the balloon's contribution.
    @GameTest(template = "chariot_arena")
    public static void radiantEnvelopeSharesVisionWithHeadgear(GameTestHelper helper) {
        var balloon = spawnBalloon(helper, 8.5, 2, 12.5);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(balloon.position());
        balloon.setBalloonFish(PufferfishItems.RADIANT.toStack());
        helper.assertTrue(player.startRiding(balloon, true), "Player could not board");
        @Nullable var vision = player.getEffect(MobEffects.NIGHT_VISION);
        helper.assertTrue(vision != null && vision.isInfiniteDuration() && vision.showIcon(), "No infinite vision on boarding");
        balloon.setBalloonFish(new ItemStack(Items.PUFFERFISH));
        helper.assertTrue(!player.hasEffect(MobEffects.NIGHT_VISION), "Replacing the envelope left night vision active");
        balloon.setBalloonFish(PufferfishItems.RADIANT.toStack());
        helper.assertTrue(player.hasEffect(MobEffects.NIGHT_VISION), "New envelope did not grant night vision");
        player.stopRiding();
        helper.assertTrue(!player.hasEffect(MobEffects.NIGHT_VISION), "Leaving the basket left night vision active");

        player.setItemSlot(EquipmentSlot.HEAD, PufferfishItems.RADIANT.toStack());
        player.tick();
        helper.assertTrue(player.startRiding(balloon, true), "Player could not board again");
        player.stopRiding();
        helper.assertTrue(player.hasEffect(MobEffects.NIGHT_VISION), "Leaving the basket removed headgear vision");
        player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        player.tick();
        helper.assertTrue(!player.hasEffect(MobEffects.NIGHT_VISION), "Last source left night vision active");
        helper.succeed();
    }

    /// The deck and rails support normal movement while the hollow cabin and absent envelope stay clear.
    @GameTest(template = "chariot_arena")
    public static void balloonBasketFooting(GameTestHelper helper) {
        var balloon = spawnBalloon(helper, 8.5, 2, 12.5);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var deck = balloon.position().add(0, 4.0 / 16, 0);
        var rail = balloon.position().add(11.0 / 16, 11.8 / 16, 0);
        land(helper, player, deck);
        land(helper, player, rail);
        balloon.setBalloonFish(new ItemStack(Items.PUFFERFISH));
        land(helper, player, deck);
        land(helper, player, rail);
        player.startRiding(balloon, true);
        helper.assertTrue(helper.getLevel().getEntityCollisions(player, balloon.getBoundingBox()).isEmpty(),
                "A mounted player collided with their own balloon");
        player.stopRiding();
        balloon.setBalloonFish(ItemStack.EMPTY);
        helper.assertTrue(balloon.getBbHeight() < 0.8 && helper.getLevel().noCollision(player,
                player.getBoundingBox().move(0, -0.3, 0)), "Detached envelope left a floating platform");
        land(helper, player, deck);
        helper.succeed();
    }

    /// Standing height tracks the solid body, including pressure and the smallest deflated form.
    @GameTest(template = "chariot_arena")
    public static void balloonEnvelopeFooting(GameTestHelper helper) {
        var balloon = spawnBalloon(helper, 8.5, 2, 12.5);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var fish = new ItemStack(Items.PUFFERFISH);
        balloon.setBalloonFish(fish);
        double top = balloon.getBoundingBox().maxY;
        land(helper, player, balloon.getDismountLocationForPassenger(player));
        balloon.setPressure(4);
        helper.assertTrue(balloon.getBoundingBox().maxY > top && balloon.getBbWidth() > 2,
                "Overpressure failed to expand the surface");
        land(helper, player, balloon.position().add(1.05, balloon.getBbHeight(), 0));
        balloon.setPressure(0);
        PufferfishDurability.activate(fish);
        fish.setDamageValue(fish.getMaxDamage() * 3 / 4);
        balloon.setBalloonFish(fish);
        helper.assertTrue(balloon.getBoundingBox().maxY < top, "Deflation did not lower the standing surface");
        land(helper, player, balloon.position().add(0, balloon.getBbHeight(), 0));
        player.setPos(balloon.position().add(0.7, balloon.getBbHeight() + 0.1, 0));
        player.move(MoverType.SELF, new Vec3(0, -0.5, 0));
        helper.assertTrue(!player.onGround(), "Deflated fish retained an invisible outer ledge");
        helper.succeed();
    }

    /// Walkers follow the platform without mounting it, including during pressure changes.
    @GameTest(template = "chariot_arena")
    public static void balloonMovingFooting(GameTestHelper helper) {
        var balloon = spawnBalloon(helper, 8.5, 2, 12.5);
        balloon.setBalloonFish(new ItemStack(Items.PUFFERFISH));
        var walker = helper.makeMockPlayer(GameType.SURVIVAL);
        var inside = helper.makeMockPlayer(GameType.SURVIVAL);
        helper.getLevel().addFreshEntity(walker);
        helper.getLevel().addFreshEntity(inside);
        land(helper, walker, balloon.position().add(0, balloon.getBbHeight(), 0));
        land(helper, inside, balloon.position().add(0, 0.25, 0));
        for (var movement : java.util.List.of(new Vec3(0.2, 0.15, 0), new Vec3(0, -0.1, -0.2))) {
            balloon.move(MoverType.SELF, movement);
            helper.assertTrue(walker.position().distanceTo(balloon.position().add(0, balloon.getBbHeight(), 0)) < 1.0E-5
                    && inside.position().distanceTo(balloon.position().add(0, 0.25, 0)) < 1.0E-5,
                    "Balloon moved through a walker");
        }
        balloon.setPressure(1);
        helper.assertTrue(Math.abs(walker.getY() - balloon.getBoundingBox().maxY) < 1.0E-5
                && Math.abs(inside.getY() - balloon.getY() - 0.25) < 1.0E-5, "Inflation displaced the wrong walker");
        var head = BlockPos.containing(walker.getX(), Math.ceil(walker.getBoundingBox().maxY + 0.05), walker.getZ());
        helper.getLevel().setBlockAndUpdate(head, Blocks.STONE.defaultBlockState());
        balloon.move(MoverType.SELF, new Vec3(0, head.getY() - walker.getBoundingBox().maxY + 0.2, 0));
        helper.assertTrue(Math.abs(walker.getBoundingBox().maxY - head.getY()) < 1.0E-5,
                "Expected ceiling contact at " + head.getY() + ", got " + walker.getBoundingBox().maxY);
        helper.getLevel().removeBlock(head, false);
        inside.discard();
        walker.discard();
        helper.succeed();
    }

    /// Equips an envelope, saves and reloads NBT, blocks Curse of Binding removal, and drops intact contents on destroy.
    @GameTest(template = "chariot_arena")
    public static void balloonEquipPersistBindingAndDestroy(GameTestHelper helper) {
        var level = helper.getLevel();
        var balloon = spawnBalloon(helper, 8.5, 2.0, 12.5);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(balloon.position());

        var dyed = PufferfishColors.dye(new ItemStack(Items.PUFFERFISH), DyeColor.LIGHT_BLUE);
        dyed.set(PufferfishPlease.CULTIVATION.get(), new PufferfishCultivation(PufferfishLevel.LEVEL_4, 0.25, 0, 0));
        player.setItemInHand(InteractionHand.MAIN_HAND, dyed);
        balloon.interact(player, InteractionHand.MAIN_HAND);
        helper.assertTrue(balloon.specs().equipped() && balloon.specs().rankIndex() == PufferfishLevel.LEVEL_4.ordinal(),
                "Envelope did not mount properly");

        var saved = new CompoundTag();
        balloon.saveWithoutId(saved);
        var reloaded = PufferfishBalloons.ENTITY.get().create(level);
        helper.assertTrue(reloaded != null, "Failed to recreate balloon");
        reloaded.load(saved);
        helper.assertTrue(reloaded.specs().rankIndex() == PufferfishLevel.LEVEL_4.ordinal()
                && PufferfishColors.get(reloaded.balloonFish()) == DyeColor.LIGHT_BLUE,
                "Balloon NBT lost envelope metadata");

        // Sneaking with an empty hand detaches the envelope intact.
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setShiftKeyDown(true);
        balloon.interact(player, InteractionHand.MAIN_HAND);
        helper.assertTrue(!balloon.specs().equipped() && player.getInventory().countItem(Items.PUFFERFISH) == 1,
                "Sneak-detach did not return the envelope");

        // Curse of Binding blocks non-creative removal.
        var bound = new ItemStack(Items.PUFFERFISH);
        var binding = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.BINDING_CURSE);
        bound.enchant(binding, 1);
        balloon.setBalloonFish(bound);
        balloon.interact(player, InteractionHand.MAIN_HAND);
        helper.assertTrue(balloon.specs().equipped(), "Curse of Binding allowed non-creative removal");

        // Destroying drops both basket and envelope.
        balloon.destroy(level.damageSources().generic());
        var drops = level.getEntitiesOfClass(ItemEntity.class, balloon.getBoundingBox().inflate(3.0));
        helper.assertTrue(drops.stream().anyMatch(e -> e.getItem().is(PufferfishBalloons.ITEM.get()))
                && drops.stream().anyMatch(e -> e.getItem().is(Items.PUFFERFISH)),
                "Destroyed balloon did not drop basket and envelope");
        drops.forEach(ItemEntity::discard);
        helper.succeed();
    }

    /// Empty baskets cannot ascend, while mounted envelopes rise on Space, descend by pitching down with W, hover when released, and obey material specs.
    @GameTest(template = "chariot_arena")
    public static void balloonFlightControlsAndMaterialSpecs(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        level.addFreshEntity(player);
        var balloon = spawnBalloon(helper, 8.5, 2.0, 12.5);
        player.startRiding(balloon, true);
        player.setYRot(0.0F);
        player.setXRot(0.0F);

        double emptyStartY = balloon.getY();
        balloon.setInput(false, false, false, false, true);
        for (int i = 0; i < 6; i++) balloon.tick();
        helper.assertTrue(balloon.getY() <= emptyStartY + 0.01, "Empty basket should not ascend");

        var normal = new ItemStack(Items.PUFFERFISH);
        balloon.setBalloonFish(normal);
        balloon.setPos(balloon.getX(), helper.absolutePos(new BlockPos(0, 2, 0)).getY(), balloon.getZ());
        balloon.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        double riseStart = balloon.getY();
        balloon.setInput(false, false, false, false, true);
        for (int i = 0; i < 12; i++) balloon.tick();
        helper.assertTrue(balloon.getY() > riseStart + 0.4,
                "Balloon did not ascend on Space: start=" + riseStart + " now=" + balloon.getY());

        balloon.setInput(false, false, false, false, false);
        for (int i = 0; i < 20; i++) balloon.tick();
        double hoverY = balloon.getY();
        for (int i = 0; i < 10; i++) balloon.tick();
        helper.assertTrue(Math.abs(balloon.getY() - hoverY) < 0.15,
                "Balloon did not hover steadily: " + hoverY + " -> " + balloon.getY());

        player.setXRot(75.0F);
        balloon.setInput(true, false, false, false, false);
        for (int i = 0; i < 10; i++) balloon.tick();
        helper.assertTrue(balloon.getY() < hoverY - 0.4 && balloon.valveState() == -1,
                "Balloon did not descend when pitching down with W");

        var normalSpec = BalloonSpecs.compute(normal);
        var goldenSpec = BalloonSpecs.compute(new ItemStack(PufferfishItems.GOLDEN.get()));
        var radiantSpec = BalloonSpecs.compute(new ItemStack(PufferfishItems.RADIANT.get()));
        var ranked = new ItemStack(Items.PUFFERFISH);
        ranked.set(PufferfishPlease.CULTIVATION.get(), new PufferfishCultivation(PufferfishLevel.LEVEL_8, 0.0, 0, 0));
        var rankedSpec = BalloonSpecs.compute(ranked);
        helper.assertTrue(goldenSpec.horizontalSpeed() > normalSpec.horizontalSpeed()
                && goldenSpec.blocksPerDamage() < normalSpec.blocksPerDamage()
                && radiantSpec.ceilingAboveSea() > normalSpec.ceilingAboveSea()
                && rankedSpec.ceilingAboveSea() > normalSpec.ceilingAboveSea(),
                "Material or cultivation balloon specs did not differentiate properly");

        var netheriteSpec = BalloonSpecs.compute(new ItemStack(PufferfishItems.NETHERITE.get()));
        var sturdySpec = BalloonSpecs.compute(new ItemStack(PufferfishItems.STURDY.get()));
        helper.assertTrue(netheriteSpec.fireResistant() && sturdySpec.sturdy() && sturdySpec.windStable(),
                "Missing netherite or sturdy traits");

        player.discard();
        balloon.discard();
        helper.succeed();
    }

    /// Happy Ghast controls decouple basket yaw from free look, support gaze-pitch climb/descent with a level deadzone, strafe horizontally, and preserve Space vertical override.
    @GameTest(template = "chariot_arena")
    public static void balloonHappyGhastSteeringAndPitch(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        level.addFreshEntity(player);
        var balloon = spawnBalloon(helper, 8.5, 2.0, 12.5);
        balloon.setYRot(0.0F);
        player.startRiding(balloon, true);
        player.setYRot(0.0F);
        player.setXRot(-60.0F);

        // Empty baskets cannot ascend via Space or pitched-up W.
        double emptyY = balloon.getY();
        balloon.setInput(true, false, false, false, false);
        for (int i = 0; i < 6; i++) balloon.tick();
        helper.assertTrue(balloon.getY() <= emptyY + 0.01, "Empty basket should not ascend when pitching up with W");

        balloon.setBalloonFish(new ItemStack(Items.PUFFERFISH));
        // Keep vertical positions inside the 12-block chariot_arena height (balloon height <= 4.6).
        var origin = helper.absolutePos(new BlockPos(0, 2, 0));
        double baseX = origin.getX() + 8.5;
        double baseY = origin.getY();
        double baseZ = origin.getZ() + 12.5;

        // Space overrides downward pitch to climb vertically.
        balloon.setPos(baseX, baseY, baseZ);
        balloon.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        player.setYRot(0.0F);
        player.setXRot(70.0F);
        balloon.setInput(false, false, false, false, true);
        for (int i = 0; i < 10; i++) balloon.tick();
        helper.assertTrue(balloon.getY() > baseY + 0.35 && balloon.valveState() == 1,
                "Space should climb vertically even while looking down");

        // Pitch inside the +/-12 deg deadzone flies horizontally without vertical drift.
        balloon.setPos(baseX, baseY, baseZ);
        balloon.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        player.setYRot(0.0F);
        player.setXRot(6.0F);
        balloon.setInput(true, false, false, false, false);
        for (int i = 0; i < 12; i++) balloon.tick();
        double levelHoriz = balloon.getZ() - baseZ;
        helper.assertTrue(levelHoriz > 0.6 && Math.abs(balloon.getY() - baseY) < 0.1 && balloon.valveState() == 0,
                "Deadzone forward flight drifted vertically or moved too slowly: dz=" + levelHoriz + " dy=" + (balloon.getY() - baseY));

        // Looking up while holding W climbs and opens the ascent valve.
        balloon.setPos(baseX, baseY, baseZ);
        balloon.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        player.setXRot(-60.0F);
        balloon.setInput(true, false, false, false, false);
        for (int i = 0; i < 12; i++) balloon.tick();
        helper.assertTrue(balloon.getY() > baseY + 0.35 && balloon.valveState() == 1,
                "Looking up with W did not climb properly");

        // Looking steeply down while holding W descends nearly vertically with strongly reduced horizontal travel.
        balloon.setPos(baseX, baseY + 4.0, baseZ);
        balloon.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        player.setXRot(75.0F);
        balloon.setInput(true, false, false, false, false);
        for (int i = 0; i < 12; i++) balloon.tick();
        double steepHoriz = Math.abs(balloon.getZ() - baseZ);
        helper.assertTrue(balloon.getY() < baseY + 3.4 && balloon.valveState() == -1 && steepHoriz < levelHoriz * 0.5,
                "Steep dive with W failed: dy=" + (balloon.getY() - (baseY + 4.0)) + " dz=" + steepHoriz + " level=" + levelHoriz);

        // Releasing keys hovers steadily and resets the valve state.
        balloon.setInput(false, false, false, false, false);
        for (int i = 0; i < 20; i++) balloon.tick();
        double hoverY = balloon.getY();
        for (int i = 0; i < 10; i++) balloon.tick();
        helper.assertTrue(Math.abs(balloon.getY() - hoverY) < 0.15 && balloon.valveState() == 0,
                "Releasing controls did not hover with neutral valve");

        // Facing south (yRot=0), A strafes east (+X) and D strafes west (-X).
        balloon.setPos(baseX, baseY, baseZ);
        balloon.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        player.setYRot(0.0F);
        player.setXRot(0.0F);
        balloon.setInput(false, false, true, false, false);
        for (int i = 0; i < 10; i++) balloon.tick();
        helper.assertTrue(balloon.getX() > baseX + 0.35, "Pressing A facing south should strafe east (+X)");

        balloon.setPos(baseX, baseY, baseZ);
        balloon.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        balloon.setInput(false, false, false, true, false);
        for (int i = 0; i < 10; i++) balloon.tick();
        helper.assertTrue(balloon.getX() < baseX - 0.35, "Pressing D facing south should strafe west (-X)");

        // Free look allows >120 deg without turning the basket; holding W aligns the basket without turning the player.
        balloon.setPos(baseX, baseY, baseZ);
        balloon.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        balloon.setYRot(0.0F);
        player.setYRot(170.0F);
        balloon.onPassengerTurned(player);
        balloon.setInput(false, false, false, false, false);
        for (int i = 0; i < 10; i++) balloon.tick();
        helper.assertTrue(Math.abs(net.minecraft.util.Mth.wrapDegrees(player.getYRot() - 170.0F)) < 0.01F
                && Math.abs(net.minecraft.util.Mth.wrapDegrees(balloon.getYRot())) < 0.01F,
                "Free look clamped player yaw or rotated idle basket: player=" + player.getYRot() + " basket=" + balloon.getYRot());

        balloon.setInput(true, false, false, false, false);
        for (int i = 0; i < 20; i++) balloon.tick();
        helper.assertTrue(Math.abs(net.minecraft.util.Mth.wrapDegrees(balloon.getYRot() - 170.0F)) < 15.0F
                && Math.abs(net.minecraft.util.Mth.wrapDegrees(player.getYRot() - 170.0F)) < 0.01F,
                "Moving forward did not align basket cleanly without yaw feedback: player="
                        + player.getYRot() + " basket=" + balloon.getYRot());

        player.discard();
        balloon.discard();
        helper.succeed();
    }

    /// Heavy envelopes stay grounded in air but convert into maneuverable submarines underwater.
    @GameTest(template = "chariot_arena")
    public static void heavyBalloonActsAsBathyscaphe(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        level.addFreshEntity(player);
        var balloon = spawnBalloon(helper, 8.5, 2.0, 12.5);
        balloon.setBalloonFish(new ItemStack(PufferfishItems.HEAVY.get()));
        player.startRiding(balloon, true);
        player.setYRot(0.0F);
        player.setXRot(-60.0F);
        helper.assertTrue(balloon.specs().heavy() && balloon.specs().climbSpeed() == 0.0, "Heavy balloon must not fly");

        double startY = balloon.getY();
        balloon.setInput(false, false, false, false, true);
        for (int i = 0; i < 8; i++) balloon.tick();
        helper.assertTrue(balloon.getY() <= startY + 0.15, "Heavy balloon lifted off in dry air on Space");

        balloon.setInput(true, false, false, false, false);
        for (int i = 0; i < 8; i++) balloon.tick();
        helper.assertTrue(balloon.getY() <= startY + 0.15, "Heavy balloon lifted off in dry air pitching up with W");

        // Flood a pocket wide enough to verify underwater pitch dive/climb, Space rise, and A/D strafing.
        var origin = helper.absolutePos(new BlockPos(8, 2, 12));
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = 0; dy <= 5; dy++) {
            level.setBlock(origin.offset(dx, dy, dz), Blocks.WATER.defaultBlockState(), 3);
        }
        double centerX = origin.getX() + 0.5;
        double centerY = origin.getY() + 2.5;
        double centerZ = origin.getZ() + 0.5;
        balloon.setPos(centerX, centerY, centerZ);
        balloon.baseTick();
        helper.assertTrue(balloon.isSubmergedBathyscaphe(), "Heavy balloon did not enter bathyscaphe mode");

        // Pitch down with W to dive.
        balloon.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        player.setXRot(70.0F);
        balloon.setInput(true, false, false, false, false);
        for (int i = 0; i < 8; i++) balloon.tick();
        helper.assertTrue(balloon.getY() < centerY - 0.25 && balloon.valveState() == -1,
                "Bathyscaphe did not dive when pitching down with W");

        // Pitch up with W to climb.
        balloon.setPos(centerX, centerY, centerZ);
        balloon.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        player.setXRot(-60.0F);
        balloon.setInput(true, false, false, false, false);
        for (int i = 0; i < 8; i++) balloon.tick();
        helper.assertTrue(balloon.getY() > centerY + 0.25 && balloon.valveState() == 1,
                "Bathyscaphe did not ascend when pitching up with W");

        // Space overrides downward pitch to rise vertically underwater.
        balloon.setPos(centerX, centerY, centerZ);
        balloon.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        player.setXRot(70.0F);
        balloon.setInput(false, false, false, false, true);
        for (int i = 0; i < 8; i++) balloon.tick();
        helper.assertTrue(balloon.getY() > centerY + 0.25, "Bathyscaphe did not ascend on Space");

        // Facing south (yRot=0), A strafes east (+X) and D strafes west (-X) underwater.
        balloon.setPos(centerX, centerY, centerZ);
        balloon.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        player.setYRot(0.0F);
        player.setXRot(0.0F);
        balloon.setInput(false, false, true, false, false);
        for (int i = 0; i < 8; i++) balloon.tick();
        helper.assertTrue(balloon.getX() > centerX + 0.15, "Bathyscaphe did not strafe east (+X) on A");

        balloon.setPos(centerX, centerY, centerZ);
        balloon.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        balloon.setInput(false, false, false, true, false);
        for (int i = 0; i < 8; i++) balloon.tick();
        helper.assertTrue(balloon.getX() < centerX - 0.15, "Bathyscaphe did not strafe west (-X) on D");

        player.discard();
        balloon.discard();
        helper.succeed();
    }

    /// Pumping repairs damaged envelopes, respects rebound cooldown, raises pressure 1..4, and bursts safely at 5.
    @GameTest(template = "chariot_arena", timeoutTicks = 80)
    public static void balloonPumpRepairOverpressureAndSafeBurst(GameTestHelper helper) {
        var level = helper.getLevel();
        var balloon = spawnBalloon(helper, 8.5, 2.0, 12.5);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(balloon.position());

        var fish = new ItemStack(Items.PUFFERFISH);
        PufferfishDurability.activate(fish);
        fish.setDamageValue(fish.getMaxDamage() / 2);
        balloon.setBalloonFish(fish);

        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(PufferfishItems.PUMP.get()));
        balloon.interact(player, InteractionHand.MAIN_HAND);
        helper.assertTrue(balloon.balloonFish().getDamageValue() < fish.getDamageValue() && balloon.pressure() == 0,
                "Pump did not repair damaged balloon envelope");

        // Fresh full envelope rejects immediate spam within REBOUND_TICKS, then pumps through 1..4 and bursts on 5th stroke.
        balloon.setBalloonFish(new ItemStack(Items.PUFFERFISH));
        balloon.interact(player, InteractionHand.MAIN_HAND);
        helper.assertTrue(balloon.pressure() == 0, "Pump bypassed REBOUND_TICKS cooldown");

        for (int expected = 1; expected <= 4; expected++) {
            int targetPressure = expected;
            helper.runAfterDelay(expected * 9L, () -> {
                balloon.interact(player, InteractionHand.MAIN_HAND);
                helper.assertTrue(balloon.pressure() == targetPressure, "Expected overpressure " + targetPressure);
            });
        }

        helper.runAfterDelay(45L, () -> {
            var cat = EntityType.CAT.create(level);
            var liveFish = EntityType.PUFFERFISH.create(level);
            var zombie = new Zombie(level);
            helper.assertTrue(cat != null && liveFish != null, "Failed to spawn burst test entities");
            cat.setPos(balloon.position().add(1.0, 2.0, 0.0));
            liveFish.setPos(balloon.position().add(-1.0, 2.0, 0.0));
            zombie.setPos(balloon.position().add(0.0, 2.5, 1.0));
            level.addFreshEntity(cat);
            level.addFreshEntity(liveFish);
            level.addFreshEntity(zombie);
            float catHealth = cat.getHealth();
            float fishHealth = liveFish.getHealth();

            balloon.interact(player, InteractionHand.MAIN_HAND);
            helper.assertTrue(!balloon.specs().equipped(), "5th pump did not burst the balloon");
            helper.assertTrue(cat.getHealth() == catHealth && liveFish.getHealth() == fishHealth,
                    "Balloon burst harmed a cat or live pufferfish");
            helper.assertTrue(zombie.getHealth() < zombie.getMaxHealth(), "Balloon burst did not damage nearby hostile mob");

            cat.discard();
            liveFish.discard();
            zombie.discard();
            balloon.discard();
            helper.succeed();
        });
    }

    /// Rain pufferfish shelter protects passengers riding under an inflated balloon umbrella.
    @GameTest(template = "chariot_arena", batch = "balloon_weather")
    public static void balloonSheltersRiderDuringPufferfishRain(GameTestHelper helper) {
        var level = helper.getLevel();
        var prev = PufferfishWeather.activeType(level);
        boolean wasRaining = level.isRaining();
        boolean wasThundering = level.isThundering();
        try {
            PufferfishWeather.setWeather(level, PufferfishWeatherType.PUFFERFISH_RAIN, 400);
            var balloon = spawnBalloon(helper, 8.5, 2.0, 12.5);
            balloon.setBalloonFish(new ItemStack(Items.PUFFERFISH));
            var rider = helper.makeMockPlayer(GameType.SURVIVAL);
            level.addFreshEntity(rider);
            rider.startRiding(balloon, true);
            float healthBefore = rider.getHealth();

            var drop = PufferfishWeather.RAIN_PUFFERFISH.get().create(level);
            helper.assertTrue(drop != null, "Failed to create rain pufferfish");
            drop.setPos(rider.getX(), rider.getY() + 0.5, rider.getZ());
            drop.setVolatile(true);
            drop.setFish(new ItemStack(Items.PUFFERFISH));
            level.addFreshEntity(drop);
            drop.resolveImpact(level, false);
            helper.assertTrue(rider.getHealth() == healthBefore, "Inflated balloon did not shield rider from rain pufferfish");

            rider.discard();
            balloon.discard();
        } finally {
            if (prev == PufferfishWeatherType.NONE) PufferfishWeather.clearWeather(level);
            else PufferfishWeather.setWeather(level, prev, 400);
            level.setWeatherParameters(wasRaining ? 0 : 6000, wasRaining ? 6000 : 0, wasRaining, wasThundering);
        }
        helper.succeed();
    }
}
