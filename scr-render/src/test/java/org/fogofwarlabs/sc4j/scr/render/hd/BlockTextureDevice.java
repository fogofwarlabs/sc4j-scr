package org.fogofwarlabs.sc4j.scr.render.hd;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsCapabilities;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.render.TextureLayout;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.EnumSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Offers a {@link GraphicsDevice} without a GPU that stores the block formats natively, has no shared context and keeps only the sizes of its
 * textures, so that every HD image fits a test. It creates textures only.
 */
final class BlockTextureDevice {
    private static final @NotNull String DESCRIPTION = "block texture test device";
    private static final int MAXIMUM_SIZE = 16384;
    private static final int MAXIMUM_ARRAY_LAYERS = 2048;
    private static final int MAXIMUM_COLOR_TARGETS = 8;

    private final @NotNull GraphicsCapabilities capabilities;
    private final @NotNull GraphicsDevice device;

    private final @NotNull AtomicLong textureBytes;

    /**
     * Creates a {@link BlockTextureDevice} instance without textures.
     */
    BlockTextureDevice() {
        this.capabilities = new GraphicsCapabilities(DESCRIPTION,
                                                     MAXIMUM_SIZE, MAXIMUM_ARRAY_LAYERS,
                                                     MAXIMUM_SIZE, MAXIMUM_SIZE, MAXIMUM_COLOR_TARGETS,
                                                     0,
                                                     EnumSet.of(TexelFormat.RGBA8, TexelFormat.BC1, TexelFormat.BC2, TexelFormat.BC3),
                                                     Set.of(), false);
        this.device       = (GraphicsDevice) Proxy.newProxyInstance(GraphicsDevice.class.getClassLoader(), new Class<?>[]{GraphicsDevice.class},
                                                                    this::invokeDevice);

        this.textureBytes = new AtomicLong();
    }

    /**
     * @return the graphics device
     */
    @NotNull GraphicsDevice getDevice() {
        return this.device;
    }

    /**
     * @return the stored bytes of the textures that are not closed
     */
    long getTextureBytes() {
        return this.textureBytes.get();
    }


    private @Nullable Object invokeDevice(@NotNull Object proxy, @NotNull Method method, @Nullable Object @Nullable [] arguments) throws Throwable {
        if (method.isDefault()) {
            return InvocationHandler.invokeDefault(proxy, method, arguments);
        }

        if (method.getName().equals("createTexture") && arguments != null) {
            return this.createTexture((TextureLayout) arguments[0], (TextureSampling) arguments[1]);
        }

        return switch (method.getName()) {
            case "getCapabilities" -> this.capabilities;
            case "createSharedContext" -> null;
            default -> throw Exceptions.newUnsupportedOperationException("The test device has no {0}.", method.getName());
        };
    }

    private @NotNull Object createTexture(@NotNull TextureLayout layout, @NotNull TextureSampling sampling) {
        AtomicBoolean closed = new AtomicBoolean();

        this.textureBytes.addAndGet(layout.getStoredSize());

        return Proxy.newProxyInstance(Texture.class.getClassLoader(), new Class<?>[]{Texture.class}, (proxy, method, arguments) -> {
            return switch (method.getName()) {
                case "getWidth" -> layout.getSpec().getWidth();
                case "getHeight" -> layout.getSpec().getHeight();
                case "getLayout" -> layout;
                case "getSampling" -> sampling;
                case "writeLevel" -> null;
                case "close" -> {
                    if (closed.compareAndSet(false, true)) {
                        this.textureBytes.addAndGet(-layout.getStoredSize());
                    }

                    yield null;
                }
                default -> throw Exceptions.newUnsupportedOperationException("The test texture has no {0}.", method.getName());
            };
        });
    }
}
