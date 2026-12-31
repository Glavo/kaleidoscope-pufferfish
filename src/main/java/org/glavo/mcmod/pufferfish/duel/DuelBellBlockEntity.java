// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.duel;

import java.util.Comparator;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.glavo.mcmod.pufferfish.genetics.PufferfishBreeding;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Block entity holding dual wager slots, registered fighters, selected duel ruleset and comparator phase.
@NotNullByDefault
public final class DuelBellBlockEntity extends BlockEntity {
    /// Scan radius in blocks for locating eligible fighters when ringing the bell.
    public static final double SCAN_RADIUS = 8.0;
    /// Celebration duration in ticks outputting comparator strength 15 after a win.
    public static final int CELEBRATION_TICKS = 60;

    /// Item wagered for the red corner.
    private ItemStack redWager = ItemStack.EMPTY;
    /// Item wagered for the blue corner.
    private ItemStack blueWager = ItemStack.EMPTY;
    /// Optionally registered red corner fighter UUID.
    @Nullable
    private UUID registeredRed;
    /// Optionally registered blue corner fighter UUID.
    @Nullable
    private UUID registeredBlue;
    /// Active match ID started by this bell, if any.
    @Nullable
    private UUID activeMatchId;
    /// Selected ruleset (COMBAT or SUMO).
    private PufferfishDuelMode mode = PufferfishDuelMode.COMBAT;
    /// Whether lethal combat mode is armed (requires config and strong redstone signal).
    private boolean lethal;
    /// Remaining ticks in the post-match celebration phase.
    private int celebrationTicks;

    /// Constructs a duel bell block entity.
    public DuelBellBlockEntity(BlockPos pos, BlockState state) {
        super(PufferfishDuelRegistry.DUEL_BELL_ENTITY.get(), pos, state);
    }

    /// Returns a read-only view of the red wager slot.
    public ItemStack redWager() {
        return redWager;
    }

    /// Returns a read-only view of the blue wager slot.
    public ItemStack blueWager() {
        return blueWager;
    }

    /// Returns the currently selected duel ruleset.
    public PufferfishDuelMode mode() {
        return mode;
    }

    /// Returns whether lethal combat is currently armed.
    public boolean lethal() {
        return lethal;
    }

    /// Registers a fighter UUID sent from a duel flag, reclaiming invalid slots and rolling forward when full.
    public void registerFromFlag(UUID fighterId, Player player) {
        if (level instanceof ServerLevel server) {
            if (!isRegisteredValid(server, registeredRed)) registeredRed = null;
            if (!isRegisteredValid(server, registeredBlue)) registeredBlue = null;
        }
        if (registeredRed == null || registeredRed.equals(fighterId)) {
            registeredRed = fighterId;
            player.displayClientMessage(Component.translatable("message.pufferfish_please.duel_bell_registered_red"), true);
        } else if (registeredBlue == null || registeredBlue.equals(fighterId)) {
            registeredBlue = fighterId;
            player.displayClientMessage(Component.translatable("message.pufferfish_please.duel_bell_registered_blue"), true);
        } else {
            registeredRed = registeredBlue;
            registeredBlue = fighterId;
            player.displayClientMessage(Component.translatable("message.pufferfish_please.duel_bell_registered_blue"), true);
        }
        changed();
    }

    /// Clears both registered duel corner slots.
    public void clearRegistrations(Player player) {
        registeredRed = null;
        registeredBlue = null;
        player.displayClientMessage(Component.translatable("message.pufferfish_please.duel_bell_cleared"), true);
        changed();
    }

    /// Checks whether a registered UUID still references a live pufferfish within arena range.
    private boolean isRegisteredValid(ServerLevel server, @Nullable UUID id) {
        if (id == null) return false;
        @Nullable var entity = server.getEntity(id);
        return entity instanceof Pufferfish fish && fish.isAlive()
                && fish.distanceToSqr(worldPosition.getCenter()) <= 32.0 * 32.0;
    }

    /// Deposits one item into the first open wager slot before a match begins.
    public boolean depositWager(ItemStack stack, Player player) {
        if (activeMatchId != null || stack.isEmpty()) return false;
        if (redWager.isEmpty()) {
            redWager = stack.copyWithCount(1);
            stack.consume(1, player);
            player.displayClientMessage(Component.translatable("message.pufferfish_please.duel_wager_red", redWager.getHoverName()), true);
            changed();
            return true;
        }
        if (blueWager.isEmpty()) {
            blueWager = stack.copyWithCount(1);
            stack.consume(1, player);
            player.displayClientMessage(Component.translatable("message.pufferfish_please.duel_wager_blue", blueWager.getHoverName()), true);
            changed();
            return true;
        }
        return false;
    }

