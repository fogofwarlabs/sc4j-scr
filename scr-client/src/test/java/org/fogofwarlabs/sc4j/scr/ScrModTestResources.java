package org.fogofwarlabs.sc4j.scr;

import org.fogofwarlabs.sc4j.base.permission.PermissionPrompt;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.host.InstanceModSource;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHostOptions;
import org.fogofwarlabs.sc4j.engine.mod.test.TestModHost;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.ModManifestReader;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Map;

/**
 * Reads the SC:R mod's manifest ({@link ModManifestReader#FILE_NAME}) from the class path of the {@code scr-client} tests and boots the mod
 * with it.
 */
public final class ScrModTestResources {
    /**
     * Reads the mod's manifest from the class path.
     *
     * @return the manifest
     * @throws IOException       if the manifest cannot be read
     * @throws ManifestException if the manifest is malformed
     */
    public static @NotNull ModManifest readManifest() throws IOException, ManifestException {
        try (InputStream input = ScrModTestResources.class.getClassLoader().getResourceAsStream(ModManifestReader.FILE_NAME)) {
            Assertions.assertNotNull(input);

            return ModManifestReader.parse(input.readAllBytes());
        }
    }

    /**
     * Creates the options of a test run ({@link TestModHost#createOptions}) that asks a prompt for its permissions.
     *
     * @param install  the folder of the test install
     * @param manifest the manifest of the mod
     * @param prompt   answers the questions of the run
     * @return the created {@link ModHostOptions.Builder} instance, open for more options
     */
    public static @NotNull ModHostOptions.Builder createOptions(@NotNull Path install, @NotNull ModManifest manifest,
                                                                @NotNull PermissionPrompt prompt) {
        InstallLayout layout = InstallLayout.of(install.toAbsolutePath().normalize());
        PermissionStore permissions = new PermissionStore(layout.getModLayout(manifest.getId()).getStorageDirectory(), layout.createProtectedPlaces(),
                                                          prompt, Runnable::run);

        return TestModHost.createOptions(install).setPermissions(permissions);
    }

    /**
     * Boots the SC:R mod with the engine's mod host, headless and in a test install.
     *
     * @param install    the folder of the test install
     * @param gameFolder the StarCraft: Remastered folder of the mod's setting
     * @param prompt     answers the questions of the run
     * @return the opened {@link ModHost} instance, closed by the caller
     * @throws IOException            if the manifest cannot be read or the storage folder cannot be created
     * @throws ManifestException      if the manifest is malformed
     * @throws SettingValuesException if the folder does not pass the settings
     * @throws ModException           if the mod refuses the run
     */
    public static @NotNull ModHost openHost(@NotNull Path install, @NotNull String gameFolder,
                                            @NotNull PermissionPrompt prompt) throws IOException, ManifestException, SettingValuesException, ModException {
        ModManifest manifest = readManifest();
        SettingValues settings = SettingValues.resolve(manifest.getRunSettings(), Map.of(ScrMod.GAME_FOLDER_SETTING, gameFolder));
        ModHostOptions options = createOptions(install, manifest, prompt).setSettings(settings).build();

        return ModHost.open(InstanceModSource.of(manifest, new ScrMod()), options);
    }

    /**
     * Creates a {@link ScrModTestResources} instance.
     */
    private ScrModTestResources() {
    }
}
