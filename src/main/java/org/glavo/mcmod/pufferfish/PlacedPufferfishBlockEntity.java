// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/// Stores one complete fish stack for rendering and lossless recovery.
public final class PlacedPufferfishBlockEntity extends BlockEntity {
    private ItemStack fish = ItemStack.EMPTY;

    public PlacedPufferfishBlockEntity(BlockPos pos, BlockState state) {
        super(PufferfishBlocks.PLACED_FISH_ENTITY.get(), pos, state);
    }

    public ItemStack fish() { return fish.copy(); }

    /// Whether the displayed fish shields its block from explosions.
    public boolean hasObsidianShell() { return fish.is(PufferfishItems.STURDY.get()); }

    public net.minecraft.world.phys.shapes.VoxelShape shape(net.minecraft.core.Direction facing) {
        return PufferfishSize.placedShape(fish, facing);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, PlacedPufferfishBlockEntity entity) {
        if (level.getGameTime() % 40 != 1) return;
        var cultivation = entity.fish.get(PufferfishPlease.CULTIVATION.get());
        if (cultivation != null && cultivation.level() == PufferfishLevel.LEVEL_4 && cultivation.isExperienceComplete()
                && PufferfishConduitSpawning.isInRange(level, pos) && PufferfishCultivation.advanceAtConduit(entity.fish)) {
            entity.setFish(entity.fish);
        }
    }

    public void setFish(ItemStack stack) {
        fish = PufferfishItems.isPufferfish(stack) ? stack.copyWithCount(1) : ItemStack.EMPTY;
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        updateLight();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        updateLight();
    }

    private void updateLight() {
        if (level == null || level.isClientSide || !getBlockState().is(PufferfishBlocks.PLACED_FISH.get())) return;
        boolean lit = fish.is(PufferfishItems.RADIANT.get());
        if (getBlockState().getValue(PlacedPufferfishBlock.LIT) != lit) {
            level.setBlock(worldPosition, getBlockState().setValue(PlacedPufferfishBlock.LIT, lit), 3);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!fish.isEmpty()) tag.put("Fish", fish.save(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        var stack = ItemStack.parseOptional(registries, tag.getCompound("Fish"));
        fish = PufferfishItems.isPufferfish(stack) ? stack.copyWithCount(1) : ItemStack.EMPTY;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveWithoutMetadata(registries); }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
