// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.entity;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.glavo.mcmod.pufferfish.CopperPufferfish;
import org.glavo.mcmod.pufferfish.PufferfishAdvancements;
import org.glavo.mcmod.pufferfish.PufferfishBlocks;
import org.glavo.mcmod.pufferfish.PufferfishChariotConfig;
import org.glavo.mcmod.pufferfish.PufferfishChariotItem;
import org.glavo.mcmod.pufferfish.PufferfishChariots;
import org.glavo.mcmod.pufferfish.PufferfishCombat;
import org.glavo.mcmod.pufferfish.PufferfishDurability;
import org.glavo.mcmod.pufferfish.PufferfishEnchantments;
import org.glavo.mcmod.pufferfish.PufferfishItems;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.PufferfishPumpBlockEntity;
import org.glavo.mcmod.pufferfish.PufferfishPumpItem;
import org.glavo.mcmod.pufferfish.PufferfishSize;
import org.glavo.mcmod.pufferfish.PufferfishSkinBlock;
import org.glavo.mcmod.pufferfish.RadiantNightVision;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/// A four-wheel chariot powered by hot-swappable pufferfish wheels.
@NotNullByDefault
public final class PufferfishChariot extends VehicleEntity {
    /// Slot index for the front-left wheel.
    public static final int FRONT_LEFT = 0;
    /// Slot index for the front-right wheel.
    public static final int FRONT_RIGHT = 1;
    /// Slot index for the rear-left wheel.
    public static final int REAR_LEFT = 2;
    /// Slot index for the rear-right wheel.
    public static final int REAR_RIGHT = 3;
    /// Total number of wheel slots.
    public static final int WHEEL_COUNT = ChariotSpecs.SLOT_COUNT;
    /// Pressure level at which a full-durability wheel bursts and ejects.
    public static final int BURST_PRESSURE = PufferfishPumpBlockEntity.BURST_PRESSURE;
    /// Ticks before excess pressure begins venting down.
    private static final int RELEASE_DELAY = 40;
    /// Ticks between successive vents after venting begins.
    private static final int RELEASE_INTERVAL = 20;
    /// Duration of the active puff-jet boost state in ticks.
    private static final int BOOST_DURATION_TICKS = 12;
    /// Fraction of incoming damage transmitted to the chassis outside direct player attacks.
    private static final float CHASSIS_DAMAGE_MULTIPLIER = 0.25F;
    /// Two full hits reach the vanilla vehicle damage limit without exceeding it.
    private static final float MAX_MELEE_DAMAGE = 2.0F;
    /// Base horizontal width of the chariot collision box.
    private static final float BASE_WIDTH = 2.4F;
    /// Uniform visual scale applied to the chassis geometry.
    public static final float CHASSIS_SCALE = 1.5F;
    /// Base visual scale multiplier applied to equipped pufferfish wheels before cultivation scaling.
    public static final float BASE_WHEEL_SCALE = 1.5F;
    /// Base local lateral offset of each wheel axle from the chassis center.
    public static final float WHEEL_BASE_X = 1.30F;
    /// Base local longitudinal offset of each wheel axle from the chassis center.
    public static final float WHEEL_BASE_Z = 1.08F;
    /// Center of the right exhaust opening in unscaled model pixels. The left opening mirrors X.
    public static final Vec3 EXHAUST = new Vec3(4.85, 9.4, -16.1);
    /// Maximum wheel steering angle in degrees for the front axle.
    public static final float MAX_STEER_DEGREES = 25.0F;
    /// Equivalence of travel wear charged to each active wheel when triggering a puff-jet boost.
    private static final double BOOST_WEAR_DISTANCE = 12.0;
    /// Maximum number of passengers supported by the chariot (driver plus co-pilot).
    private static final int MAX_PASSENGERS = 2;

    /// Synchronized data accessor for wheel slot 0.
    private static final EntityDataAccessor<ItemStack> WHEEL_0 = SynchedEntityData.defineId(PufferfishChariot.class, EntityDataSerializers.ITEM_STACK);
    /// Synchronized data accessor for wheel slot 1.
    private static final EntityDataAccessor<ItemStack> WHEEL_1 = SynchedEntityData.defineId(PufferfishChariot.class, EntityDataSerializers.ITEM_STACK);
    /// Synchronized data accessor for wheel slot 2.
    private static final EntityDataAccessor<ItemStack> WHEEL_2 = SynchedEntityData.defineId(PufferfishChariot.class, EntityDataSerializers.ITEM_STACK);
    /// Synchronized data accessor for wheel slot 3.
    private static final EntityDataAccessor<ItemStack> WHEEL_3 = SynchedEntityData.defineId(PufferfishChariot.class, EntityDataSerializers.ITEM_STACK);
    /// Ordered array of wheel data accessors indexed by slot.
    private static final EntityDataAccessor<ItemStack> @Unmodifiable [] WHEEL_DATA = createWheelAccessors();
    /// Bit-packed overpressure levels (4 bits per wheel slot, range 0..5).
    private static final EntityDataAccessor<Integer> PRESSURES = SynchedEntityData.defineId(PufferfishChariot.class, EntityDataSerializers.INT);
    /// Remaining ticks until the next puff-jet boost is available.
    private static final EntityDataAccessor<Integer> BOOST_COOLDOWN = SynchedEntityData.defineId(PufferfishChariot.class, EntityDataSerializers.INT);
    /// Remaining ticks of active puff-jet trail and impulse window.
    private static final EntityDataAccessor<Integer> BOOST_TICKS = SynchedEntityData.defineId(PufferfishChariot.class, EntityDataSerializers.INT);
    /// Synchronized front-wheel steering angle in degrees.
    private static final EntityDataAccessor<Float> STEER_ANGLE = SynchedEntityData.defineId(PufferfishChariot.class, EntityDataSerializers.FLOAT);
    /// Only the skin's default state is synchronized. Wheel replacement never changes it.
    private static final EntityDataAccessor<BlockState> SKIN = SynchedEntityData.defineId(PufferfishChariot.class, EntityDataSerializers.BLOCK_STATE);

