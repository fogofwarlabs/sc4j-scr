package org.fogofwarlabs.sc4j.scr.net.test;

import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.fogofwarlabs.sc4j.base.permission.Permissions;
import org.fogofwarlabs.sc4j.base.prompt.FileChoice;
import org.fogofwarlabs.sc4j.base.prompt.FileChoiceKind;
import org.fogofwarlabs.sc4j.base.prompt.UserPrompt;
import org.fogofwarlabs.sc4j.engine.mod.ModFiles;
import org.fogofwarlabs.sc4j.net.access.NetworkAccess;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Holds what a mod run may use in a test: its files, its permissions and its network. The test answers the questions for the user, all of them at
 * once ({@link #createAllowing}) or one after another ({@link #createAsking}). Files in the storage folder need no answer.
 */
public final class TestModAccess {
    /**
     * Answers the questions of the run as the test says; it opens no window.
     */
    private static final class TestPrompt implements UserPrompt {
        private final boolean allowing;

        private final @NotNull List<@NotNull Permission> questions;
        private @Nullable CompletableFuture<@NotNull List<@NotNull Permission>> open;
        private @NotNull List<@NotNull Permission> asked;

        private TestPrompt(boolean allowing) {
            this.allowing = allowing;

            this.questions = new ArrayList<>();
            this.open      = null;
            this.asked     = List.of();
        }

        /**
         * Asks for permissions in one window. Questions may overlap; the prompt shows them one after another. A failed future allows nothing.
         * <p>
         * Keeps the question; it is allowed at once, or open until the test answers it.
         *
         * @param permissions the permissions, at least one
         * @return the future of the permissions the user allowed; the user refused the others
         */
        @Override
        public synchronized @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> ask(@NotNull List<@NotNull Permission> permissions) {
            this.questions.addAll(permissions);

            if (this.allowing) {
                return CompletableFuture.completedFuture(permissions);
            }

            CompletableFuture<List<Permission>> answer = new CompletableFuture<>();

            this.open  = answer;
            this.asked = permissions;

            return answer;
        }

        /**
         * Opens the file window of the system. What the user picks is the permission to use it for the run.
         * <p>
         * Picks nothing.
         *
         * @param kind   what is picked
         * @param choice what the window offers
         * @return the future of the permissions of the picked places, empty if the user cancelled
         */
        @Override
        public @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> choose(@NotNull FileChoiceKind kind, @NotNull FileChoice choice) {
            return CompletableFuture.completedFuture(List.of());
        }

        /**
         * Shows a web address and opens it in the user's browser once the user confirms. Every call asks.
         * <p>
         * Opens nothing.
         *
         * @param address the {@code http} or {@code https} address
         * @return the future of whether the address was opened
         */
        @Override
        public @NotNull CompletableFuture<@NotNull Boolean> openWebsite(@NotNull String address) {
            return CompletableFuture.completedFuture(false);
        }

        private synchronized @NotNull List<@NotNull Permission> getQuestions() {
            return List.copyOf(this.questions);
        }

        private void answer(boolean allowed) {
            CompletableFuture<List<Permission>> answer;
            List<Permission> permissions;

            synchronized (this) {
                answer      = this.open;
                permissions = this.asked;
                this.open   = null;
            }

            if (answer == null) {
                throw new IllegalStateException("The run asks nothing.");
            }

            answer.complete(allowed ? permissions : List.of());
        }
    }

    /**
     * Creates a {@link TestModAccess} instance whose user allows every question at once.
     *
     * @param storage the storage folder of the mod
     * @return the created {@link TestModAccess} instance
     */
    public static @NotNull TestModAccess createAllowing(@NotNull Path storage) {
        return new TestModAccess(storage, new TestPrompt(true));
    }

    /**
     * Creates a {@link TestModAccess} instance whose questions stay open until the test answers them ({@link #answer}).
     *
     * @param storage the storage folder of the mod
     * @return the created {@link TestModAccess} instance
     */
    public static @NotNull TestModAccess createAsking(@NotNull Path storage) {
        return new TestModAccess(storage, new TestPrompt(false));
    }


    private final @NotNull TestPrompt prompt;

    private final @NotNull PermissionStore store;
    private final @NotNull ModFiles files;
    private final @NotNull NetworkAccess network;

    private TestModAccess(@NotNull Path storage, @NotNull TestPrompt prompt) {
        this.prompt = prompt;

        this.store   = new PermissionStore(storage, prompt, Runnable::run);
        this.files   = new ModFiles(this.store, prompt, Runnable::run);
        this.network = new NetworkAccess(this.store);
    }

    /**
     * @return the files of the run
     */
    public @NotNull ModFiles getFiles() {
        return this.files;
    }

    /**
     * @return the permissions of the run
     */
    public @NotNull Permissions getPermissions() {
        return this.store.getPermissions();
    }

    /**
     * @return the network of the run
     */
    public @NotNull NetworkAccess getNetwork() {
        return this.network;
    }

    /**
     * @return the permissions that the run asked for, in the order it asked
     */
    public @NotNull List<@NotNull Permission> getQuestions() {
        return this.prompt.getQuestions();
    }


    /**
     * Answers the open question of the run.
     *
     * @param allowed {@code true} to allow it, {@code false} to refuse it
     * @throws IllegalStateException if no question is open
     */
    public void answer(boolean allowed) {
        this.prompt.answer(allowed);
    }
}
