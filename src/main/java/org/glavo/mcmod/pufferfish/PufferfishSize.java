// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import org.glavo.mcmod.pufferfish.genetics.PufferfishBodyGene;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGenes;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Computes safe per-form scale multipliers and cached placed shapes combining cultivation and body genes.
@NotNullByDefault
public final class PufferfishSize {
    /// Native scale attribute modifier key driven by cultivation rank and body genes.
    private static final net.minecraft.resources.ResourceLocation MODIFIER = PufferfishPlease.id("cultivation_scale");

    /// Static sizing helper class.
    private PufferfishSize() {}

    /// Returns pure cultivation rank scale without body gene modification.
    public static float scale(ItemStack stack) {
        @Nullable var cultivation = stack.get(PufferfishPlease.CULTIVATION.get());
        return cultivation == null ? 1.0F : cultivation.level().scale();
    }

    /// Returns clamped scale for living swimming pufferfish entities.
    public static float liveScale(ItemStack stack) {
        var body = PufferfishGenes.body(stack);
        if (body == PufferfishBodyGene.NORMAL) return scale(stack);
        return Mth.clamp(scale(stack) * body.scale(), 0.65F, 2.75F);
    }

    /// Returns clamped visual scale for placed fish displays and lamps.
    public static float placedVisualScale(ItemStack stack) {
        var body = PufferfishGenes.body(stack);
        if (body == PufferfishBodyGene.NORMAL) return scale(stack);
        return Mth.clamp(scale(stack) * body.scale(), 0.65F, 2.15F);
    }

    /// Returns safe scale for headgear, gloves, flail heads and golem stacks.
    public static float equipmentScale(ItemStack stack) {
        var body = PufferfishGenes.body(stack);
        if (body == PufferfishBodyGene.NORMAL) return Math.min(scale(stack), 1.25F);
        return Mth.clamp(scale(stack) * (0.75F + 0.25F * body.scale()), 0.72F, 1.45F);
    }

    /// Body swelling for pressurized, fully inflated fish.
    public static float pressureScale(float pressure) {
        return 1 + Math.clamp(pressure, 0, 4) * 0.15F;
    }

    /// Fraction of full body height at each deflation stage, including the small fish's raised eyes.
    public static float modelHeight(int stage) {
        return switch (stage) {
            case 1 -> 6.5F / 8;
            case 2 -> 5.0F / 8;
            case 3 -> 3.0F / 8;
            default -> 1;
        };
    }

    /// Returns clamped scale for pufferfish chariot wheels.
    public static float chariotWheelScale(ItemStack stack) {
        var body = PufferfishGenes.body(stack);
        if (body == PufferfishBodyGene.NORMAL) return scale(stack);
        return Mth.clamp(scale(stack) * body.scale(), 0.65F, 2.25F);
    }

    /// Returns clamped visual scale for pufferfish balloon envelopes.
    public static float balloonVisualScale(ItemStack stack) {
        var body = PufferfishGenes.body(stack);
        if (body == PufferfishBodyGene.NORMAL) return Math.min(scale(stack), 1.45F);
        return Mth.clamp(scale(stack) * body.scale(), 0.75F, 1.85F);
    }

    /// Lowest rendered vertex relative to the support plane, independent of rank.
    public static float floorOffset(int stage) {
        return switch (stage) {
            case 1 -> (1 - (float) Math.sqrt(2) * 1.3F) / 16;
            case 2 -> (1 - (float) Math.sqrt(2)) / 16;
            case 3 -> 1.0F / 16;
            default -> 0;
        };
    }

    /// Returns the cached placed voxel shape indexed by body gene, cultivation rank, deflation stage and facing.
    public static VoxelShape placedShape(ItemStack stack, Direction facing) {
        @Nullable var cultivation = stack.get(PufferfishPlease.CULTIVATION.get());
        int rank = cultivation == null ? 0 : cultivation.level().number();
        int body = PufferfishGenes.body(stack).index();
        return PlacedShapes.SHAPES[body][rank][PufferfishDurability.deflationStage(stack)][facing.get2DDataValue()];
    }

    /// Lazily built 4D cache of placed block shapes preserving normal geometry and capping oversized collision bounds.
    private static final class PlacedShapes {
        /// Cached shapes indexed by [body][rank][stage][facing].
        private static final VoxelShape[][][][] SHAPES = create();

        /// Builds all body/rank/stage/facing shape combinations.
        private static VoxelShape[][][][] create() {
            var bodies = PufferfishBodyGene.values();
            var ranks = PufferfishLevel.values();
            var shapes = new VoxelShape[bodies.length][ranks.length][4][4];
            for (var body : bodies) {
                for (var rank : ranks) {
                    for (int stage = 0; stage < 4; stage++) {
                        double modelScale = stage == 1 ? 1.3 : 1;
                        double width = stage == 0 ? 6 : stage == 3 ? 2.5 : 4.5 * modelScale;
                        double front = stage == 0 ? 5 : stage == 3 ? 1.5 : (2.5 + Math.sqrt(0.5)) * modelScale;
                        double back = stage == 0 ? 5 : stage == 3 ? 4.5 : (2.5 + Math.sqrt(2)) * modelScale;
                        double height = stage == 0 ? 10 : stage == 3 ? 3 : (5 + 2 * Math.sqrt(2)) * modelScale;
                        double combined = body == PufferfishBodyGene.NORMAL
                                ? rank.scale()
                                : Math.min(rank.scale() * body.scale(), 1.35);
                        double scale = combined / 16.0;
                        double bottom = floorOffset(stage);
                        var bounds = new AABB(-width * scale, bottom, -front * scale,
                                width * scale, bottom + height * scale, back * scale);
                        for (var facing : new Direction[] {Direction.NORTH, Direction.WEST, Direction.SOUTH, Direction.EAST}) {
                            shapes[body.index()][rank.number()][stage][facing.get2DDataValue()] =
                                    Shapes.create(bounds.move(0.5, 0, 0.5));
                            bounds = new AABB(bounds.minZ, bounds.minY, -bounds.maxX, bounds.maxZ, bounds.maxY, -bounds.minX);
                        }
                    }
                }
            }
            return shapes;
        }
    }

    /// Synchronizes entity geometry and collision size from cultivation and body genes without replacing external modifiers.
    public static void update(Pufferfish fish) {
        if (fish.level().isClientSide) return;
        var stack = PufferfishData.stored(fish);
        @Nullable var attribute = fish.getAttribute(Attributes.SCALE);
        if (attribute == null) return;
        double scale = liveScale(stack);
        if (org.glavo.mcmod.pufferfish.genetics.PufferfishBreeding.isJuvenile(fish)) {
            scale *= org.glavo.mcmod.pufferfish.genetics.PufferfishBreeding.JUVENILE_SCALE;
        }
        double amount = scale - 1.0;
        @Nullable var previous = attribute.getModifier(MODIFIER);
        if (previous == null ? amount == 0.0 : previous.amount() == amount) return;
        attribute.removeModifier(MODIFIER);
        if (amount != 0.0) {
            attribute.addTransientModifier(new AttributeModifier(MODIFIER, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        fish.refreshDimensions();
    }

    /// Applies scale synchronization when a pufferfish joins a level.
    public static void joinLevel(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof Pufferfish fish) update(fish);
    }
}