    /// Withdraws the latest wagered item while no match is active.
    public boolean withdrawWager(Player player) {
        if (activeMatchId != null) return false;
        if (!blueWager.isEmpty()) {
            var returned = blueWager;
            blueWager = ItemStack.EMPTY;
            giveOrDrop(player, returned);
            changed();
            return true;
        }
        if (!redWager.isEmpty()) {
            var returned = redWager;
            redWager = ItemStack.EMPTY;
            giveOrDrop(player, returned);
            changed();
            return true;
        }
        return false;
    }

    /// Cycles between COMBAT, SUMO, and optional strongly powered lethal combat modes.
    public void cycleMode(ServerLevel level, Player player) {
        if (activeMatchId != null) return;
        boolean allowLethal = PufferfishDuelConfig.value(PufferfishDuelConfig.ALLOW_LETHAL_DUELS)
                && level.hasNeighborSignal(worldPosition);
        if (mode == PufferfishDuelMode.COMBAT && !lethal) {
            mode = PufferfishDuelMode.SUMO;
        } else if (mode == PufferfishDuelMode.SUMO && allowLethal) {
            mode = PufferfishDuelMode.COMBAT;
            lethal = true;
        } else {
            mode = PufferfishDuelMode.COMBAT;
            lethal = false;
        }
        level.playSound(null, worldPosition,
                lethal ? SoundEvents.NOTE_BLOCK_BASS.value() : SoundEvents.NOTE_BLOCK_CHIME.value(),
                SoundSource.BLOCKS, 0.8F, lethal ? 0.6F : 1.2F);
        player.displayClientMessage(Component.translatable(
                lethal ? "message.pufferfish_please.duel_mode_lethal" : "message.pufferfish_please.duel_mode_switched",
                mode.displayName()), true);
        changed();
    }

    /// Rings the bell and attempts to start a match with registered or nearby adult aquatic pufferfish.
    public boolean ring(ServerLevel level, @Nullable Player ringer) {
        if (activeMatchId != null || !PufferfishDuelConfig.value(PufferfishDuelConfig.ENABLED)) return false;
        var candidates = level.getEntitiesOfClass(Pufferfish.class, new AABB(worldPosition).inflate(SCAN_RADIUS),
                fish -> fish.isAlive() && fish.isInWaterOrBubble()
                        && !PufferfishBreeding.isJuvenile(fish)
                        && !PufferfishDuels.isDueling(fish));
        @Nullable Pufferfish red = findRegistered(level, registeredRed, candidates);
        @Nullable Pufferfish blue = findRegistered(level, registeredBlue, candidates);
        if (red != null && red == blue) blue = null;

        candidates.sort(Comparator.comparingDouble(fish -> fish.distanceToSqr(worldPosition.getCenter())));
        for (var candidate : candidates) {
            if (red == null && candidate != blue) red = candidate;
            else if (blue == null && candidate != red) blue = candidate;
            if (red != null && blue != null) break;
        }

        if (red == null || blue == null) {
            if (ringer != null) {
                ringer.displayClientMessage(Component.translatable("message.pufferfish_please.duel_need_two"), true);
            }
            return false;
        }

        boolean armedLethal = lethal
                && PufferfishDuelConfig.value(PufferfishDuelConfig.ALLOW_LETHAL_DUELS)
                && level.hasNeighborSignal(worldPosition);
        @Nullable var match = PufferfishDuelManager.start(level, red, blue, mode, armedLethal, worldPosition);
        if (match == null) return false;
        activeMatchId = match.id;
        celebrationTicks = 0;
        setPhase(level, 1);
        changed();
        return true;
    }

    /// Advances active match phase transitions and post-match celebration comparator timers.
    public static void serverTick(Level level, BlockPos pos, BlockState state, DuelBellBlockEntity entity) {
        if (!(level instanceof ServerLevel server)) return;
        if (entity.activeMatchId != null) {
            @Nullable var match = PufferfishDuelManager.match(server, entity.activeMatchId);
            if (match == null) {
                entity.activeMatchId = null;
                if (entity.celebrationTicks <= 0) entity.setPhase(server, 0);
                entity.changed();
            } else {
                int targetPhase = match.countdownTicks > 0 ? 1 : 2;
                if (state.getValue(DuelBellBlock.PHASE) != targetPhase) {
                    entity.setPhase(server, targetPhase);
                }
            }
        } else if (entity.celebrationTicks > 0) {
            entity.celebrationTicks--;
            if (entity.celebrationTicks == 0) {
                entity.setPhase(server, 0);
                entity.changed();
            }
        } else if (state.getValue(DuelBellBlock.PHASE) != 0) {
            entity.setPhase(server, 0);
            entity.changed();
        }
    }

