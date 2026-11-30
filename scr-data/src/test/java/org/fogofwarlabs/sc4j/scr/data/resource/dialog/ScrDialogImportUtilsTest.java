package org.fogofwarlabs.sc4j.scr.data.resource.dialog;

import org.fogofwarlabs.sc4j.engine.resource.dialog.ControlKind;
import org.fogofwarlabs.sc4j.engine.resource.dialog.DialogControl;
import org.fogofwarlabs.sc4j.engine.resource.dialog.DialogDefinition;
import org.fogofwarlabs.sc4j.engine.resource.dialog.TextAlignment;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests the import of an SC:R interface file: dialog and control rectangles, the engine kinds and the native type, flags
 * and content kept in the attributes; and a mod's overlay of a dialog: its rectangle, its added and replacing controls and their mod texts.
 */
final class ScrDialogImportUtilsTest {
    private static final byte @NotNull [] DIALOG = """
                                                   {"name": "gluTest", "rect": [10, 20, 300, 200], "children": [
                                                     {"type": "CTEXT", "id": 3, "rect": [5, 6, 40, 12], "flags": ["WS_VISIBLE", "RC_SMALLTEXT", 7], "content": "title"},
                                                     {"type": "PushButton", "id": 4, "rect": [1, 2, 30, 20], "children": [
                                                       {"type": "HOTBOX", "id": 3, "rect": [4, 5, 14, 25]},
                                                       {"type": "TEXTBOX", "rect": [0, 0, 8, 8], "content": "label"}
                                                     ]},
                                                     {"type": "frobnicator", "id": 9, "rect": [0, 0, 1, 1]}
                                                   ]}
                                                   """.getBytes(StandardCharsets.UTF_8);
    /**
     * An overlay that moves and grows the dialog, replaces the button {@code 4} and adds a button {@code 5} with a mod text.
     */
    private static final byte @NotNull [] OVERLAY = """
                                                    {"type": "DIALOG", "name": "Overlay", "rect": [12, 22, 310, 240], "children": [
                                                      {"type": "PUSHBUTTON", "id": 5, "rect": [20, 200, 100, 28], "flags": ["WS_VISIBLE"], "modText": "leave"},
                                                      {"type": "PUSHBUTTON", "id": 4, "rect": [1, 2, 60, 20], "flags": ["WS_VISIBLE"], "content": "other"}
                                                    ]}
                                                    """.getBytes(StandardCharsets.UTF_8);
    /**
     * An overlay without a rectangle that adds one text.
     */
    private static final byte @NotNull [] CONTROLS_OVERLAY = """
                                                             {"children": [{"type": "LTEXT", "id": 6, "rect": [0, 0, 50, 10], "content": "note"}]}
                                                             """.getBytes(StandardCharsets.UTF_8);
    private static final @NotNull String DIALOG_NAME = "gluTest";

    @Test
    void parse_should_keep_rectangles_and_derive_kinds_from_native_types() throws IOException {
        DialogDefinition definition = ScrDialogImportUtils.parse(DIALOG, "fallback");
        DialogControl title = definition.getControls().getFirst();
        DialogControl button = definition.getControls().get(1);
        DialogControl hotBox = button.getChildren().getFirst();
        DialogControl label = ScrDialogControlUtils.findChild(button, ScrControlType.TEXTBOX);

        Assertions.assertEquals("gluTest", definition.getName());
        Assertions.assertEquals(10, definition.getX());
        Assertions.assertEquals(300, definition.getWidth());
        Assertions.assertEquals(ControlKind.LABEL, title.getKind());
        Assertions.assertEquals(TextAlignment.CENTER, title.getTextAlignment());
        Assertions.assertEquals(40, title.getWidth());
        Assertions.assertEquals("title", title.getText());
        Assertions.assertEquals(ControlKind.BUTTON, button.getKind());
        Assertions.assertEquals(ScrControlType.PUSHBUTTON, ScrDialogControlUtils.getType(button));
        Assertions.assertEquals(ControlKind.CUSTOM, hotBox.getKind());
        Assertions.assertEquals(10, hotBox.getWidth());
        Assertions.assertEquals(20, hotBox.getHeight());
        Assertions.assertEquals(ScrControlType.OTHER, ScrDialogControlUtils.getType(definition.getControls().get(2)));
        Assertions.assertEquals("", ScrDialogControlUtils.getContent(button));
        Assertions.assertNotNull(label);
        Assertions.assertEquals("label", ScrDialogControlUtils.getContent(label));
    }

