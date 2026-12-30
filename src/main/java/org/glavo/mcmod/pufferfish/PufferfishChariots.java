// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.glavo.mcmod.pufferfish.entity.PufferfishChariot;
import org.jetbrains.annotations.NotNullByDefault;

/// Registers the four-wheel pufferfish chariot entity, item, tags, damage type, and dispenser behavior.
@NotNullByDefault
public final class PufferfishChariots {
    /// Entity registry holder for the chariot.
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, PufferfishPlease.MODID);
    /// Item registry holder for the chariot chassis.
    private static final DeferredRegister.Items ITEMS =
            DeferredRegister.createItems(PufferfishPlease.MODID);

    /// Damage type used when a moving chariot rams a living entity.
    public static final ResourceKey<DamageType> RAM_DAMAGE_TYPE =
            ResourceKey.create(Registries.DAMAGE_TYPE, PufferfishPlease.id("chariot_ram"));
    /// Block tag defining weak decorative blocks that reinforced wheels may crush at high speed.
    public static final TagKey<Block> CRUSHABLE_BLOCKS =
            TagKey.create(Registries.BLOCK, PufferfishPlease.id("chariot_crushable"));

    /// The pufferfish chariot entity type.
    public static final DeferredHolder<EntityType<?>, EntityType<PufferfishChariot>> ENTITY =
            ENTITIES.register("pufferfish_chariot", () -> EntityType.Builder.<PufferfishChariot>of(
                    PufferfishChariot::new, MobCategory.MISC)
                    .sized(1.6F, 1.15F)
                    .eyeHeight(0.95F)
                    .clientTrackingRange(10)
                    .updateInterval(1)
                    .build(PufferfishPlease.id("pufferfish_chariot").toString()));

    /// The deployable pufferfish chariot chassis item.
    public static final DeferredItem<PufferfishChariotItem> ITEM =
            ITEMS.register("pufferfish_chariot", () -> new PufferfishChariotItem(new Item.Properties().stacksTo(1)));

    /// Prevents instantiation of the registration holder.
    private PufferfishChariots() {}

    /// Registers chariot registries and event listeners onto the mod and game buses.
    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
        ITEMS.register(bus);
        bus.addListener(PufferfishChariots::setup);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PufferfishChariots::pickupExperience);
    }

    /// Registers dispenser placement behavior during common setup.
    private static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> DispenserBlockRegistry.register());
    }

    /// Shares driver-collected experience orbs with equipped awakened and Mending wheels when enabled.
    private static void pickupExperience(PlayerXpEvent.PickupXp event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player)) return;
        if (!(player.getVehicle() instanceof PufferfishChariot chariot) || chariot.getControllingPassenger() != player) return;
        if (!PufferfishChariotConfig.value(PufferfishChariotConfig.SHARE_EXPERIENCE_WITH_WHEELS)) return;
        int amount = event.getOrb().getValue();
        if (amount <= 0) return;
        player.server.tell(new TickTask(player.server.getTickCount(), () -> {
            if (!event.isCanceled() && !chariot.isRemoved()) {
                chariot.absorbExperience(player, amount);
            }
        }));
    }

    /// Isolated helper so dispenser registration runs strictly inside common setup work.
    private static final class DispenserBlockRegistry {
        /// Prevents instantiation.
        private DispenserBlockRegistry() {}

        /// Registers the chariot dispenser behavior.
        private static void register() {
            net.minecraft.world.level.block.DispenserBlock.registerBehavior(ITEM.get(), new PufferfishChariotItem.Dispenser());
        }
    }
}
