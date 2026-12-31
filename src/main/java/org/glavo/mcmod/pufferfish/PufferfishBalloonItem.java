// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.NotNullByDefault;

/// Places an empty pufferfish balloon basket on solid ground or water.
@NotNullByDefault
public final class PufferfishBalloonItem extends Item {
    /// Creates a new balloon basket item.
    public PufferfishBalloonItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        var hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.ANY);
        if (hit.getType() != HitResult.Type.BLOCK) return InteractionResultHolder.pass(stack);
        var search = player.getBoundingBox().expandTowards(player.getViewVector(1).scale(5)).inflate(1);
        for (var entity : level.getEntities(player, search, EntitySelector.NO_SPECTATORS.and(Entity::isPickable))) {
            if (entity.getBoundingBox().inflate(entity.getPickRadius()).contains(player.getEyePosition())) {
                return InteractionResultHolder.pass(stack);
            }
        }
        var balloon = PufferfishBalloons.ENTITY.get().create(level);
        if (balloon == null) return InteractionResultHolder.fail(stack);
        balloon.setPos(hit.getLocation());
        balloon.setYRot(player.getYRot());
        if (level instanceof ServerLevel server) {
            EntityType.createDefaultStackConfig(server, stack, player).accept(balloon);
        }
        if (!level.noCollision(balloon, balloon.getBoundingBox())) return InteractionResultHolder.fail(stack);
        if (!level.isClientSide) {
            if (!level.addFreshEntity(balloon)) return InteractionResultHolder.fail(stack);
            level.gameEvent(player, GameEvent.ENTITY_PLACE, hit.getLocation());
            stack.consume(1, player);
        }
        player.awardStat(Stats.ITEM_USED.get(this));
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /// Dispenses an empty balloon basket when space ahead of the dispenser is clear.
    public static final class Dispenser extends DefaultDispenseItemBehavior {
        /// Creates a dispenser behavior for the balloon basket item.
        public Dispenser() {}

        @Override
        public ItemStack execute(BlockSource source, ItemStack stack) {
            var direction = source.state().getValue(DispenserBlock.FACING);
            var level = source.level();
            var pos = source.pos().relative(direction);
            var balloon = PufferfishBalloons.ENTITY.get().create(level);
            if (balloon == null) return super.execute(source, stack);
            double offset = 0.5625 + balloon.getBbWidth() / 2.0;
            var center = source.center();
            balloon.setPos(center.x + direction.getStepX() * offset,
                    pos.getY(),
                    center.z + direction.getStepZ() * offset);
            balloon.setYRot(direction.toYRot());
            if (!level.noCollision(balloon, balloon.getBoundingBox())) {
                return super.execute(source, stack);
            }
            EntityType.createDefaultStackConfig(level, stack, null).accept(balloon);
            if (level.addFreshEntity(balloon)) stack.shrink(1);
            return stack;
        }
    }
}
