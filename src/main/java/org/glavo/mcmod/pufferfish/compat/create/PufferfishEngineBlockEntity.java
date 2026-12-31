// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.compat.create;

import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MobBucketItem;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.glavo.mcmod.pufferfish.PufferfishColors;
import org.glavo.mcmod.pufferfish.PufferfishItems;
import org.glavo.mcmod.pufferfish.PufferfishMobs;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.PufferfishVariant;
import org.jetbrains.annotations.Nullable;

public final class PufferfishEngineBlockEntity extends GeneratingKineticBlockEntity {
    private ItemStack fish = ItemStack.EMPTY;
    private CompoundTag bucketEntityData = new CompoundTag();
    private boolean water;
    private boolean powered;
    private int configuredSpeed;
    private int configuredCapacity;
    private double animationAngle;
    private double previousAnimationAngle;

    @Override
    public void tick() {
        super.tick();
        if (level.isClientSide()) {
            previousAnimationAngle = animationAngle;
            animationAngle += getSpeed() * 0.3F;
        }
    }

    public float getAnimationAngle(float partialTick) {
        return (float) ((previousAnimationAngle + (animationAngle - previousAnimationAngle) * partialTick) % 360);
    }

    public PufferfishEngineBlockEntity(BlockPos pos, BlockState state) {
        super(CreateIntegration.ENGINE_ENTITY.get(), pos, state);
        setLazyTickRate(20);
    }

    public ItemStack getFish() {
        return fish.copy();
    }

    public boolean hasWater() {
        return water;
    }

    public boolean isRunning() {
        return water && !fish.isEmpty() && !powered;
    }

    @Override
    public float getGeneratedSpeed() {
        return isRunning() ? configuredSpeed : 0;
    }

    @Override
    public float calculateAddedStressCapacity() {
        return lastCapacityProvided = isRunning() && configuredSpeed > 0 ? (float) configuredCapacity / configuredSpeed : 0;
    }

    @Override
    public void initialize() {
        super.initialize();
        if (!level.isClientSide()) {
            refreshPower();
        }
    }

    @Override
    public void lazyTick() {
        super.lazyTick();
        if (!level.isClientSide()) {
            refreshPower();
        }
    }

    /// Refreshes the kinetic network when redstone power or configured output changes.
    public void refreshPower() {
        refreshPower(false);
    }

    /// Content changes require a network update even when redstone and configured output are unchanged.
    private void refreshPower(boolean contentsChanged) {
        boolean nextPowered = level.hasNeighborSignal(worldPosition);
        var genes = org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.of(fish);
        int swift = genes.traitGrade(org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.SWIFT);
        double speedMult = genes.body().engineSpeedMultiplier() * (swift == 2 ? 1.30 : swift == 1 ? 1.15 : 1.0);
        double capMult = genes.body().engineCapacityMultiplier();
        int nextSpeed = Math.max(1, (int) Math.round(CreateIntegration.SPEED.get() * speedMult));
        int baseCapacity = (PufferfishItems.isHeavy(fish) ? CreateIntegration.HEAVY_CAPACITY
                : PufferfishItems.hasNetheriteCombat(fish) ? CreateIntegration.NETHERITE_CAPACITY : CreateIntegration.NORMAL_CAPACITY).get();
        int nextCapacity = Math.max(1, (int) Math.round(baseCapacity * capMult));
        if (contentsChanged || powered != nextPowered || configuredSpeed != nextSpeed || configuredCapacity != nextCapacity) {
            powered = nextPowered;
            configuredSpeed = nextSpeed;
            configuredCapacity = nextCapacity;
            updateGeneratedRotation();
            setChanged();
        }
    }

