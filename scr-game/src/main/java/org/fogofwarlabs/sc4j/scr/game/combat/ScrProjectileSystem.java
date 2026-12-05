package org.fogofwarlabs.sc4j.scr.game.combat;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrame;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Serves the native bullet list of an SC:R game ({@link ProjectilePhase.Context}) as the engine {@link ProjectileSystem}: the active bullet
 * count, the weapon of a bullet in flight and the launch of a weapon's bullet through the native bullet launch of the attack routines
 * ({@link UnitAttack}). The view holds no state and is no state hash contributor: the SC:R game hashes the bullet list with its frame
 * ({@link GameFrame#computeStateHash}). The engine game snapshots the bullets with their pool; this system's snapshot writes the rest of the
 * bullet list, its list state and the references of the bullets ({@link #writeSnapshot}).
 * <p>
 * The bullets move in the bullet step of the world phases ({@link ProjectilePhase#updateBullets}), which the SC:R frame runs at the native
 * position of the step; this system is no tick phase of its own. The motion of the bullets is their native flingy state
 * ({@link org.fogofwarlabs.sc4j.scr.game.movement.FlingyEntity}), not the engine motion state columns ({@link #getMotionState} is
 * {@code null}).
 */
public final class ScrProjectileSystem implements ProjectileSystem, SnapshotContributor {
    private @Nullable Game game;

    /**
     * Creates a {@link ScrProjectileSystem} instance; it serves the SC:R game it finds when it is attached.
     */
    public ScrProjectileSystem() {
        this.game = null;
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the SC:R game system of the game.
     *
     * @param game the game
     */
    @Override
    public void attach(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        this.game = game.getSystem(Game.SYSTEM_KEY);
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes whether the game has a frame, and with it the snapshot side of its bullet list ({@link ProjectilePhase.Context#writeSnapshot}): the
     * native capacity, the list state, the previous spinning launch and the sprite and units of every bullet. The bullets are the engine
     * projectile pool's part.
     *
     * @param writer the writer of the snapshot
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        GameFrame frame = this.requireGame().getFrame();
        ProjectilePhase.Context projectiles = frame == null ? null : frame.getProjectiles();

        if (writer.writePresence(projectiles)) {
            projectiles.writeSnapshot(writer);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values: the bullet list state and the references of the bullets, after
     * the engine game read the bullets, the units and the sprites. The snapshot fits the game when it agrees on whether the game has a frame and
     * on the bullet capacity, and names entries the game has.
     *
     * @param reader the reader of the snapshot
     * @throws IOException           if the snapshot ends early or does not fit the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        Game attached = this.requireGame();
        GameFrame frame = attached.getFrame();
        ProjectilePhase.Context projectiles = frame == null ? null : frame.getProjectiles();

        if (reader.readPresence(projectiles, "projectile context")) {
            projectiles.readSnapshot(reader, attached.getUnitSystem().getUnitPool(), attached.getSpriteSystem().getSpritePool());
        }
    }

    /**
     * @return the number of projectiles in flight: the active bullets of the native bullet list, {@code 0} before the game has a frame
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getActiveCount() {
        GameFrame frame = this.requireGame().getFrame();

        return frame == null ? 0 : frame.getProjectiles().getActiveCount();
    }

    /**
     * @return {@code null}: the SC:R bullets keep their native flingy state instead of motion state columns
     */
    @Override
    public @Nullable MotionState getMotionState() {
        return null;
    }

    /**
     * Returns the weapon that launched a projectile in flight.
     * <p>
     * A bullet is in flight while it is in the active bullet list; its weapon is the content weapon of its {@code weapons.dat} entry.
     *
     * @param projectile the projectile
     * @return the weapon, or {@code null} if the projectile is not in flight
     * @throws IllegalArgumentException if the projectile is not an SC:R bullet
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public @Nullable WeaponType getWeapon(@NotNull Projectile projectile) {
        if (!(projectile instanceof ProjectilePhase.Bullet bullet)) {
            throw Exceptions.newIllegalArgumentException("Not an SC:R bullet: {0}", projectile);
        }

        if (!bullet.isActive()) {
            return null;
        }

        return this.getWeaponTypes().resolve(ScrNativeIds.fromNativeWeapon(bullet.getWeapon()));
    }


    /**
     * Launches the projectile of a weapon from a unit at a target unit.
     * <p>
     * The SC:R bullets aim at the order target of their source: a target that is not the source's order target is refused. The launch is one
     * native bullet launch of the weapon ({@link UnitAttack}), which places the bullet where the weapon's behavior starts it and creates none for
     * a weapon without flingy, a full bullet list or an attack the source cannot make.
     *
     * @param weapon     the weapon, which names the projectile's motion profile
     * @param sourceUnit the attacking unit, where the projectile starts
     * @param targetUnit the target unit
     * @return {@code true} if a projectile was launched, {@code false} if the weapon has none, the pool is full or the target is not the source's order target
     * @throws IllegalArgumentException      if a unit is not an SC:R unit or the weapon is not a weapon of the game's content
     * @throws IllegalStateException         if the system is not attached or the source launches from its sprite and has none
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public boolean launch(@NotNull WeaponType weapon,
                          org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit sourceUnit,
                          org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit targetUnit) {
        Unit source = Unit.of(sourceUnit);
        Unit target = Unit.of(targetUnit);
        int nativeWeapon = ScrNativeIds.toNativeWeapon(this.getWeaponTypes().requireIndex(weapon));

        if (source.getOrderTargetUnit() != target) {
            return false;
        }

        Game attached = this.requireGame();

        return attached.getUnitAttack().launch(source, nativeWeapon, attached.requireFrame().getInstructionLimit());
    }

    private @NotNull TypeRegistry<WeaponType> getWeaponTypes() {
        return this.requireGame().getEngineGame().getContent().getDefinition().getTypes(WeaponType.KIND);
    }

    private @NotNull Game requireGame() {
        Game attached = this.game;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R projectile system is not attached.");
        }

        return attached;
    }
}
