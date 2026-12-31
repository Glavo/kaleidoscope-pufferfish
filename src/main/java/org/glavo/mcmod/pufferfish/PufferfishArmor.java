// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.enchantment.EnchantedItemInUse;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class PufferfishArmor {
    private static final DeferredRegister<ArmorMaterial> MATERIALS = DeferredRegister.create(Registries.ARMOR_MATERIAL, PufferfishPlease.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(PufferfishPlease.MODID);
    public static final List<ArmorItem.Type> TYPES = List.of(ArmorItem.Type.HELMET, ArmorItem.Type.CHESTPLATE,
            ArmorItem.Type.LEGGINGS, ArmorItem.Type.BOOTS);
    public static final Map<String, DeferredItem<ArmorItem>> VARIANTS;
    private static final List<EquipmentSlot> THORNS_SLOT_PRIORITY = List.of(
            EquipmentSlot.CHEST, EquipmentSlot.HEAD, EquipmentSlot.LEGS, EquipmentSlot.FEET);

    static {
        var variants = new LinkedHashMap<String, DeferredItem<ArmorItem>>();
        PufferfishVariant.ALL.forEach(variant -> add(variants, variant));
        VARIANTS = Collections.unmodifiableMap(variants);
    }

    private PufferfishArmor() {}

    private static void add(Map<String, DeferredItem<ArmorItem>> variants, PufferfishVariant variant) {
        String name = variant.skinName();
        var kind = variant.material();
        var material = MATERIALS.register(name, () -> {
            var protection = kind.armorMaterial();
            return new ArmorMaterial(protection.value().defense(), 15,
                    SoundEvents.ARMOR_EQUIP_LEATHER, () -> Ingredient.of(variant.skin()),
                    List.of(new ArmorMaterial.Layer(PufferfishPlease.id(name))), protection.value().toughness(),
                    kind == PufferfishMaterial.HEAVY ? 0.15F : 0);
        });
        for (var type : TYPES) {
            String itemName = name + "_" + type.getName();
            variants.put(itemName, ITEMS.register(itemName, () -> {
                int durability = kind == PufferfishMaterial.HEAVY ? (type.getDurability(37) * 3 + 1) / 2 : type.getDurability(5);
                var properties = new Item.Properties().durability(durability);
                kind.protect(properties);
                return variant.bind(new ArmorItem(material, type, properties) {
                    /// Heavy armor slows the wearer; other variants retain their material attributes.
                    private final ItemAttributeModifiers modifiers = kind == PufferfishMaterial.HEAVY
                            ? super.getDefaultAttributeModifiers().withModifierAdded(
                            Attributes.MOVEMENT_SPEED, new AttributeModifier(PufferfishPlease.id(itemName + "_weight"),
                                    -0.10, AttributeModifier.Operation.ADD_MULTIPLIED_BASE), EquipmentSlotGroup.bySlot(type.getSlot()))
                            : super.getDefaultAttributeModifiers();

                    /// Returns the armor attributes, including any weight penalty.
                    @Override
                    public ItemAttributeModifiers getDefaultAttributeModifiers() { return modifiers; }

                    /// Only the void hood protects against Enderman eye contact.
                    @Override
                    public boolean isEnderMask(ItemStack stack, net.minecraft.world.entity.player.Player player,
                                               net.minecraft.world.entity.monster.EnderMan enderman) {
                        return kind == PufferfishMaterial.VOID && type == Type.HELMET || super.isEnderMask(stack, player, enderman);
                    }

                    /// Skin boots support walking on powder snow like vanilla leather boots.
                    @Override
                    public boolean canWalkOnPowderedSnow(ItemStack stack, LivingEntity wearer) {
                        return type == Type.BOOTS;
                    }
                });
            }));
        }
    }

    public static void register(IEventBus bus) {
        MATERIALS.register(bus);
        ITEMS.register(bus);
    }

    /// Worn skin armor retaliates once per hit, regardless of the number of equipped pieces.
    public static void retaliate(LivingDamageEvent.Post event) {
        var wearer = event.getEntity();
        var source = event.getSource();
        if (!(wearer.level() instanceof ServerLevel level) || wearer.isSpectator()
                || !PufferfishRetaliation.canRetaliate(event)) return;
        EnchantedItemInUse thornsItem = null;
        int strength = 0;
        for (var slot : THORNS_SLOT_PRIORITY) {
            var stack = wearer.getItemBySlot(slot);
            if (!(stack.getItem() instanceof ArmorItem armor) || armor.getEquipmentSlot() != slot
                    || PufferfishVariant.of(stack) == null) continue;
            int levelForItem = PufferfishRetaliation.thornsLevel(stack);
            if (levelForItem > strength) {
                strength = levelForItem;
                thornsItem = new EnchantedItemInUse(stack, slot, wearer);
            }
        }
        if (thornsItem == null) return;
        PufferfishRetaliation.thorns(level, strength, thornsItem, wearer, source);
    }

    @org.jetbrains.annotations.Nullable
    public static PufferfishPoison poison(LivingEntity wearer) {
        PufferfishPoison poison = null;
        for (var type : TYPES) {
            var stack = wearer.getItemBySlot(type.getSlot());
            if (!(stack.getItem() instanceof ArmorItem armor) || armor.getType() != type || PufferfishItems.isRadiant(stack)
                    || PufferfishVariant.of(stack) == null) continue;
            poison = PufferfishPoison.strongest(poison, PufferfishPoison.of(stack));
        }
        return poison;
    }

    /// Returns whether the wearer has at least the requested pufferfish skin armor piece equipped in body slots.
    public static int countEquipped(LivingEntity wearer, PufferfishMaterial material) {
        int count = 0;
        for (var type : TYPES) {
            var stack = wearer.getItemBySlot(type.getSlot());
            if (stack.getItem() instanceof ArmorItem armor && armor.getType() == type) {
                @org.jetbrains.annotations.Nullable var variant = PufferfishVariant.of(stack);
                if (variant != null && variant.material() == material) count++;
            }
        }
        return count;
    }

    /// Returns whether the wearer has at least one pufferfish skin armor piece of the given material equipped.
    public static boolean hasEquipped(LivingEntity wearer, PufferfishMaterial material) {
        return countEquipped(wearer, material) > 0;
    }

    /// Returns whether the wearer wears the given material as pufferfish headgear or in any skin armor slot.
    public static boolean hasHeadOrArmor(LivingEntity wearer, PufferfishMaterial material) {
        if (PufferfishHeadgear.isWearing(wearer)) {
            @org.jetbrains.annotations.Nullable var head = PufferfishVariant.of(wearer.getItemBySlot(EquipmentSlot.HEAD));
            if (head != null && head.material() == material) return true;
        }
        return hasEquipped(wearer, material);
    }

    /// Returns whether the wearer has any pufferfish skin armor piece equipped in a matching armor slot.
    public static boolean hasAnyEquipped(LivingEntity wearer) {
        for (var type : TYPES) {
            var stack = wearer.getItemBySlot(type.getSlot());
            if (stack.getItem() instanceof ArmorItem armor && armor.getType() == type && PufferfishVariant.of(stack) != null) {
                return true;
            }
        }
        return false;
    }

    public static boolean isWearingRadiant(LivingEntity wearer) {
        return hasEquipped(wearer, PufferfishMaterial.RADIANT);
    }

}
