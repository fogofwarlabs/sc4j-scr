package org.fogofwarlabs.sc4j.scr;

import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionPrompt;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.identity.ModIdentity;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.settings.ChoiceSetting;
import org.fogofwarlabs.sc4j.manifest.settings.DirectorySetting;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.fogofwarlabs.sc4j.scr.core.LcgRandom;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.data.format.dat.ImagesDat;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameKind;
import org.fogofwarlabs.sc4j.scr.game.test.UnitColumnExtension;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Tests the SC:R mod's manifest and its installation check, booted by the engine's mod host as the runtime boots it: only the supported
 * StarCraft: Remastered build runs, and the installed data is the content of the run.
 */
final class ScrModTest {
    private static final @NotNull String BUILD_INFO_HEADER = "Branch!STRING:0|Active!DEC:1|Build Key!HEX:16|Version!STRING:0\n";
    private static final @NotNull String EXECUTABLE = "x86_64/StarCraft.exe";
    private static final @NotNull String MACOS_EXECUTABLE = "x86_64/StarCraft.app/Contents/MacOS/StarCraft";
    private static final byte @NotNull [] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G'};

    private static @NotNull ModHost openHost(@NotNull Path installation, @NotNull Path directory) throws IOException,
                                                                                                         ManifestException,
                                                                                                         SettingValuesException,
                                                                                                         ModException {
        return ScrModTestResources.openHost(directory.resolve("install"), installation.toString(), CompletableFuture::completedFuture);
    }

    private static @NotNull Path createInstallation(@NotNull Path installation, @NotNull String version) throws IOException {
        Files.createDirectories(installation.resolve(EXECUTABLE).getParent());
        Files.writeString(installation.resolve(EXECUTABLE), "");
        Files.writeString(installation.resolve(".build.info"), BUILD_INFO_HEADER + "kr|1|864772b9ff94f6d372aa4ee90ee2f8ab|" + version + "\n");

        return installation;
    }

    @Test
    void manifest_names_this_entry_and_declares_its_settings() throws IOException, ManifestException {
        ModManifest manifest = ScrModTestResources.readManifest();
        DirectorySetting folder = (DirectorySetting) manifest.getSettings().findDefinition(ScrMod.GAME_FOLDER_SETTING);
        ChoiceSetting locale = (ChoiceSetting) manifest.getSettings().findDefinition(ScrMod.LOCALE_SETTING);
        ChoiceSetting memoryLayout = (ChoiceSetting) manifest.getSettings().findDefinition(ScrMod.MEMORY_LAYOUT_SETTING);

        Assertions.assertEquals("scr", manifest.getId());
        Assertions.assertEquals(ScrMod.class.getName(), manifest.getEntry());
        Assertions.assertTrue(manifest.checkEngine(EngineVersion.CURRENT).isValid());
        Assertions.assertNotNull(folder);
        Assertions.assertEquals("starcraft-remastered", folder.findSharedName());
        Assertions.assertEquals(List.of("StarCraft"), folder.getUninstallEntries());
        Assertions.assertEquals(List.of("StarCraft"), folder.getProgramFolders());
        Assertions.assertTrue(folder.isRequired());
        Assertions.assertEquals(List.of(".build.info"), folder.getContainedPaths());
        Assertions.assertEquals(List.of(EXECUTABLE, MACOS_EXECUTABLE), folder.getAnyContainedPaths());
        Assertions.assertNotNull(folder.findMessage());
        Assertions.assertNotNull(locale);
        Assertions.assertTrue(locale.isLocaleDefault());
        Assertions.assertEquals("enUS", locale.findDefaultValue());
        Assertions.assertTrue(locale.getOptions().containsAll(List.of("enUS", "koKR", "deDE", "zhTW")), () -> locale.getOptions().toString());
        Assertions.assertEquals("koKR", locale.findOption(Locale.KOREA));
        Assertions.assertEquals("koKR", locale.withLocale(Locale.KOREA).findDefaultValue());
        Assertions.assertEquals("enUS", locale.withLocale(Locale.of("fi", "FI")).findDefaultValue());
        Assertions.assertNotNull(memoryLayout);
        Assertions.assertEquals("x64", memoryLayout.findDefaultValue());
        Assertions.assertEquals(Set.of("x86", "x64"), Set.copyOf(memoryLayout.getOptions()));

        for (String image : manifest.getImages().getEntries()) {
            try (InputStream input = ScrModTest.class.getClassLoader().getResourceAsStream(image)) {
                Assertions.assertNotNull(input, image);
                Assertions.assertArrayEquals(PNG_SIGNATURE, input.readNBytes(PNG_SIGNATURE.length), image);
            }
        }
    }

