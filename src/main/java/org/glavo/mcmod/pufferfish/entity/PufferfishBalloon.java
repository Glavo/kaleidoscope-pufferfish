// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.glavo.mcmod.pufferfish.CopperPufferfish;
import org.glavo.mcmod.pufferfish.PufferfishAdvancements;
import org.glavo.mcmod.pufferfish.PufferfishBalloonConfig;
import org.glavo.mcmod.pufferfish.PufferfishBalloons;
import org.glavo.mcmod.pufferfish.PufferfishChanneling;
import org.glavo.mcmod.pufferfish.PufferfishCombat;
import org.glavo.mcmod.pufferfish.PufferfishCultivation;
import org.glavo.mcmod.pufferfish.PufferfishDurability;
import org.glavo.mcmod.pufferfish.PufferfishEnchantments;
import org.glavo.mcmod.pufferfish.PufferfishItems;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.PufferfishPumpBlockEntity;
import org.glavo.mcmod.pufferfish.PufferfishPumpItem;
import org.glavo.mcmod.pufferfish.PufferfishWindBurst;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeather;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// A two-seat hot-air balloon suspended beneath a single hot-swappable giant pufferfish envelope.
@NotNullByDefault
public final class PufferfishBalloon extends VehicleEntity implements Leashable {
    /// Pressure level at which a full-durability balloon envelope bursts and ejects.
    public static final int BURST_PRESSURE = PufferfishPumpBlockEntity.BURST_PRESSURE;
    /// Base visual scale multiplier for the overhead giant pufferfish envelope.
    public static final float BASE_BALLOON_SCALE = 2.8F;
    /// Base collision width of the wooden-and-copper basket.
    private static final float BASE_WIDTH = 1.9F;
    /// Maximum passenger capacity (pilot and co-pilot).
    private static final int MAX_PASSENGERS = 2;
    /// Ticks before excess envelope pressure begins venting down.
    private static final int RELEASE_DELAY = 60;
    /// Ticks between successive vents after venting starts.
    private static final int RELEASE_INTERVAL = 20;
    /// Duration of each radiant night-vision pulse.
    private static final int NIGHT_VISION_DURATION = 300;
    /// Refresh threshold preventing vanilla night-vision flicker.
    private static final int NIGHT_VISION_REFRESH = 240;
    /// Blast radius of a nondestructive high-altitude envelope burst.
    private static final double BURST_RADIUS = 3.5;

    /// Synchronized pufferfish envelope item stack.
    private static final EntityDataAccessor<ItemStack> BALLOON_FISH =
            SynchedEntityData.defineId(PufferfishBalloon.class, EntityDataSerializers.ITEM_STACK);
    /// Synchronized overpressure level (0..5).
    private static final EntityDataAccessor<Integer> PRESSURE =
            SynchedEntityData.defineId(PufferfishBalloon.class, EntityDataSerializers.INT);
    /// Synchronized valve state (-1 descending, 0 hovering, 1 ascending).
    private static final EntityDataAccessor<Integer> VALVE_STATE =
            SynchedEntityData.defineId(PufferfishBalloon.class, EntityDataSerializers.INT);
    /// Synchronized thermal updraft flag enabling client prediction above Nether heat sources.
    private static final EntityDataAccessor<Boolean> OVER_THERMAL_HEAT =
            SynchedEntityData.defineId(PufferfishBalloon.class, EntityDataSerializers.BOOLEAN);

    /// Cached specifications derived from the currently equipped envelope.
    private BalloonSpecs specs = BalloonSpecs.EMPTY;
    /// Active leash binding data for harbor and sky-island mooring.
    private @Nullable LeashData leashData;
    /// Ticks remaining before excess pressure steps down.
    private int releaseTicks;
    /// Accumulated flight/climb distance since the last durability wear tick.
    private float flightOdometer;
    /// Whether the pilot has already seen the control hint during this mount session.
    private boolean flightHintShown;
    /// Cached previous ground/water state for soft landing audio.
    private boolean wasSupported;
    /// Client-side target interpolation step counter.
    private int lerpSteps;
    /// Interpolated client target X coordinate.
    private double lerpX;
    /// Interpolated client target Y coordinate.
    private double lerpY;
    /// Interpolated client target Z coordinate.
    private double lerpZ;
    /// Interpolated client target yaw rotation.
    private double lerpYRot;
    /// Interpolated client target pitch rotation.
    private double lerpXRot;
    /// Smoothed pendulum roll angle for rendering.
    private float swayRoll;
    /// Previous tick pendulum roll angle.
    private float swayRollO;
    /// Smoothed pendulum pitch angle for rendering.
    private float swayPitch;
    /// Previous tick pendulum pitch angle.
    private float swayPitchO;
    /// Smoothly tracked yaw angular velocity.
    private float yawVelocity;
    /// Client input forward flag.
    private boolean inputForward;
    /// Client input backward flag.
    private boolean inputBack;
    /// Client input left turn flag.
    private boolean inputLeft;
    /// Client input right turn flag.
    private boolean inputRight;
    /// Client input ascend (Space) flag.
    private boolean inputAscend;
    /// Client input descend (Sprint/Ctrl) flag.
    private boolean inputDescend;
    /// Cooldown preventing heavy-balloon groan spam when holding Space on land.
    private int heavyGroanCooldown;
    /// Game time of the last accepted manual pump stroke against this balloon.
    private long lastPumpTick = Long.MIN_VALUE;

    /// Constructs a pufferfish balloon entity.
    public PufferfishBalloon(EntityType<? extends PufferfishBalloon> type, Level level) {
        super(type, level);
        this.blocksBuilding = true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(BALLOON_FISH, ItemStack.EMPTY);
        builder.define(PRESSURE, 0);
        builder.define(VALVE_STATE, 0);
        builder.define(OVER_THERMAL_HEAT, false);
    }

