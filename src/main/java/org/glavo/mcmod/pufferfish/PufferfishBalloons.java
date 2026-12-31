// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.DispenserBlock;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.glavo.mcmod.pufferfish.entity.BalloonHull;
import org.glavo.mcmod.pufferfish.entity.PufferfishBalloon;
import org.jetbrains.annotations.NotNullByDefault;

/// Registers the pufferfish balloon entity, basket item, dispenser behavior, and rider listeners.
@NotNullByDefault
public final class PufferfishBalloons {
    /// Entity registry holder for the hot-air balloon.
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, PufferfishPlease.MODID);
    /// Item registry holder for the deployable balloon basket.
    private static final DeferredRegister.Items ITEMS =
            DeferredRegister.createItems(PufferfishPlease.MODID);

    /// The pufferfish balloon entity type.
    public static final DeferredHolder<EntityType<?>, EntityType<PufferfishBalloon>> ENTITY =
            ENTITIES.register("pufferfish_balloon", () -> EntityType.Builder.<PufferfishBalloon>of(
                    PufferfishBalloon::new, MobCategory.MISC)
                    .sized(BalloonHull.EMPTY.width(), BalloonHull.RIM)
                    .eyeHeight(BalloonHull.RIM)
                    .clientTrackingRange(12)
                    .updateInterval(1)
                    .build(PufferfishPlease.id("pufferfish_balloon").toString()));

    /// The deployable pufferfish balloon basket item.
    public static final DeferredItem<PufferfishBalloonItem> ITEM =
            ITEMS.register("pufferfish_balloon", () -> new PufferfishBalloonItem(new Item.Properties().stacksTo(1)));

    /// Prevents instantiation of the registration holder.
    private PufferfishBalloons() {}

    /// Registers balloon registries and event listeners onto the mod and game buses.
    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
        ITEMS.register(bus);
        bus.addListener(PufferfishBalloons::setup);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PufferfishBalloons::pickupExperience);
        NeoForge.EVENT_BUS.addListener(PufferfishBalloons::reduceBathyscapheDamage);
    }

    /// Registers dispenser deployment behavior during common setup.
    private static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(DispenserRegistry::register);
    }

    /// Shares pilot-collected experience orbs with awakened or Mending balloon fish when enabled.
    private static void pickupExperience(PlayerXpEvent.PickupXp event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player)) return;
        if (!(player.getVehicle() instanceof PufferfishBalloon balloon) || balloon.getControllingPassenger() != player) return;
        if (!PufferfishBalloonConfig.value(PufferfishBalloonConfig.SHARE_EXPERIENCE_WITH_BALLOON)) return;
        int amount = event.getOrb().getValue();
        if (amount <= 0) return;
        player.server.tell(new TickTask(player.server.getTickCount(), () -> {
            if (!event.isCanceled() && !balloon.isRemoved()) {
                balloon.absorbExperience(player, amount);
            }
        }));
    }

    /// Grants 40% damage reduction to passengers submerged inside a heavy bathyscaphe balloon.
    private static void reduceBathyscapheDamage(LivingDamageEvent.Pre event) {
        var entity = event.getEntity();
        if (entity.getVehicle() instanceof PufferfishBalloon balloon && balloon.isSubmergedBathyscaphe()) {
            event.setNewDamage(event.getNewDamage() * 0.60F);
        }
    }

    /// Isolated helper so dispenser registration runs strictly inside common setup work.
    private static final class DispenserRegistry {
        /// Prevents instantiation.
        private DispenserRegistry() {}

        /// Registers the balloon dispenser behavior.
        private static void register() {
            DispenserBlock.registerBehavior(ITEM.get(), new PufferfishBalloonItem.Dispenser());
        }
    }
}
