package org.fogofwarlabs.sc4j.scr.data.extension;

import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Extends the data reading of the SC:R mod. A mod built from the SC:R mod's sources adds an implementation with a public no-argument
 * constructor and names it in the resource {@code META-INF/services/org.fogofwarlabs.sc4j.scr.data.extension.ScrDataExtension} of its jar.
 * The SC:R mod itself names none, so its map reader keeps the native limits and its map files the native extensions {@code .scm} and
 * {@code .scx}.
 * <ul>
 *     <li>Scope: every map file the mod reads, lists, hosts or transfers.</li>
 *     <li>Lifetime: one instance per loaded mod ({@link ScrExtensionUtils#load}). Each method is called once, when the mod reads or
 *     lists maps for the first time.</li>
 *     <li>Thread: the thread of that first use.</li>
 *     <li>Several extensions: the largest scenario size applies, and the map file extensions of all are added in extension order, each once.</li>
 * </ul>
 */
public interface ScrDataExtension {
    /**
     * Returns the largest {@code staredit\scenario.chk} size, in bytes, that the map reader accepts.
     *
     * @return the largest accepted scenario size, at least {@link MpqArchive#NATIVE_MAXIMUM_SCENARIO_SIZE}
     */
    default int getMaximumScenarioSize() {
        return MpqArchive.NATIVE_MAXIMUM_SCENARIO_SIZE;
    }

    /**
     * Returns the file name extensions of map files besides the native {@code .scm} and {@code .scx}: a file with one of them is listed,
     * opened, hosted and transferred as a map, in the same MPQ format.
     *
     * @return the extensions, each a dot followed by letters or digits, empty by default
     */
    default @NotNull List<@NotNull String> getExtraMapFileExtensions() {
        return List.of();
    }
}