    @Test
    void controls_should_answer_flags_bits_and_top_level_ids() throws IOException {
        DialogDefinition definition = ScrDialogImportUtils.parse(DIALOG, "fallback");
        DialogControl title = definition.getControls().getFirst();

        Assertions.assertTrue(ScrDialogControlUtils.hasFlag(title, "WS_VISIBLE"));
        Assertions.assertFalse(ScrDialogControlUtils.hasFlag(title, "WS_TABSTOP"));
        Assertions.assertEquals(0x82, ScrDialogControlUtils.getFlagBits(title));
        Assertions.assertSame(title, ScrDialogControlUtils.findControl(definition, 3));
        Assertions.assertNull(ScrDialogControlUtils.findControl(definition, 0));
        Assertions.assertThrows(IOException.class, () -> ScrDialogImportUtils.parse("[]".getBytes(StandardCharsets.UTF_8), "list"));
    }

    @Test
    void overlay_should_replace_the_rectangle_and_add_its_controls_after_the_installed_ones() throws IOException {
        DialogDefinition installed = ScrDialogImportUtils.parse(DIALOG, DIALOG_NAME);
        DialogDefinition merged = ScrDialogImportUtils.overlay(installed, OVERLAY, DIALOG_NAME);
        List<DialogControl> controls = merged.getControls();

        Assertions.assertEquals(DIALOG_NAME, merged.getName());
        Assertions.assertEquals(12, merged.getX());
        Assertions.assertEquals(22, merged.getY());
        Assertions.assertEquals(310, merged.getWidth());
        Assertions.assertEquals(240, merged.getHeight());
        Assertions.assertEquals(List.of(3, 4, 9, 5), controls.stream().map(DialogControl::getId).toList());
        Assertions.assertSame(installed.getControls().getFirst(), controls.getFirst(), "an installed control the overlay does not name stays");
        Assertions.assertEquals(200, controls.getLast().getY());
    }

    @Test
    void overlay_control_should_replace_the_installed_control_with_its_id() throws IOException {
        DialogDefinition merged = ScrDialogImportUtils.overlay(ScrDialogImportUtils.parse(DIALOG, DIALOG_NAME), OVERLAY, DIALOG_NAME);
        DialogControl button = ScrDialogControlUtils.findControl(merged, 4);

        Assertions.assertNotNull(button);
        Assertions.assertEquals(60, button.getWidth());
        Assertions.assertEquals("other", ScrDialogControlUtils.getContent(button));
        Assertions.assertTrue(button.getChildren().isEmpty());
    }

    @Test
    void overlay_control_should_keep_its_mod_text_key() throws IOException {
        DialogDefinition merged = ScrDialogImportUtils.overlay(ScrDialogImportUtils.parse(DIALOG, DIALOG_NAME), OVERLAY, DIALOG_NAME);
        DialogControl leave = ScrDialogControlUtils.findControl(merged, 5);
        DialogControl title = ScrDialogControlUtils.findControl(merged, 3);

        Assertions.assertNotNull(leave);
        Assertions.assertNotNull(title);
        Assertions.assertEquals("leave", ScrDialogControlUtils.getModTextKey(leave));
        Assertions.assertEquals("", ScrDialogControlUtils.getContent(leave));
        Assertions.assertNull(ScrDialogControlUtils.getModTextKey(title), "an installed control shows its content");
    }

    @Test
    void overlay_without_a_rectangle_should_keep_the_installed_rectangle() throws IOException {
        DialogDefinition installed = ScrDialogImportUtils.parse(DIALOG, DIALOG_NAME);
        DialogDefinition merged = ScrDialogImportUtils.overlay(installed, CONTROLS_OVERLAY, DIALOG_NAME);

        Assertions.assertEquals(installed.getX(), merged.getX());
        Assertions.assertEquals(installed.getY(), merged.getY());
        Assertions.assertEquals(installed.getWidth(), merged.getWidth());
        Assertions.assertEquals(installed.getHeight(), merged.getHeight());
        Assertions.assertEquals(List.of(3, 4, 9, 6), merged.getControls().stream().map(DialogControl::getId).toList());
    }

    @Test
    void apply_overlay_should_read_the_overlay_of_the_mod_jar_or_keep_the_installed_dialog(@TempDir @NotNull Path jarRoot) throws IOException {
        DialogDefinition installed = ScrDialogImportUtils.parse(DIALOG, DIALOG_NAME);
        Path overlayFile = jarRoot.resolve(ScrDialogImportUtils.getOverlayPath(DIALOG_NAME));

        try (URLClassLoader empty = new URLClassLoader(new URL[]{jarRoot.toUri().toURL()}, null)) {
            Assertions.assertSame(installed, ScrDialogImportUtils.applyOverlay(installed, DIALOG_NAME, empty), "no overlay keeps the installed dialog");
        }

        Files.createDirectories(overlayFile.getParent());
        Files.write(overlayFile, OVERLAY);

        try (URLClassLoader loader = new URLClassLoader(new URL[]{jarRoot.toUri().toURL()}, null)) {
            DialogDefinition merged = ScrDialogImportUtils.applyOverlay(installed, DIALOG_NAME, loader);

            Assertions.assertEquals(310, merged.getWidth());
            Assertions.assertNotNull(ScrDialogControlUtils.findControl(merged, 5));
        }
    }
}