    @Test
    void load_should_refuse_unsupported_and_unreadable_installations(@TempDir @NotNull Path directory) throws Exception {
        Path older = createInstallation(directory.resolve("older"), "1.23.9.10756");
        Path unreadable = createInstallation(directory.resolve("unreadable"), "1.23.10.13515");
        Path empty = createInstallation(directory.resolve("empty"), ScrMod.SUPPORTED_BUILD);

        Files.writeString(unreadable.resolve(".build.info"), "Branch!STRING:0\n");

        ModException olderFailure = Assertions.assertThrows(ModException.class, () -> openHost(older, directory).close());
        ModException unreadableFailure = Assertions.assertThrows(ModException.class, () -> openHost(unreadable, directory).close());
        ModException emptyFailure = Assertions.assertThrows(ModException.class, () -> openHost(empty, directory).close());

        Assertions.assertTrue(olderFailure.getMessage().contains("1.23.9.10756 in " + older + " is not supported"), olderFailure.getMessage());
        Assertions.assertTrue(unreadableFailure.getMessage().contains("has no readable .build.info"), unreadableFailure.getMessage());
        Assertions.assertTrue(emptyFailure.getMessage().contains("installation " + empty + " cannot be read"), emptyFailure.getMessage());
    }

    @Test
    void load_should_ask_for_the_installation_folder_and_refuse_the_run_without_it(@TempDir @NotNull Path directory) throws Exception {
        Path installation = createInstallation(directory.resolve("game"), ScrMod.SUPPORTED_BUILD);
        List<Permission> asked = new ArrayList<>();
        PermissionPrompt refusing = permissions -> {
            asked.addAll(permissions);

            return CompletableFuture.completedFuture(List.of());
        };

        ModException failure = Assertions.assertThrows(ModException.class,
                                                       () -> ScrModTestResources.openHost(directory.resolve("install"), installation.toString(),
                                                                                          refusing).close());

        Assertions.assertEquals(List.of(Permission.ofReadFolder(installation.toString())), asked);
        Assertions.assertTrue(failure.getMessage().contains("SC4J is not allowed to read the StarCraft: Remastered folder " + installation + "."),
                              failure.getMessage());
    }

    @Test
    void load_should_refuse_a_setting_that_is_no_folder_path(@TempDir @NotNull Path directory) {
        ModException failure = Assertions.assertThrows(ModException.class,
                                                       () -> ScrModTestResources.openHost(directory.resolve("install"), "../game",
                                                                                          CompletableFuture::completedFuture).close());

        Assertions.assertTrue(failure.getMessage().contains("The StarCraft: Remastered folder ../game is not a folder path."), failure.getMessage());
    }

    @Test
    @RequiresInstallation
    void load_should_register_the_build_identity_the_installed_content_the_client_and_resources(@TempDir @NotNull Path directory) throws Exception {
        byte[] buildData = ScrMod.SUPPORTED_BUILD.getBytes(StandardCharsets.UTF_8);

        try (ModHost host = openHost(ExternalInput.INSTALLATION.getPath(), directory)) {
            ModRun run = host.getRun();
            ModIdentity expected = ModIdentity.create(EngineVersion.CURRENT, ScrModTestResources.readManifest(), new byte[0], List.of(buildData));
            ContentDefinition content = run.getGameDefinition().getContentDefinition();

            Assertions.assertNotNull(host.findClient(), "the client");
            Assertions.assertArrayEquals(expected.getDataDigest(), run.getIdentity().getDataDigest(), "the build is the identity data");
            Assertions.assertEquals(ImagesDat.IMAGE_COUNT, content.getTypes(VisualType.KIND).getCount(), "the installed images are the content");
            Assertions.assertEquals(List.of(UnitColumnExtension.KEY), run.getGameDefinition().getColumns(Unit.KIND), "the simulation extension");
            Assertions.assertInstanceOf(ScrResourceProvider.class, run.findResourceProvider());
            Assertions.assertInstanceOf(LcgRandom.class, run.getGameDefinition().getRandomFactory().create(1L));
            Assertions.assertEquals(1, run.getReplays().getFormats().size());
            Assertions.assertEquals(SaveGameKind.values().length, run.getSaves().getFormats().size());
        }
    }
}
