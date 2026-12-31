// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.duel.DuelBellBlock;
import org.glavo.mcmod.pufferfish.duel.DuelBellBlockEntity;
import org.glavo.mcmod.pufferfish.duel.PufferfishDuelMode;
import org.glavo.mcmod.pufferfish.duel.PufferfishDuelRecord;
import org.glavo.mcmod.pufferfish.duel.PufferfishDuelRegistry;
import org.glavo.mcmod.pufferfish.duel.PufferfishDuels;
import org.glavo.mcmod.pufferfish.genetics.PufferfishBreeding;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGenes;
import org.glavo.mcmod.pufferfish.genetics.PufferfishTrait;
import org.glavo.mcmod.pufferfish.shoal.PelagicShoal;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaBehavior;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaState;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellas;
import org.jetbrains.annotations.NotNullByDefault;

/// Regression tests covering audit fixes across duels, balloons, recipes, tags, redstone, umbrellas and cross-system boundaries.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class AuditFixesGameTests {
    /// Static GameTest entry points only.
    private AuditFixesGameTests() {}

    /// Non-lethal duels and sumo clamp entity-less DoT/magic damage, stunned losers block debuffs, and bells roll/reset properly.
    @GameTest(template = "chariot_arena")
    public static void duelDotsStunImmunityAndBellRecovery(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(10, 4, 10));
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                for (int dy = 0; dy < 3; dy++) {
                    level.setBlock(origin.offset(dx, dy, dz), Blocks.WATER.defaultBlockState(), 2);
                }
            }
        }
        var red = PufferfishMobs.VARIANTS.get("diamond_pufferfish").entity().get().create(level);
        var blue = PufferfishMobs.VARIANTS.get("diamond_pufferfish").entity().get().create(level);
        var third = EntityType.PUFFERFISH.create(level);
        helper.assertTrue(red != null && blue != null && third != null, "Failed to create duel test fish");
        try {
            for (var mob : new Mob[] {red, blue, third}) {
                mob.setNoAi(true);
                mob.setPos(origin.getX() + 0.5, origin.getY() + 1.0, origin.getZ() + 0.5);
                level.addFreshEntity(mob);
            }
            blue.setPos(origin.getX() + 2.0, origin.getY() + 1.0, origin.getZ() + 0.5);
            third.setPos(origin.getX() + 3.0, origin.getY() + 1.0, origin.getZ() + 0.5);
            red.baseTick();
            blue.baseTick();

            // Non-lethal Combat clamps entity-less wither DoT at 1 HP and blocks negative effects while stunned.
            helper.assertTrue(PufferfishDuels.startDuel(level, red, blue, PufferfishDuelMode.COMBAT, false, null),
                    "Failed to start non-lethal combat duel");
            for (int t = 0; t < 60; t++) NeoForge.EVENT_BUS.post(new LevelTickEvent.Post(() -> true, level));
            var witherPre = new LivingDamageEvent.Pre(blue, new DamageContainer(level.damageSources().wither(), 99.0F));
            NeoForge.EVENT_BUS.post(witherPre);
            helper.assertTrue(blue.isAlive() && blue.getHealth() == 1.0F && witherPre.getNewDamage() == 0.0F
                    && PufferfishDuels.state(blue).isStunned(), "Entity-less wither DoT bypassed non-lethal clamp");

            var poisonDuringStun = new MobEffectEvent.Applicable(blue, new MobEffectInstance(MobEffects.POISON, 60), null);
            NeoForge.EVENT_BUS.post(poisonDuringStun);
            helper.assertTrue(poisonDuringStun.getResult() == MobEffectEvent.Applicable.Result.DO_NOT_APPLY,
                    "Stunned loser accepted negative poison effect");
            PufferfishDuels.stopDuel(level, red, true);

            // Sumo clamps entity-less magic damage to 15% and respects the half-health floor.
            blue.setHealth(blue.getMaxHealth());
            helper.assertTrue(PufferfishDuels.startDuel(level, red, blue, PufferfishDuelMode.SUMO, false, null),
                    "Failed to start sumo duel");
            for (int t = 0; t < 60; t++) NeoForge.EVENT_BUS.post(new LevelTickEvent.Post(() -> true, level));
            var magicPre = new LivingDamageEvent.Pre(blue, new DamageContainer(level.damageSources().magic(), 1000.0F));
            NeoForge.EVENT_BUS.post(magicPre);
            helper.assertTrue(blue.getHealth() - magicPre.getNewDamage() >= blue.getMaxHealth() * 0.5F - 0.01F,
                    "Entity-less magic DoT bypassed sumo health floor");
            PufferfishDuels.stopDuel(level, red, true);

            // Bell rolls full slots and clears stale phase back to 0 when no match or celebration is active.
            var bellPos = origin.offset(0, 2, 0);
            var bellState = PufferfishDuelRegistry.DUEL_BELL.get().defaultBlockState().setValue(DuelBellBlock.PHASE, 2);
            level.setBlockAndUpdate(bellPos, bellState);
            var bell = (DuelBellBlockEntity) level.getBlockEntity(bellPos);
            var player = helper.makeMockPlayer(GameType.SURVIVAL);
            helper.assertTrue(bell != null, "Missing duel bell entity");
            bell.registerFromFlag(red.getUUID(), player);
            bell.registerFromFlag(blue.getUUID(), player);
            bell.registerFromFlag(third.getUUID(), player);
            var saved = bell.saveWithoutMetadata(level.registryAccess());
            helper.assertTrue(blue.getUUID().equals(saved.getUUID("RegisteredRed"))
                    && third.getUUID().equals(saved.getUUID("RegisteredBlue")),
                    "Full duel bell did not roll slots forward");
            red.discard();
            bell.registerFromFlag(third.getUUID(), player);
            DuelBellBlockEntity.serverTick(level, bellPos, level.getBlockState(bellPos), bell);
            helper.assertTrue(level.getBlockState(bellPos).getValue(DuelBellBlock.PHASE) == 0,
                    "Idle duel bell did not reset stale comparator phase to 0");
        } finally {
            red.discard();
            blue.discard();
            third.discard();
        }
        helper.succeed();
    }

    /// Balloon bursts apply poison, pump respects gene repair multipliers, and thermal sync tracks Nether lava.
    @GameTest(template = "chariot_arena")
    public static void balloonBurstPoisonPumpMultipliersAndThermalSync(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(8, 2, 12));
        var player = helper.makeMockPlayer(GameType.SURVIVAL);

        // Volatile repairs 2x while thick-skinned II repairs 0.70x.
        var normalBalloon = PufferfishBalloons.ENTITY.get().create(level);
        var volatileBalloon = PufferfishBalloons.ENTITY.get().create(level);
        var thickBalloon = PufferfishBalloons.ENTITY.get().create(level);
        helper.assertTrue(normalBalloon != null && volatileBalloon != null && thickBalloon != null, "Failed to create balloons");
        var normalFish = new ItemStack(Items.PUFFERFISH);
        var volatileFish = new ItemStack(Items.PUFFERFISH);
        PufferfishGenes.set(volatileFish, PufferfishGenes.DEFAULT.withTrait(PufferfishTrait.VOLATILE, 1));
        var thickFish = new ItemStack(Items.PUFFERFISH);
        PufferfishGenes.set(thickFish, PufferfishGenes.DEFAULT.withTrait(PufferfishTrait.THICK_SKINNED, 2));
        for (var stack : List.of(normalFish, volatileFish, thickFish)) {
            PufferfishDurability.activate(stack);
            stack.setDamageValue(stack.getMaxDamage() / 2);
        }
        int normalBefore = normalFish.getDamageValue();
        int volatileBefore = volatileFish.getDamageValue();
        int thickBefore = thickFish.getDamageValue();
        normalBalloon.setBalloonFish(normalFish);
        volatileBalloon.setBalloonFish(volatileFish);
        thickBalloon.setBalloonFish(thickFish);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(PufferfishItems.PUMP.get()));
        normalBalloon.interact(player, InteractionHand.MAIN_HAND);
        volatileBalloon.interact(player, InteractionHand.MAIN_HAND);
        thickBalloon.interact(player, InteractionHand.MAIN_HAND);
        int normalRepaired = normalBefore - normalBalloon.balloonFish().getDamageValue();
        int volatileRepaired = volatileBefore - volatileBalloon.balloonFish().getDamageValue();
        int thickRepaired = thickBefore - thickBalloon.balloonFish().getDamageValue();
        int normalExpected = (normalFish.getMaxDamage() + 9) / 10;
        int volatileExpected = ((volatileFish.getMaxDamage() + 9) / 10) * 2;
        int thickExpected = Math.max(1, (int) Math.round(((thickFish.getMaxDamage() + 9) / 10) * 0.70));
        helper.assertTrue(normalRepaired == normalExpected
                && volatileRepaired == volatileExpected
                && thickRepaired == thickExpected,
                "Pump repair ignored gene multipliers: normal=" + normalRepaired + " volatile=" + volatileRepaired + " thick=" + thickRepaired);

        // Bursting caches poison before clearing the envelope (use a non-undead target since zombies are poison-immune).
        var victim = EntityType.VILLAGER.create(level);
        helper.assertTrue(victim != null, "Failed to create burst victim");
        normalBalloon.setPos(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);
        victim.setPos(origin.getX() + 0.5, origin.getY() + 2.0, origin.getZ() + 1.0);
        level.addFreshEntity(normalBalloon);
        level.addFreshEntity(victim);
        normalBalloon.setBalloonFish(new ItemStack(Items.PUFFERFISH));
        normalBalloon.burstBalloon(level, player);
        helper.assertTrue(victim.hasEffect(MobEffects.POISON) || victim.hasEffect(PufferfishEffects.LETHAL_TOXIN),
                "Balloon burst lost poison effect");
        victim.discard();
        normalBalloon.discard();
        volatileBalloon.discard();
        thickBalloon.discard();

        // OVER_THERMAL_HEAT updates on the 20-tick check and clears after leaving Overworld lava.
        var lavaPos = origin.below(2);
        var prevLava = level.getBlockState(lavaPos);
        var thermalBalloon = PufferfishBalloons.ENTITY.get().create(level);
        helper.assertTrue(thermalBalloon != null, "Failed to create thermal balloon");
        try {
            level.setBlock(lavaPos, Blocks.LAVA.defaultBlockState(), Block.UPDATE_CLIENTS);
            thermalBalloon.setBalloonFish(PufferfishItems.NETHERITE.toStack());
            thermalBalloon.setPos(lavaPos.getX() + 0.5, lavaPos.getY() + 3.0, lavaPos.getZ() + 0.5);
            thermalBalloon.tickCount = 20;
            thermalBalloon.tick();
            helper.assertTrue(thermalBalloon.isOverThermalHeat(), "OVER_THERMAL_HEAT did not turn true over lava");
            level.setBlock(lavaPos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            thermalBalloon.tickCount = 40;
            thermalBalloon.tick();
            helper.assertTrue(!thermalBalloon.isOverThermalHeat(), "OVER_THERMAL_HEAT did not clear after leaving lava");
        } finally {
            thermalBalloon.discard();
            level.setBlock(lavaPos, prevLava, Block.UPDATE_CLIENTS);
        }
        helper.succeed();
    }

    /// Sculk crafting, armor assembly thick-skin bonuses, and order-independent repair merges preserve all fish data.
    @GameTest(template = "empty")
    public static void sculkRecipeArmorAssemblyAndRepairMerge(GameTestHelper helper) {
        var level = helper.getLevel();
        var registries = level.registryAccess();

        // Sculk recipe preserves components and rejects higher-tier material fish.
        var base = new ItemStack(Items.PUFFERFISH);
        var genes = PufferfishGenes.DEFAULT.withTrait(PufferfishTrait.SWIFT, 2);
        PufferfishGenes.set(base, genes);
        var cult = new PufferfishCultivation(PufferfishLevel.LEVEL_3, 0.4, 0, 0);
        base.set(PufferfishPlease.CULTIVATION.get(), cult);
        var rec = new PufferfishDuelRecord(3, 1, 2, 2);
        PufferfishDuelRecord.set(base, rec);
        var density = registries.registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.DENSITY);
        EnchantmentHelper.updateEnchantments(base, entries -> entries.set(density, 2));
        PufferfishDurability.activate(base);
        base.setDamageValue(base.getMaxDamage() / 2);

        var sculkInput = CraftingInput.of(3, 3, List.of(
                new ItemStack(Items.SCULK), new ItemStack(Items.ECHO_SHARD), new ItemStack(Items.SCULK),
                new ItemStack(Items.ECHO_SHARD), base, new ItemStack(Items.ECHO_SHARD),
                new ItemStack(Items.SCULK), new ItemStack(Items.ECHO_SHARD), new ItemStack(Items.SCULK)));
        var sculkRecipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, sculkInput, level).orElseThrow().value();
        var sculkOut = sculkRecipe.assemble(sculkInput, registries);
        helper.assertTrue(sculkOut.is(PufferfishItems.SCULK.get())
                && genes.equals(PufferfishGenes.of(sculkOut))
                && cult.equals(sculkOut.get(PufferfishPlease.CULTIVATION.get()))
                && rec.equals(PufferfishDuelRecord.of(sculkOut))
                && sculkOut.getEnchantmentLevel(density) == 2
                && sculkOut.getDamageValue() > 0, "Sculk recipe lost fish components or durability ratio");

        var voidInput = CraftingInput.of(3, 3, List.of(
                new ItemStack(Items.SCULK), new ItemStack(Items.ECHO_SHARD), new ItemStack(Items.SCULK),
                new ItemStack(Items.ECHO_SHARD), PufferfishItems.VOID.toStack(), new ItemStack(Items.ECHO_SHARD),
                new ItemStack(Items.SCULK), new ItemStack(Items.ECHO_SHARD), new ItemStack(Items.SCULK)));
        helper.assertTrue(level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, voidInput, level).isEmpty(),
                "Sculk recipe must refuse overwriting a void pufferfish");

        // PufferfishArmorRecipe applies thick-skinned II durability bonus directly during assemble().
        var normalSkin = PufferfishBlocks.skin(null);
        var thickSkin = new ItemStack(normalSkin);
        PufferfishGenes.set(thickSkin, PufferfishGenes.DEFAULT.withTrait(PufferfishTrait.THICK_SKINNED, 2));
        var armorInput = CraftingInput.of(3, 2, List.of(
                thickSkin, new ItemStack(normalSkin), new ItemStack(normalSkin),
                new ItemStack(normalSkin), ItemStack.EMPTY, new ItemStack(normalSkin)));
        var armorRecipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, armorInput, level).orElseThrow().value();
        var helmet = armorRecipe.assemble(armorInput, registries);
        int baseHelmetMax = PufferfishArmor.VARIANTS.get("pufferfish_skin_helmet").toStack().getMaxDamage();
        helper.assertTrue(armorRecipe instanceof PufferfishArmorRecipe
                && helmet.getMaxDamage() == Math.max(baseHelmetMax + 1, (int) Math.round(baseHelmetMax * 1.30)),
                "Armor recipe did not apply thick-skinned bonus during assembly");

        // RepairItemRecipe preserves dye, single-fish genes and duel records independent of slot order, and rejects conflicts.
        var dyed = PufferfishColors.dye(new ItemStack(Items.PUFFERFISH), DyeColor.CYAN);
        PufferfishGenes.set(dyed, genes);
        PufferfishDuelRecord.set(dyed, rec);
        PufferfishDurability.activate(dyed);
        dyed.setDamageValue(dyed.getMaxDamage() / 2);

        var plain = new ItemStack(Items.PUFFERFISH);
        PufferfishDurability.activate(plain);
        plain.setDamageValue(plain.getMaxDamage() / 2);

        for (var input : List.of(
                CraftingInput.of(2, 1, List.of(dyed, plain)),
                CraftingInput.of(2, 1, List.of(plain, dyed)))) {
            var repairRecipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow().value();
            var repaired = repairRecipe.assemble(input, registries);
            helper.assertTrue(PufferfishColors.get(repaired) == DyeColor.CYAN
                    && genes.equals(PufferfishGenes.of(repaired))
                    && rec.equals(PufferfishDuelRecord.of(repaired))
                    && repaired.getMaxDamage() == PufferfishDurability.maximum(repaired),
                    "Repair merge lost dye, genes, duel record or max damage");
        }

        var conflictGene = new ItemStack(Items.PUFFERFISH);
        PufferfishGenes.set(conflictGene, PufferfishGenes.DEFAULT.withTrait(PufferfishTrait.PLUMP, 1));
        PufferfishDurability.activate(conflictGene);
        conflictGene.setDamageValue(10);
        helper.assertTrue(level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING,
                CraftingInput.of(2, 1, List.of(dyed, conflictGene)), level).isEmpty(),
                "Repair recipe must reject conflicting non-default genes");

        var conflictRec = new ItemStack(Items.PUFFERFISH);
        PufferfishDuelRecord.set(conflictRec, new PufferfishDuelRecord(1, 0, 1, 1));
        PufferfishDurability.activate(conflictRec);
        conflictRec.setDamageValue(10);
        helper.assertTrue(level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING,
                CraftingInput.of(2, 1, List.of(dyed, conflictRec)), level).isEmpty(),
                "Repair recipe must reject merging two duel records");
        helper.succeed();
    }

    /// Starlight Pelagia boosts celestial traits, void thrust pierces past struck targets, and redstone rails/lamps behave safely.
    @GameTest(template = "chariot_arena", timeoutTicks = 80)
    public static void starlightBiomeVoidPierceAndRedstoneSafety(GameTestHelper helper) {
        var level = helper.getLevel();
        var shoal = level.getServer().getLevel(PelagicShoal.LEVEL);
        helper.assertTrue(shoal != null, "Missing Pelagic Shoal dimension");
        var targetKey = ResourceKey.create(Registries.BIOME, PufferfishPlease.id("starlight_pelagia"));
        var found = shoal.findClosestBiome3d(holder -> holder.is(targetKey), new BlockPos(0, 224, 0), 2048, 16, 16);
        helper.assertTrue(found != null, "Failed to locate starlight_pelagia biome");
        var random = RandomSource.create(123456L);
        int celestial = 0;
        int swiftOrPlump = 0;
        for (int i = 0; i < 600; i++) {
            var rolled = PufferfishBreeding.rollNaturalGenes(shoal, found.getFirst(), random);
            if (rolled.hasTrait(PufferfishTrait.BUOYANT) || rolled.hasTrait(PufferfishTrait.LUMINOUS)
                    || rolled.hasTrait(PufferfishTrait.LUCKY)) celestial++;
            if (rolled.hasTrait(PufferfishTrait.SWIFT) || rolled.hasTrait(PufferfishTrait.PLUMP)) swiftOrPlump++;
        }
        helper.assertTrue(celestial > swiftOrPlump * 2,
                "starlight_pelagia did not boost celestial traits: celestial=" + celestial + " other=" + swiftOrPlump);

        // Void thrust pierces past struck to hit the second hostile mob behind it.
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        for (int z = 5; z <= 11; z++) helper.setBlock(new BlockPos(5, 2, z), Blocks.STONE);
        var start = net.minecraft.world.phys.Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(5, 3, 5)));
        player.setPos(start);
        player.setNoGravity(true);
        player.setYRot(0);
        var struck = helper.spawn(EntityType.ZOMBIE, new BlockPos(5, 3, 7));
        var behind = helper.spawn(EntityType.ZOMBIE, new BlockPos(5, 3, 9));
        struck.setNoAi(true);
        behind.setNoAi(true);
        float struckBefore = struck.getHealth();
        float behindBefore = behind.getHealth();
        VoidPufferfishBehavior.thrust(level, player, struck);
        helper.assertTrue(struck.getHealth() == struckBefore && behind.getHealth() < behindBefore,
                "Void thrust failed to pierce past struck target to second enemy");
        struck.discard();
        behind.discard();

        // Redstone rail charging preserves externally powered rails and lights lamps with real block light.
        // Place solid lamps before rails on top, and isolate the unlit pair from the external redstone blocks.
        var lampPowerPos = helper.absolutePos(new BlockPos(10, 1, 13));
        var railPowerPos = helper.absolutePos(new BlockPos(10, 2, 13));
        var lampPos = helper.absolutePos(new BlockPos(10, 1, 14));
        var railPos = helper.absolutePos(new BlockPos(10, 2, 14));
        var unlitLampPos = helper.absolutePos(new BlockPos(14, 1, 14));
        var unlitRailPos = helper.absolutePos(new BlockPos(14, 2, 14));
        level.setBlockAndUpdate(lampPowerPos, Blocks.REDSTONE_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(railPowerPos, Blocks.REDSTONE_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(lampPos, Blocks.REDSTONE_LAMP.defaultBlockState().setValue(RedstoneLampBlock.LIT, true));
        level.setBlockAndUpdate(railPos, Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.POWERED, true));
        level.setBlockAndUpdate(unlitLampPos, Blocks.REDSTONE_LAMP.defaultBlockState());
        level.setBlockAndUpdate(unlitRailPos, Blocks.POWERED_RAIL.defaultBlockState());
        RedstonePufferfishBehavior.energizeTrack(level, railPos);
        RedstonePufferfishBehavior.energizeTrack(level, unlitRailPos);
        helper.assertTrue(level.getBlockState(unlitLampPos).getValue(RedstoneLampBlock.LIT),
                "Unlit redstone lamp was not lit");

        // Let the threaded light engine process the checkBlock update before asserting brightness, then verify expiration.
        helper.runAfterDelay(4L, () -> {
            helper.assertTrue(level.getBrightness(LightLayer.BLOCK, unlitLampPos.above()) > 0,
                    "Lit redstone lamp did not emit real block light");
        });
        helper.runAfterDelay(30L, () -> {
            helper.assertTrue(level.getBlockState(railPos).getValue(PoweredRailBlock.POWERED)
                    && level.getBlockState(lampPos).getValue(RedstoneLampBlock.LIT),
                    "Track pulse expiration turned off externally powered rail or lamp");
            helper.assertTrue(!level.getBlockState(unlitRailPos).getValue(PoweredRailBlock.POWERED)
                    && !level.getBlockState(unlitLampPos).getValue(RedstoneLampBlock.LIT),
                    "Temporary track pulse did not expire");
            helper.succeed();
        });
    }

    /// Umbrella AoE spares armor thorns cascades, breeding returns bowls, amethyst/fence spare allies, and metadata/tags hold.
    @GameTest(template = "chariot_arena")
    public static void umbrellaDecouplingBowlsAlliesTagsPumpAndLamps(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(8, 3, 8));
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(Vec3.atBottomCenterOf(origin));
        player.setYRot(0);
        player.setXRot(0);

        // Radiant armor + normal umbrella gust & slam must NOT fire armor thorns Wither/Glowing.
        player.setItemSlot(EquipmentSlot.CHEST, PufferfishArmor.VARIANTS.get("radiant_pufferfish_skin_chestplate").toStack());
        var umbrella = PufferfishUmbrellas.VARIANTS.get(PufferfishVariant.NORMAL).toStack();
        player.setItemInHand(InteractionHand.OFF_HAND, umbrella);
        var zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(8, 3, 10));
        umbrella.use(level, player, InteractionHand.OFF_HAND);
        player.releaseUsingItem();
        helper.assertTrue(zombie.getHealth() < zombie.getMaxHealth() && !zombie.hasEffect(MobEffects.WITHER),
                "Umbrella gust triggered radiant armor thorns cascade");
        zombie.setHealth(zombie.getMaxHealth());
        var heavy = PufferfishUmbrellas.VARIANTS.get(PufferfishVariant.HEAVY).toStack();
        new PufferfishUmbrellaState(true, 0).store(heavy);
        player.setItemInHand(InteractionHand.OFF_HAND, heavy);
        PufferfishUmbrellaBehavior.fall(new LivingFallEvent(player, 9.0F, 1.0F));
        helper.assertTrue(zombie.getHealth() < zombie.getMaxHealth() && !zombie.hasEffect(MobEffects.WITHER),
                "Heavy umbrella slam triggered radiant armor thorns cascade");
        zombie.discard();
        player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);

        // Breeding food with usingConvertsTo(BOWL) returns an empty bowl.
        var fish = EntityType.PUFFERFISH.create(level);
        helper.assertTrue(fish != null, "Failed to create breeding fish");
        fish.setPos(origin.getX() + 1.0, origin.getY(), origin.getZ() + 0.5);
        level.addFreshEntity(fish);
        var bowlFood = new ItemStack(Items.SEAGRASS);
        bowlFood.set(DataComponents.FOOD, new FoodProperties.Builder().nutrition(2).usingConvertsTo(Items.BOWL).build());
        player.setItemInHand(InteractionHand.MAIN_HAND, bowlFood);
        var feedEvent = NeoForge.EVENT_BUS.post(new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, fish));
        helper.assertTrue(feedEvent.isCanceled() && PufferfishBreeding.isInLove(fish)
                && player.getMainHandItem().is(Items.BOWL), "Breeding feeding swallowed food bowl");
        fish.discard();

        // Leash fence knot and amethyst relay spare players and tamed wolves.
        var fencePos = origin.offset(2, 0, 0);
        level.setBlockAndUpdate(fencePos, Blocks.OAK_FENCE.defaultBlockState());
        var knot = LeashFenceKnotEntity.getOrCreateKnot(level, fencePos);
        var wolf = EntityType.WOLF.create(level);
        helper.assertTrue(wolf != null, "Failed to spawn tamed wolf");
        wolf.tame(player);
        wolf.setPos(fencePos.getX() + 0.5, fencePos.getY(), fencePos.getZ() + 0.5);
        level.addFreshEntity(wolf);
        float playerHp = player.getHealth();
        float wolfHp = wolf.getHealth();
        AmethystResonance.trigger(level, fencePos, knot);
        helper.assertTrue(player.getHealth() == playerHp && wolf.getHealth() == wolfHp,
                "Amethyst pulse from fence knot harmed player or tamed pet");
        wolf.discard();
        knot.discard();

        // Tags cover all 36 umbrellas and the pump block.
        var durabilityTag = ItemTags.DURABILITY_ENCHANTABLE;
        var vanishingTag = ItemTags.VANISHING_ENCHANTABLE;
        for (var entry : PufferfishUmbrellas.VARIANTS.values()) {
            var stack = entry.toStack();
            helper.assertTrue(stack.is(durabilityTag) && stack.is(vanishingTag),
                    "Umbrella missing enchantable tag: " + BuiltInRegistries.ITEM.getKey(entry.get()));
        }
        helper.assertTrue(PufferfishBlocks.PUMP.get().defaultBlockState().is(BlockTags.MINEABLE_WITH_PICKAXE),
                "pufferfish_pump missing mineable/pickaxe tag");

        // Pump persists ReachedHighPressure and clamps pressure to burstPressure(fish) - 1.
        var pumpPos = origin.offset(-2, 0, 0);
        level.setBlockAndUpdate(pumpPos, PufferfishBlocks.PUMP.get().defaultBlockState());
        var pump = (PufferfishPumpBlockEntity) level.getBlockEntity(pumpPos);
        helper.assertTrue(pump != null, "Missing pump block entity");
        var volatileFish = new ItemStack(Items.PUFFERFISH);
        PufferfishGenes.set(volatileFish, PufferfishGenes.DEFAULT.withTrait(PufferfishTrait.VOLATILE, 2));
        var pumpTag = new CompoundTag();
        pumpTag.put("Fish", volatileFish.save(level.registryAccess()));
        pumpTag.putInt("Pressure", 4);
        pumpTag.putInt("ReleaseTicks", 20);
        pumpTag.putBoolean("ReachedHighPressure", true);
        pump.loadWithComponents(pumpTag, level.registryAccess());
        helper.assertTrue(pump.pressure() == 2, "Pump load did not clamp volatile II fish pressure to 2");
        var resaved = pump.saveWithoutMetadata(level.registryAccess());
        helper.assertTrue(resaved.getBoolean("ReachedHighPressure"), "Pump did not persist ReachedHighPressure");

        // Only redstone pufferfish lamp and PLACED_FISH act as redstone signal sources.
        helper.assertTrue(PufferfishBlocks.PLACED_FISH.get().defaultBlockState().isSignalSource(),
                "PLACED_FISH must stay a signal source");
        for (var entry : PufferfishLamps.VARIANTS.entrySet()) {
            boolean expected = entry.getKey().equals("redstone_pufferfish_lamp");
            helper.assertTrue(entry.getValue().block().get().defaultBlockState().isSignalSource() == expected,
                    "Unexpected isSignalSource for lamp " + entry.getKey());
        }

        // Anvil rejects max-level identical book without charging XP.
        var maxed = PufferfishItems.IRON.toStack();
        var unbreaking = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.UNBREAKING);
        EnchantmentHelper.updateEnchantments(maxed, entries -> entries.set(unbreaking, 3));
        var book = new ItemStack(Items.ENCHANTED_BOOK);
        EnchantmentHelper.updateEnchantments(book, entries -> entries.set(unbreaking, 3));
        var anvil = new AnvilUpdateEvent(maxed, book, "", 0, player);
        NeoForge.EVENT_BUS.post(anvil);
        helper.assertTrue(anvil.isCanceled() && anvil.getOutput().isEmpty(),
                "Anvil accepted a max-level identical enchantment book");
        helper.succeed();
    }
}