    /// Returns a defensive copy of the equipped pufferfish envelope.
    public ItemStack balloonFish() {
        return entityData.get(BALLOON_FISH).copy();
    }

    /// Returns the raw synchronized stack without copying for read-only callers.
    public ItemStack balloonFishReadOnly() {
        return entityData.get(BALLOON_FISH);
    }

    /// Returns whether the balloon is currently flagged as hovering above a Nether lava thermal.
    public boolean isOverThermalHeat() {
        return entityData.get(OVER_THERMAL_HEAT);
    }

    /// Returns the raw synchronized stack without copying for internal read-only checks.
    private ItemStack balloonFishRaw() {
        return entityData.get(BALLOON_FISH);
    }

    /// Installs or clears the pufferfish envelope and refreshes derived specs and collision height.
    public void setBalloonFish(ItemStack stack) {
        boolean wasEmpty = !specs.equipped();
        var clean = PufferfishItems.isPufferfish(stack) ? stack.copyWithCount(1) : ItemStack.EMPTY;
        entityData.set(BALLOON_FISH, clean);
        if (clean.isEmpty()) {
            entityData.set(PRESSURE, 0);
            releaseTicks = 0;
            entityData.set(VALVE_STATE, 0);
        }
        recomputeSpecs();
        if (wasEmpty && specs.equipped() && !specs.heavy() && getDeltaMovement().y < -0.12) {
            // Arrest rapid free-fall quickly when a pilot deploys a fresh envelope mid-drop.
            setDeltaMovement(getDeltaMovement().x, getDeltaMovement().y * 0.35, getDeltaMovement().z);
        }
    }

    /// Returns cached immutable specifications for the current envelope.
    public BalloonSpecs specs() {
        return specs;
    }

    /// Returns the current overpressure level (0..4; 5 triggers bursting).
    public int pressure() {
        return entityData.get(PRESSURE);
    }

    /// Sets the overpressure level clamped to safe non-burst range.
    public void setPressure(int value) {
        int clamped = Mth.clamp(value, 0, BURST_PRESSURE - 1);
        entityData.set(PRESSURE, clamped);
        releaseTicks = clamped > 0 ? RELEASE_DELAY : 0;
    }

    /// Returns current valve state (-1 descending, 0 hovering, 1 ascending).
    public int valveState() {
        return entityData.get(VALVE_STATE);
    }

    /// Returns interpolated pendulum roll angle in degrees for rendering.
    public float swayRoll(float partialTick) {
        return Mth.lerp(partialTick, swayRollO, swayRoll);
    }

    /// Returns interpolated pendulum pitch angle in degrees for rendering.
    public float swayPitch(float partialTick) {
        return Mth.lerp(partialTick, swayPitchO, swayPitch);
    }

    /// Returns the vertical center offset of the overhead balloon envelope above the basket origin.
    public static float balloonCenterY(float sizeScale) {
        float clamped = Math.min(sizeScale, 1.45F);
        float visualScale = BASE_BALLOON_SCALE * clamped;
        return 1.72F + visualScale * 0.42F;
    }

    /// Returns whether this balloon currently operates as a submerged heavy bathyscaphe.
    public boolean isSubmergedBathyscaphe() {
        return specs.equipped() && specs.heavy() && (isInWater() || isUnderWater());
    }

    /// Recomputes cached specs and refreshes collision bounds.
    private void recomputeSpecs() {
        specs = BalloonSpecs.compute(balloonFishRaw());
        refreshDimensions();
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return EntityDimensions.scalable(BASE_WIDTH, specs.entityHeight()).withEyeHeight(1.3F);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (BALLOON_FISH.equals(key)) {
            recomputeSpecs();
        }
    }

    @Override
    public @Nullable LeashData getLeashData() {
        return leashData;
    }

    @Override
    public void setLeashData(@Nullable LeashData data) {
        this.leashData = data;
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
        return specs.fireResistant() || super.fireImmune();
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return super.isInvulnerableTo(source)
                || source.is(ThrownPufferfish.DAMAGE_TYPE)
                || source.getEntity() instanceof Player player && source.getDirectEntity() != player && player.getAbilities().instabuild
                || source.is(DamageTypeTags.IS_EXPLOSION) && specs.sturdy()
                || source.is(DamageTypeTags.IS_FIRE) && specs.fireResistant();
    }

    @Override
    public boolean ignoreExplosion(Explosion explosion) {
        return specs.sturdy();
    }

    @Override
    public Item getDropItem() {
        return PufferfishBalloons.ITEM.get();
    }

    @Override
    public ItemStack getPickResult() {
        return new ItemStack(getDropItem());
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return getPassengers().size() < MAX_PASSENGERS;
    }

