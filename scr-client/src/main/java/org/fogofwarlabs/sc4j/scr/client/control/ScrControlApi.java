package org.fogofwarlabs.sc4j.scr.client.control;

import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptFunction;
import org.fogofwarlabs.sc4j.engine.script.ScriptRefusalException;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsoleApi;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsoleDefinition;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.fogofwarlabs.sc4j.scr.client.ClientSession;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryReader;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryRefusal;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryRefusalException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;

/**
 * Defines the namespaces {@code memory} and {@code view} of a controlled run, declared in {@code scr-control.d.ts}. {@code memory} reads the
 * running or the last game ({@link ControlledGames#findSession()}) and writes the running game until it ends
 * ({@link ControlledGames#findUnendedSession()}); {@code view} belongs to the running game ({@link ControlledGames#findRunningSession()}). The
 * functions {@code memory.write} and {@code memory.writeBytes} change the state of the game and {@code view.centerOn} the position of the camera;
 * every other function only reads. The prelude {@code scr-control.js} converts the byte arrays of {@code memory}.
 */
final class ScrControlApi implements ScriptConsoleApi {
    private static final @NotNull String PRELUDE_NAME = "scr-control.js";

    /**
     * The exclusive end of the unsigned 32-bit classic addresses.
     */
    private static final long ADDRESS_END = 1L << Integer.SIZE;

    /**
     * The maximum number of bytes that one call reads or writes.
     */
    private static final int MAXIMUM_LENGTH = 1_048_576;
    private static final int MAXIMUM_PATTERN_LENGTH = 4_096;
    private static final int MAXIMUM_BYTE = 0xFF;
    private static final long MAXIMUM_DWORD = ADDRESS_END - 1;

    /**
     * The property of a refusal that has its code. The property of its address has the name of the end detail
     * ({@link ScrSimulationEndUtils#ADDRESS_DETAIL}).
     */
    private static final @NotNull String CODE_PROPERTY = "code";

    /**
     * The code of a refusal without a game. The codes of an address are the end reasons {@link ScrSimulationEndUtils#EUD_FAILURE_REASON} and
     * {@link ScrSimulationEndUtils#UNSUPPORTED_REASON}, and for a write also {@link #READ_ONLY_CODE} and {@link #GAME_NOT_WRITABLE_CODE}.
     */
    private static final @NotNull String NO_GAME_CODE = "noGame";
    private static final @NotNull String READ_ONLY_CODE = "readOnly";
    private static final @NotNull String GAME_NOT_WRITABLE_CODE = "gameNotWritable";

    /**
     * A function over the memory of the running or the last game.
     */
    @FunctionalInterface
    private interface MemoryFunction {
        /**
         * Runs the function for a call of a script.
         *
         * @param call   the call
         * @param memory the memory
         * @return the result
         * @throws ScriptException if an argument is not valid
         */
        @NotNull Object read(@NotNull ScriptCall call, @NotNull ClassicMemoryReader memory) throws ScriptException;
    }

    /**
     * A function that writes the memory of the running game.
     */
    @FunctionalInterface
    private interface WriteFunction {
        /**
         * Runs the function for a call of a script.
         *
         * @param call    the call
         * @param session the session of the running game
         * @throws ScriptException               if an argument is not valid
         * @throws ClassicMemoryRefusalException if the game refuses the write
         */
        void write(@NotNull ScriptCall call, @NotNull ClientSession session) throws ScriptException;
    }

    /**
     * A function over the view of the running game.
     */
    @FunctionalInterface
    private interface ViewFunction {
        /**
         * Runs the function for the two coordinates of a call of a script.
         *
         * @param x      the first argument
         * @param y      the second argument
         * @param camera the camera of the running game
         * @return the result, {@code null} for {@code undefined}
         */
        @Nullable Object apply(float x, float y, @NotNull ClientCamera camera);
    }

    private static long readInteger(@NotNull ScriptCall call, int index, @NotNull String name, long minimum, long maximum) throws ScriptException {
        double value = call.getDouble(index);

        if (value != Math.rint(value) || value < minimum || value > maximum) {
            throw ScriptException.newRangeError("'{0}' must be an integer from {1} to {2}.", name, minimum, maximum);
        }

        return (long) value;
    }

    private static byte @NotNull [] readPattern(@NotNull ScriptCall call, int index) throws ScriptException {
        if (!(call.findPlainValue(index) instanceof List<?> values)) {
            throw ScriptException.newTypeError("'pattern' must be an array of bytes.");
        }

        if (values.isEmpty() || values.size() > MAXIMUM_PATTERN_LENGTH) {
            throw ScriptException.newRangeError("'pattern' must have 1 to {0} bytes.", MAXIMUM_PATTERN_LENGTH);
        }

        byte[] pattern = new byte[values.size()];

        for (int position = 0; position < pattern.length; position++) {
            if (!(values.get(position) instanceof Integer value) || value < 0 || value > MAXIMUM_BYTE) {
                throw ScriptException.newRangeError("'pattern' must hold integers from 0 to {0}.", MAXIMUM_BYTE);
            }

            pattern[position] = value.byteValue();
        }

        return pattern;
    }

