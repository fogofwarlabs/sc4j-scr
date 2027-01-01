package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.control.ClientControl;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.script.inspector.DevToolsClientScenario;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.fogofwarlabs.sc4j.scr.client.control.ScrSimulationEndUtils;
import org.fogofwarlabs.sc4j.scr.client.extension.TextGivingClientExtension;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.core.test.CorpusTest;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryReader;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.GameStructureView;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Verifies the script objects {@code memory} and {@code view} and those of a client extension through the control port of a client.
 */
@CorpusTest({ExternalInput.INSTALLATION, ExternalInput.WASMTIME})
final class ControlledScriptTest {
    private static final int FRAME_COUNTER_ADDRESS = ClassicAddressSpace.GAME_DATA_ADDRESS + GameStructureView.FRAME_OFFSET;

    private static final int MINERALS_ADDRESS = 0x57F0F0;
    /**
     * A pointer table that ignores writes.
     */
    private static final int READ_ONLY_ADDRESS = 0x51CED0;

    /**
     * The script that links the fourth trigger of the first player with triggers to itself and returns the address of its
     * conditions. The triggers of the map write the links of the first nodes themselves.
     */
    private static final @NotNull String CYCLE_SCRIPT = """
                                                        (() => {
                                                            let node = 0;
                                                        
                                                            for (let player = 0; player < 8 && node <= 0; player++) {
                                                                node = memory.read(0x51A280 + player * 12 + 8) | 0;
                                                            }
                                                        
                                                            for (let link = 0; link < 3; link++) {
                                                                node = memory.read(node + 4);
                                                            }
                                                        
                                                            memory.write(node + 4, node);
                                                        
                                                            return node + 8;
                                                        })()""";

    /**
     * The global objects of a script that the mod does not register: those of the language, of the engine and of the test extension.
     */
    private static final @NotNull List<@NotNull String> OTHER_OBJECTS = List.of("JSON", "Math", "Reflect", "globalThis",
                                                                                "console", "control", "sc4j",
                                                                                TextGivingClientExtension.CONTROL_NAME);

    private static final int PLAYED_TICKS = 200;
    private static final long TICK_TIME_LIMIT = 1_000L;

    private static final int TICKS = 20;

    private static final int FRAME_CENTER_X = 640;
    private static final int FRAME_CENTER_Y = 360;
    private static final float PIXEL_TOLERANCE = 1;
    private static final float ZOOM_FACTOR = 1.3f;

    /**
     * The declarations of the script objects, and the parts of a declared object: its name with its body, and the name of each function in the body.
     */
    private static final @NotNull String DECLARATION_FILE = "scr-control.d.ts";
    private static final @NotNull Pattern DECLARED_OBJECT = Pattern.compile("^declare const (\\w+): \\{$(.*?)^};$", Pattern.MULTILINE | Pattern.DOTALL);
    private static final @NotNull Pattern DECLARED_FUNCTION = Pattern.compile("^    (\\w+)\\(", Pattern.MULTILINE);

