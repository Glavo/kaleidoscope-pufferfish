// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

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
        helper.assertTrue(PufferfishUmbrellas.VARIANTS.size() == 35, "Missing umbrellas");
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

    /// Reads the range modifier applied in the main hand.
    private static double reach(ItemStack stack) {
        var total = new java.util.concurrent.atomic.DoubleAdder();
        stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.equals(Attributes.ENTITY_INTERACTION_RANGE)) total.add(modifier.amount());
        });
        return total.sum();
    }

    /// Temporary use and the persistent lock are independent, even in the off hand.
    @GameTest(template = "empty")
    public static void umbrellaControls(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var stack = PufferfishUmbrellas.VARIANTS.get(PufferfishVariant.NORMAL).toStack();
        player.setItemInHand(InteractionHand.OFF_HAND, stack);
        helper.assertTrue(reach(stack) == 1.25, "Missing spear reach");
        stack.use(helper.getLevel(), player, InteractionHand.OFF_HAND);
        helper.assertTrue(PufferfishUmbrellaItem.isEffectivelyOpen(player, stack)
                && !PufferfishUmbrellaItem.isEffectivelyOpen(player, stack.copy()), "Incorrect temporary use");
        player.releaseUsingItem();
        helper.assertTrue(!PufferfishUmbrellaItem.isEffectivelyOpen(player, stack), "Release did not close umbrella");
        player.setShiftKeyDown(true);
        stack.use(helper.getLevel(), player, InteractionHand.OFF_HAND);
        helper.assertTrue(reach(stack) == 0 && PufferfishUmbrellaState.of(stack).lockedOpen()
                && PufferfishUmbrellaItem.isEffectivelyOpen(player, stack), "Offhand lock failed");
        stack.use(helper.getLevel(), player, InteractionHand.OFF_HAND);
        helper.assertTrue(!stack.has(PufferfishPlease.UMBRELLA_STATE) && reach(stack) == 1.25, "Lock did not clear");
        helper.succeed();
    }
}
