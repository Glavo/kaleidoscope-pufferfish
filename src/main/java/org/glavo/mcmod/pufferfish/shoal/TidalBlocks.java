// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;

/// Registers the Return Hall puzzle, its harvest and the currents players can build at home.
@NotNullByDefault
public final class TidalBlocks {
    /// Hall fixtures and transplantable blocks.
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(PufferfishPlease.MODID);
    /// The two portable blocks and their crafting ingredient.
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(PufferfishPlease.MODID);
    /// The reward from a ripe return coral.
    public static final DeferredItem<Item> GILL_PLATE = ITEMS.registerSimpleItem("gill_plate");
    /// Directional water jets that reverse under redstone power.
    public static final DeferredBlock<Block> TIDAL_GILL_BRICKS = BLOCKS.registerBlock("tidal_gill_bricks",
            GillBrickBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.PRISMARINE_BRICKS));
    /// A transplantable coral that opens on the outgoing tide.
    public static final DeferredBlock<Block> TIDE_FAN_CORAL = BLOCKS.registerBlock("tide_fan_coral",
            TideFanCoralBlock::new, BlockBehaviour.Properties.of().noCollission().instabreak().sound(SoundType.WET_GRASS)
                    .lightLevel(state -> state.getValue(BlockStateProperties.OPEN) ? 12 : 4).pushReaction(PushReaction.DESTROY));
    /// Fixed vanes belong to the hall and cannot be taken home.
    static final DeferredBlock<Block> RETURN_VANE = BLOCKS.registerBlock("return_vane", ReturnVaneBlock::new,
            fixture().lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 14 : 3));
    /// The permanent harvest point above the final vane.
    static final DeferredBlock<Block> RETURN_CORAL = BLOCKS.registerBlock("return_coral", ReturnCoralBlock::new,
            fixture().noCollission().lightLevel(state -> state.getValue(BlockStateProperties.AGE_2) == 2 ? 15 : 5));

    /// No instances.
    private TidalBlocks() {}

    /// Shared hall mechanisms remain in place after activation or harvesting.
    private static BlockBehaviour.Properties fixture() {
        return BlockBehaviour.Properties.of().strength(-1.0F, 3600000.0F).sound(SoundType.COPPER)
                .pushReaction(PushReaction.BLOCK).noLootTable();
    }

    /// Returns an unlocked vane pointing along the given axis.
    public static BlockState vane(Direction direction) {
        return RETURN_VANE.get().defaultBlockState().setValue(BlockStateProperties.FACING, direction);
    }

    /// Returns a closed fan for planting on a solid submerged surface.
    public static BlockState coral() {
        return TIDE_FAN_CORAL.get().defaultBlockState();
    }

    /// Returns the dormant reward coral for a new Return Hall.
    public static BlockState rewardCoral() {
        return RETURN_CORAL.get().defaultBlockState();
    }

    /// Installs the block and item registrations and checks currents only around swimmers.
    public static void register(IEventBus modBus) {
        ITEMS.registerSimpleBlockItem(TIDAL_GILL_BRICKS);
        ITEMS.registerSimpleBlockItem(TIDE_FAN_CORAL);
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        NeoForge.EVENT_BUS.addListener(GillBrickBlock::swim);
    }
}
