// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BannerPatternItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;

/// Registers the citadel's permanent fixtures, bell encounter and portable rewards.
@NotNullByDefault
public final class SovereignBlocks {
    /// Blocks owned by the citadel.
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(PufferfishPlease.MODID);
    /// Collectible items from the encounter.
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(PufferfishPlease.MODID);
    /// The bell is the only natural source of this entity.
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, PufferfishPlease.MODID);
    /// A lever for breaking the leviathan's guard while it holds its breath.
    static final DeferredBlock<Block> VANE = BLOCKS.registerBlock("sovereign_vane", SovereignVaneBlock::new,
            fixture().lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 15 : 4));
    /// The fixed challenge bell in the northern approach.
    static final DeferredBlock<Block> BELL = BLOCKS.registerBlock("broken_gill_bell", BrokenGillBellBlock::new,
            fixture().noOcclusion().lightLevel(state -> 11));
    /// A miniature of the breathing guardian, suitable for placement underwater.
    public static final DeferredBlock<Block> TROPHY = BLOCKS.registerBlock("leviathan_effigy", LeviathanEffigyBlock::new,
            BlockBehaviour.Properties.of().strength(1.5F, 6).noOcclusion().sound(SoundType.COPPER)
                    .lightLevel(state -> 6 + state.getValue(BlockStateProperties.AGE_2) * 4));
    /// Unlocks the Copper Halo design in a loom without consuming the pattern.
    public static final DeferredItem<BannerPatternItem> PATTERN = ITEMS.registerItem("copper_halo_banner_pattern",
            properties -> new BannerPatternItem(TagKey.create(Registries.BANNER_PATTERN,
                    PufferfishPlease.id("pattern_item/copper_halo")), properties),
            new Item.Properties().stacksTo(1).rarity(Rarity.EPIC));
    /// The living counterpart of the five-crowned statue.
    public static final DeferredHolder<EntityType<?>, EntityType<PelagicLeviathan>> LEVIATHAN =
            ENTITIES.register("pelagic_leviathan", () -> EntityType.Builder.of(PelagicLeviathan::new, MobCategory.MONSTER)
                    .sized(5, 5).clientTrackingRange(8).updateInterval(2)
                    .build(PufferfishPlease.id("pelagic_leviathan").toString()));

    /// Static registrations only.
    private SovereignBlocks() {}

    /// Keep the bell and vanes available to later challengers.
    private static BlockBehaviour.Properties fixture() {
        return BlockBehaviour.Properties.of().strength(-1, 3600000).sound(SoundType.COPPER)
                .pushReaction(PushReaction.BLOCK).noLootTable();
    }

    /// Binds all encounter content to the same mod bus as the dimension.
    static void register(IEventBus bus) {
        ITEMS.registerSimpleBlockItem(TROPHY);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        bus.addListener(SovereignBlocks::attributes);
    }

    /// Supplies attributes before worlds can instantiate a leviathan.
    private static void attributes(EntityAttributeCreationEvent event) {
        event.put(LEVIATHAN.get(), PelagicLeviathan.attributes().build());
    }
}
