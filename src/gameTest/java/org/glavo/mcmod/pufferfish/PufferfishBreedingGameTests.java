// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.genetics.PufferfishBodyGene;
import org.glavo.mcmod.pufferfish.genetics.PufferfishBreeding;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGenes;
import org.glavo.mcmod.pufferfish.genetics.PufferfishTrait;
import org.jetbrains.annotations.NotNullByDefault;

/// Verifies pond breeding, extreme body selection, homozygous purification, pearl locking and rare-material guardrails.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class PufferfishBreedingGameTests {
    /// Static GameTest entry points only.
    private PufferfishBreedingGameTests() {}

    /// Two fed adults mate into a scaled juvenile while both parents enter breeding cooldown.
    @GameTest(template = "chariot_arena")
    public static void twoFedAdultsMateIntoJuvenileAndEnterCooldown(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(10, 2, 10));
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var a = EntityType.PUFFERFISH.create(level);
        var b = EntityType.PUFFERFISH.create(level);
        helper.assertTrue(a != null && b != null, "Failed to spawn parent pufferfish");
        a.setNoAi(true);
        b.setNoAi(true);
        a.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        b.setPos(pos.getX() + 1.2, pos.getY(), pos.getZ() + 0.5);
        level.addFreshEntity(a);
        level.addFreshEntity(b);

        var seagrass = new ItemStack(Items.SEAGRASS);
        helper.assertTrue(PufferfishBreeding.tryFeedForBreeding(level, a, player, seagrass), "Parent A should enter love mode");
        helper.assertTrue(PufferfishBreeding.tryFeedForBreeding(level, b, player, seagrass), "Parent B should enter love mode");

        var baby = PufferfishBreeding.mate(level, a, b);
        helper.assertTrue(baby != null, "Mating should spawn a juvenile");
        helper.assertTrue(PufferfishBreeding.isJuvenile(baby), "Offspring must start as juvenile");
        float expectedScale = PufferfishSize.liveScale(PufferfishData.stored(baby)) * PufferfishBreeding.JUVENILE_SCALE;
        helper.assertTrue(Math.abs(baby.getScale() - expectedScale) < 0.001F,
                "Juvenile scale mismatch: expected " + expectedScale + ", got " + baby.getScale());
        helper.assertTrue(PufferfishBreeding.state(a).onCooldown() && PufferfishBreeding.state(b).onCooldown(),
                "Parents must enter breeding cooldown after mating");
        a.discard();
        b.discard();
        baby.discard();
        helper.succeed();
    }

    /// Equal-tier selection breaks through to colossal from large pairs and pygmy from small pairs.
    @GameTest(template = "empty")
    public static void bodySelectionBreaksThroughToColossalAndPygmy(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(2, 2, 2));
        var random = RandomSource.create(20261231L);
        var large = PufferfishGenes.DEFAULT.withBody(PufferfishBodyGene.LARGE);
        var small = PufferfishGenes.DEFAULT.withBody(PufferfishBodyGene.SMALL);

        int colossal = 0;
        int pygmy = 0;
        for (int i = 0; i < 400; i++) {
            if (PufferfishBreeding.inheritGenes(large, large, false, random, level, pos).body() == PufferfishBodyGene.COLOSSAL) {
                colossal++;
            }
            if (PufferfishBreeding.inheritGenes(small, small, false, random, level, pos).body() == PufferfishBodyGene.PYGMY) {
                pygmy++;
            }
        }
        helper.assertTrue(colossal > 80 && colossal < 200, "Unexpected colossal breakthrough count: " + colossal);
        helper.assertTrue(pygmy > 80 && pygmy < 200, "Unexpected pygmy breakthrough count: " + pygmy);
        helper.succeed();
    }

    /// Shared dominant or recessive traits purify into grade II alleles during breeding.
    @GameTest(template = "empty")
    public static void homozygousTraitPurifiesToGradeTwo(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(2, 2, 2));
        var random = RandomSource.create(99887766L);
        var parentA = PufferfishGenes.DEFAULT.withTrait(PufferfishTrait.SWIFT, 1);
        var parentB = PufferfishGenes.DEFAULT.withRecessive(PufferfishTrait.SWIFT, false);

        int purified = 0;
        for (int i = 0; i < 200; i++) {
            var child = PufferfishBreeding.inheritGenes(parentA, parentB, true, random, level, pos);
            if (child.traitGrade(PufferfishTrait.SWIFT) == 2) purified++;
        }
        helper.assertTrue(purified > 100, "Expected frequent grade II purification, got " + purified + "/200");
        helper.succeed();
    }

    /// Ancient pearl appraisal reveals hidden recessives, locks lineage, and guarantees one-time primary inheritance.
    @GameTest(template = "chariot_arena")
    public static void ancientPearlRevealsRecessiveAndLocksLineage(GameTestHelper helper) {
        var level = helper.getLevel();
        var tablePos = helper.absolutePos(new BlockPos(10, 2, 10));
        level.setBlockAndUpdate(tablePos, PufferfishBlocks.PROCESSING_TABLE.get().defaultBlockState());
        var table = (FishProcessingTableBlockEntity) level.getBlockEntity(tablePos);
        helper.assertTrue(table != null, "Missing processing table entity");

        var fish = new ItemStack(Items.PUFFERFISH);
        var genes = PufferfishGenes.DEFAULT
                .withBody(PufferfishBodyGene.COLOSSAL)
                .withTrait(PufferfishTrait.LUCKY, 1)
                .withRecessive(PufferfishTrait.PLUMP, false);
        PufferfishGenes.set(fish, genes);
        table.insert(fish);

        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        helper.assertTrue(PufferfishBreeding.inspectWithAncientPearl(level, tablePos, table, player),
                "Ancient pearl should appraise and lock fish");
        var inspected = PufferfishGenes.of(table.item());
        helper.assertTrue(inspected.recessiveRevealed() && inspected.lineageLocked(),
                "Inspection must reveal recessive gene and lock lineage");
        helper.assertTrue(!PufferfishBreeding.inspectWithAncientPearl(level, tablePos, table, player),
                "Already revealed and locked fish should reject extra pearl consumption");

        var lockedParent = EntityType.PUFFERFISH.create(level);
        var otherParent = EntityType.PUFFERFISH.create(level);
        helper.assertTrue(lockedParent != null && otherParent != null, "Failed to spawn breeding parents");
        lockedParent.setPos(tablePos.getX() + 0.5, tablePos.getY(), tablePos.getZ() + 2.0);
        otherParent.setPos(tablePos.getX() + 1.2, tablePos.getY(), tablePos.getZ() + 2.0);
        PufferfishData.set(lockedParent, table.item());
        PufferfishData.set(otherParent, new ItemStack(Items.PUFFERFISH));
        level.addFreshEntity(lockedParent);
        level.addFreshEntity(otherParent);
        PufferfishBreeding.setState(lockedParent, new PufferfishBreeding.State(600, 0, 0, false));
        PufferfishBreeding.setState(otherParent, new PufferfishBreeding.State(600, 0, 0, false));

        var child = PufferfishBreeding.mate(level, lockedParent, otherParent);
        helper.assertTrue(child != null, "Locked mating failed");
        helper.assertTrue(PufferfishGenes.hasTrait(PufferfishData.stored(child), PufferfishTrait.LUCKY),
                "Locked parent primary trait must inherit");
        helper.assertTrue(!PufferfishGenes.of(PufferfishData.stored(lockedParent)).lineageLocked(),
                "Lineage lock must be consumed after mating");
        lockedParent.discard();
        otherParent.discard();
        child.discard();
        helper.succeed();
    }

    /// Rare materials produce ordinary gene-carrying fry outside conduit range, and true rare fry near an active conduit with gourmet food.
    @GameTest(template = "chariot_arena")
    public static void rareMaterialsRequireConduitAndGourmetFood(GameTestHelper helper) {
        var level = helper.getLevel();
        var center = helper.absolutePos(new BlockPos(10, 4, 24));
        var type = PufferfishMobs.VARIANTS.get("netherite_pufferfish").entity().get();
        var p1 = type.create(level);
        var p2 = type.create(level);
        helper.assertTrue(p1 != null && p2 != null, "Failed to spawn netherite parents");
        var g = PufferfishGenes.DEFAULT.withBody(PufferfishBodyGene.LARGE).withTrait(PufferfishTrait.SWIFT, 1);
        var stack1 = PufferfishItems.NETHERITE.toStack();
        var stack2 = PufferfishItems.NETHERITE.toStack();
        PufferfishGenes.set(stack1, g);
        PufferfishGenes.set(stack2, g);
        p1.setFish(stack1);
        p2.setFish(stack2);
        p1.setPos(center.getX() + 0.5, center.getY(), center.getZ() + 0.5);
        p2.setPos(center.getX() + 1.2, center.getY(), center.getZ() + 0.5);
        level.addFreshEntity(p1);
        level.addFreshEntity(p2);

        // Without conduit -> ordinary pufferfish carrying inherited genes.
        PufferfishBreeding.setState(p1, new PufferfishBreeding.State(600, 0, 0, true));
        PufferfishBreeding.setState(p2, new PufferfishBreeding.State(600, 0, 0, true));
        var ordinaryFry = PufferfishBreeding.mate(level, p1, p2);
        helper.assertTrue(ordinaryFry != null && ordinaryFry.getType() == EntityType.PUFFERFISH,
                "Rare breeding without conduit must produce ordinary pufferfish");
        helper.assertTrue(!PufferfishGenes.of(PufferfishData.stored(ordinaryFry)).isDefault(),
                "Ordinary fry from rare parents must keep inherited genes");
        ordinaryFry.discard();

        // Build an active vanilla conduit ring frame around center and tick the conduit.
        for (var water : BlockPos.betweenClosed(center.offset(-1, -1, -1), center.offset(1, 1, 1))) {
            level.setBlock(water, Blocks.WATER.defaultBlockState(), 2);
        }
        for (var offset : BlockPos.betweenClosed(-2, -2, -2, 2, 2, 2)) {
            int x = Math.abs(offset.getX()), y = Math.abs(offset.getY()), z = Math.abs(offset.getZ());
            if (x == 0 && (y == 2 || z == 2) || y == 0 && (x == 2 || z == 2) || z == 0 && (x == 2 || y == 2)) {
                level.setBlock(center.offset(offset), Blocks.PRISMARINE.defaultBlockState(), 2);
            }
        }
        level.setBlockAndUpdate(center, PufferfishBlocks.CONDUIT.get().defaultBlockState());
        var conduit = (PufferfishConduitBlockEntity) level.getBlockEntity(center);
        helper.assertTrue(conduit != null, "Missing conduit block entity");
        // Align to conduit's 40-tick activation check before testing rare breeding.
        helper.runAfterDelay(40 - level.getGameTime() % 40, () -> {
            net.minecraft.world.level.block.entity.ConduitBlockEntity.serverTick(level, center, conduit.getBlockState(), conduit);
            helper.assertTrue(PufferfishConduitSpawning.isInRange(level, center), "Conduit frame should activate range");
            PufferfishBreeding.setState(p1, new PufferfishBreeding.State(600, 0, 0, true));
            PufferfishBreeding.setState(p2, new PufferfishBreeding.State(600, 0, 0, true));
            var rareFry = PufferfishBreeding.mate(level, p1, p2);
            helper.assertTrue(rareFry != null && rareFry.getType() == type,
                    "Rare breeding inside active conduit with gourmet food should produce matching rare fry");
            helper.assertTrue(PufferfishBreeding.state(p1).cooldownTicks() >= 14000,
                    "Rare breeding should apply extended cooldown");
            var relic = PufferfishMobs.VARIANTS.get("void_pufferfish").entity().get();
            var a = java.util.Objects.requireNonNull(relic.create(level));
            var b = java.util.Objects.requireNonNull(relic.create(level));
            var fish = PufferfishItems.VOID.toStack();
            PufferfishGenes.set(fish, g);
            for (var parent : java.util.List.of(a, b)) {
                parent.setFish(fish.copy());
                parent.setPos(center.getCenter());
                PufferfishBreeding.setState(parent, new PufferfishBreeding.State(600, 0, 0, true));
            }
            @org.jetbrains.annotations.Nullable var fry = PufferfishBreeding.mate(level, a, b);
            helper.assertTrue(fry != null && fry.getType() == EntityType.PUFFERFISH && PufferfishBreeding.isJuvenile(fry)
                    && !PufferfishGenes.of(PufferfishData.stored(fry)).isDefault(),
                    "An active conduit must pass on genes without duplicating the egg");
            if (fry != null) fry.discard();
            p1.discard();
            p2.discard();
            rareFry.discard();
            for (var block : BlockPos.betweenClosed(center.offset(-2, -2, -2), center.offset(2, 2, 2))) {
                level.removeBlock(block, false);
            }
            helper.succeed();
        });
    }

    /// Parents carrying five compatible traits produce offspring breaking past the old two-slot cap up to all five traits.
    @GameTest(template = "empty")
    public static void unlimitedTraitsBreakPastTwoSlotLimit(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(2, 2, 2));
        var random = RandomSource.create(20260501L);
        var parentA = PufferfishGenes.DEFAULT
                .withTrait(PufferfishTrait.THICK_SKINNED, 2)
                .withTrait(PufferfishTrait.VENOMOUS, 2)
                .withTrait(PufferfishTrait.VOLATILE, 2)
                .withTrait(PufferfishTrait.LUMINOUS, 2)
                .withTrait(PufferfishTrait.LUCKY, 2);
        var parentB = parentA;

        int threeOrMore = 0;
        int allFive = 0;
        for (int i = 0; i < 120; i++) {
            var child = PufferfishBreeding.inheritGenes(parentA, parentB, true, random, level, pos);
            int count = child.traits().size();
            if (count >= 3) threeOrMore++;
            if (count == 5) allFive++;
        }
        helper.assertTrue(threeOrMore > 100 && allFive > 40,
                "Expected offspring with >=3 and 5 compatible traits, got >=3:" + threeOrMore + " ==5:" + allFive);
        helper.succeed();
    }

    /// Opposing parents never co-express mutually exclusive traits and frequently carry the displaced rival recessively.
    @GameTest(template = "empty")
    public static void conflictingParentsResolvePairAndPassHeterozygousRecessive(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(2, 2, 2));
        var random = RandomSource.create(20260502L);
        var thickParent = PufferfishGenes.DEFAULT.withTrait(PufferfishTrait.THICK_SKINNED, 2);
        var swiftParent = PufferfishGenes.DEFAULT.withTrait(PufferfishTrait.SWIFT, 2);

        int heterozygousCount = 0;
        for (int i = 0; i < 100; i++) {
            var child = PufferfishBreeding.inheritGenes(thickParent, swiftParent, false, random, level, pos);
            boolean hasThick = child.hasTrait(PufferfishTrait.THICK_SKINNED);
            boolean hasSwift = child.hasTrait(PufferfishTrait.SWIFT);
            helper.assertTrue(!(hasThick && hasSwift),
                    "Conflicting traits must never co-express dominantly in offspring");
            if ((hasThick && child.recessive() == PufferfishTrait.SWIFT)
                    || (hasSwift && child.recessive() == PufferfishTrait.THICK_SKINNED)) {
                heterozygousCount++;
            }
        }
        helper.assertTrue(heterozygousCount > 25,
                "Expected frequent heterozygous recessive rival carriers, got " + heterozygousCount + "/100");
        helper.succeed();
    }
}
