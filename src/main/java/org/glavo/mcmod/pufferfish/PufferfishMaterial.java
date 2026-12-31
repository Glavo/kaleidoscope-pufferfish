// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.core.Holder;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ArmorMaterials;

public enum PufferfishMaterial {
    NORMAL(64), COPPER(128), IRON(250), GOLDEN(32), DIAMOND(1561), STURDY(1561),
    REDSTONE(250), AMETHYST(600), SCULK(1561), NETHERITE(2031), HEAVY(3047), RADIANT(2031);

    private final int fishDurability;

    PufferfishMaterial(int fishDurability) { this.fishDurability = fishDurability; }

    public int fishDurability() { return fishDurability; }

    public boolean fireResistant() { return this == NETHERITE || this == HEAVY || this == RADIANT; }

    /// Returns the base vanilla armor protection profile shared by skin armor and cat armor.
    public Holder<ArmorMaterial> armorMaterial() {
        return switch (this) {
            case NORMAL, COPPER -> ArmorMaterials.LEATHER;
            case IRON, REDSTONE, AMETHYST -> ArmorMaterials.IRON;
            case GOLDEN -> ArmorMaterials.GOLD;
            case DIAMOND, STURDY, SCULK -> ArmorMaterials.DIAMOND;
            case NETHERITE, HEAVY, RADIANT -> ArmorMaterials.NETHERITE;
        };
    }

    public int headThorns() {
        return switch (this) {
            case NETHERITE, HEAVY, RADIANT -> 3;
            case AMETHYST, SCULK -> 2;
            default -> skinThorns();
        };
    }

    public int skinThorns() { return this == DIAMOND || this == SCULK ? 2 : 1; }

    public int mobThorns() {
        return switch (this) {
            case NORMAL -> 0;
            case COPPER, IRON, GOLDEN, STURDY, REDSTONE, AMETHYST -> 1;
            case DIAMOND, SCULK, NETHERITE -> 2;
            case HEAVY, RADIANT -> 3;
        };
    }
}
