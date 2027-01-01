/**
 * The extension points of the SC:R mod's games.
 * <ul>
 *     <li>{@link org.fogofwarlabs.sc4j.scr.game.extension.ScrContentExtension} extends the installed data and the tables of each game.</li>
 *     <li>{@link org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension} extends the simulation. Its plugin of a game is a
 *     {@link org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationPlugin}.</li>
 *     <li>{@link org.fogofwarlabs.sc4j.scr.game.extension.ScrGameExtension} extends the presentation of a game. Its plugin of a game is a
 *     {@link org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin}, which implements an interface for each of its roles, such as
 *     {@link org.fogofwarlabs.sc4j.scr.game.extension.ScrInputPlugin}, and reads the local side of the game through the
 *     {@link org.fogofwarlabs.sc4j.scr.game.extension.ScrLocalClient}.</li>
 *     <li>{@link org.fogofwarlabs.sc4j.scr.game.extension.ScrRunListener} receives the opening, the client start and the closing of the run, for
 *     the game and the simulation extensions.</li>
 * </ul>
 */
package org.fogofwarlabs.sc4j.scr.game.extension;