    /// Inserts fish or transfers water, preserving item data and refreshing the engine's output.
    public ItemInteractionResult useItem(Player player, InteractionHand hand) {
        if (player.isSpectator() || !player.mayBuild()) {
            return ItemInteractionResult.FAIL;
        }
        ItemStack held = player.getItemInHand(hand);
        boolean bucketFish = isFishBucket(held);
        if (fish.isEmpty() && (bucketFish || PufferfishItems.isPufferfish(held))) {
            if (!level.isClientSide()) {
                if (bucketFish) {
                    var entityTag = held.getOrDefault(DataComponents.BUCKET_ENTITY_DATA, CustomData.EMPTY).copyTag();
                    fish = fromBucket(held, entityTag, level.registryAccess());
                    entityTag.remove("Fish");
                    bucketEntityData = entityTag;
                    water = true;
                    player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, new ItemStack(Items.BUCKET)));
                } else {
                    fish = held.copyWithCount(1);
                    fish.remove(DataComponents.BUCKET_ENTITY_DATA);
                    bucketEntityData = new CompoundTag();
                    if (!player.getAbilities().instabuild) {
                        held.shrink(1);
                    }
                }
                refreshPower(true);
                level.playSound(null, worldPosition, SoundEvents.BUCKET_EMPTY_FISH, SoundSource.BLOCKS, 0.7F, 1.0F);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide());
        }
        if (!water && held.is(Items.WATER_BUCKET)) {
            if (!level.isClientSide()) {
                water = true;
                player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, new ItemStack(Items.BUCKET)));
                refreshPower(true);
                level.playSound(null, worldPosition, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.7F, 1.0F);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide());
        }
        if (water && held.is(Items.BUCKET) && (fish.isEmpty() || PufferfishItems.isPufferfish(fish))) {
            if (!level.isClientSide()) {
                ItemStack result = fish.isEmpty() ? new ItemStack(Items.WATER_BUCKET) : toBucket(fish, bucketEntityData, level.registryAccess());
                fish = ItemStack.EMPTY;
                bucketEntityData = new CompoundTag();
                water = false;
                player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, result));
                refreshPower(true);
                level.playSound(null, worldPosition, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 0.7F, 1.0F);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide());
        }
        // Consume incompatible fish and bucket interactions so they cannot throw or empty into the engine.
        if (bucketFish || PufferfishItems.isPufferfish(held) || held.is(Items.WATER_BUCKET) || held.is(Items.BUCKET)) {
            return ItemInteractionResult.sidedSuccess(level.isClientSide());
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    /// Recognizes vanilla and every registered material pufferfish bucket.
    private static boolean isFishBucket(ItemStack stack) {
        return stack.is(Items.PUFFERFISH_BUCKET)
                || stack.getItem() instanceof MobBucketItem && PufferfishVariant.of(stack) != null;
    }

    /// Reconstructs the complete fish item from a bucket, preserving genes, cultivation, records and dye without leaking bucket data.
    private static ItemStack fromBucket(ItemStack bucket, CompoundTag entityTag, HolderLookup.Provider registries) {
        if (entityTag.contains("Fish")) {
            var parsed = ItemStack.parseOptional(registries, entityTag.getCompound("Fish"));
            if (PufferfishItems.isPufferfish(parsed)) {
                var clean = parsed.copyWithCount(1);
                clean.remove(DataComponents.BUCKET_ENTITY_DATA);
                return clean;
            }
        }
        @Nullable var variant = PufferfishVariant.of(bucket);
        var result = variant == null || variant == PufferfishVariant.NORMAL
                ? new ItemStack(Items.PUFFERFISH)
                : variant.fish();
        @Nullable var customName = bucket.get(DataComponents.CUSTOM_NAME);
        if (customName != null) {
            result.set(DataComponents.CUSTOM_NAME, customName);
        }
        @Nullable var color = PufferfishColors.get(bucket);
        if (color != null && result.is(Items.PUFFERFISH)) {
            PufferfishColors.dye(result, color);
        }
        result.remove(DataComponents.BUCKET_ENTITY_DATA);
        return result;
    }

    /// Packages the stored fish back into its matching material bucket while restoring any extra entity tags.
    private static ItemStack toBucket(ItemStack stored, CompoundTag extraEntityTag, HolderLookup.Provider registries) {
        @Nullable var variant = PufferfishMobs.variant(stored);
        var bucket = new ItemStack(variant == null ? Items.PUFFERFISH_BUCKET : variant.bucket().get());
        var clean = stored.copyWithCount(1);
        clean.remove(DataComponents.BUCKET_ENTITY_DATA);
        var tag = extraEntityTag.copy();
        if (variant != null || !clean.getComponentsPatch().isEmpty()) {
            boolean hasNonColorData = clean.has(PufferfishPlease.CULTIVATION.get())
                    || clean.has(PufferfishPlease.GENES.get())
                    || clean.has(PufferfishPlease.DUEL_RECORD.get())
                    || clean.has(PufferfishPlease.MANAGED_DURABILITY.get())
                    || clean.has(DataComponents.MAX_DAMAGE)
                    || !clean.getEnchantments().isEmpty();
            if (hasNonColorData || variant != null) {
                tag.put("Fish", clean.save(registries));
            }
        }
        if (!tag.isEmpty()) {
            bucket.set(DataComponents.BUCKET_ENTITY_DATA, CustomData.of(tag));
        }
        @Nullable var color = PufferfishColors.get(clean);
        if (variant == null && color != null) {
            PufferfishColors.dye(bucket, color);
        }
        @Nullable var name = clean.get(DataComponents.CUSTOM_NAME);
        if (name != null) {
            bucket.set(DataComponents.CUSTOM_NAME, name);
        }
        return bucket;
    }

    /// Returns the stored fish to the player and stops generation without draining the tank.
    public InteractionResult takeFish(Player player) {
        if (fish.isEmpty() || player.isSpectator() || !player.mayBuild()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            ItemStack result = fish;
            fish = ItemStack.EMPTY;
            bucketEntityData = new CompoundTag();
            if (!player.addItem(result)) {
                player.drop(result, false);
            }
            refreshPower(true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    public void dropFish() {
        ItemStack result = fish;
        fish = ItemStack.EMPTY;
        bucketEntityData = new CompoundTag();
        Block.popResource(level, worldPosition, result);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        fish = ItemStack.parseOptional(registries, tag.getCompound("Fish"));
        if (!fish.isEmpty() && !PufferfishItems.isPufferfish(fish)) {
            fish = ItemStack.EMPTY;
        }
        if (!fish.isEmpty()) {
            fish.setCount(1);
            fish.remove(DataComponents.BUCKET_ENTITY_DATA);
        }
        bucketEntityData = tag.contains("BucketEntityData") ? tag.getCompound("BucketEntityData").copy() : new CompoundTag();
        water = tag.getBoolean("Water");
        powered = tag.getBoolean("Powered");
        configuredSpeed = tag.getInt("ConfiguredSpeed");
        configuredCapacity = tag.getInt("ConfiguredCapacity");
    }

    @Override
    public void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        if (!fish.isEmpty()) {
            tag.put("Fish", fish.save(registries));
        }
        if (!bucketEntityData.isEmpty()) {
            tag.put("BucketEntityData", bucketEntityData.copy());
        }
        tag.putBoolean("Water", water);
        tag.putBoolean("Powered", powered);
        tag.putInt("ConfiguredSpeed", configuredSpeed);
        tag.putInt("ConfiguredCapacity", configuredCapacity);
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
        super.addToGoggleTooltip(tooltip, sneaking);
        String status = fish.isEmpty() ? "empty" : !water ? "dry" : powered ? "stopped" : "running";
        tooltip.add(Component.translatable("gui.pufferfish_please.engine." + status).withStyle(ChatFormatting.GRAY));
        if (!fish.isEmpty()) {
            tooltip.add(fish.getHoverName().copy().withStyle(ChatFormatting.AQUA));
        }
        return true;
    }
}
