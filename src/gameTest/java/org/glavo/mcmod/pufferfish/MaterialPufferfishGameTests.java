// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import org.jetbrains.annotations.Unmodifiable;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class MaterialPufferfishGameTests {
    private MaterialPufferfishGameTests() {}

    private static CraftingInput ring(Item material, ItemStack center) {
        var items = new ArrayList<ItemStack>();
        for (int i = 0; i < 9; i++) items.add(i == 4 ? center : new ItemStack(material));
        return CraftingInput.of(3, 3, items);
    }

    @GameTest(template = "empty")
    public static void materialRingsAcceptEveryFishColor(GameTestHelper helper) {
        var materials = List.of(Items.COPPER_INGOT, Items.IRON_INGOT, Items.DIAMOND, Items.OBSIDIAN);
        var results = List.of(PufferfishItems.COPPER, PufferfishItems.IRON, PufferfishItems.DIAMOND, PufferfishItems.STURDY);
        var manager = helper.getLevel().getRecipeManager();
        for (int i = 0; i < materials.size(); i++) {
            for (int color = -1; color < 16; color++) {
                var center = new ItemStack(Items.PUFFERFISH);
                if (color >= 0) PufferfishColors.dye(center, DyeColor.byId(color));
                var input = ring(materials.get(i), center);
                var recipe = manager.getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel()).orElseThrow().value();
                helper.assertTrue(ItemStack.matches(recipe.assemble(input, helper.getLevel().registryAccess()), new ItemStack(results.get(i).get())),
                        "Material ring produced the wrong fish");
                helper.assertTrue(recipe.getRemainingItems(input).stream().allMatch(ItemStack::isEmpty), "Material ring returned an ingredient");
                for (int slot = 0; slot < 9; slot++) {
                    var incomplete = new ArrayList<>(input.items());
                    incomplete.set(slot, ItemStack.EMPTY);
                    helper.assertTrue(!recipe.matches(CraftingInput.of(3, 3, incomplete), helper.getLevel()), "Material ring accepted a missing ingredient");
                }
                var mixed = new ArrayList<>(input.items());
                mixed.set(0, new ItemStack(materials.get((i + 1) % materials.size())));
                helper.assertTrue(!recipe.matches(CraftingInput.of(3, 3, mixed), helper.getLevel()), "Recipe accepted a mixed material ring");
            }
            for (var invalid : List.of(Items.COD, Items.PUFFERFISH_BUCKET, PufferfishItems.GOLDEN.get(), PufferfishItems.NETHERITE.get(), results.get(i).get())) {
                helper.assertTrue(manager.getRecipeFor(RecipeType.CRAFTING, ring(materials.get(i), new ItemStack(invalid)), helper.getLevel()).isEmpty(),
                        "Material ring accepted an invalid center");
            }
        }
        helper.succeed();
    }

    /// Checks actual health loss as the shell closes and as the fish moves between equipment slots.
    @GameTest(template = "empty")
    public static void sturdyShellProtectsAgainstBlastDamage(GameTestHelper helper) {
        var level = helper.getLevel();
        var blast = level.damageSources().explosion(null, null);
        var fish = java.util.Objects.requireNonNull(PufferfishMobs.VARIANTS.get("sturdy_pufferfish").entity().get().create(level));
        float open = healthLost(fish, blast);
        helper.assertTrue(open > 0, "Open shell blocked the blast");
        fish.setPuffState(1);
        helper.assertTrue(Math.abs(healthLost(fish, blast) - open / 2) < 0.001F, "Half-inflated shell did not halve blast damage");
        fish.setPuffState(2);
        helper.assertTrue(healthLost(fish, blast) == 0 && healthLost(fish, level.damageSources().generic()) > 0,
                "Closed shell did not exclusively block blast damage");
        var wearer = helper.makeMockPlayer(GameType.SURVIVAL);
        wearer.setItemSlot(EquipmentSlot.MAINHAND, PufferfishItems.STURDY.toStack());
        float held = healthLost(wearer, blast);
        wearer.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        wearer.setItemSlot(EquipmentSlot.HEAD, PufferfishItems.STURDY.toStack());
        helper.assertTrue(held > 0 && Math.abs(healthLost(wearer, blast) - held * 0.75F) < 0.001F,
                "Wearing a sturdy fish did not reduce blast damage by one quarter");
        var ineligible = java.util.Objects.requireNonNull(net.minecraft.world.entity.EntityType.COW.create(level));
        float bareCow = healthLost(ineligible, blast);
        ineligible.setItemSlot(EquipmentSlot.HEAD, PufferfishItems.STURDY.toStack());
        helper.assertTrue(!PufferfishHeadgear.isWearing(ineligible) && Math.abs(healthLost(ineligible, blast) - bareCow) < 0.001F,
                "Sturdy headgear reduced blast damage for an ineligible entity");
        helper.succeed();
    }

    /// Each sturdy piece reduces blast damage independently of its diamond-tier armor attributes.
    @GameTest(template = "empty")
    public static void sturdySkinArmorReducesOnlyBlastDamage(GameTestHelper helper) {
        var wearer = helper.makeMockPlayer(GameType.SURVIVAL);
        var blast = wearer.damageSources().explosion(null, null);
        var ordinary = wearer.damageSources().generic();
        for (var type : PufferfishArmor.TYPES) {
            wearer.setItemSlot(type.getSlot(), PufferfishArmor.VARIANTS.get("diamond_pufferfish_skin_" + type.getName()).toStack());
        }
        wearer.tick();
        float baseline = healthLost(wearer, blast);
        float normal = healthLost(wearer, ordinary);
        int pieces = 0;
        for (var type : PufferfishArmor.TYPES) {
            wearer.setItemSlot(type.getSlot(), PufferfishArmor.VARIANTS.get("sturdy_pufferfish_skin_" + type.getName()).toStack());
            wearer.tick();
            pieces++;
            helper.assertTrue(baseline > 0 && Math.abs(healthLost(wearer, blast) - baseline * (1 - pieces * 0.1F)) < 0.001F,
                    "Incorrect blast reduction for " + pieces + " sturdy pieces");
            helper.assertTrue(healthLost(wearer, ordinary) == normal, "Sturdy armor changed ordinary damage");
        }
        wearer.setItemSlot(EquipmentSlot.HEAD, PufferfishItems.STURDY.toStack());
        wearer.tick();
        float withFish = healthLost(wearer, blast);
        wearer.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        helper.assertTrue(Math.abs(withFish - healthLost(wearer, blast) * 0.75F) < 0.001F,
                "Fish headgear did not reduce the remaining blast damage");
        helper.succeed();
    }

    /// Sturdy cat armor halves blast damage and sturdy hulls ignore it entirely.
    @GameTest(template = "empty")
    public static void sturdyCatArmorAndBoatsResistBlasts(GameTestHelper helper) {
        var level = helper.getLevel();
        var blast = level.damageSources().explosion(null, null);
        var ordinary = level.damageSources().generic();
        var cat = java.util.Objects.requireNonNull(EntityType.CAT.create(level));
        cat.setBodyArmorItem(PufferfishCatArmor.VARIANTS.get("diamond_pufferfish_skin_cat_armor").toStack());
        cat.tick();
        float baseline = healthLost(cat, blast);
        float normal = healthLost(cat, ordinary);
        cat.setBodyArmorItem(PufferfishCatArmor.VARIANTS.get("sturdy_pufferfish_skin_cat_armor").toStack());
        cat.tick();
        helper.assertTrue(baseline > 0 && Math.abs(healthLost(cat, blast) - baseline / 2) < 0.001F
                && healthLost(cat, ordinary) == normal, "Incorrect sturdy cat armor protection");

        var sturdy = java.util.Objects.requireNonNull(PufferfishBoats.VARIANTS.get("sturdy_pufferfish_skin_boat").entity().get().create(level));
        var diamond = java.util.Objects.requireNonNull(PufferfishBoats.VARIANTS.get("diamond_pufferfish_skin_boat").entity().get().create(level));
        helper.assertTrue(!sturdy.hurt(blast, 8) && !sturdy.isRemoved() && sturdy.getDamage() == 0,
                "Blast damaged a sturdy boat");
        helper.assertTrue(diamond.hurt(blast, 1) && sturdy.hurt(ordinary, 1) && sturdy.getDamage() == diamond.getDamage(),
                "Sturdy hull immunity leaked to other damage or boats");
        helper.succeed();
    }

    /// The sturdy fish and flail share one damage setting independent of diamond.
    @GameTest(template = "empty")
    public static void sturdyWeaponDamageIsIndependent(GameTestHelper helper) {
        var damage = PufferfishCombatConfig.STURDY_DAMAGE;
        double previous = damage.get();
        float diamond = PufferfishCombat.damage(PufferfishItems.DIAMOND.toStack());
        try {
            damage.set(7.5);
            damage.clearCache();
            var flail = PufferfishItems.FLAIL_VARIANTS.stream().filter(item -> item.get().fishItem() == PufferfishItems.STURDY.get())
                    .findFirst().orElseThrow().toStack();
            helper.assertTrue(PufferfishCombat.damage(PufferfishItems.STURDY.toStack()) == 7.5F, "Sturdy fish ignored its damage setting");
            helper.assertTrue(PufferfishCombat.damage(flail) == 7.5F, "Sturdy flail ignored its damage setting");
            helper.assertTrue(PufferfishCombat.damage(PufferfishItems.DIAMOND.toStack()) == diamond, "Sturdy damage affected diamond fish");
        } finally {
            damage.set(previous);
            damage.clearCache();
        }
        helper.succeed();
    }

    /// Applies an isolated hit with the target's actual armor and damage event handlers.
    private static float healthLost(LivingEntity target, DamageSource source) {
        target.setHealth(target.getMaxHealth());
        target.invulnerableTime = 0;
        target.hurt(source, 8);
        return target.getMaxHealth() - target.getHealth();
    }

    /// Checks material fish against their pickaxe damage tier and shared headgear behavior.
    @GameTest(template = "empty")
    public static void materialFishUsePickaxeDamageAndFishHeadgear(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var rawFish = TagKey.create(Registries.ITEM, ResourceLocation.parse("c:foods/raw_pufferfish"));
        @Unmodifiable Map<DeferredItem<Item>, Item> tiers = Map.of(PufferfishItems.COPPER, Items.STONE_PICKAXE, PufferfishItems.IRON, Items.IRON_PICKAXE,
                PufferfishItems.STURDY, Items.DIAMOND_PICKAXE, PufferfishItems.DIAMOND, Items.DIAMOND_PICKAXE);
        for (var tier : tiers.entrySet()) {
            var stack = tier.getKey().toStack();
            helper.assertTrue(player.inventoryMenu.getSlot(5).mayPlace(stack) && !stack.is(rawFish)
                    && !PufferfishItems.hasNetheriteCombat(stack), "Material fish equipment or ingredient classification is incorrect");
            player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(tier.getValue()));
            player.tick();
            double pickaxeDamage = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
            player.setItemSlot(EquipmentSlot.MAINHAND, stack);
            player.tick();
            helper.assertTrue(player.getAttributeValue(Attributes.ATTACK_DAMAGE) == pickaxeDamage && PufferfishCombat.damage(stack) == pickaxeDamage
                    && player.getAttributeValue(Attributes.ATTACK_SPEED) == PufferfishCombatConfig.value(PufferfishCombatConfig.NORMAL_ATTACK_SPEED),
                    "Material fish did not use pickaxe damage and ordinary fish attack speed");
            player.setItemSlot(EquipmentSlot.HEAD, stack);
            player.removeAllEffects();
            PufferfishHeadgear.breathe(new PlayerTickEvent.Post(player));
            helper.assertTrue(PufferfishHeadgear.isWearing(player) && player.getEffect(MobEffects.WATER_BREATHING).getDuration() == 200,
                    "Material fish headgear did not provide the ordinary breathing reserve");
        }
        helper.succeed();
    }

}
