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
    /// Active proximity-driven redstone output level (0, 7, or 15) for placed redstone fish.
    private int redstonePower;
    /// Cached block light emission read safely by lighting threads without copying the ItemStack.
    private volatile int lightEmission;
    /// Remaining cooldown ticks before a placed sculk pufferfish may emit its next sonar pulse.
    private int sculkSonarCooldown;

    public PlacedPufferfishBlockEntity(BlockPos pos, BlockState state) {
        super(PufferfishBlocks.PLACED_FISH_ENTITY.get(), pos, state);
    }

    public ItemStack fish() { return fish.copy(); }

    /// Whether the displayed fish shields its block from explosions.
    public boolean hasObsidianShell() { return fish.is(PufferfishItems.STURDY.get()) || fish.is(PufferfishItems.VOID.get()); }

    /// Returns the active redstone signal emitted by a placed redstone fish.
    public int redstonePower() { return fish.is(PufferfishItems.REDSTONE.get()) ? redstonePower : 0; }

    /// Returns the thread-safe cached block light emission for this placed fish.
    public int lightEmission() { return lightEmission; }

    public net.minecraft.world.phys.shapes.VoxelShape shape(net.minecraft.core.Direction facing) {
        return PufferfishSize.placedShape(fish, facing);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, PlacedPufferfishBlockEntity entity) {
        if (level instanceof net.minecraft.server.level.ServerLevel server
                && state.is(PufferfishBlocks.PLACED_FISH.get())
                && entity.fish.is(PufferfishItems.REDSTONE.get())
                && level.getGameTime() % 5 == 0) {
            int next = RedstonePufferfishBehavior.proximityPower(server, pos);
            if (next != entity.redstonePower) {
                entity.redstonePower = next;
                entity.updateLight();
                level.updateNeighborsAt(pos, state.getBlock());
            }
            if (next > 0) {
                server.sendParticles(RedstonePufferfishBehavior.REDSTONE_DUST,
                        pos.getX() + 0.5, pos.getY() + 0.35, pos.getZ() + 0.5, 1, 0.2, 0.2, 0.2, 0.01);
            }
        }
        if (level instanceof net.minecraft.server.level.ServerLevel server
                && state.is(PufferfishBlocks.PLACED_FISH.get())
                && entity.fish.is(PufferfishItems.SCULK.get())) {
            if (entity.sculkSonarCooldown > 0) {
                entity.sculkSonarCooldown--;
            } else if (level.getGameTime() % 5 == 0
                    && SculkPufferfishBehavior.hasEnemyWithin(server, pos, SculkPufferfishBehavior.PLACED_TRIGGER_RADIUS)) {
                SculkPufferfishBehavior.sonarPulse(server, pos, null, SculkPufferfishBehavior.DEFAULT_SONAR_RADIUS);
                entity.sculkSonarCooldown = SculkPufferfishBehavior.SONAR_INTERVAL_TICKS;
            }
        }
        if (level.getGameTime() % 40 != 1) return;
        if (level instanceof net.minecraft.server.level.ServerLevel server) {
            org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects.tickPlacedDisplay(server, pos, entity.fish);
        }
        var cultivation = entity.fish.get(PufferfishPlease.CULTIVATION.get());
        if (cultivation != null && cultivation.level() == PufferfishLevel.LEVEL_4 && cultivation.isExperienceComplete()
                && PufferfishConduitSpawning.isInRange(level, pos) && PufferfishCultivation.advanceAtConduit(entity.fish)) {
            entity.setFish(entity.fish);
        }
    }

    public void setFish(ItemStack stack) {
        fish = PufferfishItems.isPufferfish(stack) ? stack.copyWithCount(1) : ItemStack.EMPTY;
        lightEmission = org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects.placedLightEmission(
                fish,
                fish.is(PufferfishItems.RADIANT.get())
                        || (fish.is(PufferfishItems.REDSTONE.get()) && redstonePower > 0)
                        || org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.hasTrait(fish,
                                org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.LUMINOUS),
                redstonePower,
                0);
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
        lightEmission = org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects.placedLightEmission(
                fish,
                fish.is(PufferfishItems.RADIANT.get())
                        || (fish.is(PufferfishItems.REDSTONE.get()) && redstonePower > 0)
                        || org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.hasTrait(fish,
                                org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.LUMINOUS),
                redstonePower,
                0);
        if (level == null || level.isClientSide || !getBlockState().is(PufferfishBlocks.PLACED_FISH.get())) return;
        boolean lit = lightEmission > 0;
        if (getBlockState().getValue(PlacedPufferfishBlock.LIT) != lit) {
            level.setBlock(worldPosition, getBlockState().setValue(PlacedPufferfishBlock.LIT, lit), 3);
        }
        level.getChunkSource().getLightEngine().checkBlock(worldPosition);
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
        lightEmission = org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects.placedLightEmission(
                fish,
                fish.is(PufferfishItems.RADIANT.get())
                        || (fish.is(PufferfishItems.REDSTONE.get()) && redstonePower > 0)
                        || org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.hasTrait(fish,
                                org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.LUMINOUS),
                redstonePower,
                0);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveWithoutMetadata(registries); }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