    /// Handles match completion callbacks from the duel manager, paying out double wagers on decisive wins.
    static void handleOutcome(ServerLevel level, BlockPos pos, int winnerCorner, boolean drawOrAborted) {
        if (!(level.getBlockEntity(pos) instanceof DuelBellBlockEntity bell)) return;
        bell.activeMatchId = null;
        if (!drawOrAborted && winnerCorner != 0) {
            if (!bell.redWager.isEmpty() || !bell.blueWager.isEmpty()) {
                double x = pos.getX() + 0.5;
                double y = pos.getY() + 1.1;
                double z = pos.getZ() + 0.5;
                if (!bell.redWager.isEmpty()) {
                    var drop = new ItemEntity(level, x, y, z, bell.redWager);
                    drop.setDefaultPickUpDelay();
                    level.addFreshEntity(drop);
                    bell.redWager = ItemStack.EMPTY;
                }
                if (!bell.blueWager.isEmpty()) {
                    var drop = new ItemEntity(level, x, y, z, bell.blueWager);
                    drop.setDefaultPickUpDelay();
                    level.addFreshEntity(drop);
                    bell.blueWager = ItemStack.EMPTY;
                }
            }
            level.sendParticles(ParticleTypes.FIREWORK, pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5,
                    12, 0.3, 0.3, 0.3, 0.06);
            bell.celebrationTicks = CELEBRATION_TICKS;
            bell.setPhase(level, 3);
        } else {
            // Draws and aborts leave wager items safely stored for withdrawal.
            bell.celebrationTicks = 0;
            bell.setPhase(level, 0);
        }
        bell.changed();
    }

    /// Returns a registered fighter only if it is eligible in the current scan pool.
    @Nullable
    private static Pufferfish findRegistered(ServerLevel level, @Nullable UUID id, java.util.List<Pufferfish> pool) {
        if (id == null) return null;
        @Nullable var entity = level.getEntity(id);
        if (entity instanceof Pufferfish fish && pool.contains(fish)) return fish;
        return null;
    }

    /// Returns an item to the player inventory, dropping any overflow beside them.
    private static void giveOrDrop(Player player, ItemStack stack) {
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    /// Updates block phase and notifies comparators when changed.
    private void setPhase(ServerLevel level, int phase) {
        var state = getBlockState();
        if (state.getValue(DuelBellBlock.PHASE) != phase) {
            level.setBlock(worldPosition, state.setValue(DuelBellBlock.PHASE, phase), Block.UPDATE_CLIENTS);
            level.updateNeighbourForOutputSignal(worldPosition, state.getBlock());
        }
    }

    /// Marks the entity dirty and synchronizes state to nearby clients.
    private void changed() {
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!redWager.isEmpty()) tag.put("RedWager", redWager.save(registries));
        if (!blueWager.isEmpty()) tag.put("BlueWager", blueWager.save(registries));
        if (registeredRed != null) tag.putUUID("RegisteredRed", registeredRed);
        if (registeredBlue != null) tag.putUUID("RegisteredBlue", registeredBlue);
        tag.putString("Mode", mode.getSerializedName());
        tag.putBoolean("Lethal", lethal);
        tag.putInt("CelebrationTicks", celebrationTicks);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        redWager = tag.contains("RedWager") ? ItemStack.parseOptional(registries, tag.getCompound("RedWager")) : ItemStack.EMPTY;
        blueWager = tag.contains("BlueWager") ? ItemStack.parseOptional(registries, tag.getCompound("BlueWager")) : ItemStack.EMPTY;
        registeredRed = tag.hasUUID("RegisteredRed") ? tag.getUUID("RegisteredRed") : null;
        registeredBlue = tag.hasUUID("RegisteredBlue") ? tag.getUUID("RegisteredBlue") : null;
        @Nullable var parsedMode = PufferfishDuelMode.byName(tag.getString("Mode"));
        mode = parsedMode == null ? PufferfishDuelMode.COMBAT : parsedMode;
        lethal = tag.getBoolean("Lethal");
        celebrationTicks = Math.max(0, Math.min(CELEBRATION_TICKS, tag.getInt("CelebrationTicks")));
        activeMatchId = null;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