    /// Cached aggregate specifications computed from the four wheel slots.
    private ChariotSpecs specs = ChariotSpecs.EMPTY;
    /// Remaining pressure release countdown ticks per wheel slot.
    private final int[] releaseTicks = new int[WHEEL_COUNT];
    /// Accumulated horizontal distance traveled per wheel slot since the last durability hit.
    private final float[] odometer = new float[WHEEL_COUNT];
    /// Per-target tick expiration for ramming cooldowns on the server.
    final Map<UUID, Integer> ramCooldowns = new HashMap<>();
    /// Last game tick on which a pump press succeeded against any wheel slot.
    private long lastPumpTick = Long.MIN_VALUE;
    /// Round-robin cursor choosing which wheel wears on the next ramming impact.
    private int ramWearCursor;
    /// Last recorded server position for displacement-based wear, ramming, and block crushing.
    private @Nullable Vec3 prevTickPos;
    /// Peak fall distance tracked while airborne to ensure heavy landings fire once.
    float peakFallDistance;
    /// Current forward input flag.
    boolean inputForward;
    /// Current reverse/brake input flag.
    boolean inputBack;
    /// Current left steering input flag.
    boolean inputLeft;
    /// Current right steering input flag.
    boolean inputRight;
    /// Remote client interpolation state.
    private final VehicleInterpolation interpolation = new VehicleInterpolation();
    /// Client-side smoothed chassis roll angle in degrees.
    private float clientRoll;
    /// Previous tick client-side roll angle for partial-tick interpolation.
    private float clientRollO;
    /// Client-side smoothed chassis pitch angle in degrees.
    private float clientPitch;
    /// Previous tick client-side pitch angle for partial-tick interpolation.
    private float clientPitchO;
    /// Client-side cumulative wheel spin angle in radians.
    private float wheelSpin;
    /// Previous tick wheel spin angle in radians for partial-tick interpolation.
    private float wheelSpinO;
    /// Client-side transient squash amount triggered on boost or hard landing.
    private float squash;
    /// Previous tick squash amount for partial-tick interpolation.
    private float squashO;
    /// Tracks whether the chariot touched ground on the previous client tick.
    private boolean clientWasOnGround = true;

    /// Builds the typed accessor array without unchecked casts at call sites.
    @SuppressWarnings("unchecked")
    private static EntityDataAccessor<ItemStack> @Unmodifiable [] createWheelAccessors() {
        return new EntityDataAccessor[] {WHEEL_0, WHEEL_1, WHEEL_2, WHEEL_3};
    }

