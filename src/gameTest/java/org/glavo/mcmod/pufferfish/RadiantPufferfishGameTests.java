// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Objects;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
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
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellas;
import org.jetbrains.annotations.Nullable;

/// Verifies radiant upgrades, retained components and temporary sources of infinite night vision.
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class RadiantPufferfishGameTests {
    /// Static GameTest entry points only.
    private RadiantPufferfishGameTests() {}

    /// Verifies template-gated smithing, preserved components, ingredient consumption, and recipe synchronization.
    @GameTest(template = "empty")
    public static void netherStarUpgradesOneNetheriteFish(GameTestHelper helper) {
        var level = helper.getLevel();
        var base = new ItemStack(PufferfishItems.NETHERITE.get());
        base.set(DataComponents.CUSTOM_NAME, Component.literal("Starlight"));
        var density = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.DENSITY);
        EnchantmentHelper.updateEnchantments(base, entries -> entries.set(density, 5));
        PufferfishDurability.activate(base);
        var input = new SmithingRecipeInput(PufferfishItems.UPGRADE_TEMPLATE.toStack(2), base, new ItemStack(Items.NETHER_STAR, 2));
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.SMITHING, input, level).orElseThrow().value();
        var output = recipe.assemble(input, level.registryAccess());
        helper.assertTrue(output.is(PufferfishItems.RADIANT.get()) && output.getCount() == 1
                && output.getHoverName().getString().equals("Starlight") && output.getEnchantmentLevel(density) == 5
                && base.getCount() == 1 && !output.isStackable() && output.has(DataComponents.FIRE_RESISTANT), "Upgrade lost identity, components, or input counts");
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        try {
            var codec = PufferfishPlease.RADIANT_UPGRADE.get().streamCodec();
            codec.encode(buffer, (PufferfishUpgradeRecipe) recipe);
            var synced = codec.decode(buffer);
            helper.assertTrue(!synced.isIncomplete() && synced.matches(input, level)
                    && ItemStack.matches(output, synced.assemble(input, level.registryAccess())), "Upgrade recipe failed network synchronization");
        } finally {
            buffer.release();
        }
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
                && menu.getSlot(2).getItem().getCount() == 1, "Upgrade did not consume exactly one template, one fish and one star");
        for (var invalid : List.of(
                new SmithingRecipeInput(ItemStack.EMPTY, base, input.addition()),
                new SmithingRecipeInput(new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE), base, input.addition()),
                new SmithingRecipeInput(input.template(), new ItemStack(Items.PUFFERFISH), input.addition()),
                new SmithingRecipeInput(input.template(), output, input.addition()),
                new SmithingRecipeInput(input.template(), base, new ItemStack(Items.BREEZE_ROD)))) {
            helper.assertTrue(!recipe.matches(invalid, level) && recipe.assemble(invalid, level.registryAccess()).isEmpty(),
                    "Upgrade accepted invalid or already-upgraded ingredients");
        }
        helper.assertTrue(PufferfishItems.canThrow(output) && PufferfishItems.hasNetheriteCombat(output)
                && !PufferfishItems.isHeavy(output) && output.hasFoil(), "Radiant fish lost its combat or visual properties");
        player.setItemSlot(EquipmentSlot.HEAD, output);
        player.tick();
        helper.assertTrue(player.getAttributeValue(Attributes.ARMOR) == 3
                && player.getAttributeValue(Attributes.ARMOR_TOUGHNESS) == 3, "Radiant headgear lost netherite protection");
        helper.assertTrue(PufferfishCombat.damage(output) == 11, "Radiant fish should deal eight base damage plus three from Density V");
        helper.succeed();
    }

    /// Night vision has an infinite HUD timer and no residual duration after the last source disappears.
    @GameTest(template = "empty")
    public static void nightVisionLastsWhileWornAndPreservesPotions(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setNoGravity(true);
        player.setPos(helper.absolutePos(new net.minecraft.core.BlockPos(2, 2, 2)).getCenter());
        var effect = MobEffects.NIGHT_VISION;
        player.setItemSlot(EquipmentSlot.HEAD, PufferfishItems.RADIANT.toStack());
        player.tick();
        var grant = Objects.requireNonNull(player.getEffect(effect));
        helper.assertTrue(grant.isInfiniteDuration() && grant.showIcon() && !grant.isVisible(), "Missing infinite night vision");
        helper.assertTrue(MobEffectUtil.formatDuration(grant, 1.0F, 20.0F).equals(Component.translatable("effect.duration.infinite")),
                "Vanilla duration display did not select the infinity symbol");
        for (int tick = 0; tick < 800; tick++) player.tick();
        helper.assertTrue(player.getEffect(effect) == grant && grant.isInfiniteDuration(), "Radiant vision was refreshed");
        player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        player.tick();
        helper.assertTrue(!player.hasEffect(effect), "Headgear left a night vision timer");

        player.addEffect(new MobEffectInstance(effect, 2400));
        player.setItemSlot(EquipmentSlot.HEAD, PufferfishItems.RADIANT.toStack());
        player.tick();
        helper.assertTrue(Objects.requireNonNull(player.getEffect(effect)).isInfiniteDuration(), "Potion hid infinite duration");
        player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        player.tick();
        var resumed = Objects.requireNonNull(player.getEffect(effect));
        helper.assertTrue(resumed.getDuration() == 2398 && resumed.isVisible(), "Headgear changed the original potion");
        helper.succeed();
    }

    /// NeoForge dispatches passenger ticks through rideTick, including changes to a mob's active head slot.
    @GameTest(template = "empty")
    public static void mountedMobLosesRadiantHeadgearVision(GameTestHelper helper) {
        var mount = helper.spawn(EntityType.PIG, 2, 1, 2);
        var zombie = helper.spawn(EntityType.ZOMBIE, 2, 2, 2);
        zombie.setNoAi(true);
        helper.assertTrue(zombie.startRiding(mount, true), "Zombie could not mount the pig");
        zombie.setItemSlot(EquipmentSlot.HEAD, PufferfishItems.RADIANT.toStack());
        zombie.rideTick();
        @Nullable var grant = zombie.getEffect(MobEffects.NIGHT_VISION);
        helper.assertTrue(grant != null && grant.isInfiniteDuration(), "Mounted zombie did not gain infinite night vision");
        zombie.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        zombie.rideTick();
        helper.assertTrue(zombie.isPassenger() && !zombie.hasEffect(MobEffects.NIGHT_VISION),
                "Mounted zombie retained night vision after removing its headgear");
        helper.succeed();
    }

    /// Potions received under radiant vision count down normally, including across an effect save and reload.
    @GameTest(template = "empty")
    public static void radiantVisionRestoresOnlyLiveEffects(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var effect = MobEffects.NIGHT_VISION;
        player.setItemSlot(EquipmentSlot.HEAD, PufferfishItems.RADIANT.toStack());
        player.tick();
        player.addEffect(new MobEffectInstance(effect, 120));
        player.addEffect(new MobEffectInstance(effect, 2, 1));
        var grant = Objects.requireNonNull(player.getEffect(effect));
        helper.assertTrue(grant.isInfiniteDuration(), "A stronger potion interrupted radiant vision");
        var saved = (CompoundTag) grant.save();
        player.removeEffect(effect);
        player.addEffect(Objects.requireNonNull(MobEffectInstance.load(saved)));
        player.tick();
        player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        player.tick();
        var resumed = Objects.requireNonNull(player.getEffect(effect));
        helper.assertTrue(resumed.getAmplifier() == 0 && resumed.getDuration() == 118, "Lost the weaker potion on reload");

        player.removeEffect(effect);
        player.setItemSlot(EquipmentSlot.HEAD, PufferfishItems.RADIANT.toStack());
        player.tick();
        player.addEffect(new MobEffectInstance(effect, 1));
        player.tick();
        player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        player.tick();
        helper.assertTrue(!player.hasEffect(effect), "An expired potion was revived");

        var external = new MobEffectInstance(effect, MobEffectInstance.INFINITE_DURATION, 0, false, false, true);
        player.addEffect(external);
        player.setItemSlot(EquipmentSlot.HEAD, PufferfishItems.RADIANT.toStack());
        player.tick();
        player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        player.tick();
        helper.assertTrue(player.getEffect(effect) == external, "Removed another source's infinite night vision");
        helper.succeed();
    }

    /// One open canopy keeps vision active as the head slot changes. Folding the last one clears it immediately.
    @GameTest(template = "empty")
    public static void radiantCanopySharesNightVision(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absolutePos(new net.minecraft.core.BlockPos(2, 2, 2)).getCenter());
        var stack = PufferfishUmbrellas.VARIANTS.get(PufferfishVariant.RADIANT).toStack();
        player.setItemInHand(InteractionHand.OFF_HAND, stack);
        stack.use(player.level(), player, InteractionHand.OFF_HAND);
        player.releaseUsingItem();
        @Nullable var grant = player.getEffect(MobEffects.NIGHT_VISION);
        helper.assertTrue(grant != null && grant.isInfiniteDuration() && grant.showIcon(), "Canopy did not grant infinite vision");
        player.setItemSlot(EquipmentSlot.HEAD, PufferfishItems.RADIANT.toStack());
        player.tick();
        player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        player.tick();
        helper.assertTrue(player.getEffect(MobEffects.NIGHT_VISION) == grant, "Removing one source interrupted night vision");
        stack.use(player.level(), player, InteractionHand.OFF_HAND);
        player.releaseUsingItem();
        helper.assertTrue(!player.hasEffect(MobEffects.NIGHT_VISION), "Folding the canopy left night vision active");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void placedRadiantFishLightsWithoutALamp(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new net.minecraft.core.BlockPos(2, 2, 2));
        level.setBlockAndUpdate(pos, PufferfishBlocks.PLACED_FISH.get().defaultBlockState());
        var entity = (PlacedPufferfishBlockEntity) level.getBlockEntity(pos);
        entity.setFish(new ItemStack(PufferfishItems.RADIANT.get()));
        helper.assertTrue(level.getBlockState(pos).getLightEmission() == 15, "Radiant fish did not emit full light");
        var saved = entity.saveWithFullMetadata(level.registryAccess());
        entity.setFish(new ItemStack(Items.PUFFERFISH));
        helper.assertTrue(level.getBlockState(pos).getLightEmission() == 0, "Ordinary fish retained radiant light");
        entity.loadWithComponents(saved, level.registryAccess());
        entity.onLoad();
        helper.assertTrue(level.getBlockState(pos).getLightEmission() == 15 && entity.fish().is(PufferfishItems.RADIANT.get()), "Reload lost radiant illumination");
        helper.assertTrue(PufferfishLamps.lamp(entity.fish()).isEmpty(), "Unnecessary radiant lamp was registered");
        helper.runAfterDelay(10, () -> {
            helper.assertTrue(level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, pos.above()) == 14, "Radiant light did not propagate");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void radiantAccessoriesHaveRecipesAndTags(GameTestHelper helper) {
        var level = helper.getLevel();
        for (var name : List.of("radiant_pufferfish_flail", "radiant_pufferfish_skin_shield", "radiant_pufferfish_skin_boat",
                "radiant_pufferfish_skin_helmet", "radiant_pufferfish_skin_chestplate", "radiant_pufferfish_skin_leggings", "radiant_pufferfish_skin_boots")) {
            helper.assertTrue(level.getRecipeManager().byKey(PufferfishPlease.id(name)).isPresent(), "Missing accessory recipe: " + name);
            helper.assertTrue(net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(PufferfishPlease.id(name)), "Missing accessory item: " + name);
        }
        helper.assertTrue(PufferfishBlocks.skinForFish(new ItemStack(PufferfishItems.RADIANT.get())) == PufferfishBlocks.RADIANT_SKIN.get(), "Radiant cutting has no skin");
        helper.assertTrue(PufferfishItems.hasNetheriteCombat(new ItemStack(PufferfishItems.RADIANT_FLAIL.get())), "Radiant flail lost its combat tier");
        helper.succeed();
    }
}
