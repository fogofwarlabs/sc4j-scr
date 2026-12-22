package org.fogofwarlabs.sc4j.scr.game.combat;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrame;
import org.fogofwarlabs.sc4j.scr.game.movement.FlingyEntity;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Serves the bullet list of an SC:R game ({@link ProjectilePhase.Context}) as the engine {@link ProjectileSystem}: the active bullet count, the
 * weapon, source and target of a bullet in flight and the launch of a weapon's bullet at a unit through the bullet launch of the attack routines
 * ({@link UnitAttack}). A bullet flies at the order target of its source; a launch at a point and the removal of a bullet without its hit are
 * not supported. The units of an SC:R game do not enter engine containers ({@link org.fogofwarlabs.sc4j.engine.entity.Unit#isInWorld()}): the
 * native rules decide which unit launches and which unit is a target. The system holds no state and contributes nothing to the state hash: the
 * SC:R game hashes the bullet list with its frame ({@link GameFrame#computeStateHash}). The engine game snapshots the bullets with their pool;
 * this system's snapshot writes the rest of the bullet list, its list state and the references of the bullets ({@link #writeSnapshot}).
 * <p>
 * The bullets move in the bullet step of the world phases ({@link ProjectilePhase#updateBullets}), which the SC:R frame runs in native order;
 * this system is no tick phase of its own. The motion of the bullets is their flingy state ({@link FlingyEntity}), not the engine motion state
 * columns ({@link #getMotionState} is {@code null}).
 */
public final class ScrProjectileSystem implements ProjectileSystem, SnapshotContributor {
    private static @NotNull ProjectilePhase.Bullet requireBullet(@NotNull Projectile projectile) {
        if (!(projectile instanceof ProjectilePhase.Bullet bullet)) {
            throw Exceptions.newIllegalArgumentException("Not an SC:R bullet: {0}", projectile);
        }

        return bullet;
    }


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
     * Registers this system as a part of the game's state under the name of its key.
     *
     * @param game the game
     */
    @Override
    public void attach(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        this.game = game.getSystem(Game.SYSTEM_KEY);

        game.addStateContributor(ProjectileSystem.KEY.getName(), this, StateScope.SHARED);
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes only state that no other part's
     * {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same values on any thread. It never
     * runs while the game runs a tick or while the same part writes its state for another capture. A part made of other contributors answers for them
     * too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written alone, after every part before it and
     * before every part after it, as a single writer writes it.
     * <p>
     * Writing reads only this part's own state.
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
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
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException           if the snapshot ends early or its values do not fit this part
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
     * @return the number of projectiles in flight
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getActiveCount() {
        GameFrame frame = this.requireGame().getFrame();

        return frame == null ? 0 : frame.getProjectiles().getActiveCount();
    }

    /**
     * @return {@code null}
     */
    @Override
    public @Nullable MotionState getMotionState() {
        return null;
    }

    /**
     * Finds the weapon that launched a projectile in flight.
     * <p>
     * A bullet is in flight while it is in the active bullet list; its weapon is the content weapon of its {@code weapons.dat} entry.
     *
     * @param projectile the projectile
     * @return the weapon, or {@code null} if the projectile is not in flight
     * @throws IllegalArgumentException if the projectile is not an SC:R bullet
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public @Nullable WeaponType findWeapon(@NotNull Projectile projectile) {
        ProjectilePhase.Bullet bullet = requireBullet(projectile);

        if (!bullet.isActive()) {
            return null;
        }

        return this.getWeaponTypes().resolve(ScrNativeIds.fromNativeWeapon(bullet.getWeapon()));
    }

    /**
     * Finds the unit that launched a projectile in flight, while it lives.
     * <p>
     * The source of a bullet is the unit that fired it ({@link ProjectilePhase.Bullet#getSourceUnit}).
     *
     * @param projectile the projectile
     * @return the source unit, or {@code null} if the projectile is not in flight or the source no longer lives
     * @throws IllegalArgumentException if the projectile is not an SC:R bullet
     */
    @Override
    public org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit findSourceUnit(@NotNull Projectile projectile) {
        ProjectilePhase.Bullet bullet = requireBullet(projectile);

        return bullet.isActive() ? bullet.getSourceUnit() : null;
    }

    /**
     * Finds the player whose unit launched a projectile in flight: the owner of the source unit at the launch.
     * <p>
     * The player is the game's player of the bullet's owner slot ({@link ProjectilePhase.Bullet#getOwner}).
     *
     * @param projectile the projectile
     * @return the source player, or {@code null} if the projectile is not in flight or its source had no owner
     * @throws IllegalArgumentException if the projectile is not an SC:R bullet
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public @Nullable Player findSourcePlayer(@NotNull Projectile projectile) {
        ProjectilePhase.Bullet bullet = requireBullet(projectile);
        UnitPool unitPool = this.requireGame().getUnitSystem().getUnitPool();

        if (!bullet.isActive() || unitPool == null) {
            return null;
        }

        return unitPool.getPlayer(bullet.getOwner());
    }

    /**
     * Finds the target unit of a projectile in flight, while it is a target: it lives and is in the world.
     * <p>
     * The target of a bullet is its target unit ({@link ProjectilePhase.Bullet#getTargetUnit}), which the bullet loses when the unit dies.
     *
     * @param projectile the projectile
     * @return the target unit, or {@code null} if the projectile is not in flight, flies at a point or its target is gone
     * @throws IllegalArgumentException if the projectile is not an SC:R bullet
     */
    @Override
    public org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit findTargetUnit(@NotNull Projectile projectile) {
        ProjectilePhase.Bullet bullet = requireBullet(projectile);

        return bullet.isActive() ? bullet.getTargetUnit() : null;
    }


    /**
     * Launches the projectile of a weapon from a unit at a target unit.
     * <p>
     * Launches nothing if the target is not the order target of the source or the source cannot make the attack.
     *
     * @param weapon     the weapon, which names the projectile's motion profile
     * @param sourceUnit the attacking unit, where the projectile starts
     * @param targetUnit the target unit
     * @return the launched projectile, or {@code null} if the weapon has no projectile, the projectile pool is full or no bullet is created
     * @throws IllegalArgumentException      if a unit is not an SC:R unit or the weapon is not a weapon of the game's content
     * @throws IllegalStateException         if the system is not attached or the source launches from its sprite and has none
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public @Nullable Projectile launch(@NotNull WeaponType weapon,
                                       org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit sourceUnit,
                                       org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit targetUnit) {
        Unit source = Unit.of(sourceUnit);
        Unit target = Unit.of(targetUnit);
        int nativeWeapon = ScrNativeIds.toNativeWeapon(this.getWeaponTypes().requireIndex(weapon));

        if (source.getOrderTargetUnit() != target) {
            return null;
        }

        Game attached = this.requireGame();

        return attached.getUnitAttack().launch(source, nativeWeapon, attached.requireFrame().getInstructionLimit());
    }

    /**
     * Launches the projectile of a weapon from a unit at a point; it lands there and hits the units its weapon's hit reaches at the point.
     * <p>
     * An SC:R bullet flies at the order target of its source; this system launches none at a point.
     *
     * @param weapon     the weapon, which names the projectile's motion profile
     * @param sourceUnit the attacking unit, where the projectile starts
     * @param targetX    the x coordinate of the target point
     * @param targetY    the y coordinate of the target point
     * @return never
     * @throws UnsupportedOperationException always
     */
    @Override
    public @Nullable Projectile launch(@NotNull WeaponType weapon, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit sourceUnit,
                                       int targetX, int targetY) {
        throw Exceptions.newUnsupportedOperationException("An SC:R bullet launches only at the order target of its source.");
    }

    /**
     * Removes a projectile in flight without a hit; it ends and leaves the projectile pool. A projectile that is not in flight is left alone.
     * <p>
     * An SC:R bullet ends only through its own order states and image script; this system removes none.
     *
     * @param projectile the projectile
     * @throws UnsupportedOperationException always
     */
    @Override
    public void remove(@NotNull Projectile projectile) {
        throw Exceptions.newUnsupportedOperationException("An SC:R bullet ends only through its own states.");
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