    private static @NotNull ScriptRefusalException newNoGameException(@NotNull String message) {
        return ScriptRefusalException.newError(message).setProperty(CODE_PROPERTY, NO_GAME_CODE);
    }

    /**
     * Creates the exception for an address that the memory view cannot read.
     */
    private static @NotNull ScriptRefusalException newRefusalException(@NotNull ClassicMemoryReader memory, long address) {
        ClassicMemoryRefusal refusal = Objects.requireNonNull(memory.findRefusal((int) address));

        return newRefusalException(refusal, address, refusal.createMessage((int) address));
    }

    private static @NotNull ScriptRefusalException newRefusalException(@NotNull ClassicMemoryRefusal refusal, long address, @NotNull String message) {
        String code = switch (refusal) {
            case EUD_FAILURE -> ScrSimulationEndUtils.EUD_FAILURE_REASON;
            case UNSUPPORTED -> ScrSimulationEndUtils.UNSUPPORTED_REASON;
            case READ_ONLY -> READ_ONLY_CODE;
            case GAME_NOT_WRITABLE -> GAME_NOT_WRITABLE_CODE;
        };

        return ScriptRefusalException.newError("{0}", message)
                                     .setProperty(CODE_PROPERTY, code)
                                     .setProperty(ScrSimulationEndUtils.ADDRESS_DETAIL, address);
    }

    /**
     * Creates the exception for a game whose memory SC4J cannot provide.
     */
    private static @NotNull ScriptRefusalException newUnsupportedException(@NotNull UnsupportedOperationException exception) {
        return ScriptRefusalException.newError("{0}", exception.getMessage())
                                     .setProperty(CODE_PROPERTY, ScrSimulationEndUtils.UNSUPPORTED_REASON);
    }

    private static @NotNull Map<@NotNull String, @NotNull Object> createPoint(float x, float y) {
        Map<String, Object> point = new LinkedHashMap<>();

        point.put("x", x);
        point.put("y", y);

        return point;
    }

    /**
     * Reads the unsigned DWORD at an address, or refuses the call if one of its bytes is unreadable.
     */
    private static @NotNull Object readMemory(@NotNull ScriptCall call, @NotNull ClassicMemoryReader memory) throws ScriptException {
        long address = readInteger(call, 0, ScrSimulationEndUtils.ADDRESS_DETAIL, 0, ADDRESS_END - Integer.BYTES);
        byte[] bytes = new byte[Integer.BYTES];
        int count = memory.read((int) address, bytes, 0, bytes.length);

        if (count < bytes.length) {
            throw newRefusalException(memory, address + count);
        }

        return Integer.toUnsignedLong(ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt());
    }

    /**
     * Reads the bytes at an address as Base64, or refuses the call if one of them is unreadable.
     */
    private static @NotNull Object readMemoryBytes(@NotNull ScriptCall call, @NotNull ClassicMemoryReader memory) throws ScriptException {
        long address = readInteger(call, 0, ScrSimulationEndUtils.ADDRESS_DETAIL, 0, ADDRESS_END - 1);
        int length = (int) readInteger(call, 1, "length", 0, Math.min(MAXIMUM_LENGTH, ADDRESS_END - address));
        byte[] bytes = new byte[length];
        int count = memory.read((int) address, bytes, 0, length);

        if (count < length) {
            throw newRefusalException(memory, address + count);
        }

        return Base64.getEncoder().encodeToString(bytes);
    }

    /**
     * Finds the address of the first match of a pattern in a range, {@code -1} if there is none.
     */
    private static @NotNull Object findMemory(@NotNull ScriptCall call, @NotNull ClassicMemoryReader memory) throws ScriptException {
        byte[] pattern = readPattern(call, 0);
        long from = readInteger(call, 1, "from", 0, ADDRESS_END);
        long to = readInteger(call, 2, "to", 0, ADDRESS_END);

        return memory.find(pattern, from, to);
    }


    private final @NotNull ControlledGames games;
    private final @NotNull SimulationControl simulation;

    /**
     * Creates a {@link ScrControlApi} instance.
     *
     * @param games      the games of the client, which hold the sessions that the functions use
     * @param simulation the control of the ticks of the shown game
     */
    ScrControlApi(@NotNull ControlledGames games, @NotNull SimulationControl simulation) {
        this.games      = games;
        this.simulation = simulation;
    }


