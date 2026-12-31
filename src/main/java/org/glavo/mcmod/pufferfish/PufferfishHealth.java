// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pufferfish;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGenes;
import org.glavo.mcmod.pufferfish.genetics.PufferfishTrait;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Synchronizes cultivation and genetic health, armor, speed and attack modifiers onto living pufferfish.
@NotNullByDefault
public final class PufferfishHealth {
    /// Persistent max-health modifier driven by cultivation rank.
    private static final ResourceLocation MODIFIER = PufferfishPlease.id("cultivation_health");
    /// Persistent max-health modifier driven by body, swift and lucky genes.
    private static final ResourceLocation GENE_HEALTH = PufferfishPlease.id("gene_health");
    /// Transient armor modifier driven by thick-skinned genes.
    private static final ResourceLocation GENE_ARMOR = PufferfishPlease.id("gene_armor");
    /// Transient swim-speed modifier driven by body, swift and thick-skinned genes.
    private static final ResourceLocation GENE_SPEED = PufferfishPlease.id("gene_speed");
    /// Transient attack-damage modifier driven by body and plump genes.
    private static final ResourceLocation GENE_ATTACK = PufferfishPlease.id("gene_attack");

    /// Static attribute updater class.
    private PufferfishHealth() {}

    /// Rank and gene changes preserve health percentage and leave external modifiers intact.
    public static void update(Pufferfish fish) {
        if (fish.level().isClientSide) return;
        var stack = PufferfishData.stored(fish);
        @Nullable var cultivation = stack.get(PufferfishPlease.CULTIVATION.get());
        var genes = PufferfishGenes.of(stack);
        var body = genes.body();

        int swift = genes.traitGrade(PufferfishTrait.SWIFT);
        int lucky = genes.traitGrade(PufferfishTrait.LUCKY);
        int thick = genes.traitGrade(PufferfishTrait.THICK_SKINNED);
        int plump = genes.traitGrade(PufferfishTrait.PLUMP);

        double cultivationHealth = cultivation == null ? 0.0 : cultivation.level().healthMultiplier() - 1.0;
        double geneHealth = Math.max(0.35, body.healthMultiplier()
                * (swift == 2 ? 0.72 : swift == 1 ? 0.85 : 1.0)
                * (lucky == 2 ? 0.75 : lucky == 1 ? 0.85 : 1.0)) - 1.0;
        double geneArmor = thick == 2 ? 6.0 : thick == 1 ? 3.0 : 0.0;
        double geneSpeed = Math.max(0.45, body.swimSpeedMultiplier()
                * (swift == 2 ? 1.40 : swift == 1 ? 1.20 : 1.0)
                * (thick == 2 ? 0.82 : thick == 1 ? 0.90 : 1.0)) - 1.0;
        double geneAttack = Math.max(0.40, body.weaponDamageMultiplier()
                * (plump == 2 ? 0.65 : plump == 1 ? 0.80 : 1.0)) - 1.0;

        float fraction = fish.getMaxHealth() > 0.0F ? fish.getHealth() / fish.getMaxHealth() : 1.0F;
        boolean healthChanged = applyPermanent(fish, Attributes.MAX_HEALTH, MODIFIER, cultivationHealth, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        healthChanged |= applyPermanent(fish, Attributes.MAX_HEALTH, GENE_HEALTH, geneHealth, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        if (healthChanged) {
            fish.setHealth(fraction * fish.getMaxHealth());
        }
        applyTransient(fish, Attributes.ARMOR, GENE_ARMOR, geneArmor, AttributeModifier.Operation.ADD_VALUE);
        applyTransient(fish, Attributes.MOVEMENT_SPEED, GENE_SPEED, geneSpeed, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        applyTransient(fish, Attributes.ATTACK_DAMAGE, GENE_ATTACK, geneAttack, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }

    /// Updates a persistent modifier when its value actually changes.
    private static boolean applyPermanent(Pufferfish fish, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> holder,
                                          ResourceLocation id, double amount, AttributeModifier.Operation op) {
        @Nullable var attribute = fish.getAttribute(holder);
        if (attribute == null) return false;
        @Nullable var previous = attribute.getModifier(id);
        if (previous == null ? amount == 0.0 : previous.amount() == amount) return false;
        attribute.removeModifier(id);
        // Persist max-health modifiers so vanilla restores capacity before loading current health.
        if (amount != 0.0) attribute.addPermanentModifier(new AttributeModifier(id, amount, op));
        return true;
    }

    /// Updates a transient modifier when its value actually changes.
    private static void applyTransient(Pufferfish fish, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> holder,
                                       ResourceLocation id, double amount, AttributeModifier.Operation op) {
        @Nullable var attribute = fish.getAttribute(holder);
        if (attribute == null) return;
        @Nullable var previous = attribute.getModifier(id);
        if (previous == null ? amount == 0.0 : previous.amount() == amount) return;
        attribute.removeModifier(id);
        if (amount != 0.0) attribute.addTransientModifier(new AttributeModifier(id, amount, op));
    }

    /// Applies health and gene attribute synchronization when a pufferfish joins a level.
    public static void joinLevel(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof Pufferfish fish) update(fish);
    }
}
