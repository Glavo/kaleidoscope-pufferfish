// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.mixin;

import com.google.common.collect.ImmutableList;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.EntityGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.glavo.mcmod.pufferfish.entity.PufferfishBalloon;
import org.jetbrains.annotations.NotNullByDefault;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/// Replaces only the balloon's enclosing box in vanilla entity movement and clearance checks.
@NotNullByDefault
@Mixin(EntityGetter.class)
public interface PufferfishBalloonCollisionMixin {
    /// Retains vanilla spatial filtering, including spectator and same-vehicle exclusions.
    @WrapOperation(method = "getEntityCollisions", at = @At(value = "INVOKE",
            target = "Lcom/google/common/collect/ImmutableList$Builder;add(Ljava/lang/Object;)Lcom/google/common/collect/ImmutableList$Builder;",
            remap = false))
    private ImmutableList.Builder<VoxelShape> pufferfishPlease$addBalloonSurfaces(
            ImmutableList.Builder<VoxelShape> builder, Object shape, Operation<ImmutableList.Builder<VoxelShape>> original,
            @Local(ordinal = 1) Entity candidate, @Local(argsOnly = true) AABB query) {
        if (candidate instanceof PufferfishBalloon balloon) {
            balloon.hull().addCollisions(balloon.position(), query, builder::add);
            return builder;
        }
        return original.call(builder, shape);
    }
}