    /**
     * Adds the namespaces, functions and preludes of the API to the definition of a console.
     *
     * @param definition the definition of the console
     */
    @Override
    public void define(@NotNull ScriptConsoleDefinition definition) {
        definition.createNamespace("memory")
                  .defineFunction("read", 1, this.createMemoryFunction(ScrControlApi::readMemory))
                  .defineFunction("readBytes", 2, this.createMemoryFunction(ScrControlApi::readMemoryBytes))
                  .defineFunction("find", 3, this.createMemoryFunction(ScrControlApi::findMemory))
                  .defineFunction("write", 2, this.createWriteFunction(this::writeMemory))
                  .defineFunction("writeBytes", 2, this.createWriteFunction(this::writeMemoryBytes));

        definition.createNamespace("view")
                  .defineFunction("centerOn", 2, this.createViewFunction((x, y, camera) -> {
                      camera.centerGameScreenOn(x, y);

                      return null;
                  }))
                  .defineFunction("toWindow", 2,
                                  this.createViewFunction((x, y, camera) -> createPoint(camera.worldToScreenX(x), camera.worldToScreenY(y))))
                  .defineFunction("toMap", 2,
                                  this.createViewFunction((x, y, camera) -> createPoint(camera.screenToWorldX(x), camera.screenToWorldY(y))))
                  .defineFunction("screenToWindow", 2,
                                  this.createViewFunction((x, y, camera) -> createPoint(camera.gameScreenToScreenX(x), camera.gameScreenToScreenY(y))));

        definition.addPrelude(PRELUDE_NAME, ScrControlApi.class, PRELUDE_NAME);
    }

    private @NotNull ScriptFunction createMemoryFunction(@NotNull MemoryFunction function) {
        return call -> {
            ClientSession session = this.games.findSession();

            if (session == null) {
                throw newNoGameException("No game is loaded.");
            }

            try {
                return function.read(call, session.getView().getMemoryView());
            } catch (UnsupportedOperationException exception) {
                throw newUnsupportedException(exception);
            }
        };
    }

    private @NotNull ScriptFunction createWriteFunction(@NotNull WriteFunction function) {
        return call -> {
            ClientSession session = this.games.findUnendedSession();

            if (session == null) {
                throw newNoGameException("No game runs, or the running game has ended.");
            }

            try {
                function.write(call, session);
            } catch (ClassicMemoryRefusalException exception) {
                throw newRefusalException(exception.getRefusal(), Integer.toUnsignedLong(exception.getAddress()),
                                          String.valueOf(exception.getMessage()));
            } catch (UnsupportedOperationException exception) {
                throw newUnsupportedException(exception);
            }

            return null;
        };
    }

    /**
     * Writes a signed or unsigned DWORD at an address.
     */
    private void writeMemory(@NotNull ScriptCall call, @NotNull ClientSession session) throws ScriptException {
        long address = readInteger(call, 0, ScrSimulationEndUtils.ADDRESS_DETAIL, 0, ADDRESS_END - Integer.BYTES);
        int value = (int) readInteger(call, 1, "value", Integer.MIN_VALUE, MAXIMUM_DWORD);

        this.writeMemory(session, (int) address, ByteBuffer.allocate(Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array());
    }

    /**
     * Writes bytes into the memory of a session. A write into a network game is refused unless the game is held and no advance runs.
     */
    private void writeMemory(@NotNull ClientSession session, int address, byte @NotNull [] bytes) {
        if (session.isNetworkGame() && this.simulation.getState() != SimulationControl.State.HELD) {
            throw new ClassicMemoryRefusalException(ClassicMemoryRefusal.GAME_NOT_WRITABLE, address,
                                                    "A network game can be written only while it is held and no advance runs.");
        }

        session.writeMemory(address, bytes);
    }

    /**
     * Writes bytes, which the call has as Base64, at an address.
     */
    private void writeMemoryBytes(@NotNull ScriptCall call, @NotNull ClientSession session) throws ScriptException {
        long address = readInteger(call, 0, ScrSimulationEndUtils.ADDRESS_DETAIL, 0, ADDRESS_END - 1);
        byte[] bytes = Base64.getDecoder().decode(call.getString(1));
        long maximum = Math.min(MAXIMUM_LENGTH, ADDRESS_END - address);

        if (bytes.length == 0 || bytes.length > maximum) {
            throw ScriptException.newRangeError("'bytes' must have 1 to {0} bytes.", maximum);
        }

        this.writeMemory(session, (int) address, bytes);
    }

    private @NotNull ScriptFunction createViewFunction(@NotNull ViewFunction function) {
        return call -> {
            float x = (float) call.getDouble(0);
            float y = (float) call.getDouble(1);
            ClientSession session = this.games.findRunningSession();

            if (!Float.isFinite(x) || !Float.isFinite(y)) {
                throw ScriptException.newRangeError("A position must be finite.");
            }

            if (session == null) {
                throw newNoGameException("No game runs.");
            }

            return function.apply(x, y, session.getCamera());
        };
    }
}