    /// Creates a new chariot entity.
    public PufferfishChariot(EntityType<? extends PufferfishChariot> type, Level level) {
        super(type, level);
        this.blocksBuilding = true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SKIN, PufferfishBlocks.skin(null).defaultBlockState());
        builder.define(WHEEL_0, ItemStack.EMPTY);
        builder.define(WHEEL_1, ItemStack.EMPTY);
        builder.define(WHEEL_2, ItemStack.EMPTY);
        builder.define(WHEEL_3, ItemStack.EMPTY);
        builder.define(PRESSURES, 0);
        builder.define(BOOST_COOLDOWN, 0);
        builder.define(BOOST_TICKS, 0);
        builder.define(STEER_ANGLE, 0.0F);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key == WHEEL_0 || key == WHEEL_1 || key == WHEEL_2 || key == WHEEL_3) {
            recomputeSpecs();
        }
    }

    /// Returns the cached aggregate specifications for the current wheel setup.
    public ChariotSpecs specs() {
        return specs;
    }

    /// A single charged void wheel enables rescue and spatial boost.
    public boolean hasVoidWheel() {
        for (int i = 0; i < WHEEL_COUNT; i++) {
            var wheel = wheelRaw(i);
            if (wheel.is(PufferfishItems.VOID.get()) && !org.glavo.mcmod.pufferfish.VoidPufferfishBehavior.exhausted(wheel)) return true;
        }
        return false;
    }

    /// Returns the material used for the front shield, side panels and seat upholstery.
    public PufferfishSkinBlock skin() {
        return (PufferfishSkinBlock) entityData.get(SKIN).getBlock();
    }

    /// Changes the trim without changing the vehicle physics.
    public void setSkin(PufferfishSkinBlock skin) {
        entityData.set(SKIN, skin.defaultBlockState());
    }

    /// Returns a copy of the wheel stack in the given slot (0..3).
    public ItemStack wheel(int slot) {
        return entityData.get(WHEEL_DATA[slot]).copy();
    }

    /// Returns the live synchronized stack reference without copying, for read-only inspection.
    ItemStack wheelRaw(int slot) {
        return entityData.get(WHEEL_DATA[slot]);
    }

    /// Replaces the wheel stack in the given slot and refreshes specs and dimensions.
    public void setWheel(int slot, ItemStack stack) {
        var clean = stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1);
        entityData.set(WHEEL_DATA[slot], clean);
        releaseTicks[slot] = 0;
        odometer[slot] = 0.0F;
        setPressure(slot, 0);
        recomputeSpecs();
    }

    /// Returns the excess pressure level (0..5) stored for the given wheel slot.
    public int pressure(int slot) {
        return (entityData.get(PRESSURES) >>> (slot * 4)) & 0xF;
    }

    /// Updates the excess pressure nibble for the given wheel slot.
    private void setPressure(int slot, int value) {
        int clamped = Mth.clamp(value, 0, BURST_PRESSURE);
        int packed = entityData.get(PRESSURES) & ~(0xF << (slot * 4));
        entityData.set(PRESSURES, packed | (clamped << (slot * 4)));
    }

    /// Returns remaining boost cooldown in ticks.
    public int boostCooldown() {
        return entityData.get(BOOST_COOLDOWN);
    }

    /// Returns remaining active boost ticks.
    public int boostTicks() {
        return entityData.get(BOOST_TICKS);
    }

    /// Returns synchronized front-wheel steering angle in degrees.
    public float steerAngle() {
        return entityData.get(STEER_ANGLE);
    }

    /// Returns accumulated wheel spin angle interpolated for rendering.
    public float wheelSpin(float partialTick) {
        return Mth.lerp(partialTick, wheelSpinO, wheelSpin);
    }

    /// Returns smoothed chassis roll angle in degrees interpolated for rendering.
    public float roll(float partialTick) {
        return Mth.lerp(partialTick, clientRollO, clientRoll);
    }

    /// Returns smoothed chassis pitch angle in degrees interpolated for rendering.
    public float chassisPitch(float partialTick) {
        return Mth.lerp(partialTick, clientPitchO, clientPitch);
    }

    /// Returns transient wheel squash factor interpolated for rendering.
    public float squash(float partialTick) {
        return Mth.lerp(partialTick, squashO, squash);
    }

    /// Recomputes aggregate chariot specs and updates entity dimensions.
    private void recomputeSpecs() {
        ItemStack[] snapshot = new ItemStack[WHEEL_COUNT];
        for (int i = 0; i < WHEEL_COUNT; i++) snapshot[i] = wheelRaw(i);
        boolean wasRadiant = specs.hasRadiant();
        specs = ChariotSpecs.compute(snapshot);
        if (wasRadiant != specs.hasRadiant()) getPassengers().forEach(RadiantNightVision::refreshPassenger);
        refreshDimensions();
    }

    /// Aligns each axle with the fish's underside, including the lower fins and any pressure swelling.
    public Vec3 wheelOffset(int slot) {
        var wheel = wheelRaw(slot);
        if (wheel.isEmpty()) return wheelLocalOffset(slot, 1);
        float scale = PufferfishSize.chariotWheelScale(wheel);
        int stage = PufferfishDurability.deflationStage(wheel);
        float swelling = stage == 0 ? PufferfishSize.pressureScale(pressure(slot)) : 1;
        float radius = (4 * PufferfishSize.modelHeight(stage) * swelling + 1) / 16 - PufferfishSize.floorOffset(stage);
        return wheelLocalOffset(slot, scale).with(Direction.Axis.Y, radius * scale * BASE_WHEEL_SCALE);
    }

    /// Computes the local wheel hub offset relative to the chassis origin for a given slot and cultivation scale.
    public static Vec3 wheelLocalOffset(int slot, float scale) {
        float visualScale = scale * BASE_WHEEL_SCALE;
        float baseX = (slot == FRONT_LEFT || slot == REAR_LEFT) ? -WHEEL_BASE_X : WHEEL_BASE_X;
        float baseZ = (slot == FRONT_LEFT || slot == FRONT_RIGHT) ? WHEEL_BASE_Z : -WHEEL_BASE_Z;
        float x = baseX + Math.signum(baseX) * (visualScale - BASE_WHEEL_SCALE) * 0.42F;
        float z = baseZ + Math.signum(baseZ) * (visualScale - BASE_WHEEL_SCALE) * 0.25F;
        return new Vec3(x, 0.5F * visualScale, z);
    }

    /// Converts a world-space offset relative to the chariot origin into chassis-local coordinates.
    public Vec3 toLocal(Vec3 worldOffset) {
        return worldOffset.yRot(getYRot() * Mth.DEG_TO_RAD);
    }

    /// Converts a chassis-local offset into a world-space offset relative to the chariot origin.
    public Vec3 toWorldOffset(Vec3 localOffset) {
        return localOffset.yRot(-getYRot() * Mth.DEG_TO_RAD);
    }

    /// Maps a chassis-local horizontal point to its nearest wheel quadrant slot (0..3).
    public static int slotFromLocal(Vec3 local) {
        return (local.z >= 0.0 ? 0 : 2) + (local.x >= 0.0 ? 1 : 0);
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return EntityDimensions.scalable(BASE_WIDTH, specs.chassisHeight()).withEyeHeight(specs.chassisHeight() * 0.8F);
    }

    @Override
    public float maxUpStep() {
        return specs.stepHeight();
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public boolean isPushable() {
        return true;
    }

    @Override
    public boolean canCollideWith(Entity entity) {
        return false;
    }

    @Override
    public boolean fireImmune() {
        return specs.lavaProof() || super.fireImmune();
    }

    /// Thrown fish never damage the chassis. Only direct hits may trigger creative dismantling.
    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return super.isInvulnerableTo(source)
                || source.is(ThrownPufferfish.DAMAGE_TYPE)
                || source.getEntity() instanceof Player player && source.getDirectEntity() != player && player.getAbilities().instabuild
                || source.is(DamageTypeTags.IS_EXPLOSION) && specs.blastProofChassis()
                || source.is(DamageTypeTags.IS_FIRE) && specs.lavaProof();
    }

    @Override
    public boolean ignoreExplosion(Explosion explosion) {
        return specs.blastProofChassis();
    }

    @Override
    public Item getDropItem() {
        return PufferfishChariots.ITEM.get();
    }

    /// Picks the crafted chassis without duplicating installed fish.
    @Override
    public ItemStack getPickResult() {
        return chassisStack(getDropItem());
    }

    /// Preserves the chassis skin for both pick block and survival recovery.
    private ItemStack chassisStack(Item item) {
        var chassis = new ItemStack(item);
        PufferfishChariotItem.setSkin(chassis, skin());
        return chassis;
    }

    /// Applies radiant vision as soon as the passenger boards.
    @Override
    protected void addPassenger(Entity passenger) {
        super.addPassenger(passenger);
        if (specs.hasRadiant()) RadiantNightVision.refreshPassenger(passenger);
    }

    /// Releases wheel vision once the passenger has left the seat.
    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (specs.hasRadiant()) RadiantNightVision.refreshPassenger(passenger);
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return getPassengers().size() < MAX_PASSENGERS;
    }

    @Override
    @Nullable
    public LivingEntity getControllingPassenger() {
        for (var passenger : getPassengers()) {
            if (passenger instanceof Player player) return player;
        }
        return null;
    }

    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float partialTick) {
        double seatY = 0.80 + (specs.avgScale() - 1.0F) * 0.35;
        int index = getPassengers().indexOf(passenger);
        boolean coPilot = index > 0 || (passenger instanceof Cat && getControllingPassenger() != null);
        double seatX = coPilot ? 0.46 : -0.46;
        if (getPassengers().size() == 1 && !(passenger instanceof Cat)) {
            seatX = -0.46;
        }
        return toWorldOffset(new Vec3(seatX, seatY, -0.26));
    }

    @Override
    public InteractionResult interactAt(Player player, Vec3 hitVec, InteractionHand hand) {
        int slot = slotFromLocal(toLocal(hitVec));
        return interactSlot(player, hand, slot);
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        return interactSlot(player, hand, -1);
    }

    /// Resolves wheel pumping, installing, removing, cat boarding, and player mounting.
    private InteractionResult interactSlot(Player player, InteractionHand hand, int preferredSlot) {
        if (player.isSpectator()) return InteractionResult.PASS;
        var held = player.getItemInHand(hand);

        // Priority A: Inflate or overpump a wheel using the pufferfish pump.
        if (held.is(PufferfishItems.PUMP.get())) {
            int targetSlot = findOccupiedSlot(preferredSlot, true);
            if (targetSlot < 0) return InteractionResult.PASS;
            if (!level().isClientSide()) {
                pumpWheel(targetSlot, player);
            }
            return InteractionResult.sidedSuccess(level().isClientSide());
        }

        // Priority B: Install a whole pufferfish into the clicked empty slot or first open slot.
        if (PufferfishItems.isPufferfish(held)) {
            int targetSlot = (preferredSlot >= 0 && wheelRaw(preferredSlot).isEmpty())
                    ? preferredSlot : firstEmptySlot();
            if (targetSlot < 0) return InteractionResult.PASS;
            if (!level().isClientSide()) {
                installWheel(targetSlot, held, player);
            }
            return InteractionResult.sidedSuccess(level().isClientSide());
        }

        // Priority C: Sneak + empty hand removes a wheel unless blocked by Binding Curse in survival.
        if (player.isSecondaryUseActive() && held.isEmpty()) {
            int targetSlot = findOccupiedSlot(preferredSlot, false);
            if (targetSlot < 0) return InteractionResult.PASS;
            if (!level().isClientSide()) {
                return removeWheel(targetSlot, player) ? InteractionResult.SUCCESS : InteractionResult.CONSUME;
            }
            return InteractionResult.SUCCESS;
        }

        // Priority D: Seat a leashed tamed cat or mount the player.
        if (!level().isClientSide()) {
            if (seatLeashedCat(player)) return InteractionResult.SUCCESS;
            if (canAddPassenger(player) && player.startRiding(this)) return InteractionResult.SUCCESS;
            return InteractionResult.PASS;
        }
        return canAddPassenger(player) ? InteractionResult.SUCCESS : InteractionResult.PASS;
    }

    /// Installs one fish from the stack into the specified slot and refreshes chariot state.
    private void installWheel(int slot, ItemStack held, Player player) {
        var wheel = held.copyWithCount(1);
        PufferfishDurability.activate(wheel);
        held.consume(1, player);
        setWheel(slot, wheel);
        level().playSound(null, blockPosition(), SoundEvents.PUFFER_FISH_BLOW_UP, SoundSource.PLAYERS, 0.7F, 1.0F);
        gameEvent(GameEvent.EQUIP, player);
        if (specs.wheelCount() == WHEEL_COUNT && player instanceof ServerPlayer serverPlayer) {
            PufferfishAdvancements.CHARIOT_EQUIP_FULL.get().trigger(serverPlayer);
        }
    }

    /// Removes the wheel in the specified slot and returns it intact unless bound by Binding Curse.
    private boolean removeWheel(int slot, Player player) {
        var wheel = wheel(slot);
        if (wheel.isEmpty()) return false;
        if (!player.getAbilities().instabuild && PufferfishEnchantments.storedLevel(wheel, Enchantments.BINDING_CURSE) > 0) {
            level().playSound(null, blockPosition(), SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.PLAYERS, 0.7F, 0.6F);
            return false;
        }
        setWheel(slot, ItemStack.EMPTY);
        if (!player.getInventory().add(wheel)) {
            var offset = toWorldOffset(wheelLocalOffset(slot, PufferfishSize.chariotWheelScale(wheel)));
            var drop = new ItemEntity(level(), getX() + offset.x, getY() + offset.y, getZ() + offset.z, wheel);
            drop.setDefaultPickUpDelay();
            level().addFreshEntity(drop);
        }
        level().playSound(null, blockPosition(), SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.PLAYERS, 0.7F, 1.1F);
        gameEvent(GameEvent.UNEQUIP, player);
        return true;
    }

    /// Repairs a worn wheel or builds overpressure on a full-durability wheel until it bursts.
    public boolean pumpWheel(int slot, @Nullable Player player) {
        if (!(level() instanceof ServerLevel server) || slot < 0 || slot >= WHEEL_COUNT) return false;
        var wheel = wheel(slot);
        if (wheel.isEmpty()) return false;
        long time = server.getGameTime();
        if (lastPumpTick != Long.MIN_VALUE && time - lastPumpTick < PufferfishPumpBlockEntity.REBOUND_TICKS) return false;
        lastPumpTick = time;
        if (PufferfishPumpItem.canInflate(wheel)) {
            int repair = org.glavo.mcmod.pufferfish.PufferfishOverpressureHelper.repairAmount(wheel);
            wheel.setDamageValue(Math.max(0, wheel.getDamageValue() - repair));
            entityData.set(WHEEL_DATA[slot], wheel);
            setPressure(slot, 0);
            releaseTicks[slot] = 0;
            recomputeSpecs();
            if (player instanceof ServerPlayer serverPlayer) {
                PufferfishAdvancements.INFLATE_PUFFERFISH.get().trigger(serverPlayer);
            }
            server.playSound(null, blockPosition(), SoundEvents.PUFFER_FISH_BLOW_UP, SoundSource.PLAYERS, 0.6F, 1.1F);
            return true;
        }
        int nextPressure = pressure(slot) + 1;
        int burstLimit = org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects.burstPressure(wheel);
        if (nextPressure >= burstLimit && PufferfishChariotConfig.value(PufferfishChariotConfig.OVERPRESSURE_BURST_ENABLED)) {
            burstWheel(slot, player);
            return true;
        }
        int capped = Math.min(nextPressure, burstLimit - 1);
        setPressure(slot, capped);
        releaseTicks[slot] = RELEASE_DELAY;
        if (capped >= 3) {
            ventWheel(server, slot);
        }
        server.playSound(null, blockPosition(), SoundEvents.PUFFER_FISH_BLOW_UP, SoundSource.PLAYERS, 0.6F, 1.1F + capped * 0.2F);
        return true;
    }

    /// Bursts an overpressurized wheel, damaging nearby valid targets and ejecting the worn fish.
    public void burstWheel(int slot, @Nullable Player player) {
        if (!(level() instanceof ServerLevel server) || slot < 0 || slot >= WHEEL_COUNT) return;
        var released = wheel(slot);
        if (released.isEmpty()) return;
        float scale = PufferfishSize.chariotWheelScale(released);
        var local = wheelLocalOffset(slot, scale);
        var worldPos = position().add(toWorldOffset(local));
        setWheel(slot, ItemStack.EMPTY);

        server.gameEvent(player, GameEvent.EXPLODE, worldPos);
        server.playSound(null, worldPos.x, worldPos.y, worldPos.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.0F, 1.3F);
        server.sendParticles(ParticleTypes.EXPLOSION, worldPos.x, worldPos.y, worldPos.z, 1, 0, 0, 0, 0);
        server.sendParticles(ParticleTypes.CLOUD, worldPos.x, worldPos.y, worldPos.z, 24, 0.3, 0.3, 0.3, 0.15);
        org.glavo.mcmod.pufferfish.PufferfishOverpressureHelper.applyShockwaveBurst(
                server, worldPos, 3.0, player, player == null ? this : player, released);

        // Launch the chassis upward on tire blowout.
        setDeltaMovement(getDeltaMovement().x, Math.max(getDeltaMovement().y, 0.55), getDeltaMovement().z);
        hasImpulse = true;
        hurtMarked = true;

        // Leave the burst fish near breakage and eject it outward from its axle.
        org.glavo.mcmod.pufferfish.PufferfishOverpressureHelper.depleteForBurst(released);
        double outX = (slot == FRONT_LEFT || slot == REAR_LEFT) ? -1.0 : 1.0;
        double outZ = (slot == FRONT_LEFT || slot == FRONT_RIGHT) ? 0.2 : -0.2;
        var velocity = toWorldOffset(new Vec3(outX, 0.0, outZ).normalize().scale(0.38));
        var drop = new ItemEntity(server, worldPos.x, worldPos.y + 0.15, worldPos.z, released, velocity.x, 0.35, velocity.z);
        drop.setDefaultPickUpDelay();
        server.addFreshEntity(drop);

        if (player instanceof ServerPlayer serverPlayer) {
            PufferfishAdvancements.CHARIOT_TIRE_BURST.get().trigger(serverPlayer);
        }
    }

    /// Emits warning hiss audio and cloud particles from an overpressurized wheel.
    private void ventWheel(ServerLevel server, int slot) {
        var pos = position().add(toWorldOffset(wheelOffset(slot)));
        server.playSound(null, pos.x, pos.y, pos.z, SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.PLAYERS, 0.5F, 1.7F);
        server.sendParticles(ParticleTypes.CLOUD, pos.x, pos.y, pos.z, 4, 0.15, 0.1, 0.15, 0.025);
    }

    /// Returns the first empty wheel slot index, or -1 if all four slots are occupied.
    private int firstEmptySlot() {
        for (int i = 0; i < WHEEL_COUNT; i++) {
            if (wheelRaw(i).isEmpty()) return i;
        }
        return -1;
    }

    /// Picks the preferred slot if occupied, otherwise falls back to the first or last occupied slot.
    private int findOccupiedSlot(int preferredSlot, boolean preferFirst) {
        if (preferredSlot >= 0 && preferredSlot < WHEEL_COUNT && !wheelRaw(preferredSlot).isEmpty()) {
            return preferredSlot;
        }
        if (preferFirst) {
            for (int i = 0; i < WHEEL_COUNT; i++) {
                if (!wheelRaw(i).isEmpty()) return i;
            }
        } else {
            for (int i = WHEEL_COUNT - 1; i >= 0; i--) {
                if (!wheelRaw(i).isEmpty()) return i;
            }
        }
        return -1;
    }

    /// Seats a nearby tamed cat leashed by the interacting player into an open chariot seat.
    private boolean seatLeashedCat(Player player) {
        if (!canAddPassenger(player)) return false;
        var search = player.getBoundingBox().inflate(10.0);
        for (var cat : level().getEntitiesOfClass(Cat.class, search,
                entity -> entity.isAlive() && entity.isTame() && entity.isOwnedBy(player)
                        && entity.getLeashHolder() == player && !entity.isPassenger())) {
            cat.dropLeash(true, true);
            return cat.startRiding(this);
        }
        return false;
    }

    /// Keeps repeated hand strikes useful for recovery while absorbing stray hits and stacking wheel protection.
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(DamageTypes.PLAYER_ATTACK) && source.getDirectEntity() instanceof Player) {
            return super.hurt(source, Math.min(amount, MAX_MELEE_DAMAGE));
        }
        if (source.is(DamageTypeTags.IS_EXPLOSION)) {
            amount *= specs.chassisExplosionMultiplier();
            if (amount <= 0.0F) return false;
        }
        return super.hurt(source, amount * CHASSIS_DAMAGE_MULTIPLIER);
    }

    /// Drops the named, skinned chassis and the installed fish separately when entity drops are enabled.
    @Override
    public void destroy(Item dropItem) {
        this.kill();
        if (!level().getGameRules().getBoolean(GameRules.RULE_DOENTITYDROPS)) return;
        var chassis = chassisStack(dropItem);
        if (hasCustomName()) {
            chassis.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, getCustomName());
        }
        spawnAtLocation(chassis);
        for (int i = 0; i < WHEEL_COUNT; i++) {
            var wheel = wheel(i);
            if (wheel.isEmpty()) continue;
            var offset = toWorldOffset(wheelLocalOffset(i, PufferfishSize.chariotWheelScale(wheel)));
            var drop = new ItemEntity(level(), getX() + offset.x, getY() + offset.y, getZ() + offset.z, wheel);
            drop.setDefaultPickUpDelay();
            level().addFreshEntity(drop);
        }
    }

    /// Sets the held driving controls independently of one-shot boost requests.
    public void setInput(boolean forward, boolean back, boolean left, boolean right) {
        this.inputForward = forward;
        this.inputBack = back;
        this.inputLeft = left;
        this.inputRight = right;
    }

    /// Processes the driver's controls and boost costs without overriding client-simulated motion.
    public void applyClientInput(boolean forward, boolean back, boolean left, boolean right, boolean boost) {
        setInput(forward, back, left, right);
        // Vehicle packets carry position and rotation, so server velocity can be stale after a turn.
        if (boost) startBoost(false);
        updateSteerAngle();
    }

    /// Triggers a puff-jet surge and small hop on the side simulating movement.
    public boolean triggerBoost() {
        return startBoost(true);
    }

    /// Starts the cooldown and effects, applying thrust only when this side owns movement.
    private boolean startBoost(boolean applyImpulse) {
        if (specs.wheelCount() == 0 || boostCooldown() > 0) return false;
        int cooldown = PufferfishChariotConfig.value(PufferfishChariotConfig.BOOST_COOLDOWN_TICKS);
        entityData.set(BOOST_COOLDOWN, cooldown);
        entityData.set(BOOST_TICKS, BOOST_DURATION_TICKS);
        if (hasVoidWheel()) {
            if (level() instanceof ServerLevel server) org.glavo.mcmod.pufferfish.VoidPufferfishBehavior.charge(server, this);
        } else if (applyImpulse) applyBoostImpulse();
        if (level() instanceof ServerLevel server) {
            server.playSound(null, blockPosition(), SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.PLAYERS, 0.9F, 0.85F);
            for (int side = -1; side <= 1; side += 2) {
                var nozzle = EXHAUST.multiply(side, 1, 1).add(0, 0, -1).scale(CHASSIS_SCALE / 16);
                var rear = position().add(toWorldOffset(nozzle));
                server.sendParticles(ParticleTypes.CLOUD, rear.x, rear.y, rear.z, 6, 0.10, 0.10, 0.10, 0.08);
                server.sendParticles(ParticleTypes.BUBBLE_POP, rear.x, rear.y, rear.z, 4, 0.12, 0.12, 0.12, 0.05);
            }
            for (int i = 0; i < WHEEL_COUNT; i++) {
                if (!wheelRaw(i).isEmpty()) {
                    addWearDistance(server, i, BOOST_WEAR_DISTANCE);
                }
            }
            if (!firstMatchingWheel(stack -> stack.is(PufferfishItems.AMETHYST.get())).isEmpty()) {
                org.glavo.mcmod.pufferfish.AmethystResonance.trigger(server, blockPosition(),
                        getControllingPassenger() != null ? getControllingPassenger() : this);
            }
        } else {
            squash = 0.28F;
        }
        return true;
    }

    /// Adds thrust along the current heading and lifts the chariot off ground or fluid.
    private void applyBoostImpulse() {
        double boostMult = specs.maxVolatileGrade() >= 2 ? 1.50 : specs.maxVolatileGrade() == 1 ? 1.25 : 1.0;
        double speedScale = PufferfishChariotConfig.value(PufferfishChariotConfig.SPEED_MULTIPLIER)
                * ChariotSpecs.missingWheelFactor(specs.wheelCount()) * boostMult;
        float rad = getYRot() * Mth.DEG_TO_RAD;
        double boostX = -Mth.sin(rad) * 0.32 * speedScale;
        double boostZ = Mth.cos(rad) * 0.32 * speedScale;
        var velocity = getDeltaMovement();
        double nextY = (onGround() || isInWater() || isInLava()) ? Math.max(velocity.y, 0.42) : velocity.y;
        setDeltaMovement(velocity.x + boostX, nextY, velocity.z + boostZ);
        hasImpulse = true;
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        interpolation.lerpTo(x, y, z, yRot, xRot, steps);
    }

    /// Preserves the pending X coordinate when a rotation-only packet arrives.
    @Override
    public double lerpTargetX() {
        return interpolation.targetX(getX());
    }

    /// Preserves the pending Y coordinate when a rotation-only packet arrives.
    @Override
    public double lerpTargetY() {
        return interpolation.targetY(getY());
    }

    /// Preserves the pending Z coordinate when a rotation-only packet arrives.
    @Override
    public double lerpTargetZ() {
        return interpolation.targetZ(getZ());
    }

    /// Preserves the pending yaw when a position-only packet arrives.
    @Override
    public float lerpTargetYRot() {
        return interpolation.targetYRot(getYRot());
    }

    /// Preserves the pending pitch when a position-only packet arrives.
    @Override
    public float lerpTargetXRot() {
        return interpolation.targetXRot(getXRot());
    }

    @Override
    public void tick() {
        super.tick();
        if (getHurtTime() > 0) setHurtTime(getHurtTime() - 1);
        if (getDamage() > 0.0F) setDamage(Math.max(0.0F, getDamage() - 1.0F));
        if (boostCooldown() > 0) entityData.set(BOOST_COOLDOWN, boostCooldown() - 1);
        if (boostTicks() > 0) entityData.set(BOOST_TICKS, boostTicks() - 1);

        if (level().isClientSide()) {
            tickClient();
            return;
        }

        var server = (ServerLevel) level();
        tickServerPressures(server);
        pruneRamCooldowns();

        var beforePos = prevTickPos == null ? position() : prevTickPos;
        if (VehicleInterpolation.shouldSimulateOnServer(this)) {
            tickPhysics();
        } else {
            // Real connected player clients drive movement via ServerboundMoveVehiclePacket.
            if (!onGround()) {
                peakFallDistance = Math.max(peakFallDistance, fallDistance);
            }
        }
        if (tickCount % 10 == 0) {
            tickSittingCatAutoSeat();
        }

        var currentPos = position();
        double dx = currentPos.x - beforePos.x;
        double dy = currentPos.y - beforePos.y;
        double dz = currentPos.z - beforePos.z;
        double horizDist = Math.hypot(dx, dz);
        prevTickPos = currentPos;

        if (onGround() && peakFallDistance > 2.0F) {
            handleLanding(server, peakFallDistance);
            peakFallDistance = 0.0F;
        }

        tickRadiantRiderBenefits();
        tickWheelOxidation(server, horizDist);
        if (horizDist > 0.15 && tickCount % 4 == 0 && !firstMatchingWheel(stack -> stack.is(PufferfishItems.REDSTONE.get())).isEmpty()) {
            org.glavo.mcmod.pufferfish.RedstonePufferfishBehavior.energizeTrack(server, blockPosition());
        }
        if (horizDist > 1.0E-4) {
            for (int i = 0; i < WHEEL_COUNT; i++) {
                if (!wheelRaw(i).isEmpty()) {
                    addWearDistance(server, i, horizDist);
                }
            }
        }
        if (horizDist > ChariotCombat.RAM_SPEED_THRESHOLD) {
            ChariotCombat.ramEntities(this, server, horizDist);
        }
        if (horizDist > ChariotCombat.CRUSH_SPEED_THRESHOLD) {
            ChariotCombat.crushWeakBlocks(this, server);
        }
        if (isInWater() && dy < -0.05 && specs.sinksInWater()) {
            // Keeps sunken water entry crisp without leaving stray fall distance.
            resetFallDistance();
        }
    }

    /// Runs client interpolation, local prediction when driven, wheel spin, and radiant trail particles.
    private void tickClient() {
        var before = position();
        if (isControlledByLocalInstance()) {
            interpolation.reset();
            tickPhysics();
            // Local drivers ignore relative move packets. Resume decoding at the parking spot after dismount.
            syncPacketPositionCodec(getX(), getY(), getZ());
        } else {
            interpolation.tick(this);
        }

        clientRollO = clientRoll;
        clientPitchO = clientPitch;
        wheelSpinO = wheelSpin;
        squashO = squash;

        clientRoll = Mth.lerp(0.2F, clientRoll, specs.targetRoll());
        double dy = getY() - before.y;
        float targetPitch = (boostTicks() > 0) ? -10.0F : Mth.clamp((float) (-dy * 22.0), -18.0F, 18.0F);
        clientPitch = Mth.lerp(0.2F, clientPitch, targetPitch);

        double horizDist = Math.hypot(getX() - before.x, getZ() - before.z);
        double rad = getYRot() * Mth.DEG_TO_RAD;
        double forwardDot = (getX() - before.x) * -Math.sin(rad) + (getZ() - before.z) * Math.cos(rad);
        float sign = forwardDot < -1.0E-4 ? -1.0F : 1.0F;
        // A fully inflated wheel rolls on four body pixels and one pixel of fin.
        float radius = Math.max(0.25F, 5.0F / 16 * specs.avgScale() * BASE_WHEEL_SCALE);
        wheelSpin += (float) ((horizDist / radius) * sign);

        if (!clientWasOnGround && onGround()) {
            squash = Math.max(squash, 0.25F);
        }
        clientWasOnGround = onGround();
        squash *= 0.80F;

        if (specs.hasRadiant() && horizDist > 0.05) {
            var rear = position().add(toWorldOffset(new Vec3(0.0, 0.55, -1.35)));
            level().addParticle(ParticleTypes.END_ROD, rear.x, rear.y, rear.z,
                    (random.nextDouble() - 0.5) * 0.04, 0.02, (random.nextDouble() - 0.5) * 0.04);
        }
        for (int i = 0; i < WHEEL_COUNT; i++) {
            if (pressure(i) >= 3 && !wheelRaw(i).isEmpty() && random.nextInt(4) == 0) {
                var pos = position().add(toWorldOffset(wheelOffset(i)));
                level().addParticle(ParticleTypes.CLOUD, pos.x, pos.y + 0.15, pos.z, 0.0, 0.04, 0.0);
            }
        }
    }

    /// Simulates movement, steering, fluid buoyancy, and gravity.
    private void tickPhysics() {
        ChariotPhysics.tick(this);
    }

    /// Updates synchronized front-wheel steering angle from the current steering flags.
    void updateSteerAngle() {
        float target = ((inputRight ? 1.0F : 0.0F) - (inputLeft ? 1.0F : 0.0F)) * MAX_STEER_DEGREES;
        float next = Mth.lerp(0.35F, steerAngle(), target);
        if (Math.abs(next) < 0.05F && target == 0.0F) next = 0.0F;
        if (!level().isClientSide() && Math.abs(next - steerAngle()) > 0.05F) {
            entityData.set(STEER_ANGLE, next);
        }
    }

    /// Lets a sitting tamed cat pushed right against an unoccupied chariot hop into the co-pilot seat.
    private void tickSittingCatAutoSeat() {
        if (getPassengers().size() >= MAX_PASSENGERS || getDeltaMovement().horizontalDistance() >= 0.1) return;
        for (var passenger : getPassengers()) {
            if (passenger instanceof Cat) return;
        }
        var search = getBoundingBox().inflate(0.15);
        for (var cat : level().getEntitiesOfClass(Cat.class, search,
                entity -> entity.isAlive() && entity.isTame() && entity.isOrderedToSit() && !entity.isPassenger())) {
            cat.startRiding(this);
            return;
        }
    }

    /// Counts down overpressure timers and vents excess pressure gradually on the server.
    private void tickServerPressures(ServerLevel server) {
        for (int i = 0; i < WHEEL_COUNT; i++) {
            int p = pressure(i);
            if (p <= 0) continue;
            if (--releaseTicks[i] <= 0) {
                setPressure(i, p - 1);
                releaseTicks[i] = p - 1 > 0 ? RELEASE_INTERVAL : 0;
                ventWheel(server, i);
            }
        }
    }

    /// Grants passive night vision and wheel gene benefits to chariot riders.
    private void tickRadiantRiderBenefits() {
        boolean radiant = specs.hasRadiant();
        boolean hasTraits = specs.hasAnyTrait();
        if (!radiant && !hasTraits) return;
        for (var passenger : getPassengers()) {
            if (passenger instanceof LivingEntity living && !(passenger instanceof Cat)) {
                if (radiant) RadiantNightVision.refresh(living);
                if (hasTraits && tickCount % 20 == 0) {
                    org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects.applyRiderBenefits(living, specs.mergedTraitGrades());
                }
            }
        }
    }

    /// Gradually oxidizes unwaxed copper wheels while driving, raining, or wading through water.
    private void tickWheelOxidation(ServerLevel server, double horizDist) {
        boolean wet = isInWater() || server.isRainingAt(blockPosition());
        if (!wet && horizDist < 0.05) return;
        int baseDenominator = isInWater() ? 1200 : wet ? 2400 : 4800;
        float weatherBoost = org.glavo.mcmod.pufferfish.weather.PufferfishWeather.oxidationMultiplier(server, blockPosition());
        int denominator = Math.max(1, Math.round(baseDenominator / weatherBoost));
        for (int i = 0; i < WHEEL_COUNT; i++) {
            var stack = wheelRaw(i);
            int copper = CopperPufferfish.index(stack);
            if (copper < 0 || copper >= 3) continue;
            if (random.nextInt(denominator) == 0) {
                var oxidized = CopperPufferfish.convert(stack, copper + 1);
                entityData.set(WHEEL_DATA[i], oxidized);
                recomputeSpecs();
            }
        }
    }

    /// Accumulates travel distance on one wheel and applies durability wear respecting Unbreaking.
    private void addWearDistance(ServerLevel server, int slot, double distance) {
        double perDamage = specs.wheelWearDistances()[slot] * PufferfishChariotConfig.value(PufferfishChariotConfig.WEAR_DISTANCE_MULTIPLIER);
        if (perDamage <= 0.0) return;
        odometer[slot] += (float) (distance * org.glavo.mcmod.pufferfish.weather.PufferfishWeather.tireWearMultiplier(server, blockPosition()));
        while (odometer[slot] >= perDamage) {
            odometer[slot] -= (float) perDamage;
            if (!damageWheel(server, slot)) return;
        }
    }

    /// Applies one point of durability damage to a wheel, respecting Unbreaking and updating specs.
    boolean damageWheel(ServerLevel server, int slot) {
        var stack = wheel(slot);
        if (stack.isEmpty()) return false;
        var driver = getControllingPassenger();
        if (driver != null && driver.hasInfiniteMaterials()) return true;
        PufferfishDurability.activate(stack);
        int beforeStage = PufferfishDurability.deflationStage(stack);
        boolean[] broken = {false};
        stack.hurtAndBreak(1, server, null, ignored -> broken[0] = true);
        if (broken[0] || stack.isEmpty()) {
            setWheel(slot, ItemStack.EMPTY);
            server.playSound(null, blockPosition(), SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 0.8F, 0.9F);
            return false;
        }
        entityData.set(WHEEL_DATA[slot], stack);
        if (PufferfishDurability.deflationStage(stack) != beforeStage) {
            recomputeSpecs();
        }
        return true;
    }

    /// Stores an updated wheel item directly into the synchronized slot data without recomputing specs.
    void storeWheelData(int slot, ItemStack stack) {
        entityData.set(WHEEL_DATA[slot], stack);
    }

    /// Triggers heavy-wheel landing shockwaves and Wind Burst rebounds when falling from height.
    private void handleLanding(ServerLevel server, float distance) {
        ChariotCombat.handleLanding(this, server, distance);
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        // Heavy wheels absorb fall impact and convert it into a landing shockwave instead of hurting riders.
        if (specs.heavyCount() >= 2 && distance > 2.5F) {
            if (level() instanceof ServerLevel server) {
                peakFallDistance = Math.max(peakFallDistance, distance);
                handleLanding(server, peakFallDistance);
                peakFallDistance = 0.0F;
            }
            return false;
        }
        return false;
    }

    /// Shares experience orbs picked up by the driver with awakened and Mending wheels.
    public void absorbExperience(ServerPlayer player, int amount) {
        if (specs.wheelCount() == 0) return;
        boolean inConduitRange = org.glavo.mcmod.pufferfish.PufferfishConduitSpawning.isInRange(player.level(), player.blockPosition());
        int cultivationAward = (int) Math.min(Integer.MAX_VALUE,
                Math.round(amount * org.glavo.mcmod.pufferfish.weather.PufferfishWeather.cultivationMultiplier(player.level())));
        for (int i = 0; i < WHEEL_COUNT; i++) {
            var stack = wheel(i);
            if (stack.isEmpty()) continue;
            if (VehicleExperienceHelper.apply(player, stack, amount, inConduitRange, cultivationAward)) {
                entityData.set(WHEEL_DATA[i], stack);
                recomputeSpecs();
            }
        }
    }

    /// Returns whether the target is still inside its recent ramming cooldown window.
    boolean isOnRamCooldown(LivingEntity entity) {
        var expiry = ramCooldowns.get(entity.getUUID());
        return expiry != null && expiry > tickCount;
    }

    /// Removes expired entries from the server ramming cooldown table.
    private void pruneRamCooldowns() {
        ramCooldowns.values().removeIf(expiry -> expiry <= tickCount);
    }

    /// Picks the next occupied wheel slot in round-robin order for balanced wear distribution.
    int nextOccupiedSlot() {
        for (int offset = 0; offset < WHEEL_COUNT; offset++) {
            int slot = (ramWearCursor + offset) % WHEEL_COUNT;
            if (!wheelRaw(slot).isEmpty()) {
                ramWearCursor = (slot + 1) % WHEEL_COUNT;
                return slot;
            }
        }
        return -1;
    }

    /// Returns the first wheel slot holding a sculk pufferfish, or -1 if none is equipped.
    public int firstSculkWheelSlot() {
        for (int i = 0; i < WHEEL_COUNT; i++) {
            if (wheelRaw(i).is(PufferfishItems.SCULK.get())) return i;
        }
        return -1;
    }

    /// Applies soul-devouring cultivation and Mending rewards to the specified sculk wheel while preserving pressure and wear.
    public boolean awardSoulToSculkWheel(ServerLevel server, int slot, int baseAward, @Nullable ServerPlayer owner) {
        if (slot < 0 || slot >= WHEEL_COUNT) return false;
        var stack = wheel(slot);
        if (!stack.is(PufferfishItems.SCULK.get())) return false;
        if (!org.glavo.mcmod.pufferfish.SculkPufferfishBehavior.applySoulReward(
                server, stack, baseAward, owner, blockPosition(), random)) {
            return false;
        }
        entityData.set(WHEEL_DATA[slot], stack);
        recomputeSpecs();
        return true;
    }

    /// Returns a copy of the first wheel matching the supplied predicate, or empty if none matches.
    ItemStack firstMatchingWheel(java.util.function.Predicate<ItemStack> predicate) {
        for (int i = 0; i < WHEEL_COUNT; i++) {
            var stack = wheelRaw(i);
            if (!stack.isEmpty() && predicate.test(stack)) return stack.copy();
        }
        return ItemStack.EMPTY;
    }

    /// Constructs a chariot ram damage source attributed to the driver when present.
    public DamageSource ramDamageSource(ServerLevel server, @Nullable Entity driver) {
        return new DamageSource(
                server.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(PufferfishChariots.RAM_DAMAGE_TYPE),
                this,
                driver == null ? this : driver);
    }

    /// Restores the chassis skin and independent wheel state, including saves predating skin selection.
    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        @Nullable var id = ResourceLocation.tryParse(tag.getString("Skin"));
        setSkin(id != null && BuiltInRegistries.BLOCK.get(id) instanceof PufferfishSkinBlock skin ? skin : PufferfishBlocks.skin(null));
        if (tag.contains("Wheels", Tag.TAG_LIST)) {
            var list = tag.getList("Wheels", Tag.TAG_COMPOUND);
            for (int i = 0; i < WHEEL_COUNT; i++) {
                var stack = i < list.size()
                        ? ItemStack.parseOptional(registryAccess(), list.getCompound(i))
                        : ItemStack.EMPTY;
                entityData.set(WHEEL_DATA[i], PufferfishItems.isPufferfish(stack) ? stack.copyWithCount(1) : ItemStack.EMPTY);
            }
        }
        int[] pressures = tag.getIntArray("Pressures");
        int[] releases = tag.getIntArray("ReleaseTicks");
        int packed = 0;
        for (int i = 0; i < WHEEL_COUNT; i++) {
            int p = i < pressures.length ? Mth.clamp(pressures[i], 0, BURST_PRESSURE - 1) : 0;
            packed |= p << (i * 4);
            releaseTicks[i] = p > 0 && i < releases.length ? Mth.clamp(releases[i], 1, RELEASE_DELAY) : 0;
        }
        entityData.set(PRESSURES, packed);
        if (tag.contains("Odometer", Tag.TAG_LIST)) {
            var list = tag.getList("Odometer", Tag.TAG_FLOAT);
            for (int i = 0; i < WHEEL_COUNT; i++) {
                odometer[i] = i < list.size() ? Math.max(0.0F, list.getFloat(i)) : 0.0F;
            }
        }
        entityData.set(BOOST_COOLDOWN, Math.max(0, tag.getInt("BoostCooldown")));
        entityData.set(BOOST_TICKS, Math.max(0, tag.getInt("BoostTicks")));
        prevTickPos = position();
        recomputeSpecs();
    }

    /// Writes a stable skin registry name alongside wheel contents and driving state.
    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putString("Skin", BuiltInRegistries.BLOCK.getKey(skin()).toString());
        var wheels = new ListTag();
        for (int i = 0; i < WHEEL_COUNT; i++) {
            wheels.add(wheelRaw(i).saveOptional(registryAccess()));
        }
        tag.put("Wheels", wheels);
        int[] pressures = new int[WHEEL_COUNT];
        for (int i = 0; i < WHEEL_COUNT; i++) pressures[i] = pressure(i);
        tag.putIntArray("Pressures", pressures);
        tag.putIntArray("ReleaseTicks", releaseTicks.clone());
        var odo = new ListTag();
        for (int i = 0; i < WHEEL_COUNT; i++) odo.add(net.minecraft.nbt.FloatTag.valueOf(odometer[i]));
        tag.put("Odometer", odo);
        tag.putInt("BoostCooldown", boostCooldown());
        tag.putInt("BoostTicks", boostTicks());
    }

    @Override
    public Direction getMotionDirection() {
        return getDirection();
    }
}
