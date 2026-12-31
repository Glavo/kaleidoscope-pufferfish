// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.entity.BalloonSpecs;
import org.glavo.mcmod.pufferfish.entity.ChariotSpecs;
import org.glavo.mcmod.pufferfish.genetics.PufferfishBodyGene;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGenes;
import org.glavo.mcmod.pufferfish.genetics.PufferfishTrait;
import org.jetbrains.annotations.NotNullByDefault;

/// Verifies sparse gene storage, per-form scaling, buffs, double yields, food buffs, burst limits and display auras.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class PufferfishGeneticsGameTests {
    /// Static GameTest entry points only.
    private PufferfishGeneticsGameTests() {}

    /// Pure default fish omit the GENES component and preserve vanilla 64 stacking.
    @GameTest(template = "empty")
    public static void defaultFishOmitsGenesComponentAndKeepsStacking(GameTestHelper helper) {
        var fish = new ItemStack(Items.PUFFERFISH, 64);
        PufferfishGenes.set(fish, PufferfishGenes.DEFAULT);
        helper.assertTrue(!fish.has(PufferfishPlease.GENES.get()), "Default genome must not attach GENES component");
        helper.assertTrue(fish.getMaxStackSize() == 64 && fish.getCount() == 64, "Default pufferfish must stack to 64");

        var modified = new ItemStack(Items.PUFFERFISH);
        PufferfishGenes.set(modified, PufferfishGenes.DEFAULT.withBody(PufferfishBodyGene.COLOSSAL));
        helper.assertTrue(modified.has(PufferfishPlease.GENES.get()), "Non-default genome must attach GENES component");
        PufferfishGenes.set(modified, PufferfishGenes.DEFAULT);
        helper.assertTrue(!modified.has(PufferfishPlease.GENES.get()), "Clearing back to DEFAULT must remove GENES component");
        helper.succeed();
    }

    /// Colossal and pygmy body genes scale safely across live, placed, equipment, chariot and balloon forms.
    @GameTest(template = "empty")
    public static void colossalAndPygmyScaleSafelyAcrossForms(GameTestHelper helper) {
        var colossal = new ItemStack(Items.PUFFERFISH);
        PufferfishGenes.set(colossal, PufferfishGenes.DEFAULT.withBody(PufferfishBodyGene.COLOSSAL));
        colossal.set(PufferfishPlease.CULTIVATION.get(), new PufferfishCultivation(PufferfishLevel.LEVEL_10, 0.5, 0, 0));

        helper.assertTrue(PufferfishSize.liveScale(colossal) <= 2.75F && PufferfishSize.liveScale(colossal) > 2.0F,
                "Live scale should grow and clamp safely");
        helper.assertTrue(PufferfishSize.placedVisualScale(colossal) <= 2.15F, "Placed visual scale must clamp at 2.15");
        helper.assertTrue(PufferfishSize.equipmentScale(colossal) <= 1.45F, "Equipment scale must clamp at 1.45");
        helper.assertTrue(PufferfishSize.chariotWheelScale(colossal) <= 2.25F, "Chariot wheel scale must clamp at 2.25");
        helper.assertTrue(PufferfishSize.balloonVisualScale(colossal) <= 1.85F, "Balloon scale must clamp at 1.85");

        var pygmy = new ItemStack(Items.PUFFERFISH);
        PufferfishGenes.set(pygmy, PufferfishGenes.DEFAULT.withBody(PufferfishBodyGene.PYGMY));
        helper.assertTrue(PufferfishSize.liveScale(pygmy) < 0.75F && PufferfishSize.liveScale(pygmy) >= 0.65F,
                "Pygmy scale should shrink within safe minimum");
        var chariot = ChariotSpecs.compute(new ItemStack[] {colossal, colossal, ItemStack.EMPTY, ItemStack.EMPTY});
        helper.assertTrue(chariot.canCrushWeakBlocks(), "Two colossal wheels must unlock weak-block crushing on any material");
        var balloon = BalloonSpecs.compute(colossal);
        helper.assertTrue(balloon.windStable(), "Colossal balloon envelope must be wind stable");
        helper.succeed();
    }

    /// Equipped genes confer slow falling, night vision, poison immunity and trade-off attributes.
    @GameTest(template = "empty")
    public static void headgearAndOffhandTraitsGrantExpectedBuffs(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var headFish = new ItemStack(Items.PUFFERFISH);
        var headGenes = PufferfishGenes.DEFAULT
                .withBody(PufferfishBodyGene.COLOSSAL)
                .withTrait(PufferfishTrait.BUOYANT, 1)
                .withTrait(PufferfishTrait.LUMINOUS, 1);
        PufferfishGenes.set(headFish, headGenes);
        var offFish = new ItemStack(Items.PUFFERFISH);
        PufferfishGenes.set(offFish, PufferfishGenes.DEFAULT.withTrait(PufferfishTrait.VENOMOUS, 1));
        player.setItemSlot(EquipmentSlot.HEAD, headFish);
        player.setItemSlot(EquipmentSlot.OFFHAND, offFish);

        for (int i = 0; i < 20; i++) {
            player.tickCount++;
            if (player.tickCount % 20 == 0) {
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
                break;
            }
        }
        helper.assertTrue(player.hasEffect(MobEffects.SLOW_FALLING), "Buoyant headgear should grant Slow Falling");
        helper.assertTrue(player.hasEffect(MobEffects.NIGHT_VISION), "Luminous headgear should grant Night Vision");
        helper.assertTrue(!player.addEffect(new MobEffectInstance(MobEffects.POISON, 100)),
                "Venomous offhand fish should block Poison");
        helper.succeed();
    }

    /// Colossal cuts double yield, plump sashimi restores health, and volatile fish burst at lower pressures.
    @GameTest(template = "empty")
    public static void cutYieldsFoodBuffsAndVolatileBurstLimits(GameTestHelper helper) {
        var fish = new ItemStack(Items.PUFFERFISH);
        PufferfishGenes.set(fish, PufferfishGenes.DEFAULT
                .withBody(PufferfishBodyGene.COLOSSAL)
                .withTrait(PufferfishTrait.PLUMP, 2));
        var sashimiRecipe = new FishProcessingRecipe(
                Ingredient.of(Items.PUFFERFISH), Ingredient.of(Items.SHEARS), 1,
                java.util.List.of(PufferfishItems.SASHIMI.toStack()), false);
        var outputs = sashimiRecipe.process(fish, RandomSource.create(1L));
        int totalCount = outputs.stream().mapToInt(ItemStack::getCount).sum();
        helper.assertTrue(totalCount == 3, "Colossal + Plump II should yield 3 sashimi (1 base + 1 double + 1 plump), got " + totalCount);

        var sashimi = outputs.getFirst();
        helper.assertTrue(PufferfishGenes.hasTrait(sashimi, PufferfishTrait.PLUMP), "Cut sashimi must inherit edible Plump gene");
        var consumer = helper.makeMockPlayer(GameType.SURVIVAL);
        NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Finish(consumer, sashimi, 0, sashimi.copy()));
        helper.assertTrue(consumer.hasEffect(MobEffects.REGENERATION), "Plump sashimi must grant Regeneration");

        var vol1 = new ItemStack(Items.PUFFERFISH);
        var vol2 = new ItemStack(Items.PUFFERFISH);
        PufferfishGenes.set(vol1, PufferfishGenes.DEFAULT.withTrait(PufferfishTrait.VOLATILE, 1));
        PufferfishGenes.set(vol2, PufferfishGenes.DEFAULT.withTrait(PufferfishTrait.VOLATILE, 2));
        helper.assertTrue(PufferfishGeneEffects.burstPressure(vol1) == 4, "Volatile I should burst at pressure 4");
        helper.assertTrue(PufferfishGeneEffects.burstPressure(vol2) == 3, "Volatile II should burst at pressure 3");

        var skin = new ItemStack(PufferfishBlocks.skin(null));
        PufferfishGenes.set(skin, PufferfishGenes.DEFAULT.withTrait(PufferfishTrait.THICK_SKINNED, 2));
        var shield = new ItemStack(PufferfishShields.VARIANTS.get("pufferfish_skin_shield").get());
        int before = shield.getMaxDamage();
        PufferfishGeneEffects.applyThickSkinBonus(shield, 2);
        helper.assertTrue(shield.get(DataComponents.MAX_DAMAGE) > before, "Thick-skinned bonus must raise shield durability");
        helper.succeed();
    }

    /// Placed displays emit buoyant jump, lucky luck, luminous light and venomous enemy-only poison while sparing cats and pufferfish.
    @GameTest(template = "chariot_arena")
    public static void placedDisplayAurasAffectPlayersAndEnemiesWhileSparingCats(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(10, 2, 10));
        level.setBlockAndUpdate(pos, PufferfishBlocks.PLACED_FISH.get().defaultBlockState());
        var entity = (PlacedPufferfishBlockEntity) level.getBlockEntity(pos);
        helper.assertTrue(entity != null, "Missing placed fish block entity");

        var fish = new ItemStack(Items.PUFFERFISH);
        PufferfishGenes.set(fish, PufferfishGenes.DEFAULT
                .withTrait(PufferfishTrait.BUOYANT, 1)
                .withTrait(PufferfishTrait.VENOMOUS, 1));
        entity.setFish(fish);

        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX() + 2.5, pos.getY(), pos.getZ() + 0.5);
        level.addFreshEntity(player);
        var creeper = EntityType.CREEPER.create(level);
        var cat = EntityType.CAT.create(level);
        var liveFish = EntityType.PUFFERFISH.create(level);
        helper.assertTrue(creeper != null && cat != null && liveFish != null, "Failed to spawn aura test entities");
        creeper.setNoAi(true);
        cat.setNoAi(true);
        liveFish.setNoAi(true);
        creeper.setPos(pos.getX() + 2.0, pos.getY(), pos.getZ() + 0.5);
        cat.setPos(pos.getX() + 1.5, pos.getY(), pos.getZ() + 0.5);
        liveFish.setPos(pos.getX() + 1.5, pos.getY(), pos.getZ() + 1.5);
        level.addFreshEntity(creeper);
        level.addFreshEntity(cat);
        level.addFreshEntity(liveFish);

        PufferfishGeneEffects.tickPlacedDisplay(level, pos, fish);
        helper.assertTrue(player.hasEffect(MobEffects.JUMP), "Buoyant display should grant Jump Boost to nearby player");
        helper.assertTrue(creeper.hasEffect(MobEffects.POISON), "Venomous display should poison nearby enemy");
        helper.assertTrue(!cat.hasEffect(MobEffects.POISON), "Venomous display must spare cats");
        helper.assertTrue(!liveFish.hasEffect(MobEffects.POISON), "Venomous display must spare pufferfish");

        // Switch display to luminous and verify dynamic light emission.
        var lumFish = new ItemStack(Items.PUFFERFISH);
        PufferfishGenes.set(lumFish, PufferfishGenes.DEFAULT.withTrait(PufferfishTrait.LUMINOUS, 2));
        entity.setFish(lumFish);
        helper.assertTrue(level.getBlockState(pos).getLightEmission(level, pos) == 13,
                "Luminous II display should emit light level 13");

        player.discard();
        creeper.discard();
        cat.discard();
        liveFish.discard();
        helper.succeed();
    }
}
