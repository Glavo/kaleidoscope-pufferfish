// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Places an empty four-wheel pufferfish chariot chassis on solid ground or shallow water.
@NotNullByDefault
public final class PufferfishChariotItem extends Item {
    /// Creates a new chariot chassis item.
    public PufferfishChariotItem(Properties properties) {
        super(properties);
    }

    /// Returns the plain hide for existing items or unrelated block components.
    public static PufferfishSkinBlock skin(ItemStack stack) {
        return stack.get(PufferfishPlease.CHARIOT_SKIN) instanceof PufferfishSkinBlock skin ? skin : PufferfishBlocks.skin(null);
    }

    /// Keeps plain chassis identical to the original item and the recipe book preview.
    public static void setSkin(ItemStack stack, PufferfishSkinBlock skin) {
        if (skin == PufferfishBlocks.skin(null)) stack.remove(PufferfishPlease.CHARIOT_SKIN);
        else stack.set(PufferfishPlease.CHARIOT_SKIN, skin);
    }

    /// Identifies the hide even for visually identical waxed and unwaxed variants.
    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(skin(stack).getName().withStyle(ChatFormatting.GRAY));
    }

    /// Places the chassis with its original hide and no wheels.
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
        @Nullable var chariot = PufferfishChariots.ENTITY.get().create(level);
        if (chariot == null) return InteractionResultHolder.fail(stack);
        chariot.setSkin(skin(stack));
        chariot.setPos(hit.getLocation());
        chariot.setYRot(player.getYRot());
        if (level instanceof ServerLevel server) {
            EntityType.createDefaultStackConfig(server, stack, player).accept(chariot);
        }
        if (!level.noCollision(chariot, chariot.getBoundingBox())) return InteractionResultHolder.fail(stack);
        if (!level.isClientSide) {
            if (!level.addFreshEntity(chariot)) return InteractionResultHolder.fail(stack);
            level.gameEvent(player, GameEvent.ENTITY_PLACE, hit.getLocation());
            stack.consume(1, player);
        }
        player.awardStat(Stats.ITEM_USED.get(this));
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /// Dispenses an empty chariot chassis when space in front of the dispenser is clear.
    public static final class Dispenser extends DefaultDispenseItemBehavior {
        /// Creates a dispenser behavior for the chariot item.
        public Dispenser() {}

        /// Transfers the hide to the placed vehicle or drops the intact item when blocked.
        @Override
        public ItemStack execute(BlockSource source, ItemStack stack) {
            var direction = source.state().getValue(DispenserBlock.FACING);
            var level = source.level();
            var pos = source.pos().relative(direction);
            @Nullable var chariot = PufferfishChariots.ENTITY.get().create(level);
            if (chariot == null) return super.execute(source, stack);
            chariot.setSkin(skin(stack));
            double offset = 0.5625 + chariot.getBbWidth() / 2.0;
            var center = source.center();
            chariot.setPos(center.x + direction.getStepX() * offset,
                    pos.getY(),
                    center.z + direction.getStepZ() * offset);
            chariot.setYRot(direction.toYRot());
            if (!level.noCollision(chariot, chariot.getBoundingBox())) {
                return super.execute(source, stack);
            }
            EntityType.createDefaultStackConfig(level, stack, null).accept(chariot);
            if (level.addFreshEntity(chariot)) stack.shrink(1);
            return stack;
        }
    }
}
