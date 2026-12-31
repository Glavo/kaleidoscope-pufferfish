// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import java.util.ArrayList;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.advancements.critereon.PlayerTrigger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.glavo.mcmod.pufferfish.entity.MaterialPufferfish;
import org.glavo.mcmod.pufferfish.entity.PufferfishFlailHead;
import org.glavo.mcmod.pufferfish.entity.ThrownPufferfish;

public final class PufferfishAdvancements {
    private static final DeferredRegister<CriterionTrigger<?>> TRIGGERS = DeferredRegister.create(Registries.TRIGGER_TYPE, PufferfishPlease.MODID);
    public static final DeferredHolder<CriterionTrigger<?>, PlayerTrigger> WAX_PUFFERFISH = TRIGGERS.register("wax_pufferfish", PlayerTrigger::new);
    /// Granted when the player restores fish durability with a pump.
    public static final DeferredHolder<CriterionTrigger<?>, PlayerTrigger> INFLATE_PUFFERFISH = TRIGGERS.register("inflate_pufferfish", PlayerTrigger::new);
    public static final DeferredHolder<CriterionTrigger<?>, PlayerTrigger> RESTORE_ANCIENT_CONDUIT = TRIGGERS.register("restore_ancient_conduit", PlayerTrigger::new);
    public static final DeferredHolder<CriterionTrigger<?>, PlayerTrigger> KILLED_BY_HEAVY_PUFFERFISH = TRIGGERS.register("killed_by_heavy_pufferfish", PlayerTrigger::new);
    public static final DeferredHolder<CriterionTrigger<?>, PlayerTrigger> EQUIP_CAT_ARMOR = TRIGGERS.register("equip_cat_armor", PlayerTrigger::new);
    public static final DeferredHolder<CriterionTrigger<?>, PlayerTrigger> KILL_WITH_PUFFERFISH = TRIGGERS.register("kill_with_pufferfish", PlayerTrigger::new);
    public static final DeferredHolder<CriterionTrigger<?>, PlayerTrigger> REACH_LEVEL_1 = TRIGGERS.register("reach_level_1", PlayerTrigger::new);
    public static final DeferredHolder<CriterionTrigger<?>, PlayerTrigger> REACH_LEVEL_5 = TRIGGERS.register("reach_level_5", PlayerTrigger::new);
    public static final DeferredHolder<CriterionTrigger<?>, PlayerTrigger> REACH_LEVEL_10 = TRIGGERS.register("reach_level_10", PlayerTrigger::new);
    /// Granted when all four wheel slots of a pufferfish chariot are filled.
    public static final DeferredHolder<CriterionTrigger<?>, PlayerTrigger> CHARIOT_EQUIP_FULL = TRIGGERS.register("chariot_equip_full", PlayerTrigger::new);
    /// Granted when a driver kills an enemy by ramming it with a pufferfish chariot.
    public static final DeferredHolder<CriterionTrigger<?>, PlayerTrigger> CHARIOT_RAM_KILL = TRIGGERS.register("chariot_ram_kill", PlayerTrigger::new);
    /// Granted when overpumping bursts and ejects a chariot wheel.
    public static final DeferredHolder<CriterionTrigger<?>, PlayerTrigger> CHARIOT_TIRE_BURST = TRIGGERS.register("chariot_tire_burst", PlayerTrigger::new);
    /// Granted when a player is defeated by a falling volatile rain pufferfish.
    public static final DeferredHolder<CriterionTrigger<?>, PlayerTrigger> STRUCK_BY_RAIN_FISH = TRIGGERS.register("struck_by_rain_fish", PlayerTrigger::new);
    /// Granted when a pufferfish advances in rank during Starlight Tide.
    public static final DeferredHolder<CriterionTrigger<?>, PlayerTrigger> STARLIGHT_BREAKTHROUGH = TRIGGERS.register("starlight_breakthrough", PlayerTrigger::new);
    /// Granted when the player first lifts off inside a pufferfish balloon.
    public static final DeferredHolder<CriterionTrigger<?>, PlayerTrigger> BALLOON_FLIGHT = TRIGGERS.register("balloon_flight", PlayerTrigger::new);
    /// Granted when overpumping bursts and ejects a balloon envelope.
    public static final DeferredHolder<CriterionTrigger<?>, PlayerTrigger> BALLOON_BURST = TRIGGERS.register("balloon_burst", PlayerTrigger::new);
    /// Granted when a heavy pufferfish balloon dives underwater as a bathyscaphe.
    public static final DeferredHolder<CriterionTrigger<?>, PlayerTrigger> BALLOON_BATHYSCAPHE = TRIGGERS.register("balloon_bathyscaphe", PlayerTrigger::new);

    private PufferfishAdvancements() {}

