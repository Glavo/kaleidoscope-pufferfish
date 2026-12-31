// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.entity;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.glavo.mcmod.pufferfish.PufferfishSize;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

/// Solid surfaces in basket-local coordinates, independent of cosmetic sway and fin motion.
@NotNullByDefault
public record BalloonHull(float centerY, float bodyOffset, float radius, float halfHeight) {
    /// Outside edge of the handrail in model pixels.
    private static final float EDGE = 12.25F / 16;
    /// Inside edge of the handrail.
    private static final float INNER = 9.75F / 16;
    /// Walking surface of the wooden deck.
    public static final float FLOOR = 4F / 16;
    /// Height of the top of the basket rim.
    public static final float RIM = 11.8F / 16;
    /// Floor and four sides leave the inside of the gondola open.
    private static final @Unmodifiable List<AABB> BASKET = List.of(
            new AABB(-EDGE, 0, -EDGE, EDGE, FLOOR, EDGE),
            new AABB(-EDGE, FLOOR, -EDGE, EDGE, RIM, -INNER),
            new AABB(-EDGE, FLOOR, INNER, EDGE, RIM, EDGE),
            new AABB(-EDGE, FLOOR, -INNER, -INNER, RIM, INNER),
            new AABB(INNER, FLOOR, -INNER, EDGE, RIM, INNER));
    /// Unequipped baskets have no overhead collision.
    public static final BalloonHull EMPTY = new BalloonHull(0, 0, 0, 0);

    /// Fits the body to its puff stage and leaves standing room on the rim and below the burner.
    static BalloonHull of(BalloonSpecs specs, int pressure) {
        if (!specs.equipped()) return EMPTY;
        int stage = specs.deflationStage();
        float scale = PufferfishBalloon.BASE_BALLOON_SCALE * specs.visualScale();
        float size = stage == 0 ? PufferfishSize.pressureScale(pressure) : PufferfishSize.modelHeight(stage);
        float radius = scale * size / 4;
        // The smallest model has a two-pixel body below its raised eyes.
        float halfHeight = stage == 3 ? radius * 2 / 3 : radius;
        float offset = stage == 3 ? -scale / 32 : 0;
        float center = Math.max(RIM + 1.83F + halfHeight, FLOOR + 1.83F + halfHeight * 1.4F);
        return new BalloonHull(Math.max(center - offset, PufferfishBalloon.balloonCenterY(specs.visualScale())),
                offset, radius, halfHeight);
    }

    /// Width of the enclosing entity box used for spatial queries.
    public float width() {
        return 2 * Math.max(EDGE, radius);
    }

    /// Highest solid surface, also the default dismount height when equipped.
    public float height() {
        return radius == 0 ? RIM : centerY + bodyOffset + halfHeight;
    }

    /// Tests support at the feet, excluding entities passing beside or jumping over a surface.
    boolean supports(AABB feet) {
        if (radius > 0 && Math.abs(feet.minY - height()) < 1.0E-5) {
            return feet.minX < radius && feet.maxX > -radius && feet.minZ < radius && feet.maxZ > -radius;
        }
        for (var box : BASKET) {
            if (Math.abs(feet.minY - box.maxY) < 1.0E-5 && feet.minX < box.maxX && feet.maxX > box.minX
                    && feet.minZ < box.maxZ && feet.maxZ > box.minZ) return true;
        }
        return false;
    }

    /// Emits only intersecting boxes so a query entirely in the cabin reports no obstruction.
    public void addCollisions(Vec3 origin, AABB query, Consumer<VoxelShape> output) {
        var local = query.move(-origin.x, -origin.y, -origin.z);
        if (local.minY < RIM) {
            for (var box : BASKET) {
                if (box.intersects(local)) output.accept(Shapes.create(box.move(origin)));
            }
        }
        if (radius > 0 && local.intersects(-radius, centerY + bodyOffset - halfHeight, -radius,
                radius, height(), radius)) {
            output.accept(Shapes.box(origin.x - radius, origin.y + (centerY + bodyOffset - halfHeight),
                    origin.z - radius, origin.x + radius, origin.y + height(), origin.z + radius));
        }
    }
}
