package org.fogofwarlabs.sc4j.scr.gradle.patch;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/**
 * Makes the clone of the SC:R mod that a patch mod builds: the main sources and resources ({@code src/main}) of the modules of the SC:R mod in
 * their module folders ({@code scr-client/src/main/...}), with the files of the patch mod's {@link CloneOverlay} over them.
 */
public final class ScrModClone {
    private static final @NotNull String MAIN_SOURCES = "src/main";

    private final @NotNull Path modFolder;
    private final @NotNull List<@NotNull String> modules;

    private final @NotNull CloneOverlay overlay;

    /**
     * Creates a {@link ScrModClone} instance.
     *
     * @param modFolder the SC:R mod folder, which holds the module folders
     * @param modules   the names of the module folders to copy, such as {@code scr-data}
     * @param overlay   the overlay of the patch mod
     */
    public ScrModClone(@NotNull Path modFolder, @NotNull List<@NotNull String> modules, @NotNull CloneOverlay overlay) {
        this.modFolder = modFolder;
        this.modules   = List.copyOf(modules);

        this.overlay = overlay;
    }

    /**
     * Writes the clone after checking the overlay against its lock ({@link CloneOverlay#check}).
     *
     * @param output the output folder, absent or empty
     * @throws IOException if the check fails, a module has no main sources, or a file cannot be read or written
     */
    public void write(@NotNull Path output) throws IOException {
        this.overlay.check(this.modFolder);

        for (String module : this.modules) {
            this.copyModule(module, output);
        }

        this.overlay.apply(output);
    }

    private void copyModule(@NotNull String module, @NotNull Path output) throws IOException {
        Path source = this.modFolder.resolve(module).resolve(MAIN_SOURCES);
        Path destination = output.resolve(module).resolve(MAIN_SOURCES);

        if (!Files.isDirectory(source)) {
            throw new IOException("The SC:R mod module " + module + " has no main sources: " + source);
        }

        try (Stream<Path> files = Files.walk(source)) {
            for (Path file : files.sorted().toList()) {
                Path target = destination.resolve(source.relativize(file).toString());

                if (Files.isDirectory(file)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(file, target);
                }
            }
        }
    }
}