    /// Awards only ranks crossed in this player's breakthrough, including consecutive promotions.
    public static void promoted(ServerPlayer player, PufferfishLevel previous, PufferfishLevel current) {
        if (previous.compareTo(PufferfishLevel.LEVEL_1) < 0 && current.compareTo(PufferfishLevel.LEVEL_1) >= 0) REACH_LEVEL_1.get().trigger(player);
        if (previous.compareTo(PufferfishLevel.LEVEL_5) < 0 && current.compareTo(PufferfishLevel.LEVEL_5) >= 0) REACH_LEVEL_5.get().trigger(player);
        if (previous.compareTo(PufferfishLevel.LEVEL_10) < 0 && current.compareTo(PufferfishLevel.LEVEL_10) >= 0) REACH_LEVEL_10.get().trigger(player);
        if (org.glavo.mcmod.pufferfish.weather.PufferfishWeather.isActive(player.level(),
                org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType.STARLIGHT_TIDE)) {
            STARLIGHT_BREAKTHROUGH.get().trigger(player);
        }
    }

    public static void register(IEventBus bus) {
        TRIGGERS.register(bus);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PufferfishAdvancements::placedFrame);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PufferfishAdvancements::killedByHeavyPufferfish);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PufferfishAdvancements::killedWithPufferfish);
    }

    private static void killedWithPufferfish(LivingDeathEvent event) {
        var victim = event.getEntity();
        var source = event.getSource();
        if (event.isCanceled() || !(victim instanceof Enemy) || !(source.getEntity() instanceof ServerPlayer player)) return;
        var direct = source.getDirectEntity();
        boolean melee = source.is(DamageTypes.PLAYER_ATTACK) && direct == player && PufferfishItems.isWeapon(player.getMainHandItem());
        boolean projectile = source.is(ThrownPufferfish.DAMAGE_TYPE)
                && (direct instanceof ThrownPufferfish || direct instanceof PufferfishFlailHead);
        boolean chariotRam = source.is(PufferfishChariots.RAM_DAMAGE_TYPE)
                && direct instanceof org.glavo.mcmod.pufferfish.entity.PufferfishChariot;
        if (!melee && !projectile && !chariotRam) return;
        // Credit only deaths that remain valid after all death listeners have run.
        player.server.tell(new TickTask(player.server.getTickCount(), () -> {
            if (!event.isCanceled() && victim.isDeadOrDying()) {
                if (chariotRam) CHARIOT_RAM_KILL.get().trigger(player);
                else KILL_WITH_PUFFERFISH.get().trigger(player);
            }
        }));
    }

    private static void killedByHeavyPufferfish(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.isCanceled()) return;
        var source = event.getSource();
        boolean attacked = source.is(DamageTypes.MOB_ATTACK)
                && source.getDirectEntity() instanceof MaterialPufferfish fish && fish.fish().is(PufferfishItems.HEAVY.get());
        boolean crushed = source.is(DamageTypes.FALLING_ANVIL)
                && source.getDirectEntity() instanceof FallingBlockEntity falling
                && falling.getBlockState().getBlock() instanceof HeavyPufferfishBlock;
        if (!attacked && !crushed) return;
        // Death can still be canceled by another listener.
        player.server.tell(new TickTask(player.server.getTickCount(), () -> {
            if (!event.isCanceled() && player.isDeadOrDying()) KILLED_BY_HEAVY_PUFFERFISH.get().trigger(player);
        }));
    }

    private static void placedFrame(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.isCanceled()) return;
        var level = player.serverLevel();
        var placedPos = event.getPos().immutable();
        var placed = event.getPlacedBlock();
        if (!placed.is(PufferfishConduitBlockEntity.ANCIENT_FRAME) && !placed.isConduitFrame(level, placedPos, placedPos)) return;
        var previous = event.getBlockSnapshot().getState();
        // Wait until placement listeners have finished so canceled placements cannot grant progress.
        level.getServer().tell(new TickTask(level.getServer().getTickCount(), () -> {
            if (event.isCanceled() || player.isRemoved() || player.level() != level) return;
            for (var pos : BlockPos.betweenClosed(placedPos.offset(-2, -2, -2), placedPos.offset(2, 2, 2))) {
                if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof PufferfishConduitBlockEntity core) || !core.isAncient()) continue;
                if (previous.is(PufferfishConduitBlockEntity.ANCIENT_FRAME) || previous.isConduitFrame(level, placedPos, pos)) continue;
                var frame = new ArrayList<BlockPos>();
                if (PufferfishConduitBlockEntity.updateFrame(level, pos, frame) && frame.size() == 42 && frame.contains(placedPos)) {
                    RESTORE_ANCIENT_CONDUIT.get().trigger(player);
                    return;
                }
            }
        }));
    }
}