    @Override
    public @Nullable LivingEntity getControllingPassenger() {
        for (var passenger : getPassengers()) {
            if (passenger instanceof Player player) return player;
        }
        return null;
    }

    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float partialTick) {
        int index = getPassengers().indexOf(passenger);
        boolean coPilot = index > 0 || (passenger instanceof Cat && getControllingPassenger() != null);
        double localZ = coPilot ? -0.36 : 0.28;
        double localX = passenger instanceof Cat && coPilot ? 0.32 : 0.0;
        double y = passenger instanceof Cat ? 0.26 : 0.24;
        return new Vec3(localX, y, localZ).yRot(-getYRot() * Mth.DEG_TO_RAD);
    }

    @Override
    public void positionRider(Entity passenger, MoveFunction callback) {
        super.positionRider(passenger, callback);
        if (passenger instanceof Player) {
            passenger.setYRot(passenger.getYRot() + yawVelocity);
            passenger.setYHeadRot(passenger.getYHeadRot() + yawVelocity);
        }
    }

    /// Grants buoyant parachute slow falling when a passenger exits an active balloon.
    @Override
    protected void removePassenger(Entity passenger) {
        if (!level().isClientSide() && passenger instanceof LivingEntity living) {
            int buoyant = org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.traitGrade(balloonFishRaw(),
                    org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.BUOYANT);
            if (buoyant > 0) {
                living.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, buoyant >= 2 ? 200 : 100, 0));
            }
        }
        super.removePassenger(passenger);
    }

    @Override
    public void onPassengerTurned(Entity passenger) {
        float diff = Mth.wrapDegrees(passenger.getYRot() - getYRot());
        float clamped = Mth.clamp(diff, -120.0F, 120.0F);
        passenger.yRotO += clamped - diff;
        passenger.setYRot(passenger.getYRot() + clamped - diff);
        passenger.setYHeadRot(passenger.getYRot());
    }

    /// Updates local pilot control inputs.
    public void setInput(boolean forward, boolean back, boolean left, boolean right, boolean ascend, boolean descend) {
        this.inputForward = forward;
        this.inputBack = back;
        this.inputLeft = left;
        this.inputRight = right;
        this.inputAscend = ascend;
        this.inputDescend = descend;
    }

    /// Accepts serverbound control packets from the active pilot.
    public void applyClientInput(boolean forward, boolean back, boolean left, boolean right, boolean ascend, boolean descend) {
        setInput(forward, back, left, right, ascend, descend);
    }

    /// Handles pump repair/overpressure, hot-swapping envelopes, lead mooring, sneaking removal, and boarding.
    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        var held = player.getItemInHand(hand);

        // Vanilla-style lead mooring for harbors and floating islands.
        if (held.is(Items.LEAD) && !level().isClientSide) {
            if (isLeashed() && getLeashHolder() == player) {
                dropLeash(true, !player.getAbilities().instabuild);
                return InteractionResult.SUCCESS;
            }
            if (!isLeashed()) {
                setLeashedTo(player, true);
                held.consume(1, player);
                level().playSound(null, blockPosition(), SoundEvents.LEASH_KNOT_PLACE, SoundSource.PLAYERS, 0.8F, 1.0F);
                return InteractionResult.SUCCESS;
            }
        }
        if (isLeashed() && getLeashHolder() == player && held.isEmpty() && !player.isSecondaryUseActive()) {
            if (!level().isClientSide) dropLeash(true, !player.getAbilities().instabuild);
            return InteractionResult.sidedSuccess(level().isClientSide);
        }

        // Pump inflates worn envelopes or drives overpressure turbo / bursting.
        if (held.is(PufferfishItems.PUMP.get()) && specs.equipped()) {
            if (!level().isClientSide) {
                pumpBalloon((ServerLevel) level(), player, hand, held);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }

        // Equip a fresh pufferfish envelope into an empty basket.
        if (!specs.equipped() && PufferfishItems.isPufferfish(held)) {
            if (!level().isClientSide) {
                var installed = held.copyWithCount(1);
                PufferfishDurability.activate(installed);
                setBalloonFish(installed);
                held.consume(1, player);
                level().playSound(null, blockPosition(), SoundEvents.PUFFER_FISH_BLOW_UP, SoundSource.PLAYERS, 1.0F, 0.82F);
                level().gameEvent(player, GameEvent.EQUIP, position());
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }

        // Sneak with empty hand detaches the envelope unless bound by Curse of Binding.
        if (player.isSecondaryUseActive() && held.isEmpty() && specs.equipped()) {
            if (!level().isClientSide) {
                detachBalloon(player);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }

        if (player.isSecondaryUseActive()) {
            return InteractionResult.PASS;
        }
        if (!level().isClientSide && canAddPassenger(player)) {
            if (player.startRiding(this)) {
                flightHintShown = false;
                return InteractionResult.SUCCESS;
            }
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    /// Inflates a damaged envelope, raises turbo pressure, or triggers a high-altitude burst at the gene-adjusted cap.
    private void pumpBalloon(ServerLevel server, Player player, InteractionHand hand, ItemStack pump) {
        var fish = balloonFish();
        if (fish.isEmpty()) return;
        long now = server.getGameTime();
        if (lastPumpTick != Long.MIN_VALUE && now - lastPumpTick < PufferfishPumpBlockEntity.REBOUND_TICKS) {
            return;
        }
        lastPumpTick = now;
        if (PufferfishPumpItem.canInflate(fish)) {
            int maxDamage = fish.getMaxDamage();
            int restore = (maxDamage + 9) / 10;
            if (org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.hasTrait(fish,
                    org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.VOLATILE)) {
                restore *= 2;
            }
            int thick = org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.traitGrade(fish,
                    org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.THICK_SKINNED);
            if (thick == 2) restore = Math.max(1, (int) Math.round(restore * 0.70));
            else if (thick == 1) restore = Math.max(1, (int) Math.round(restore * 0.80));
            fish.setDamageValue(Math.max(0, fish.getDamageValue() - restore));
            setBalloonFish(fish);
            setPressure(0);
            server.playSound(null, blockPosition(), SoundEvents.PUFFER_FISH_BLOW_UP, SoundSource.PLAYERS, 0.9F, 0.95F);
            server.sendParticles(ParticleTypes.CLOUD, getX(), getY() + balloonCenterY(specs.visualScale()), getZ(),
                    10, 0.5, 0.4, 0.5, 0.05);
            if (player instanceof ServerPlayer serverPlayer) {
                PufferfishAdvancements.INFLATE_PUFFERFISH.get().trigger(serverPlayer);
            }
            return;
        }

        int next = pressure() + 1;
        int burstLimit = org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects.burstPressure(fish);
        if (next >= burstLimit && PufferfishBalloonConfig.value(PufferfishBalloonConfig.OVERPRESSURE_BURST_ENABLED)) {
            burstBalloon(server, player);
            return;
        }
        setPressure(Math.min(next, burstLimit - 1));
        server.playSound(null, blockPosition(), SoundEvents.PUFFER_FISH_BLOW_UP, SoundSource.PLAYERS,
                0.85F, 0.85F + 0.14F * pressure());
        server.sendParticles(ParticleTypes.CLOUD, getX(), getY() + balloonCenterY(specs.visualScale()), getZ(),
                8, 0.6, 0.4, 0.6, 0.06);
    }

    /// Triggers a nondestructive high-altitude envelope blowout, ejecting the fish near breakage.
    public void burstBalloon(ServerLevel server, @Nullable Entity actor) {
        var fish = balloonFish();
        if (fish.isEmpty()) return;
        int buoyant = org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.traitGrade(fish,
                org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.BUOYANT);
        if (buoyant > 0) {
            int duration = buoyant >= 2 ? 200 : 100;
            for (var passenger : getPassengers()) {
                if (passenger instanceof LivingEntity living) {
                    living.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, duration, 0));
                }
            }
        }
        var center = position().add(0.0, balloonCenterY(specs.visualScale()), 0.0);
        var poison = specs.poison();
        setBalloonFish(ItemStack.EMPTY);

        server.gameEvent(this, GameEvent.EXPLODE, center);
        server.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.1F, 1.15F);
        server.sendParticles(ParticleTypes.EXPLOSION, center.x, center.y, center.z, 1, 0, 0, 0, 0);
        server.sendParticles(ParticleTypes.CLOUD, center.x, center.y, center.z, 32, 0.8, 0.6, 0.8, 0.18);

        @Nullable Player blame = actor instanceof Player p ? p
                : (getControllingPassenger() instanceof Player pilot ? pilot : null);
        var damageSource = PufferfishPumpBlockEntity.burstDamageSource(server, blame, center);
        var effectSource = actor != null ? actor : this;
        for (var target : server.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(BURST_RADIUS),
                entity -> entity.isAlive() && !entity.isSpectator()
                        && !(entity instanceof Cat) && !(entity instanceof Pufferfish)
                        && entity.getVehicle() != this)) {
            double dist = Math.sqrt(target.distanceToSqr(center));
            double strength = Math.max(0.0, 1.0 - dist / BURST_RADIUS);
            if (strength <= 0.0) continue;
            if (target.hurt(damageSource, (float) (6.0 * strength))) {
                if (PufferfishItems.isRadiant(fish)) {
                    PufferfishCombat.applyPassiveEffect(fish, target, effectSource);
                } else if (poison != null) {
                    poison.apply(target, effectSource, PufferfishCombat.STATUS_EFFECT_DURATION_TICKS);
                }
            }
            var push = target.position().subtract(center);
            if (push.lengthSqr() > 1.0E-5) {
                push = push.normalize().scale(0.85 * strength);
                target.push(push.x, 0.35 * strength, push.z);
                target.hurtMarked = true;
            }
        }

        // Eject the overpressured envelope at 10% durability so it can be recovered and reinflated.
        PufferfishDurability.activate(fish);
        int maxDamage = fish.getMaxDamage();
        fish.setDamageValue(maxDamage - Math.max(1, maxDamage / 10));
        double angle = server.random.nextDouble() * Math.PI * 2.0;
        var drop = new ItemEntity(server, center.x, center.y, center.z, fish,
                Math.cos(angle) * 0.25, 0.38, Math.sin(angle) * 0.25);
        drop.setDefaultPickUpDelay();
        server.addFreshEntity(drop);

        if (actor instanceof ServerPlayer sp) {
            PufferfishAdvancements.BALLOON_BURST.get().trigger(sp);
        }
        if (getControllingPassenger() instanceof ServerPlayer pilot && pilot != actor) {
            PufferfishAdvancements.BALLOON_BURST.get().trigger(pilot);
        }
    }

    /// Removes the equipped envelope unless locked by Curse of Binding on a non-creative player.
    private void detachBalloon(Player player) {
        var fish = balloonFish();
        if (fish.isEmpty()) return;
        if (!player.getAbilities().instabuild && EnchantmentHelper.has(fish, net.minecraft.world.item.enchantment.EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE)) {
            level().playSound(null, blockPosition(), SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.PLAYERS, 0.8F, 0.7F);
            return;
        }
        setBalloonFish(ItemStack.EMPTY);
        if (!player.getInventory().add(fish)) {
            player.drop(fish, false);
        }
        level().playSound(null, blockPosition(), SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.PLAYERS, 0.85F, 0.9F);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (isInvulnerableTo(source) || isRemoved()) return false;
        if (level().isClientSide) return true;

        var server = (ServerLevel) level();
        float effective = amount;
        if (specs.iron() && source.is(DamageTypeTags.IS_PROJECTILE)) {
            effective *= 0.5F;
        }
        if (source.getEntity() instanceof LivingEntity attacker && !(attacker instanceof Cat) && !(attacker instanceof Pufferfish)) {
            retaliate(server, attacker, source);
        }
        return super.hurt(source, effective);
    }

    /// Retaliates with thorns, poison, or weather-boosted Channeling lightning when struck.
    private void retaliate(ServerLevel server, LivingEntity attacker, DamageSource source) {
        var fish = balloonFishRaw();
        if (fish.isEmpty()) return;
        if (specs.channelingLevel() > 0 && PufferfishWeather.allowsChanneling(server)) {
            PufferfishChanneling.hitEntity(this, getControllingPassenger(), fish, attacker);
        }
        int thorns = PufferfishEnchantments.storedLevel(fish, Enchantments.THORNS);
        if (thorns > 0 && !source.is(DamageTypes.THORNS)) {
            if (attacker.hurt(damageSources().thorns(this), Math.min(4.0F, thorns + 1.0F))) {
                if (specs.poison() != null) {
                    specs.poison().apply(attacker, this, PufferfishCombat.STATUS_EFFECT_DURATION_TICKS);
                }
            }
        } else if (specs.poison() != null && (source.is(DamageTypeTags.BYPASSES_SHIELD) || source.getDirectEntity() == attacker)) {
            specs.poison().apply(attacker, this, PufferfishCombat.STATUS_EFFECT_DURATION_TICKS / 2);
        }
    }

    @Override
    public void destroy(DamageSource source) {
        if (!level().isClientSide) {
            dropLeash(true, true);
            if (level().getGameRules().getBoolean(GameRules.RULE_DOENTITYDROPS)) {
                var fish = balloonFish();
                if (!fish.isEmpty()) {
                    spawnAtLocation(fish, 0.8F);
                    setBalloonFish(ItemStack.EMPTY);
                }
                spawnAtLocation(getDropItem());
            }
        }
        discard();
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide && reason.shouldDestroy()) {
            dropLeash(true, true);
        }
        super.remove(reason);
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        this.lerpX = x;
        this.lerpY = y;
        this.lerpZ = z;
        this.lerpYRot = yRot;
        this.lerpXRot = xRot;
        this.lerpSteps = Math.max(1, steps);
    }

    /// Preserves pending X interpolation coordinate when partial packets arrive.
    @Override
    public double lerpTargetX() {
        return lerpSteps > 0 ? lerpX : getX();
    }

    /// Preserves pending Y interpolation coordinate when partial packets arrive.
    @Override
    public double lerpTargetY() {
        return lerpSteps > 0 ? lerpY : getY();
    }

    /// Preserves pending Z interpolation coordinate when partial packets arrive.
    @Override
    public double lerpTargetZ() {
        return lerpSteps > 0 ? lerpZ : getZ();
    }

    /// Preserves pending yaw interpolation angle when partial packets arrive.
    @Override
    public float lerpTargetYRot() {
        return lerpSteps > 0 ? (float) lerpYRot : getYRot();
    }

    /// Preserves pending pitch interpolation angle when partial packets arrive.
    @Override
    public float lerpTargetXRot() {
        return lerpSteps > 0 ? (float) lerpXRot : getXRot();
    }

    @Override
    public void tick() {
        if (getHurtTime() > 0) setHurtTime(getHurtTime() - 1);
        if (getDamage() > 0.0F) setDamage(getDamage() - 1.0F);
        if (heavyGroanCooldown > 0) heavyGroanCooldown--;
        super.tick();

        if (level().isClientSide) {
            tickClient();
        } else {
            tickServer();
        }
    }

    /// Runs server-authoritative mooring, weathering, radiant buffs, wear and physics simulation.
    private void tickServer() {
        var server = (ServerLevel) level();
        Leashable.tickLeash(this);

        if (pressure() > 0) {
            if (--releaseTicks <= 0) {
                int next = pressure() - 1;
                entityData.set(PRESSURE, next);
                releaseTicks = next > 0 ? RELEASE_INTERVAL : 0;
                server.playSound(null, blockPosition(), SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.BLOCKS, 0.55F, 1.15F);
            }
        }

        if (tickCount % 20 == 0) {
            entityData.set(OVER_THERMAL_HEAT, checkThermalHeat(server));
            tryOxidizeCopper(server);
        }

        var envelopeGenes = org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.of(balloonFishRaw());
        if (specs.radiant() || !envelopeGenes.isDefault()) {
            for (var passenger : getPassengers()) {
                if (passenger instanceof LivingEntity living) {
                    if (specs.radiant()) {
                        var current = living.getEffect(MobEffects.NIGHT_VISION);
                        if (current == null || current.getDuration() < NIGHT_VISION_REFRESH) {
                            living.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, NIGHT_VISION_DURATION, 0, false, false));
                        }
                    }
                    if (!envelopeGenes.isDefault() && tickCount % 20 == 0) {
                        org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects.applyRiderBenefits(
                                living, org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects.traitGrades(envelopeGenes));
                    }
                }
            }
        }

        var driver = getControllingPassenger();
        if (driver instanceof ServerPlayer sp && !flightHintShown) {
            flightHintShown = true;
            sp.displayClientMessage(Component.translatable("message.pufferfish_please.balloon.controls"), true);
        } else if (driver == null) {
            flightHintShown = false;
        }

        var before = position();
        if (shouldSimulateOnServer()) {
            tickPhysics();
        } else {
            updateValveState();
        }
        var after = position();

        if (specs.equipped()) {
            double moved = after.distanceTo(before);
            double climbWork = inputAscend ? 0.25 : 0.0;
            if (isLeashed()) {
                // Keep moored harbor balloons completely free of wear.
                moved = 0.0;
                climbWork = 0.0;
            }
            if (specs.heavy() && isInWater()) {
                if (driver instanceof ServerPlayer sp) {
                    PufferfishAdvancements.BALLOON_BATHYSCAPHE.get().trigger(sp);
                }
                if (moved > 0.14) heavyUnderwaterImpact(server, moved);
            } else if (!specs.heavy() && after.y > before.y + 0.03 && driver instanceof ServerPlayer sp) {
                PufferfishAdvancements.BALLOON_FLIGHT.get().trigger(sp);
            }
            // Starlight Tide eliminates wear while hovering smoothly in mid-air.
            boolean starlightHover = PufferfishWeather.isActive(server, PufferfishWeatherType.STARLIGHT_TIDE)
                    && moved < 0.04 && !inputAscend && !inputDescend;
            if (!starlightHover && (moved > 0.01 || climbWork > 0.0)) {
                addWearDistance(server, moved + climbWork);
            }
        }
    }

    /// Runs client interpolation, local pilot prediction, sway motion, and ambient particles.
    private void tickClient() {
        var before = position();
        if (isControlledByLocalInstance()) {
            lerpSteps = 0;
            tickPhysics();
            // Resume relative packet decoding from the current predicted parking spot after dismount.
            syncPacketPositionCodec(getX(), getY(), getZ());
        } else {
            tickLerp();
        }

        swayRollO = swayRoll;
        swayPitchO = swayPitch;
        double dx = getX() - before.x;
        double dz = getZ() - before.z;
        double rad = getYRot() * Mth.DEG_TO_RAD;
        double forwardDot = dx * -Math.sin(rad) + dz * Math.cos(rad);
        double sideDot = dx * Math.cos(rad) + dz * Math.sin(rad);
        float windSway = Mth.sin((tickCount) * 0.055F) * (isLeashed() ? 3.5F : 1.4F);
        float targetRoll = Mth.clamp((float) (-sideDot * 28.0) + windSway + yawVelocity * 1.4F, -12.0F, 12.0F);
        float targetPitch = Mth.clamp((float) (-forwardDot * 24.0), -10.0F, 10.0F);
        swayRoll = Mth.lerp(0.15F, swayRoll, targetRoll);
        swayPitch = Mth.lerp(0.15F, swayPitch, targetPitch);

        // Ambient visual trails for radiant starlight, venting descents, and high overpressure.
        if (specs.equipped()) {
            double topY = getY() + balloonCenterY(specs.visualScale());
            if (specs.radiant() && (dx * dx + dz * dz > 0.002 || Math.abs(getY() - before.y) > 0.02)) {
                int count = PufferfishWeather.isActive(level(), PufferfishWeatherType.STARLIGHT_TIDE) ? 2 : 1;
                for (int i = 0; i < count; i++) {
                    level().addParticle(ParticleTypes.END_ROD,
                            getX() + (random.nextDouble() - 0.5) * 1.2,
                            topY + (random.nextDouble() - 0.5) * 0.6,
                            getZ() + (random.nextDouble() - 0.5) * 1.2,
                            0.0, -0.02, 0.0);
                }
            }
            if (valveState() < 0 && random.nextInt(2) == 0) {
                level().addParticle(ParticleTypes.CLOUD, getX(), topY + 0.9, getZ(), 0.0, 0.10, 0.0);
            }
            if (pressure() >= 3 && random.nextInt(3) == 0) {
                level().addParticle(ParticleTypes.CLOUD,
                        getX() + (random.nextDouble() - 0.5) * 1.4,
                        topY + (random.nextDouble() - 0.5) * 0.8,
                        getZ() + (random.nextDouble() - 0.5) * 1.4,
                        0.0, 0.05, 0.0);
            }
        }
    }

    /// Interpolates remote client position and orientation smoothly.
    private void tickLerp() {
        if (lerpSteps <= 0) return;
        double x = getX() + (lerpX - getX()) / lerpSteps;
        double y = getY() + (lerpY - getY()) / lerpSteps;
        double z = getZ() + (lerpZ - getZ()) / lerpSteps;
        double dYaw = Mth.wrapDegrees(lerpYRot - getYRot());
        setYRot((float) (getYRot() + dYaw / lerpSteps));
        setXRot((float) (getXRot() + (lerpXRot - getXRot()) / lerpSteps));
        lerpSteps--;
        setPos(x, y, z);
    }

    /// Returns whether the server executes physics directly (unoccupied, non-player, or mock driver).
    private boolean shouldSimulateOnServer() {
        return !(getControllingPassenger() instanceof ServerPlayer player && player.connection != null);
    }

    /// Simulates air buoyancy, ceiling limits, heavy bathyscaphe diving, mooring, and weather winds.
    private void tickPhysics() {
        var driver = getControllingPassenger();
        boolean driven = driver != null && specs.equipped();
        if (!driven) {
            inputForward = false;
            inputBack = false;
            inputLeft = false;
            inputRight = false;
            inputAscend = false;
            inputDescend = false;
        }

        // Smooth yaw turning.
        float turnInput = (inputLeft ? -1.0F : 0.0F) + (inputRight ? 1.0F : 0.0F);
        yawVelocity = Mth.lerp(0.28F, yawVelocity, turnInput * (specs.heavy() && !isInWater() ? 1.5F : 3.4F));
        setYRot(getYRot() + yawVelocity);

        var vel = getDeltaMovement();
        double vx = vel.x;
        double vy = vel.y;
        double vz = vel.z;
        boolean inWater = isInWater();

        // Tethered harbor mooring keeps the balloon bobbing softly above its anchor point.
        @Nullable var leashHolder = isLeashed() ? getLeashHolder() : null;
        if (leashHolder != null && leashHolder.level() == level()) {
            var anchor = leashHolder.position();
            double targetY = specs.equipped() && !specs.heavy() ? anchor.y + 3.6 + Math.sin(tickCount * 0.06) * 0.35 : anchor.y;
            double dx = anchor.x - getX();
            double dz = anchor.z - getZ();
            double horiz = Math.hypot(dx, dz);
            if (horiz > 2.2) {
                double pull = Math.min(0.08, (horiz - 2.2) * 0.03);
                vx += (dx / horiz) * pull;
                vz += (dz / horiz) * pull;
            }
            if (specs.equipped() && !specs.heavy()) {
                vy = Mth.lerp(0.14, vy, (targetY - getY()) * 0.12);
            } else {
                vy -= 0.04;
            }
            vx *= 0.85;
            vz *= 0.85;
        } else if (!specs.equipped()) {
            // Empty basket drops swiftly in air and floats gently on water.
            if (inWater) {
                double depth = getFluidHeight(FluidTags.WATER);
                vy = depth > 0.25 ? vy + 0.08 : Math.max(vy, 0.0);
                vy *= 0.72;
                fallDistance = 0.0F;
            } else {
                vy -= 0.055;
            }
            vx *= 0.88;
            vz *= 0.88;
        } else if (specs.heavy()) {
            // Heavy bathyscaphe easter egg: grounded in air, agile submarine underwater.
            if (inWater) {
                double vTarget = inputAscend ? specs.underwaterClimbSpeed()
                        : inputDescend ? -specs.underwaterClimbSpeed() : 0.0;
                vy = Mth.lerp(0.22, vy, vTarget);
                fallDistance = 0.0F;
            } else {
                vy -= 0.08;
                if (inputAscend && onGround() && heavyGroanCooldown <= 0) {
                    heavyGroanCooldown = 25;
                    level().playSound(null, blockPosition(), SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.PLAYERS, 0.75F, 0.45F);
                    vy = 0.05;
                }
            }
        } else {
            // Standard buoyant pufferfish hot-air balloon.
            double speedMult = PufferfishBalloonConfig.value(PufferfishBalloonConfig.ASCEND_SPEED_MULTIPLIER);
            double pressureMult = 1.0 + 0.18 * pressure();
            double thermalMult = specs.netherite() && entityData.get(OVER_THERMAL_HEAT)
                    && PufferfishBalloonConfig.value(PufferfishBalloonConfig.NETHER_THERMAL_BONUS_ENABLED) ? 1.25 : 1.0;
            int maxAlt = specs.maxAltitude(level(), PufferfishBalloonConfig.value(PufferfishBalloonConfig.CEILING_OFFSET));
            double climbRate = specs.climbSpeed() * speedMult * pressureMult * thermalMult;
            double descendRate = Math.max(0.14, specs.climbSpeed() * 1.15) * speedMult;

            if (inWater) {
                double depth = getFluidHeight(FluidTags.WATER);
                double floatTarget = inputAscend ? Math.max(0.16, climbRate) : (depth > 0.25 ? 0.12 : 0.0);
                vy = Mth.lerp(0.24, vy, floatTarget);
                fallDistance = 0.0F;
            } else if (inputAscend && getY() < maxAlt && climbRate > 0.0) {
                vy = Mth.lerp(0.22, vy, climbRate);
                fallDistance = 0.0F;
            } else if (inputDescend) {
                vy = Mth.lerp(0.22, vy, -descendRate);
                if (specs.windBurstLevel() > 0) fallDistance = 0.0F;
            } else {
                double drift = switch (specs.deflationStage()) {
                    case 2 -> -0.015;
                    case 3 -> -0.06;
                    default -> 0.0;
                };
                vy = Mth.lerp(0.18, vy, drift);
                if (getY() > maxAlt && vy > 0.0) vy = 0.0;
            }
        }

        // Horizontal flight thrust.
        double rad = getYRot() * Mth.DEG_TO_RAD;
        double fwdX = -Mth.sin((float) rad);
        double fwdZ = Mth.cos((float) rad);
        if (driven && !isLeashed()) {
            double hMult = PufferfishBalloonConfig.value(PufferfishBalloonConfig.SPEED_MULTIPLIER);
            double pressureMult = 1.0 + 0.10 * pressure();
            double thermalMult = specs.netherite() && entityData.get(OVER_THERMAL_HEAT)
                    && PufferfishBalloonConfig.value(PufferfishBalloonConfig.NETHER_THERMAL_BONUS_ENABLED) ? 1.25 : 1.0;
            double weatherMult = specs.radiant()
                    && PufferfishWeather.isActive(level(), PufferfishWeatherType.STARLIGHT_TIDE) ? 1.15 : 1.0;
            double baseSpeed = specs.heavy() && inWater ? specs.underwaterHorizontalSpeed() : specs.horizontalSpeed();
            double topSpeed = baseSpeed * hMult * pressureMult * thermalMult * weatherMult;
            if (inputForward) {
                vx += fwdX * topSpeed * 0.24;
                vz += fwdZ * topSpeed * 0.24;
            } else if (inputBack) {
                vx -= fwdX * topSpeed * 0.18;
                vz -= fwdZ * topSpeed * 0.18;
            }
            double hSpeed = Math.hypot(vx, vz);
            if (hSpeed > topSpeed && topSpeed > 0.0) {
                double scale = topSpeed / hSpeed;
                vx *= scale;
                vz *= scale;
            }
        }
        vx *= 0.88;
        vz *= 0.88;

        // Abyssal Squall crosswinds buffet light balloons at high altitude.
        if (!specs.windStable() && specs.equipped() && !inWater && !isLeashed()
                && getY() > BalloonSpecs.baseSeaLevel(level()) + 24
                && PufferfishWeather.isActive(level(), PufferfishWeatherType.ABYSSAL_SQUALL)) {
            double gust = Math.sin(tickCount * 0.04) * 0.025;
            vx += gust;
            vz += Math.cos(tickCount * 0.03) * 0.018;
        }

        if (specs.fireResistant()) {
            clearFire();
            for (var passenger : getPassengers()) passenger.clearFire();
        }

        updateValveState();
        setDeltaMovement(vx, vy, vz);
        move(MoverType.SELF, getDeltaMovement());

        boolean supported = onGround() || inWater;
        if (supported && !wasSupported && fallDistance > 2.5F && specs.windBurstLevel() > 0 && !level().isClientSide) {
            PufferfishWindBurst.burst(this, balloonFishRaw(), position());
            fallDistance = 0.0F;
        }
        if (supported) fallDistance = 0.0F;
        wasSupported = supported;
    }

    /// Synchronizes the valve indicator used by the renderer and vent particles.
    private void updateValveState() {
        int next = inputDescend ? -1 : inputAscend && specs.equipped() && (!specs.heavy() || isInWater()) ? 1 : 0;
        if (entityData.get(VALVE_STATE) != next) {
            entityData.set(VALVE_STATE, next);
        }
    }

    /// Checks whether the balloon floats in the Nether or within 16 blocks above lava.
    private boolean checkThermalHeat(ServerLevel server) {
        if (server.dimension() == Level.NETHER) return true;
        var pos = blockPosition().mutable();
        for (int dy = 1; dy <= 16; dy++) {
            pos.setY(getBlockY() - dy);
            if (pos.getY() < server.getMinBuildHeight()) break;
            if (server.getBlockState(pos).is(Blocks.LAVA)) return true;
        }
        return false;
    }

    /// Accelerates oxidation on unwaxed copper envelopes exposed to rain or Pufferfish Rain.
    private void tryOxidizeCopper(ServerLevel server) {
        if (!specs.unwaxedCopper()) return;
        float mult = PufferfishWeather.oxidationMultiplier(server, blockPosition());
        if (mult <= 1.0F && !server.isRainingAt(blockPosition())) return;
        if (server.random.nextFloat() < 0.004F * mult) {
            var fish = balloonFish();
            int copper = CopperPufferfish.index(fish);
            if (copper >= 0 && copper < 3) {
                setBalloonFish(CopperPufferfish.convert(fish, copper + 1));
            }
        }
    }

    /// Charges wear distance against the balloon envelope while respecting Unbreaking.
    private void addWearDistance(ServerLevel server, double distance) {
        double perDamage = specs.blocksPerDamage() * PufferfishBalloonConfig.value(PufferfishBalloonConfig.WEAR_DISTANCE_MULTIPLIER);
        if (perDamage <= 0.0) return;
        flightOdometer += (float) (distance * PufferfishWeather.tireWearMultiplier(server, blockPosition()));
        while (flightOdometer >= perDamage) {
            flightOdometer -= (float) perDamage;
            var stack = balloonFish();
            if (stack.isEmpty()) return;
            var driver = getControllingPassenger();
            if (driver != null && driver.hasInfiniteMaterials()) return;
            PufferfishDurability.activate(stack);
            int beforeStage = PufferfishDurability.deflationStage(stack);
            boolean[] broken = {false};
            stack.hurtAndBreak(1, server, null, ignored -> broken[0] = true);
            if (broken[0] || stack.isEmpty()) {
                setBalloonFish(ItemStack.EMPTY);
                server.playSound(null, blockPosition(), SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 0.9F, 0.85F);
                return;
            }
            entityData.set(BALLOON_FISH, stack);
            if (PufferfishDurability.deflationStage(stack) != beforeStage) {
                recomputeSpecs();
            }
        }
    }

    /// Applies heavy ramming damage when piloting a submerged bathyscaphe into hostile targets.
    private void heavyUnderwaterImpact(ServerLevel server, double speed) {
        var driver = getControllingPassenger();
        for (var target : server.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.25),
                entity -> entity.isAlive() && !entity.isSpectator()
                        && entity.getVehicle() != this
                        && !(entity instanceof Cat) && !(entity instanceof Pufferfish)
                        && (driver == null || (entity != driver && !driver.isAlliedTo(entity)
                        && !(entity instanceof TamableAnimal pet && pet.isTame() && driver.getUUID().equals(pet.getOwnerUUID())))))) {
            target.hurt(driver != null ? damageSources().mobAttack(driver) : damageSources().fallingBlock(this),
                    (float) Math.min(10.0, speed * 32.0));
        }
    }

    /// Shares experience orbs picked up by the pilot with awakened or Mending balloon envelopes.
    public void absorbExperience(ServerPlayer player, int amount) {
        var stack = balloonFish();
        if (stack.isEmpty()) return;
        boolean inConduitRange = org.glavo.mcmod.pufferfish.PufferfishConduitSpawning.isInRange(player.level(), player.blockPosition());
        int cultivationAward = (int) Math.min(Integer.MAX_VALUE,
                Math.round(amount * PufferfishWeather.cultivationMultiplier(player.level())));
        boolean changed = false;
        if (stack.isDamaged() && PufferfishEnchantments.storedLevel(stack, Enchantments.MENDING) > 0) {
            int repair = Math.min(stack.getDamageValue(), amount * 2);
            stack.setDamageValue(stack.getDamageValue() - repair);
            changed = true;
        }
        var cultivation = stack.get(PufferfishPlease.CULTIVATION.get());
        if (cultivation != null) {
            var updated = cultivation.addExperience(cultivationAward);
            if (inConduitRange) updated = updated.advanceAtConduit();
            stack.set(PufferfishPlease.CULTIVATION.get(), updated);
            org.glavo.mcmod.pufferfish.PufferfishCultivation.announcePromotion(player, stack, cultivation.level());
            changed = true;
        }
        if (changed) {
            setBalloonFish(stack);
        }
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        // Only an unequipped/burst basket transfers mild crash landing damage to riders.
        if (specs.equipped() || specs.windBurstLevel() > 0) return false;
        if (distance > 6.0F) {
            float damage = (distance - 5.0F) * 0.45F;
            for (var passenger : getPassengers()) {
                passenger.hurt(damageSources().fall(), damage);
            }
        }
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        readLeashData(tag);
        if (tag.contains("BalloonFish")) {
            setBalloonFish(ItemStack.parseOptional(registryAccess(), tag.getCompound("BalloonFish")));
        }
        setPressure(tag.getInt("Pressure"));
        releaseTicks = pressure() > 0 ? Mth.clamp(tag.getInt("ReleaseTicks"), 1, RELEASE_DELAY) : 0;
        flightOdometer = Math.max(0.0F, tag.getFloat("FlightOdometer"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        writeLeashData(tag, leashData);
        tag.put("BalloonFish", balloonFishRaw().saveOptional(registryAccess()));
        tag.putInt("Pressure", pressure());
        tag.putInt("ReleaseTicks", releaseTicks);
        tag.putFloat("FlightOdometer", flightOdometer);
    }

    @Override
    public Direction getMotionDirection() {
        return getDirection();
    }
}
