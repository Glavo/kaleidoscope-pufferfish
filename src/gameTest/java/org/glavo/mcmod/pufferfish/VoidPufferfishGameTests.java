// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGenes;
import org.glavo.mcmod.pufferfish.genetics.PufferfishTrait;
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
}
