package org.fogofwarlabs.sc4j.scr.game.state;

import org.fogofwarlabs.sc4j.engine.collision.UnitBlockingEvent;
import org.fogofwarlabs.sc4j.engine.event.EventBus;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.production.QueueEntryClearedEvent;
import org.fogofwarlabs.sc4j.engine.production.QueueEntryMovedEvent;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.game.ability.TransportLoadedEvent;
import org.fogofwarlabs.sc4j.scr.game.ability.TransportSizingEvent;
import org.fogofwarlabs.sc4j.scr.game.movement.PickupRequestingEvent;
import org.fogofwarlabs.sc4j.scr.game.order.DisabledOrderReachedEvent;
import org.fogofwarlabs.sc4j.scr.game.order.OrderTimerElapsedEvent;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.unit.*;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.PlacementExemptingEvent;
import org.fogofwarlabs.sc4j.scr.game.visibility.BurrowedTimerElapsedEvent;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Checks that the SC:R definition listens to every SC:R event and to the engine events the SC:R systems publish, and that a listener a mod adds
 * runs after the SC:R listeners, in registration order.
 */
final class ScrEventsTest {
    private static final int INSTRUCTION_LIMIT = 10000;

    @Test
    void register_should_listen_to_every_published_event() {
        Game game = Game.create(null, new GameMap(1, 1, 0, new int[1]), 0);
        EventBus events = game.getEngineGame().getEvents();
        List<EventType<?>> types = List.of(ScrUnitCompletedEvent.TYPE, UnitOwnerLeaveStartedEvent.TYPE, UnitAdoptedEvent.TYPE,
                                           ScrUnitOwnerChangedEvent.TYPE, BuildingDestroyedEvent.TYPE, UnitDeathStartedEvent.TYPE,
                                           UnitRemainingEvent.TYPE, TerrainReleasingEvent.TYPE, QueueEntryMovedEvent.TYPE,
                                           QueueEntryClearedEvent.TYPE, DisabledOrderReachedEvent.TYPE, OrderTimerElapsedEvent.TYPE,
                                           PickupRequestingEvent.TYPE, TransportLoadedEvent.TYPE, BurrowedTimerElapsedEvent.TYPE,
                                           TransportSizingEvent.TYPE, UnitBlockingEvent.TYPE, PlacementExemptingEvent.TYPE);

        for (EventType<?> type : types) {
            Assertions.assertTrue(events.getChannel(type).isListened(), type.getName());
        }

        Assertions.assertFalse(events.isRegistering());
    }

    @Test
    void added_order_listeners_run_after_the_scr_listeners_in_registration_order() {
        List<String> calls = new ArrayList<>();
        GameDefinition definition = Game.register(new GameDefinition.Builder())
                                        .addEventListeners((context, events) -> {
                                            events.addListener(OrderTimerElapsedEvent.TYPE,
                                                               event -> calls.add("orderTimer " + event.getUnit().getIndex()));
                                            events.addListener(DisabledOrderReachedEvent.TYPE,
                                                               event -> calls.add("disabledOrder " + event.getUnit().getIndex()));
                                        })
                                        .build();
        GameSetup setup = GameSetup.of(null, new GameMap(1, 1, 0, new int[1]), 0);
        Game game = org.fogofwarlabs.sc4j.engine.game.Game.create(definition, setup.createEngineSetup()).getSystem(Game.SYSTEM_KEY);
        UnitPool units = new UnitPool(2);
        Unit timed = units.getUnit(1);
        Unit disabled = units.getUnit(2);

        timed.setPrimaryOrder(ScrOrderIds.NOTHING_WAIT);
        timed.setPrimaryOrderCountdown(0);
        disabled.setPrimaryOrder(ScrOrderIds.NOTHING_WAIT);
        disabled.setLockdownTimer(1);

        game.getUnitOrders().updatePrimary(timed, PlayerTypes.HUMAN, INSTRUCTION_LIMIT);
        game.getUnitOrders().updatePrimary(disabled, PlayerTypes.HUMAN, INSTRUCTION_LIMIT);

        Assertions.assertEquals(List.of("orderTimer 1", "disabledOrder 2"), calls);
    }
}
