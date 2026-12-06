package net.vulkanmod.config.option;

import net.minecraft.network.chat.Component;
import net.vulkanmod.config.gui.widget.OptionWidget;

import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

public abstract class Option<T> {
    protected final Component name;
    protected Component tooltip;

    protected Consumer<T> onApply;
    protected Supplier<T> valueSupplier;

    protected T value;
    protected T newValue;

    protected Function<T, Component> translator;

    OptionWidget<?> widget;

    protected boolean active;
    protected Runnable onChange;
    protected Supplier<Boolean> activationFn;

    /** Why this option cannot be used with the running backend; null when it can. */
    protected Component unavailableReason;
    /** Path of the vanilla option this mirrors on Embeddium's screen ({@code minecraft:<path>}), or null. */
    private String embeddiumId;
    /** A setting shared with Embeddium (SharedRenderSettings), edited on Embeddium's own page when it is installed. */
    private boolean sharedWithEmbeddium;

    public Option(Component name, Consumer<T> setter, Supplier<T> getter, Function<T, Component> translator) {
        this.name = name;

        this.onApply = setter;
        this.valueSupplier = getter;

        this.newValue = this.value = this.valueSupplier.get();

        this.translator = translator;
    }

    public Option(Component name, Consumer<T> setter, Supplier<T> getter) {
        this.name = name;

        this.onApply = setter;
        this.valueSupplier = getter;

        this.newValue = this.value = this.valueSupplier.get();
    }

    public Option<T> setOnApply(Consumer<T> onApply) {
        this.onApply = onApply;
        return this;
    }

    public Option<T> setValueSupplier(Supplier<T> supplier) {
        this.valueSupplier = supplier;
        return this;
    }

    public Option<T> setTranslator(Function<T, Component> translator) {
        this.translator = translator;
        return this;
    }

    public Option<T> setActive(boolean active) {
        this.active = active;
        this.widget.active = active;
        return this;
    }

    abstract OptionWidget<?> createWidget();

    public OptionWidget<?> getWidget() {
        if (this.widget == null) {
            this.widget = this.createWidget();
        }

        return this.widget;
    }

    public void setNewValue(T t) {
        this.newValue = t;

        if (onChange != null)
            onChange.run();
    }

    public void updateActiveState() {
        if (this.unavailableReason != null) {
            this.active = false;
        } else if (this.activationFn != null) {
            this.active = this.activationFn.get();
        }
        else {
            this.active = true;
        }

        this.widget.setActive(this.active);
    }

    public Component getName() {
        return this.name;
    }

    public void setOnChange(Runnable runnable) {
        onChange = runnable;
    }

    public void setActivationFn(Supplier<Boolean> activationFn) {
        this.activationFn = activationFn;
    }

    public boolean isChanged() {
        return this.unavailableReason == null && !this.newValue.equals(this.value);
    }

    /** Shows the option greyed out with {@code reason} added to its tooltip; it is never applied. */
    public Option<T> setUnavailable(Component reason) {
        this.unavailableReason = reason;
        return this;
    }

    public boolean isAvailable() {
        return this.unavailableReason == null;
    }

    /** Marks this as the vanilla option Embeddium's screen offers as {@code minecraft:<embeddiumPath>}. */
    public Option<T> markVanilla(String embeddiumPath) {
        this.embeddiumId = embeddiumPath;
        return this;
    }

    /** See {@link #markVanilla}; null when Embeddium's screen has no counterpart. */
    public String getEmbeddiumId() {
        return this.embeddiumId;
    }

    public Option<T> markSharedWithEmbeddium() {
        this.sharedWithEmbeddium = true;
        return this;
    }

    public boolean isSharedWithEmbeddium() {
        return this.sharedWithEmbeddium;
    }

    /** False while the option's own condition (e.g. a device feature) rules it out. */
    public boolean isActivatable() {
        return this.activationFn == null || this.activationFn.get();
    }

    /** How {@code value} is shown. */
    public Component display(T value) {
        return this.translator != null ? this.translator.apply(value) : Component.literal(String.valueOf(value));
    }

    /** The live value, read from where the option stores it. */
    public T currentValue() {
        return this.valueSupplier.get();
    }

    /** Stores {@code value} the way applying the option does. */
    public void applyValue(T value) {
        this.onApply.accept(value);
    }

    public void apply() {
        onApply.accept(this.newValue);
        this.value = this.newValue;
    }

    public T getNewValue() {
        return this.newValue;
    }

    public Component getDisplayedValue() {
        return this.translator.apply(this.newValue);
    }

    public Option<T> setTooltip(Component text) {
        this.tooltip = text;
        return this;
    }

    public Component getTooltip() {
        if (this.unavailableReason == null) {
            return this.tooltip;
        }
        if (this.tooltip == null) {
            return this.unavailableReason;
        }
        return Component.empty().append(this.tooltip).append("\n").append(this.unavailableReason);
    }

    /** The tooltip without the unavailability note. */
    public Component getBaseTooltip() {
        return this.tooltip;
    }

    public Component getUnavailableReason() {
        return this.unavailableReason;
    }
}
