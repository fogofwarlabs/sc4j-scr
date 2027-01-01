package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.version.Sc4jVersion;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingService;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.manifest.version.ReleaseState;
import org.fogofwarlabs.sc4j.manifest.version.ReleaseStatus;
import org.fogofwarlabs.sc4j.scr.client.audio.ClientAudio;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.loading.ClientDataLoadTask;
import org.fogofwarlabs.sc4j.scr.client.loading.TextTablesLoadTask;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.InputMethod;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrDialog;
import org.fogofwarlabs.sc4j.scr.data.format.casc.GameLocaleUtils;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceRenderer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Opens the resources of the client ({@link ClientContext}) at their first use and closes them with the client.
 */
final class ClientContextSource implements AutoCloseable {
    private final @NotNull SceneClient client;
    private final @NotNull ClientOptions options;
    private final @NotNull ClientGames games;
    private final @NotNull LoadingService loading;

    /**
     * The mod's opened installation, which the mod closes, or {@code null} to open one from the game directory.
     */
    private final @Nullable ScrInstallation installation;
    private final @NotNull BeaconLinkAccess beaconLink;
    private final @NotNull ScrTextPresenter textPresenter;

    private final @NotNull InputMethod inputMethod;
    /**
     * The input procedure of the dialogs ({@link #setDialogInput}).
     */
    private ScrDialog.@Nullable InputProcedure dialogInput;

    /**
     * The installation opened from the game directory with the resources, or {@code null} for none.
     */
    private @Nullable ScrInstallation openedInstallation;
    private @Nullable ClientContext context;

    /**
     * Creates a {@link ClientContextSource} instance.
     *
     * @param client        the engine client
     * @param options       the options of the run
     * @param games         the loaded game, whose locale the resources follow
     * @param loading       the loading service that loads the data of the opened resources
     * @param installation  the mod's opened installation, or {@code null} to open one from the game directory
     * @param beaconLink    the access to the run's Beacon.Link
     * @param textPresenter how the client shows map texts and the texts of other players
     * @param inputMethod   the input method of the edit controls
     */
    ClientContextSource(@NotNull SceneClient client, @NotNull ClientOptions options, @NotNull ClientGames games, @NotNull LoadingService loading,
                        @Nullable ScrInstallation installation, @NotNull BeaconLinkAccess beaconLink, @NotNull ScrTextPresenter textPresenter,
                        @NotNull InputMethod inputMethod) {
        this.client  = client;
        this.options = options;
        this.games   = games;
        this.loading = loading;

        this.installation  = installation;
        this.beaconLink    = beaconLink;
        this.textPresenter = textPresenter;

        this.inputMethod = inputMethod;
        this.dialogInput = null;

        this.openedInstallation = null;
        this.context            = null;
    }

    /**
     * Returns the interface text locale: the session locale resolved once from {@code --locale} (validated against the installed locales, else
     * the installed {@code .build.info} text locale, else {@code enUS}; see {@link GameLocaleUtils}). It also drives the session's speech.
     *
     * @return the interface text locale
     */
    @NotNull String getTextLocale() {
        ClientSession session = this.games.findSession();

        if (session != null) {
            return session.getLocale();
        }

        return this.options.getLocale() != null ? this.options.getLocale() : GameLocaleUtils.readInstalledLocale(this.options.getGameDirectory());
    }

    /**
     * @return the client resources, or {@code null} before their first use
     */
    @Nullable ClientContext find() {
        return this.context;
    }

    /**
     * Sets the input procedure of the dialogs, which the resources get when they open ({@link ClientContext#setDialogInput}).
     *
     * @param dialogInput the input procedure
     */
    void setDialogInput(ScrDialog.@NotNull InputProcedure dialogInput) {
        this.dialogInput = dialogInput;
    }

    /**
     * Returns the client resources. The first call opens them, binds the volume of the sound effects and enqueues the loads of the text tables and
     * the client data.
     *
     * @return the client resources
     * @throws IOException if the data directory holds no data pack, or the storage, the interface renderer or the fonts cannot be loaded
     */
    @NotNull ClientContext require() throws IOException {
        ClientContext current = this.context;

        if (current != null) {
            return current;
        }

        ModContext run = this.client.getRun().getContext();
        HostWindow window = this.client.getDisplay().getWindow();
        ScrInstallation opened = this.installation != null
                                 ? this.installation
                                 : ScrInstallation.open(this.options.requireGameDirectory(), this.client.getWork().getCompute());
        ClientAudio audio = new ClientAudio(this.client.getAudio(), this.client.getPlatform().getSoundCodecs(),
                                            this.options.getOptionStore().getOptions());

        // The run's release check; a run without one (a tool run) knows no latest release.
        ReleaseStatus found = this.client.getRun().getServices().findReleaseStatus();
        ReleaseStatus release = found != null ? found : ReleaseStatus.of(Sc4jVersion.CURRENT, ReleaseState.UNKNOWN, null);

        try {
            current = ClientContext.open(this.client.getPlatform(), this.client.getWork(), window.getGraphicsDevice(),
                                         this.options.getInstallLayout(), run.getPermissions(), run.getNetwork(),
                                         opened, this.getTextLocale(),
                                         this.client.getLayers(), this.client::findSurface,
                                         this.inputMethod,
                                         audio,
                                         this.beaconLink, this.textPresenter,
                                         release);
        } catch (IOException | RuntimeException exception) {
            if (opened != this.installation) {
                opened.close();
            }

            throw exception;
        }

        this.context = current;

        if (opened != this.installation) {
            this.openedInstallation = opened;
        }

        // The sound effects bus takes its volume's gain now, before any sound plays, and follows it until the engine client closes.
        this.client.bindVolume(audio.getEffectsBus(), audio.getEffectsVolume());

        current.setWindow(window);
        current.setDialogInput(this.dialogInput);

        // The localized text tables are client data, loaded once at the start (and again for another locale).
        this.loading.enqueue(new TextTablesLoadTask(current, this.getTextLocale()));
        this.loading.enqueue(new ClientDataLoadTask(current));

        return current;
    }

    /**
     * @return the interface renderer of the client resources, or {@code null} before their first use
     */
    @Nullable InterfaceRenderer findInterfaceRenderer() {
        return this.context == null ? null : this.context.getInterfaceRenderer();
    }

    /**
     * @return the interface renderer of the client resources
     * @throws IllegalStateException if the resources are not open
     */
    @NotNull InterfaceRenderer requireInterfaceRenderer() {
        InterfaceRenderer current = this.findInterfaceRenderer();

        if (current == null) {
            throw Exceptions.newIllegalStateException("The client resources are not open.");
        }

        return current;
    }

    /**
     * Closes the resources and then the installation opened with them. The second closes also when the first fails.
     */
    @Override
    public void close() {
        ClientContext current = this.context;
        ScrInstallation opened = this.openedInstallation;

        IgnoreException.execute(
                () -> {
                    if (current != null) {
                        current.close();
                    }
                },
                () -> {
                    if (opened != null) {
                        opened.close();
                    }
                }
        );
    }
}
