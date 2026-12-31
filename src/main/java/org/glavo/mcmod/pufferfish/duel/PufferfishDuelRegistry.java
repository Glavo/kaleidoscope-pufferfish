// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.duel;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;

/// Registers the duel flag item, arena bell block and bell block entity.
@NotNullByDefault
public final class PufferfishDuelRegistry {
    /// Block deferred register for duel arena blocks.
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(PufferfishPlease.MODID);
    /// Item deferred register for duel tools and block items.
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(PufferfishPlease.MODID);
    /// Block entity deferred register for duel arena bells.
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, PufferfishPlease.MODID);

    /// Two-step flag item selecting red and blue pufferfish for sparring matches or bell registration.
    public static final DeferredItem<PufferfishDuelFlagItem> DUEL_FLAG = ITEMS.register("pufferfish_duel_flag",
            () -> new PufferfishDuelFlagItem(new Item.Properties().stacksTo(1)));
    /// Waterloggable arena bell hosting dual-slot wagers, mode switching and redstone triggers.
    public static final DeferredBlock<DuelBellBlock> DUEL_BELL = BLOCKS.registerBlock("pufferfish_duel_bell",
            DuelBellBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.GOLD)
                    .strength(2.5F, 6.0F)
                    .sound(SoundType.METAL)
                    .noOcclusion()
                    .requiresCorrectToolForDrops()
                    .pushReaction(PushReaction.BLOCK));
    /// Block item for the pufferfish duel bell.
    public static final DeferredItem<BlockItem> DUEL_BELL_ITEM = ITEMS.registerSimpleBlockItem(DUEL_BELL);
    /// Block entity type managing duel bell wagers, registered fighters and comparator phase.
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DuelBellBlockEntity>> DUEL_BELL_ENTITY =
            BLOCK_ENTITIES.register("pufferfish_duel_bell", () ->
                    BlockEntityType.Builder.of(DuelBellBlockEntity::new, DUEL_BELL.get()).build(null));

    /// Static registry holder.
    private PufferfishDuelRegistry() {}

    /// Registers duel blocks, items, block entities and binds the bell outcome callback.
    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        PufferfishDuelManager.setOutcomeListener(DuelBellBlockEntity::handleOutcome);
    }
}
