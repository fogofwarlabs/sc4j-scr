package org.fogofwarlabs.sc4j.scr.data.extension;

import org.jetbrains.annotations.NotNull;

import java.util.*;

/**
 * Loads the extensions that the jar of the running mod names for the extension points of the SC:R mod, such as {@link ScrDataExtension}.
 */
public final class ScrExtensionUtils {
    /**
     * The created extension of each class.
     */
    private static final @NotNull Map<@NotNull Class<?>, @NotNull Object> INSTANCES = new HashMap<>();

    /**
     * Loads the implementations of an extension point that the resource {@code META-INF/services/<name of the extension point>} names, with the
     * class loader of the extension point, so a mod jar in its own class loader finds its own implementations. A class named for several extension
     * points has one instance, which all of them share.
     *
     * @param extensionPoint the interface of the extension point
     * @param <E>            the type of the extension point
     * @return the implementations in the order of the resource, empty if no resource names one
     */
    public static <E> @NotNull List<@NotNull E> load(@NotNull Class<E> extensionPoint) {
        List<E> extensions = new ArrayList<>();

        synchronized (INSTANCES) {
            ServiceLoader.load(extensionPoint, extensionPoint.getClassLoader()).stream().forEach(provider -> {
                Object extension = INSTANCES.get(provider.type());

                if (extension == null) {
                    extension = provider.get();

                    INSTANCES.put(provider.type(), extension);
                }

                extensions.add(extensionPoint.cast(extension));
            });
        }

        return List.copyOf(extensions);
    }

    private ScrExtensionUtils() {
    }
}
