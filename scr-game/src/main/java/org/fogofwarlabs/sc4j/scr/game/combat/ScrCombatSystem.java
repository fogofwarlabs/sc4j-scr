package org.fogofwarlabs.sc4j.scr.game.combat;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.StandardCombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.lifecycle.DamageCredit;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.combat.DamageLayer;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetFilter;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrWeaponIds;
import org.fogofwarlabs.sc4j.scr.game.movement.FlingyMovementFlags;
import org.fogofwarlabs.sc4j.scr.game.production.UnitTypeIdUtils;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Serves the SC:R targeting rules ({@link UnitTargeting}) as the engine {@link CombatSystem}: attack gates, weapon range, the weapon of a target
 * kind, target acquisition, weapon fire ({@link UnitAttack#fireWeapon}) and damage after armor and shields ({@link UnitDamage#dealUnitDamage}).
 * The system holds no state and contributes nothing to the state hash.
 * <p>
 * The weapon mounts of a unit are the mounts of the type of its type WORD ({@link UnitProperties#WEAPONS}): the {@code units.dat} ground
 * weapon against the ground layer and the air weapon against the air layer, in that order, each present only if the type has it. A flying
 * target takes the air mount, any other target the ground mount, while the unit has that weapon. The ground mount uses the ground weapon
 * cooldown byte, the air mount the air weapon cooldown byte. The hit points are the unit's hit points DWORD. The engine operations without an
 * instruction limit run the SC:R routines with the limit of the current frame.
 * <p>
 * A weapon hit (armor, shields, the hit count and the facing of the attacker) stays inside the SC:R weapon rules of {@link UnitDamage}.
 */
public final class ScrCombatSystem implements CombatSystem {
    /**
     * The mask of a cooldown byte of the cooldown timers.
     */
    private static final int BYTE_MASK = 0xFF;

    private static boolean isFlying(@NotNull Unit unit) {
        return (unit.getStatus() & UnitStatusFlags.FLYING) != 0;
    }

    /**
     * @param mount a mount of a unit type
     * @return {@code true} if the mount fires at the air layer, {@code false} otherwise
     */
    private static boolean isAirMount(@NotNull WeaponMount mount) {
        TargetFilter targets = mount.getTargets();

        return targets != null && targets.getLayers().contains(MovementLayer.AIR);
    }


    private @Nullable Game game;

    /**
     * Creates a {@link ScrCombatSystem} instance; it serves the SC:R game it finds when it is attached.
     */
    public ScrCombatSystem() {
        this.game = null;
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     *
     * @param game the game
     */
    @Override
    public void attach(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        this.game = game.getSystem(Game.SYSTEM_KEY);
    }

    /**
     * Returns the hit points of a unit. {@link StandardCombatSystem} keeps
     * {@link FixedPointUtils#FRACTION_BITS} fraction bits.
     *
     * @param unit the unit
     * @return the hit points in this system's fixed-point unit
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     */
    @Override
    public int getHitPoints(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        return Unit.of(unit).getHitPoints();
    }

    /**
     * Returns the hit points of a unit at full health: those of its type after its owner's modifiers.
     *
     * @param unit the unit
     * @return the full hit points in this system's fixed-point unit, {@code 0} for a unit without type or owner
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public int getMaximumHitPoints(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        if (unit.getType() == null || unit.getOwner() == null) {
            return 0;
        }

        return this.requireGame().requireGameData().getUnitTypes().getHitPoints(Unit.of(unit).getUnitId());
    }

    /**
     * Sets the hit points of a unit. Damage goes through {@link #dealDamage}.
     *
     * @param unit      the unit
     * @param hitPoints the hit points in this system's fixed-point unit
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     */
    @Override
    public void setHitPoints(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, int hitPoints) {
        Unit.of(unit).setHitPoints(hitPoints);
    }

    /**
     * Returns how many units a unit killed since it was spawned.
     *
     * @param unit the unit
     * @return the kill count
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     */
    @Override
    public int getKillCount(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        return Unit.of(unit).getKillCount();
    }

    /**
     * Checks whether a unit can attack a target at all: it has a weapon for the target and the target can be attacked.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit, or {@code null} for none
     * @return {@code true} if the unit can attack the target, {@code false} otherwise or without target
     * @throws IllegalArgumentException if a unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public boolean canAttack(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit targetUnit) {
        return this.requireGame().getUnitTargeting().canAttackTarget(Unit.of(unit), targetUnit == null ? null : Unit.of(targetUnit));
    }

    /**
     * Checks whether a target is within the range of the weapon a unit would use against it.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return {@code true} if the target is in range, {@code false} otherwise
     * @throws IllegalArgumentException if a unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public boolean isInRange(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit targetUnit) {
        UnitTargeting targeting = this.requireGame().getUnitTargeting();
        Unit attacker = Unit.of(unit);
        Unit target = Unit.of(targetUnit);
        int weapon = targeting.getTargetWeapon(attacker, target);

        return weapon != ScrWeaponIds.NONE && targeting.isInRange(attacker, target, targeting.getWeaponMaximumRange(attacker, weapon));
    }

    /**
     * Finds the weapon mount a unit attacks a target with.
     * <p>
     * A flying target takes the mount of the air weapon, any other target the mount of the ground weapon, while the unit has that weapon.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return the mount, one of the unit's mounts ({@link #getMounts}), or {@code null} if the unit has no mount for the target
     * @throws IllegalArgumentException if a unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public @Nullable WeaponMount findTargetMount(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit,
                                                 org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit targetUnit) {
        return this.findMount(Unit.of(unit), isFlying(Unit.of(targetUnit)));
    }

    /**
     * Finds the target a unit acquires on its own, for example a guarding unit or a unit that moves attacking.
     *
     * @param unit the searching unit
     * @return the target, or {@code null} if the unit acquires none
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit findTarget(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        return this.requireGame().getUnitTargeting().findAcquireTarget(Unit.of(unit));
    }

    /**
     * Returns the weapon mounts of a unit, in the order the unit chooses among them.
     *
     * @param unit the unit
     * @return the mounts of the type of the unit's type WORD, unmodifiable, empty for a unit without weapons or content type
     * @throws IllegalArgumentException if the unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public @NotNull List<@NotNull WeaponMount> getMounts(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        GameContent content = this.requireGame().getEngineGame().getContent();
        UnitType type = UnitTypeIdUtils.findUnitType(content.getDefinition().getTypes(UnitType.KIND), Unit.of(unit).getUnitId());

        if (type == null) {
            return List.of();
        }

        return content.getTable(UnitType.KIND).get(UnitProperties.WEAPONS, type);
    }

    /**
     * Returns how many ticks a mount of a unit still needs before it is ready.
     *
     * @param unit  the unit
     * @param mount the mount, one of the unit's mounts
     * @return the remaining ticks, {@code 0} if the mount is ready
     * @throws IllegalArgumentException if the mount is not one of the unit's mounts or the unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public int getRemainingCooldown(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, @NotNull WeaponMount mount) {
        Unit scrUnit = Unit.of(unit);

        return scrUnit.getCooldownTimers() >>> this.requireCooldownShift(scrUnit, mount) & BYTE_MASK;
    }


    /**
     * Sets how many ticks a mount of a unit still needs before it is ready, for example to share a cooldown between two mounts.
     * <p>
     * Writes the ground or air weapon cooldown byte of the unit.
     *
     * @param unit  the unit
     * @param mount the mount, one of the unit's mounts
     * @param ticks the remaining ticks, {@code 0} to make the mount ready
     * @throws IllegalArgumentException if the mount is not one of the unit's mounts, the ticks are outside a byte or the unit is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public void setRemainingCooldown(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, @NotNull WeaponMount mount, int ticks) {
        Unit scrUnit = Unit.of(unit);
        int shift = this.requireCooldownShift(scrUnit, mount);

        if (ticks < 0 || ticks > BYTE_MASK) {
            throw Exceptions.newIllegalArgumentException("Invalid remaining cooldown: {0}", ticks);
        }

        scrUnit.setCooldownTimers(scrUnit.getCooldownTimers() & ~(BYTE_MASK << shift) | ticks << shift);
    }

    /**
     * Fires one mount of a unit at a target if the mount is ready, its weapon selects the target, the target can be attacked and is within the
     * range of that weapon; the mount then waits for its weapon's cooldown.
     * <p>
     * The mount must be the one the target kind takes ({@link #findTargetMount}), and the target the unit's order target
     * ({@link UnitAttack#fireWeapon}). The fire starts the attack animation and both weapon cooldowns.
     *
     * @param unit       the attacking unit
     * @param mount      the mount, one of the unit's mounts ({@link #findTargetMount} gives the mount the unit attacks the target with)
     * @param targetUnit the target unit
     * @return {@code true} if the weapon fired, {@code false} otherwise, also for a mount that is not one of the unit's mounts
     * @throws IllegalArgumentException      if a unit is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public boolean fireWeapon(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, @NotNull WeaponMount mount,
                              org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit targetUnit) {
        Unit attacker = Unit.of(unit);
        Unit target = Unit.of(targetUnit);

        if (mount != this.findTargetMount(attacker, target) || attacker.getOrderTargetUnit() != target || !this.canAttack(attacker, target) ||
            !this.isInRange(attacker, target)) {
            return false;
        }

        Game game = this.requireGame();
        boolean starting = (attacker.getMovementFlags() & FlingyMovementFlags.STARTING_ATTACK) != 0;

        game.getUnitAttack().fireWeapon(attacker, game.requireFrame().getInstructionLimit());

        return !starting && (attacker.getMovementFlags() & FlingyMovementFlags.STARTING_ATTACK) != 0;
    }

    /**
     * Deals damage to a unit, ignoring armor and damage layers; a unit whose hit points run out dies.
     * <p>
     * The credit gives the attacking unit, the attacking player that a death is credited to and the weapon the simulation plugins hear
     * ({@link UnitDamage#dealUnitDamage}).
     *
     * @param targetUnit the damaged unit
     * @param amount     the damage, in the implementation's fixed-point unit
     * @param credit     who is credited with the damage and a death it causes, or {@code null} for nobody
     * @throws IllegalArgumentException      if a unit is not an SC:R unit or the credited weapon is not a weapon of the game's content
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public void dealDamage(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit targetUnit, int amount, @Nullable DamageCredit credit) {
        Game game = this.requireGame();
        org.fogofwarlabs.sc4j.engine.entity.Unit attackerUnit = credit == null ? null : credit.getAttackerUnit();
        Player attackerPlayer = credit == null ? null : credit.getAttackerPlayer();
        WeaponType weapon = credit == null ? null : credit.getWeapon();
        Unit attacker = attackerUnit == null ? null : Unit.of(attackerUnit);
        int attackerOwner = attackerPlayer == null ? -1 : attackerPlayer.getIndex();
        int nativeWeapon = weapon == null ? -1 : this.toNativeWeapon(weapon);

        game.getUnitDamage().dealUnitDamage(Unit.of(targetUnit), amount, attacker, attackerOwner, nativeWeapon, true,
                                            game.requireFrame().getInstructionLimit());
    }

    /**
     * Deals the damage of one hit of a weapon to a unit: the weapon's damage after the attacker's modifiers, reduced by the unit's damage layers
     * ({@link DamageLayer}) and armor by the rules of the implementation, then {@link #dealDamage}.
     * <p>
     * The attacking unit must not be {@code null}.
     *
     * @param weapon       the weapon
     * @param attackerUnit the attacking unit, or {@code null} if it no longer lives
     * @param targetUnit   the hit unit
     * @throws IllegalArgumentException      if the attacking unit is {@code null} or a unit is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public void dealWeaponDamage(@NotNull WeaponType weapon, org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit attackerUnit,
                                 org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit targetUnit) {
        if (attackerUnit == null) {
            throw Exceptions.newIllegalArgumentException("An SC:R weapon hit of {0} needs its attacking unit.", weapon);
        }

        Game game = this.requireGame();

        game.getUnitDamage().dealWeaponHit(this.toNativeWeapon(weapon), Unit.of(attackerUnit), Unit.of(targetUnit),
                                           game.requireFrame().getInstructionLimit());
    }

    /**
     * Finds the mount of the ground or air weapon of a unit while the unit has that weapon.
     *
     * @param unit the unit
     * @param air  {@code true} for the air weapon, {@code false} for the ground weapon
     * @return the mount, or {@code null} if the unit has no such weapon or its type no such mount
     */
    private @Nullable WeaponMount findMount(@NotNull Unit unit, boolean air) {
        UnitTargeting targeting = this.requireGame().getUnitTargeting();
        int weapon = air ? targeting.getAirWeapon(unit) : targeting.getGroundWeapon(unit);

        if (weapon == ScrWeaponIds.NONE) {
            return null;
        }

        List<WeaponMount> mounts = this.getMounts(unit);

        for (int index = 0; index < mounts.size(); index++) {
            WeaponMount mount = mounts.get(index);

            if (isAirMount(mount) == air) {
                return mount;
            }
        }

        return null;
    }

    /**
     * Returns the position of the cooldown byte of a mount of a unit in its cooldown timers: the air weapon cooldown byte for the air mount, the
     * ground weapon cooldown byte for the ground mount.
     *
     * @param unit  the unit
     * @param mount the mount
     * @return the shift of the cooldown byte
     * @throws IllegalArgumentException if the mount is not one of the unit's mounts
     */
    private int requireCooldownShift(@NotNull Unit unit, @NotNull WeaponMount mount) {
        List<WeaponMount> mounts = this.getMounts(unit);

        for (int index = 0; index < mounts.size(); index++) {
            if (mounts.get(index) == mount) {
                return isAirMount(mount) ? Unit.AIR_COOLDOWN_SHIFT : Unit.GROUND_COOLDOWN_SHIFT;
            }
        }

        throw Exceptions.newIllegalArgumentException("{0} is not a mount of {1}.", mount, unit);
    }

    /**
     * @param weapon a weapon of the game's content
     * @return the {@code weapons.dat} entry of the weapon
     * @throws IllegalArgumentException if the weapon is not a weapon of the game's content
     */
    private int toNativeWeapon(@NotNull WeaponType weapon) {
        return ScrNativeIds.toNativeWeapon(ScrNativeIds.toNative(this.requireGame().getEngineGame().getContent().getDefinition(), weapon));
    }

    private @NotNull Game requireGame() {
        Game attached = this.game;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R combat system is not attached.");
        }

        return attached;
    }
}
