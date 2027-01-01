package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.engine.game.tick.TickRunner;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicRegion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Walks the classic trigger lists of the EUD emulation: the list heads and nodes of {@link ClassicTriggerMirror} and the
 * records that links name inside other regions.
 */
final class ClassicTriggerWalkUtils {
    /**
     * The mask that reads a DWORD as an unsigned value.
     */
    private static final long DWORD_MASK = 0xFFFFFFFFL;

    /**
     * The size of a link and the next-link DWORD after it.
     */
    private static final int LINK_PAIR_SIZE = 2 * Integer.BYTES;

    /**
     * Returns the classic trigger lists of the context's EUD address space.
     *
     * @param context the trigger context
     * @return the classic trigger lists, or {@code null} when the extended Deaths operations are not that address space (a supplied memory model walks the running-trigger lists instead)
     */
    static @Nullable ClassicTriggerMirror getMirror(@NotNull ScrTriggerContext context) {
        return ExtendedDeathsUtils.getExtendedDeathsOperations(context) instanceof ClassicAddressSpace ? context.triggerMirror : null;
    }

    /**
     * Walks a player's EUD trigger list from its first link. Positive even links select a mirrored node, a record inside
     * another region or a zeroed fallback record. The following link is read after execution; an unavailable read ends
     * this player's walk without stopping trigger evaluation.
     * <p>
     * The links of a map can form a cycle. Before each trigger the walk tests whether the end of the tick was requested.
     *
     * @param context the trigger context
     * @param mirror  the classic trigger lists of the context ({@link #getMirror})
     * @param player  the list owner
     * @throws StalledTriggerException if the end of the running tick was requested
     */
    static void evaluateMirroredPlayer(@NotNull ScrTriggerContext context, @NotNull ClassicTriggerMirror mirror, int player) {
        ClassicAddressSpace space = (ClassicAddressSpace) ExtendedDeathsUtils.getExtendedDeathsOperations(context);
        int link = mirror.getFirstLink(player);
        int recordIndex = 0;
        int[] next = context.linkScratch;
        WalkCache cache = context.walkCaches[player];
        TickRunner tickRunner = context.world != null ? context.world.getEngineGame().getTickRunner() : null;

        cache.validate(space.getLayoutVersion());

        while (!context.isEvaluationStopped()) {
            if (link <= 0 || (link & 1) != 0) {
                return;
            }

            if (tickRunner != null && tickRunner.isStopRequested()) {
                throw StalledTriggerException.create(tickRunner, player, link + ClassicTriggerMirror.RECORD_OFFSET);
            }

            context.notifyTriggerReached(player, recordIndex, link + ClassicTriggerMirror.RECORD_OFFSET);

            if (!space.isRegionHeld() && cache.holds(recordIndex, link)) {
                // The record that ran at this position from the same link, found without the lookup; the link DWORD after it lies in its region.
                ClassicRegion region = cache.getRegion(recordIndex);
                int linkOffset = cache.getLinkOffset(recordIndex);
                ScrRunningTrigger node = cache.getNode(recordIndex);

                if (node == null) {
                    RegionRecordRunnerUtils.runRegionRecord(context, region, linkOffset + ClassicTriggerMirror.RECORD_OFFSET, player, recordIndex);
                } else {
                    ScrTriggerSystem.runRecord(context, node, player, recordIndex, cache.getNodeConditions(recordIndex));
                }

                recordIndex++;

                if (space.isRegionHeld()) {
                    if (!space.readQuietly(link + Integer.BYTES, next)) {
                        return;
                    }

                    link = next[0];
                } else {
                    link = region.readDword(linkOffset + Integer.BYTES);
                }

                continue;
            }

            ClassicRegion region = space.findRegion(link);
            ScrRunningTrigger node = region == null ? null : ClassicTriggerMirror.getNodeTrigger(region);
            boolean cacheable = region != null && (link & ClassicRegion.DWORD_OFFSET_MASK) == 0 &&
                                (link & DWORD_MASK) + LINK_PAIR_SIZE <= (region.getBase() & DWORD_MASK) + region.getSize();

            if (node != null) {
                TriggerConditions.ConditionRows conditions = cacheable && cache.storeNode(recordIndex, link, region, node)
                                                             ? cache.getNodeConditions(recordIndex)
                                                             : null;

                ScrTriggerSystem.runRecord(context, node, player, recordIndex, conditions);
            } else {
                long recordOffset = region == null ? -1 : (link & DWORD_MASK) - (region.getBase() & DWORD_MASK) + ClassicTriggerMirror.RECORD_OFFSET;

                if (region == null || recordOffset + TriggerRecordCodec.RECORD_SIZE > region.getSize()) {
                    ScrRunningTrigger fallback = context.requireFallbackTrigger();

                    ScrTriggerSystem.runRecord(context, fallback, player, recordIndex, null);
                } else {
                    if (cacheable) {
                        cache.storeRecord(recordIndex, link, region);
                    }

                    RegionRecordRunnerUtils.runRegionRecord(context, region, (int) recordOffset, player, recordIndex);
                }
            }

            recordIndex++;

            // The link DWORD after the record's own lies in the same region when it fits there (the address space holds no region past its size
            // and no record runs now), so it is read from that region directly.
            boolean direct = region != null && !space.isRegionHeld() && region.getReach() == region.getSize();
            long nextOffset = direct ? (link & DWORD_MASK) + Integer.BYTES - (region.getBase() & DWORD_MASK) : -1;

            if ((link & ClassicRegion.DWORD_OFFSET_MASK) == 0 && nextOffset >= 0 && nextOffset + Integer.BYTES <= region.getSize()) {
                link = region.readDword((int) nextOffset);
            } else {
                if (!space.readQuietly(link + Integer.BYTES, next)) {
                    return;
                }

                link = next[0];
            }
        }
    }

    /**
     * Creates the walk caches of every player slot.
     *
     * @return one empty walk cache per player slot
     */
    static @NotNull WalkCache @NotNull [] createWalkCaches() {
        WalkCache[] caches = new WalkCache[PlayerTable.PLAYER_SLOTS];

        for (int player = 0; player < caches.length; player++) {
            caches[player] = new WalkCache();
        }

        return caches;
    }


    private ClassicTriggerWalkUtils() {
    }
}
