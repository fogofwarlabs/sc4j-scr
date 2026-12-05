package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.*;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlKinds;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlType;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the widget of every native control kind ({@link ScrControlKinds}): a {@link ScrControl} over its loaded record, which keeps the
 * record's content text, flags and part records (the hot box) itself and is shown by the record's {@code WS_VISIBLE} flag, so the dialog builder
 * applies no text, builds no children and sets no shown or enabled state.
 */
public final class ScrControlFactory implements WidgetFactory {
    /**
     * The factory of the native controls.
     */
    public static final @NotNull ScrControlFactory INSTANCE = new ScrControlFactory();

    /**
     * Creates a registry that binds this factory to every native control kind.
     *
     * @return the created {@link WidgetFactoryRegistry} instance
     */
    public static @NotNull WidgetFactoryRegistry createRegistry() {
        WidgetFactoryRegistry registry = new WidgetFactoryRegistry();

        for (ScrControlType type : ScrControlType.values()) {
            registry.bind(ScrControlKinds.of(type), INSTANCE);
        }

        return registry;
    }


    private ScrControlFactory() {
    }

    /**
     * Creates the widget of a definition, without its children.
     *
     * @param definition the control definition
     * @param builder    the builder that builds the dialog: its context and pictures
     * @return the created {@link Widget} instance
     * @implSpec Creates a {@link ScrControl} over the definition, the control's loaded record.
     */
    @Override
    public @NotNull Widget createWidget(@NotNull ControlDefinition definition, @NotNull DialogBuilder builder) {
        return new ScrControl(definition);
    }

    /**
     * Tells whether the factory's widgets take the definition's text, alignment, hotkey and default and cancel flags themselves, in
     * {@link #createWidget}. The builder then applies none of them, and the widget need not be a text widget. The default is {@code false}.
     *
     * @return {@code true} if the factory applies the text and its flags, {@code false} if the builder applies them to a text widget
     * @implSpec {@code true}: a native control shows its record's content text by its own flags.
     */
    @Override
    public boolean appliesText() {
        return true;
    }

    /**
     * Tells whether the factory builds the definition's children into its widget itself, in {@link #createWidget}, for example with
     * {@link DialogBuilder#buildWidget} for each child or as part records of its own. The builder then adds no child, and the widget need not
     * be a container. The default is {@code false}.
     *
     * @return {@code true} if the factory builds the children, {@code false} if the builder adds them to a container
     * @implSpec {@code true}: a native control keeps its part records, the hot box, in its record.
     */
    @Override
    public boolean buildsChildren() {
        return true;
    }

    /**
     * Tells whether the factory's widgets take their shown and enabled state themselves, in {@link #createWidget}, for example from a visible
     * flag of a game's control record. The builder then applies neither the definition's {@link ControlProperties#HIDDEN} nor its
     * {@link ControlProperties#DISABLED} property. The default is {@code false}.
     *
     * @return {@code true} if the factory sets the shown and enabled state, {@code false} if the builder applies the definition's properties
     * @implSpec {@code true}: a native control is shown by its record's {@code WS_VISIBLE} flag and starts enabled.
     */
    @Override
    public boolean appliesState() {
        return true;
    }
}
