package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.beaconlink.api.community.ChatChannel;
import org.fogofwarlabs.sc4j.beaconlink.api.community.PlayerStatus;
import org.fogofwarlabs.sc4j.beaconlink.api.community.RecordingCommunitySession;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueCanvas;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueNavigator;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.EditControl;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrDialog;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Verifies that text input stays on from the chat page to the game creation and the room list, and that a click on the chat input of either
 * screen gives it the keys so a typed line is said in the channel. Verifies that a popup ends the composition in the edit control under it.
 */
@RequiresInstallation
final class BeaconLinkFocusTest {
    private static final @NotNull String RENDER_SMOKE_PROPERTY = "sc4j.render.smoke";
    private static final @NotNull String RENDER_SMOKE_MESSAGE = "Pass -Psc4j.render.smoke=true to run the GPU check.";

    private static final int SELF_KEY = 1;

    private static final int SMALL_WIDTH = 640;
    private static final int SMALL_HEIGHT = 480;
    private static final int LARGE_WIDTH = 1920;
    private static final int LARGE_HEIGHT = 1080;

    /**
     * A point of the chat input under the room list and the game creation, in dialog pixels.
     */
    private static final float CHAT_INPUT_X = 190;
    private static final float CHAT_INPUT_Y = 461;

    /**
     * The friends tab of the chat page and its button, which opens a popup with a text box, in dialog pixels.
     */
    private static final float FRIENDS_TAB_X = 445;
    private static final float FRIENDS_TAB_Y = 72;
    private static final float TAB_BUTTON_X = 500;
    private static final float TAB_BUTTON_Y = 414;

    /**
     * @param scenario the glue
     * @return {@code true} if a dialog of the glue takes typed text, for which the engine client turns the window's input method on, {@code false} otherwise
     */
    private static boolean isTakingText(@NotNull BeaconLinkGlueScenario scenario) {
        return scenario.getClient().getLayers().isTakingText();
    }

    private static @NotNull List<String> getSaid(@NotNull RecordingCommunitySession community) {
        for (ChatChannel channel : community.getChannels()) {
            if (channel.isJoined()) {
                return ((RecordingCommunitySession.Channel) channel).getSaid();
            }
        }

        return List.of();
    }

    private static @NotNull String getEditedText(@NotNull ScrDialog dialog) {
        EditControl edited = dialog.getTextInput();

        Assertions.assertNotNull(edited);

        return edited.getEditText().getText();
    }

    @TempDir
    @Nullable Path directory;

    @Test
    void text_input_should_stay_on_and_a_clicked_chat_input_should_take_the_keys() throws IOException {
        Assumptions.assumeTrue(Boolean.getBoolean(RENDER_SMOKE_PROPERTY), RENDER_SMOKE_MESSAGE);

        this.check("enUS", SMALL_WIDTH, SMALL_HEIGHT, GlueCanvas.SD_PREFIX);
        this.check("koKR", LARGE_WIDTH, LARGE_HEIGHT, GlueCanvas.HD_PREFIX);
    }

    @Test
    void popup_should_end_the_composition_of_the_screen_under_it() throws IOException {
        Assumptions.assumeTrue(Boolean.getBoolean(RENDER_SMOKE_PROPERTY), RENDER_SMOKE_MESSAGE);

        Path temporary = this.directory;

        Assertions.assertNotNull(temporary);

        RecordingCommunitySession community = new RecordingCommunitySession(
                RecordingCommunitySession.createPresence(SELF_KEY, "Raynor", BeaconLinkGlueScenario.MOD_ID, BeaconLinkGlueScenario.MOD_VERSION,
                                                         true, PlayerStatus.AVAILABLE)
        );

        try (BeaconLinkGlueScenario scenario = BeaconLinkGlueScenario.open(temporary, "koKR", SMALL_WIDTH, SMALL_HEIGHT, GlueCanvas.SD_PREFIX,
                                                                           community)) {
            scenario.show(GlueNavigator.Destination.CHANNEL_CHAT);
            scenario.click(FRIENDS_TAB_X, FRIENDS_TAB_Y);

            Assertions.assertTrue(scenario.compose("ㅎ"));
            Assertions.assertTrue(scenario.compose("한"));
            Assertions.assertEquals("한", getEditedText(scenario.getScreenDialog()));

            scenario.click(TAB_BUTTON_X, TAB_BUTTON_Y);

            Assertions.assertTrue(scenario.isPopupOpen());

            ScrDialog popup = scenario.getPopupDialogs().getFirst();

            // A popup that is open already moves to the top and keeps its own composition.
            Assertions.assertTrue(scenario.compose("ㅎ"));
            scenario.getClient().openDialog(popup);
            Assertions.assertTrue(scenario.compose("한"));
            Assertions.assertEquals("한", getEditedText(popup));

            scenario.press(Key.ESCAPE);

            Assertions.assertFalse(scenario.isPopupOpen());

            // The composition that the popup ended stays as typed text before the next one.
            Assertions.assertTrue(scenario.compose("국"));
            Assertions.assertEquals("한국", getEditedText(scenario.getScreenDialog()));
        }
    }

    private void check(@NotNull String locale, int width, int height, @NotNull String qualityPrefix) throws IOException {
        Path temporary = this.directory;

        Assertions.assertNotNull(temporary);

        String frame = width + "x" + height + "-" + locale;
        Path root = temporary.resolve(frame);
        RecordingCommunitySession community = new RecordingCommunitySession(
                RecordingCommunitySession.createPresence(SELF_KEY, "Raynor", BeaconLinkGlueScenario.MOD_ID, BeaconLinkGlueScenario.MOD_VERSION,
                                                         true, PlayerStatus.AVAILABLE)
        );

        try (BeaconLinkGlueScenario scenario = BeaconLinkGlueScenario.open(root, locale, width, height, qualityPrefix, community)) {
            List<String> textInput = new ArrayList<>();

            scenario.show(GlueNavigator.Destination.CHANNEL_CHAT);
            textInput.add("chat page " + isTakingText(scenario));

            scenario.show(GlueNavigator.Destination.CREATE_GAME);
            textInput.add("game creation " + isTakingText(scenario));
            scenario.click(CHAT_INPUT_X, CHAT_INPUT_Y);
            scenario.type("hello");
            scenario.press(Key.ENTER);

            List<String> saidOnCreate = List.copyOf(getSaid(community));

            scenario.show(GlueNavigator.Destination.GAME_LIST);
            textInput.add("room list " + isTakingText(scenario));
            scenario.click(CHAT_INPUT_X, CHAT_INPUT_Y);
            scenario.type("again");
            scenario.press(Key.ENTER);

            List<String> saidOnRooms = List.copyOf(getSaid(community));

            scenario.show(GlueNavigator.Destination.CHANNEL_CHAT);
            textInput.add("chat page " + isTakingText(scenario));
            scenario.type("back");
            scenario.press(Key.ENTER);

            Assertions.assertEquals(List.of("chat page true", "game creation true", "room list true", "chat page true"), textInput, frame);
            Assertions.assertEquals(List.of("hello"), saidOnCreate, frame);
            Assertions.assertEquals(List.of("hello", "again"), saidOnRooms, frame);
        }
    }
}