    /**
     * Reads the script objects that the declaration file declares.
     *
     * @return the sorted names of the functions by the name of their object
     */
    private static @NotNull Map<@NotNull String, @NotNull List<@NotNull String>> readDeclarations() throws IOException {
        Map<String, List<String>> declarations = new TreeMap<>();

        try (InputStream file = Objects.requireNonNull(ScrSimulationEndUtils.class.getResourceAsStream(DECLARATION_FILE))) {
            Matcher objects = DECLARED_OBJECT.matcher(new String(file.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n"));

            while (objects.find()) {
                declarations.put(objects.group(1),
                                 DECLARED_FUNCTION.matcher(objects.group(2)).results().map(function -> function.group(1)).sorted().toList());
            }
        }

        return declarations;
    }

    /**
     * Returns the JSON text of the names joined with commas.
     */
    private static @NotNull String quote(@NotNull Collection<@NotNull String> names) {
        return '"' + String.join(",", names) + '"';
    }

    private static int readInteger(@NotNull ClassicMemoryReader memory, int address) {
        byte[] bytes = new byte[Integer.BYTES];

        Assertions.assertEquals(bytes.length, memory.read(address, bytes, 0, bytes.length));

        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt();
    }


    private @Nullable ClientSceneScenario scenario;
    private @Nullable DevToolsClientScenario program;

    /**
     * Opens a client and connects a DevTools protocol client to its control port. The client runs a frame each time the protocol client waits for
     * a response.
     */
    private void open(@NotNull Path directory, @NotNull Map<@NotNull String, @NotNull Object> options) throws Exception {
        this.scenario = ClientSceneScenario.openControlled(directory, options);

        ClientControl control = Objects.requireNonNull(this.scenario.getClient().findControl());

        this.program = DevToolsClientScenario.connect(URI.create(control.getSocketUrl()).getPort(), () -> {
            try {
                this.scenario.runFrame();
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            }
        });
    }

    private void startGame(@NotNull Path directory) throws Exception {
        String map = GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER).toString();

        this.open(directory, Map.of("ums", map, "skip-briefing", true, "renderer", "sd"));

        this.scenario.runToHeldGame();
        this.scenario.advance(TICKS);
    }

    @AfterEach
    void closeClient() throws Exception {
        if (this.program != null) {
            this.program.close();
        }

        if (this.scenario != null) {
            this.scenario.close();
        }
    }

    /**
     * Evaluates an expression and returns its value as JSON.
     */
    private @NotNull String evaluate(@NotNull String expression) {
        return (String) this.program.evaluateValue("JSON.stringify(" + expression + ")").get("value");
    }

    /**
     * Evaluates an expression that throws and returns the name and the code of the error as JSON.
     */
    private @NotNull String evaluateError(@NotNull String expression) {
        return this.evaluate("(() => { try { return [" + expression + "]; } catch (error) { return error.name + ' ' + error.code; } })()");
    }

    /**
     * Evaluates an expression that throws and returns the message of the error as JSON.
     */
    private @NotNull String evaluateMessage(@NotNull String expression) {
        return this.evaluate("(() => { try { return [" + expression + "]; } catch (error) { return error.message; } })()");
    }

    private float evaluateNumber(@NotNull String expression) {
        return Float.parseFloat(this.evaluate(expression));
    }

    /**
     * Evaluates an expression that throws and returns the code and the address of the error as JSON.
     */
    private @NotNull String evaluateRefusal(@NotNull String expression) {
        return this.evaluate("(() => { try { return [" + expression + "]; } catch (error) { return [error.code, error.address]; } })()");
    }

    /**
     * Moves the pointer to the window position of a game screen pixel, runs one tick and checks the mouse position in the game's memory.
     */
    private void checkMouse(int x, int y) throws IOException {
        String position = "view.screenToWindow(" + x + ", " + y + ")";

        this.scenario.getClient().handleInput(InputEvent.createPointerMoved(this.evaluateNumber(position + ".x"),
                                                                            this.evaluateNumber(position + ".y")));
        this.scenario.advance(1);

        Assertions.assertEquals(String.valueOf(x), this.evaluate("memory.read(" + LocalView.MOUSE_ADDRESS + ")"));
        Assertions.assertEquals(String.valueOf(y), this.evaluate("memory.read(" + (LocalView.MOUSE_ADDRESS + Integer.BYTES) + ")"));
    }


    @Test
    void the_declaration_file_names_the_functions_of_the_script_objects(@TempDir @NotNull Path directory) throws Exception {
        this.open(directory, Map.of("renderer", "sd"));

        Map<String, List<String>> declarations = readDeclarations();
        Set<String> objects = new TreeSet<>(OTHER_OBJECTS);

        objects.addAll(declarations.keySet());

        Assertions.assertEquals(quote(objects),
                                this.evaluate("Object.getOwnPropertyNames(globalThis).filter(name => typeof globalThis[name] === 'object').sort().join()"));

        for (Map.Entry<String, List<String>> declaration : declarations.entrySet()) {
            Assertions.assertEquals(quote(declaration.getValue()),
                                    this.evaluate("Object.getOwnPropertyNames(" + declaration.getKey() + ").sort().join()"), declaration.getKey());
        }
    }

    @Test
    void a_script_function_of_an_extension_reads_the_game(@TempDir @NotNull Path directory) throws Exception {
        String call = TextGivingClientExtension.CONTROL_NAME + "." + TextGivingClientExtension.FRAME_FUNCTION + "()";

        this.startGame(directory);

        Assertions.assertEquals(String.valueOf(TICKS), this.evaluate(call));

        this.scenario.advance(1);

        Assertions.assertEquals(String.valueOf(TICKS + 1), this.evaluate(call));
    }

    @Test
    void calls_without_a_game_throw_a_no_game_error(@TempDir @NotNull Path directory) throws Exception {
        this.open(directory, Map.of("renderer", "sd"));

        for (String call : List.of("memory.read(0x57F23C)", "memory.readBytes(0x57F23C, 1)", "memory.find([1], 0, 10)",
                                   "memory.write(0x57F0F0, 1)", "memory.writeBytes(0x57F0F0, [1])", "view.centerOn(1, 1)", "view.toMap(1, 1)",
                                   "view.toWindow(1, 1)", "view.screenToWindow(1, 1)")) {
            Assertions.assertEquals("\"Error noGame\"", this.evaluateError(call), call);
        }
    }

    @Test
    void memory_reads_the_values_of_the_game(@TempDir @NotNull Path directory) throws Exception {
        this.startGame(directory);

        String address = String.valueOf(FRAME_COUNTER_ADDRESS);
        ClassicMemoryReader memory = this.scenario.getScrClient().games.requireSession().getView().getMemoryView();

        Assertions.assertEquals(String.valueOf(TICKS), this.evaluate("memory.read(" + address + ")"));
        Assertions.assertEquals(String.valueOf(Integer.toUnsignedLong(readInteger(memory, FRAME_COUNTER_ADDRESS - 3))),
                                this.evaluate("memory.read(" + address + " - 3)"));
        Assertions.assertEquals("[" + TICKS + ",0,0,0]", this.evaluate("Array.from(memory.readBytes(" + address + ", 4))"));
        Assertions.assertEquals("0", this.evaluate("memory.readBytes(" + address + ", 0).length"));
        Assertions.assertEquals(address, this.evaluate("memory.find([" + TICKS + ", 0, 0, 0], " + address + ", " + address + " + 16)"));
        Assertions.assertEquals("-1", this.evaluate("memory.find(new Uint8Array([1, 2, 3, 4, 5, 6, 7, 8, 9]), 0, 0x100000000)"));
    }

    @Test
    void an_address_without_memory_and_a_wrong_argument_are_errors_of_the_script(@TempDir @NotNull Path directory) throws Exception {
        this.startGame(directory);

        Assertions.assertEquals("[\"eudFailure\",0]", this.evaluateRefusal("memory.read(0)"));

        for (String call : List.of("memory.read(-1)", "memory.read(0.5)", "memory.read(0xFFFFFFFE)", "memory.readBytes(0x57F23C, 1048577)",
                                   "memory.find([], 0, 10)", "memory.find([256], 0, 10)", "view.toMap(NaN, 0)", "view.centerOn(1e39, 0)",
                                   "view.toWindow(0, -1e39)")) {
            Assertions.assertEquals("\"RangeError undefined\"", this.evaluateError(call), call);
        }

        Assertions.assertEquals("\"TypeError undefined\"", this.evaluateError("memory.read('x')"));
        Assertions.assertEquals(String.valueOf(TICKS), this.evaluate("control.getTick()"), "the script machine runs further code after an error");
    }

    @Test
    void memory_writes_the_values_of_the_game(@TempDir @NotNull Path directory) throws Exception {
        this.startGame(directory);

        ClassicMemoryReader memory = this.scenario.getScrClient().games.requireSession().getView().getMemoryView();

        Assertions.assertEquals("true", this.evaluate("memory.write(" + MINERALS_ADDRESS + ", 0x89ABCDEF) === undefined"));
        Assertions.assertEquals(0x89ABCDEF, readInteger(memory, MINERALS_ADDRESS));

        this.evaluate("memory.write(" + MINERALS_ADDRESS + ", -2)");

        Assertions.assertEquals(-2, readInteger(memory, MINERALS_ADDRESS));
        Assertions.assertEquals("true", this.evaluate("memory.writeBytes(" + MINERALS_ADDRESS + ", new Uint8Array([4, 3, 2, 1])) === undefined"));
        Assertions.assertEquals(0x01020304, readInteger(memory, MINERALS_ADDRESS));

        this.evaluate("memory.writeBytes(" + (MINERALS_ADDRESS + 1) + ", [0xFF, 0])");

        Assertions.assertEquals(0x0100FF04, readInteger(memory, MINERALS_ADDRESS));
        Assertions.assertEquals(SimulationAdvance.Stop.TICKS, this.scenario.advance(TICKS).findStop());
    }

    @Test
    void a_refused_write_is_an_error_with_its_code_and_address(@TempDir @NotNull Path directory) throws Exception {
        this.startGame(directory);

        Assertions.assertEquals("[\"eudFailure\",0]", this.evaluateRefusal("memory.write(0, 1)"));
        Assertions.assertEquals("[\"readOnly\"," + (READ_ONLY_ADDRESS + 1) + "]",
                                this.evaluateRefusal("memory.writeBytes(" + (READ_ONLY_ADDRESS + 1) + ", [1])"));

        for (String call : List.of("memory.write(-1, 0)", "memory.write(0xFFFFFFFE, 0)", "memory.write(0x57F0F0, 4294967296)",
                                   "memory.write(0x57F0F0, -2147483649)", "memory.write(0x57F0F0, 0.5)", "memory.writeBytes(0x57F0F0, [])",
                                   "memory.writeBytes(0x57F0F0, [256])", "memory.writeBytes(0x57F0F0, new Uint8Array(1048577))",
                                   "memory.writeBytes(0xFFFFFFFF, [0, 0])")) {
            Assertions.assertEquals("\"RangeError undefined\"", this.evaluateError(call), call);
        }

        this.evaluate("(() => { control.on('tick', () => { try { memory.write(0x57F0F0, 1); } catch (error) { globalThis.code = error.code; } }); " +
                      "return 0; })()");
        this.scenario.advance(1);

        Assertions.assertEquals("\"gameNotWritable\"", this.evaluate("globalThis.code"));
    }

    @Test
    void a_written_cycle_of_triggers_ends_the_game_as_stalled(@TempDir @NotNull Path directory) throws Exception {
        this.startGame(directory);

        long address = Long.parseLong(this.evaluate(CYCLE_SCRIPT));

        this.scenario.advance(new SimulationAdvance.Builder(PLAYED_TICKS).setTickTimeLimit(TICK_TIME_LIMIT).build());

        SimulationEnd end = this.scenario.getStage().findEnd();

        Assertions.assertNotNull(end);
        Assertions.assertEquals(SimulationEnd.STALLED_REASON, end.getReason());
        Assertions.assertEquals(address, end.getDetails().get(ScrSimulationEndUtils.ADDRESS_DETAIL));
        Assertions.assertEquals("[\"noGame\",null]", this.evaluateRefusal("memory.write(0x57F0F0, 1)"));
        Assertions.assertEquals("\"No game runs, or the running game has ended.\"", this.evaluateMessage("memory.write(0x57F0F0, 1)"));
        Assertions.assertEquals(String.valueOf(address - Integer.BYTES * 2), this.evaluate("memory.read(" + (address - Integer.BYTES) + ")"));
    }

    @Test
    void view_converts_between_the_map_and_the_window(@TempDir @NotNull Path directory) throws Exception {
        this.startGame(directory);

        ClientCamera camera = this.scenario.getScrClient().games.requireSession().getCamera();

        Assertions.assertEquals("true", this.evaluate("view.centerOn(1000, 1200) === undefined"));
        Assertions.assertEquals("[\"x\",\"y\"]", this.evaluate("Object.keys(view.toWindow(1000, 1200))"));

        Assertions.assertEquals(FRAME_CENTER_X, this.evaluateNumber("view.toWindow(1000, 1200).x"), PIXEL_TOLERANCE);
        Assertions.assertEquals(FRAME_CENTER_Y, this.evaluateNumber("view.toWindow(1000, 1200).y"), PIXEL_TOLERANCE);
        Assertions.assertEquals("true", this.evaluate("(() => { const p = view.toWindow(1000, 1200), m = view.toMap(p.x, p.y); " +
                                                      "return Math.abs(m.x - 1000) < 0.01 && Math.abs(m.y - 1200) < 0.01; })()"));
        Assertions.assertEquals(camera.worldToScreenX(1000), this.evaluateNumber("view.toWindow(1000, 1200).x"));
        Assertions.assertEquals(camera.worldToScreenY(1200), this.evaluateNumber("view.toWindow(1000, 1200).y"));
    }

    @Test
    void a_pointer_at_a_screen_position_is_read_at_the_mouse_addresses(@TempDir @NotNull Path directory) throws Exception {
        this.startGame(directory);

        this.checkMouse(123, 234);

        ClientCamera camera = this.scenario.getScrClient().games.requireSession().getCamera();

        camera.zoomAt(ZOOM_FACTOR, FRAME_CENTER_X, FRAME_CENTER_Y);

        this.checkMouse(100, 200);
    }

    @Test
    void the_memory_of_the_last_game_can_be_read_in_the_menus(@TempDir @NotNull Path directory) throws Exception {
        this.startGame(directory);

        this.scenario.getScrClient().games.requirePresenter().presentOutcome(ScrTriggerContext.OUTCOME_DEFEAT_SCREEN);
        this.scenario.getControl().resume();
        this.scenario.runFrames(() -> !this.scenario.getScrClient().games.isLoaded());

        Assertions.assertEquals(this.evaluate("control.getTick()"), this.evaluate("memory.read(" + FRAME_COUNTER_ADDRESS + ")"));
        Assertions.assertEquals("\"Error noGame\"", this.evaluateError("view.toMap(1, 1)"));
        Assertions.assertEquals("\"No game runs.\"", this.evaluateMessage("view.toMap(1, 1)"));
    }
}
