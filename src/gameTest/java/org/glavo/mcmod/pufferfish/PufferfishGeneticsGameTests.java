// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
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
import org.glavo.mcmod.pufferfish.test.TestPlayers;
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
                .withTrait(PufferfishTrait.LUCKY, 1));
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
        helper.assertTrue(player.hasEffect(MobEffects.LUCK), "Lucky display should grant Luck to nearby player");

        // Switch display to venomous (mutually exclusive with buoyant) and verify enemy-only poison.
        var venomFish = new ItemStack(Items.PUFFERFISH);
        PufferfishGenes.set(venomFish, PufferfishGenes.DEFAULT.withTrait(PufferfishTrait.VENOMOUS, 1));
        entity.setFish(venomFish);
        PufferfishGeneEffects.tickPlacedDisplay(level, pos, venomFish);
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

    /// Five compatible dominant traits coexist, canonicalize regardless of insertion order, and round-trip via CODEC.
    @GameTest(template = "empty")
    public static void fiveCompatibleTraitsCoexistAndStackRegardlessOfOrder(GameTestHelper helper) {
        var forward = PufferfishGenes.DEFAULT
                .withBody(PufferfishBodyGene.COLOSSAL)
                .withTrait(PufferfishTrait.THICK_SKINNED, 2)
                .withTrait(PufferfishTrait.VENOMOUS, 2)
                .withTrait(PufferfishTrait.VOLATILE, 2)
                .withTrait(PufferfishTrait.LUMINOUS, 2)
                .withTrait(PufferfishTrait.LUCKY, 2);
        var reverse = PufferfishGenes.DEFAULT
                .withBody(PufferfishBodyGene.COLOSSAL)
                .withTrait(PufferfishTrait.LUCKY, 2)
                .withTrait(PufferfishTrait.LUMINOUS, 2)
                .withTrait(PufferfishTrait.VOLATILE, 2)
                .withTrait(PufferfishTrait.VENOMOUS, 2)
                .withTrait(PufferfishTrait.THICK_SKINNED, 2);

        helper.assertTrue(forward.traits().size() == 5, "Expected 5 compatible dominant traits");
        var stackA = new ItemStack(Items.PUFFERFISH);
        var stackB = new ItemStack(Items.PUFFERFISH);
        PufferfishGenes.set(stackA, forward);
        PufferfishGenes.set(stackB, reverse);
        helper.assertTrue(ItemStack.isSameItemSameComponents(stackA, stackB),
                "Canonical trait ordering must make reversed insertions stack identically");

        var encoded = PufferfishGenes.CODEC.encodeStart(NbtOps.INSTANCE, forward).getOrThrow();
        var decoded = PufferfishGenes.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow();
        helper.assertTrue(decoded.equals(forward), "Pure traits CODEC round-trip must preserve all 5 traits");
        helper.succeed();
    }

    /// All three biological exclusion groups reject conflicting additions, reject invalid NBT, and permit recessive carriers.
    @GameTest(template = "empty")
    public static void mutualExclusionPairsRejectConflictsAndAllowSwitching(GameTestHelper helper) throws CommandSyntaxException {
        var pairs = List.of(
                new PufferfishTrait[] {PufferfishTrait.THICK_SKINNED, PufferfishTrait.SWIFT},
                new PufferfishTrait[] {PufferfishTrait.VOLATILE, PufferfishTrait.PLUMP},
                new PufferfishTrait[] {PufferfishTrait.BUOYANT, PufferfishTrait.VENOMOUS}
        );
        var player = TestPlayers.serverPlayer(helper);
        var source = player.createCommandSourceStack().withPermission(2);
        var dispatcher = source.getServer().getCommands().getDispatcher();

        for (var pair : pairs) {
            var first = pair[0];
            var second = pair[1];
            helper.assertTrue(first.conflictsWith(second) && first.rival() == second && second.rival() == first,
                    "Pair must report mutual conflict: " + first + " / " + second);

            var base = PufferfishGenes.DEFAULT.withTrait(first, 2);
            helper.assertTrue(base.tryAddTrait(second, 1) == null, "tryAddTrait must reject rival trait");
            helper.assertTrue(base.conflictingTrait(second) == first, "conflictingTrait must identify active rival");

            // Heterozygous carrier holding an opposing trait in the recessive slot is explicitly allowed.
            var heterozygous = base.withRecessive(second, false);
            helper.assertTrue(heterozygous.recessive() == second, "Recessive slot must allow opposing rival trait");

            // withTrait explicitly replaces the rival trait.
            var replaced = base.withTrait(second, 1);
            helper.assertTrue(!replaced.hasTrait(first) && replaced.traitGrade(second) == 1,
                    "withTrait must replace mutually exclusive rival");

            boolean rejectedByCtor = false;
            try {
                new PufferfishGenes(PufferfishBodyGene.NORMAL,
                        List.of(new PufferfishGenes.TraitAllele(first, 2), new PufferfishGenes.TraitAllele(second, 1)),
                        null, false, false);
            } catch (IllegalArgumentException expected) {
                rejectedByCtor = true;
            }
            helper.assertTrue(rejectedByCtor, "Constructor must reject conflicting dominant traits");

            // Pure CODEC strictly rejects invalid NBT carrying conflicting traits.
            var badTag = new CompoundTag();
            var badList = new ListTag();
            var t1 = new CompoundTag();
            t1.putString("trait", first.getSerializedName());
            t1.putInt("grade", 2);
            var t2 = new CompoundTag();
            t2.putString("trait", second.getSerializedName());
            t2.putInt("grade", 1);
            badList.add(t1);
            badList.add(t2);
            badTag.put("traits", badList);
            helper.assertTrue(PufferfishGenes.CODEC.parse(NbtOps.INSTANCE, badTag).error().isPresent(),
                    "CODEC must strictly reject conflicting dominant traits in NBT");

            // Command rejects conflict, then succeeds after explicit removal.
            var held = new ItemStack(Items.PUFFERFISH);
            PufferfishGenes.set(held, base);
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            boolean commandRejected = false;
            try {
                dispatcher.execute("pufferfish gene add @s " + second.getSerializedName() + " 2", source);
            } catch (CommandSyntaxException expected) {
                commandRejected = true;
            }
            helper.assertTrue(commandRejected && PufferfishGenes.hasTrait(player.getMainHandItem(), first)
                    && !PufferfishGenes.hasTrait(player.getMainHandItem(), second),
                    "gene add command must reject conflicting trait without mutating item");

            dispatcher.execute("pufferfish gene remove @s " + first.getSerializedName(), source);
            dispatcher.execute("pufferfish gene add @s " + second.getSerializedName() + " 2", source);
            helper.assertTrue(!PufferfishGenes.hasTrait(player.getMainHandItem(), first)
                    && PufferfishGenes.traitGrade(player.getMainHandItem(), second) == 2,
                    "Removing rival trait must allow adding its counterpart");
        }
        helper.succeed();
    }

    /// Extreme penalty stacks clamp health, speed, damage, durability and vehicle wear at documented safety floors.
    @GameTest(template = "empty")
    public static void extremePenaltyCombinationsRespectSafetyFloors(GameTestHelper helper) {
        var extreme = PufferfishGenes.DEFAULT
                .withBody(PufferfishBodyGene.PYGMY)
                .withTrait(PufferfishTrait.SWIFT, 2)
                .withTrait(PufferfishTrait.LUCKY, 2)
                .withTrait(PufferfishTrait.LUMINOUS, 2)
                .withTrait(PufferfishTrait.VENOMOUS, 2);
        var stack = new ItemStack(Items.PUFFERFISH);
        PufferfishGenes.set(stack, extreme);

        int baseDurability = PufferfishMaterial.NORMAL.fishDurability();
        int minDurability = Math.max(1, (int) Math.round(baseDurability * 0.30));
        helper.assertTrue(PufferfishDurability.maximum(stack) >= minDurability,
                "Durability must stay at or above 30% floor: " + PufferfishDurability.maximum(stack));
        helper.assertTrue(PufferfishGeneEffects.wearDistanceMultiplier(stack) >= 0.35 - 1.0E-6,
                "Vehicle wear multiplier must stay at or above 0.35 floor");

        var headSpeed = new double[] {0.0};
        stack.forEachModifier(EquipmentSlot.HEAD, (attribute, modifier) -> {
            if (modifier.id().equals(PufferfishPlease.id("gene_head_speed"))) headSpeed[0] = modifier.amount();
        });
        var mainDamage = new double[] {0.0};
        var mainSpeed = new double[] {0.0};
        stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (modifier.id().equals(PufferfishPlease.id("gene_main_damage"))) mainDamage[0] = modifier.amount();
            if (modifier.id().equals(PufferfishPlease.id("gene_main_speed"))) mainSpeed[0] = modifier.amount();
        });
        helper.assertTrue(headSpeed[0] >= -0.30 - 1.0E-6, "Head speed multiplier fell below 0.70 floor: " + headSpeed[0]);
        helper.assertTrue(mainDamage[0] >= -0.55 - 1.0E-6, "Main-hand damage multiplier fell below 0.45 floor: " + mainDamage[0]);
        helper.assertTrue(mainSpeed[0] >= -0.50 - 1.0E-6, "Main-hand attack speed multiplier fell below 0.50 floor: " + mainSpeed[0]);

        var fish = EntityType.PUFFERFISH.create(helper.getLevel());
        helper.assertTrue(fish != null, "Failed to create live pufferfish for floor check");
        PufferfishData.set(fish, stack);
        PufferfishHealth.update(fish);
        var healthMod = fish.getAttribute(Attributes.MAX_HEALTH).getModifier(PufferfishPlease.id("gene_health"));
        helper.assertTrue(healthMod != null && healthMod.amount() >= -0.65 - 1.0E-6,
                "Live health multiplier fell below 0.35 floor");
        var speedMod = fish.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(PufferfishPlease.id("gene_speed"));
        helper.assertTrue(speedMod == null || speedMod.amount() >= -0.55 - 1.0E-6,
                "Live speed multiplier fell below 0.45 floor");
        var attackAttr = fish.getAttribute(Attributes.ATTACK_DAMAGE);
        var attackMod = attackAttr == null ? null : attackAttr.getModifier(PufferfishPlease.id("gene_attack"));
        helper.assertTrue(attackMod == null || attackMod.amount() >= -0.60 - 1.0E-6,
                "Live attack multiplier fell below 0.40 floor");
        fish.discard();
        helper.succeed();
    }

    /// Cutting a multi-trait pufferfish carries every edible flavor trait onto sashimi and applies all buffs.
    @GameTest(template = "empty")
    public static void multiFlavorSashimiPreservesAllEdibleTraits(GameTestHelper helper) {
        var fish = new ItemStack(Items.PUFFERFISH);
        PufferfishGenes.set(fish, PufferfishGenes.DEFAULT
                .withTrait(PufferfishTrait.BUOYANT, 1)
                .withTrait(PufferfishTrait.SWIFT, 1)
                .withTrait(PufferfishTrait.PLUMP, 1)
                .withTrait(PufferfishTrait.LUCKY, 1));
        var sashimiRecipe = new FishProcessingRecipe(
                Ingredient.of(Items.PUFFERFISH), Ingredient.of(Items.SHEARS), 1,
                List.of(PufferfishItems.SASHIMI.toStack()), false);
        var sashimi = sashimiRecipe.process(fish, RandomSource.create(7L)).getFirst();
        helper.assertTrue(PufferfishGenes.of(sashimi).traits().size() == 4,
                "Sashimi must preserve all 4 edible traits, got " + PufferfishGenes.of(sashimi).traits().size());

        var consumer = helper.makeMockPlayer(GameType.SURVIVAL);
        NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Finish(consumer, sashimi, 0, sashimi.copy()));
        helper.assertTrue(consumer.hasEffect(MobEffects.SLOW_FALLING)
                && consumer.hasEffect(MobEffects.MOVEMENT_SPEED)
                && consumer.hasEffect(MobEffects.REGENERATION)
                && consumer.hasEffect(MobEffects.LUCK),
                "Multi-flavor sashimi must trigger all 4 flavor effects");
        helper.succeed();
    }
}
