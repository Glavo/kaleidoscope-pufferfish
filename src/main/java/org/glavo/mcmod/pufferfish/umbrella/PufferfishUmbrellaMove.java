// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.umbrella;

import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.NotNullByDefault;

/// Server-selected attacks and one non-attacking momentum cue.
@NotNullByDefault
public enum PufferfishUmbrellaMove {
    /// A quick jab that preserves combo progress.
    LIGHT_POKE(6, 7, 1, 1),
    /// Opening thrust with a long retraction window that doubles as the combo chain window.
    COMBO_1(22, 28, 1, 1),
    /// Flowing diagonal sweep chained before the opener finishes retracting.
    COMBO_2(22, 28, 1, 1.05F),
    /// Spinning pierce or crushing impact.
    COMBO_3(16, 20, 1.15F, 1.25F),
    /// Damage is already reduced by the open stance attribute.
    OPEN_SWEEP(12, 16, 1, 1),
    /// Aerial counter or a heavy downward smash with its own vanilla bonus.
    AIR_VAULT(11, 15, 1.05F, 1),
    /// A charged counterattack that consumes wind.
    RIPOSTE(16, 20, 1.30F, 1.35F),
    /// A brief wind ring with no weapon swing.
    WIND_READY(1, 1, 1, 1);

    /// Minimum attack charge required to open a combo or strike while open.
    static final float OPENER_CHARGE = 0.80F;
    /// Minimum attack charge for light and phantom follow-ups during retraction.
    static final float FOLLOW_UP_CHARGE = 0.70F;
    /// Minimum attack charge for heavy follow-ups during retraction.
    static final float HEAVY_FOLLOW_UP_CHARGE = 0.75F;

    /// Light and phantom animation length.
    private final int ticks;
    /// Heavy animation length.
    private final int heavyTicks;
    /// Light and phantom primary damage multiplier.
    private final float damage;
    /// Heavy primary damage multiplier.
    private final float heavyDamage;

    /// Separates presentation duration from vanilla attack recharge.
    PufferfishUmbrellaMove(int ticks, int heavyTicks, float damage, float heavyDamage) {
        this.ticks = ticks;
        this.heavyTicks = heavyTicks;
        this.damage = damage;
        this.heavyDamage = heavyDamage;
    }

    /// Whether vanilla attack strength meets the opener threshold.
    public static boolean charged(Player player) {
        return player.getAttackStrengthScale(0.5F) >= OPENER_CHARGE;
    }

    /// Whether vanilla attack strength meets the threshold for the upcoming combo stage.
    public static boolean charged(Player player, PufferfishUmbrellaStyle style, PufferfishUmbrellaMove next) {
        float required = next == COMBO_1 ? OPENER_CHARGE
                : (style == PufferfishUmbrellaStyle.TITAN ? HEAVY_FOLLOW_UP_CHARGE : FOLLOW_UP_CHARGE);
        return player.getAttackStrengthScale(0.5F) >= required;
    }

    /// Selects an animation from the same stance and tiered attack charge on either side.
    public static PufferfishUmbrellaMove select(Player player, PufferfishUmbrellaItem item, boolean miss,
                                                boolean wind, int vaults, PufferfishUmbrellaMove next) {
        var stack = player.getMainHandItem();
        if (PufferfishUmbrellaState.of(stack).open()) {
            return charged(player) ? OPEN_SWEEP : LIGHT_POKE;
        }
        if (!charged(player, item.style(), next)) return LIGHT_POKE;
        if (!miss) {
            if (item.smashing(stack, player)) return AIR_VAULT;
            if (wind) return RIPOSTE;
            if (item.style() != PufferfishUmbrellaStyle.TITAN && vaults < 2 && !player.onGround()
                    && !player.isInWater() && !player.isInLava() && !player.isFallFlying()
                    && !player.isPassenger() && !player.getAbilities().flying) return AIR_VAULT;
        }
        return next;
    }

    /// Only a charged opener or second cut leads into a later combo stage.
    public PufferfishUmbrellaMove nextCut() {
        return switch (this) {
            case COMBO_1 -> COMBO_2;
            case COMBO_2 -> COMBO_3;
            default -> COMBO_1;
        };
    }

    /// Animation duration in game ticks, tied to the style combo window for chainable cuts.
    public int duration(PufferfishUmbrellaStyle style) {
        if (this == COMBO_1 || this == COMBO_2) return style.comboWindow();
        return style == PufferfishUmbrellaStyle.TITAN ? heavyTicks : ticks;
    }

    /// Outward strike duration in ticks, independent of configurable retraction length.
    public float strikeTicks(PufferfishUmbrellaStyle style) {
        if (style == PufferfishUmbrellaStyle.TITAN) {
            return switch (this) {
                case COMBO_1 -> 5.0F;
                case COMBO_2 -> 5.5F;
                case COMBO_3, RIPOSTE -> 6.0F;
                case OPEN_SWEEP -> 5.5F;
                case AIR_VAULT -> 5.0F;
                case LIGHT_POKE -> 2.3F;
                case WIND_READY -> 0.5F;
            };
        }
        return switch (this) {
            case COMBO_1 -> 3.5F;
            case COMBO_2 -> 4.0F;
            case COMBO_3, RIPOSTE -> 4.5F;
            case OPEN_SWEEP -> 4.0F;
            case AIR_VAULT -> 3.5F;
            case LIGHT_POKE -> 1.8F;
            case WIND_READY -> 0.5F;
        };
    }

    /// Tick when the brief apex pause ends and slow retraction begins.
    public float holdEndTicks(PufferfishUmbrellaStyle style) {
        if (style == PufferfishUmbrellaStyle.TITAN) {
            return switch (this) {
                case COMBO_1 -> 8.0F;
                case COMBO_2 -> 8.5F;
                case COMBO_3, RIPOSTE -> 9.0F;
                case OPEN_SWEEP -> 7.2F;
                case AIR_VAULT -> 6.8F;
                case LIGHT_POKE -> 3.0F;
                case WIND_READY -> 1.0F;
            };
        }
        return switch (this) {
            case COMBO_1 -> 5.5F;
            case COMBO_2 -> 6.0F;
            case COMBO_3, RIPOSTE -> 7.0F;
            case OPEN_SWEEP -> 5.2F;
            case AIR_VAULT -> 4.6F;
            case LIGHT_POKE -> 2.3F;
            case WIND_READY -> 1.0F;
        };
    }

    /// Discrete game tick on which strike particles and air sounds peak.
    public int strikeApexTick(PufferfishUmbrellaStyle style) {
        if (style == PufferfishUmbrellaStyle.TITAN) {
            return switch (this) {
                case COMBO_1, COMBO_2, OPEN_SWEEP, AIR_VAULT -> 5;
                case COMBO_3, RIPOSTE -> 6;
                case LIGHT_POKE -> 2;
                case WIND_READY -> 1;
            };
        }
        return switch (this) {
            case COMBO_1, AIR_VAULT -> 3;
            case COMBO_2, COMBO_3, RIPOSTE, OPEN_SWEEP -> 4;
            case LIGHT_POKE -> 2;
            case WIND_READY -> 1;
        };
    }

    /// Multiplier for the primary hit before defenses.
    float multiplier(PufferfishUmbrellaStyle style) {
        return style == PufferfishUmbrellaStyle.TITAN ? heavyDamage : damage;
    }

    /// Finishers briefly unfurl and trigger elemental bonuses.
    public boolean finisher() {
        return this == COMBO_3 || this == RIPOSTE;
    }
}
