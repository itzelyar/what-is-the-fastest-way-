package com.fastestway;

import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** The page with the settings. It opens from Mod Menu. */
final class OptionsScreen extends Screen {
    /** One setting: a button that changes to the next value when you click it. */
    record Row(String key, Supplier<Component> value, Runnable next) {
        static Row toggle(String key, BooleanSupplier get, Consumer<Boolean> set) {
            return new Row(key, () -> get.getAsBoolean() ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF, () -> set.accept(!get.getAsBoolean()));
        }

        static <E extends Enum<E>> Row choice(String key, Class<E> type, Supplier<E> get, Consumer<E> set) {
            E[] all = type.getEnumConstants();
            return new Row(key, () -> Component.translatable("fastestway.option." + key + "." + get.get().name().toLowerCase(Locale.ROOT)), () -> set.accept(all[(get.get().ordinal() + 1) % all.length]));
        }

        Component text() { return Component.translatable("options.generic_value", Component.translatable("fastestway.option." + this.key), this.value.get()); }
    }

    private final Screen parent;
    private final List<Row> rows;
    private final Runnable save;

    OptionsScreen(Screen parent, List<Row> rows, Runnable save) {
        super(Component.translatable("fastestway.options"));
        this.parent = parent;
        this.rows = rows;
        this.save = save;
    }

    @Override
    protected void init() {
        boolean two = this.rows.size() > 6;
        int columns = two ? 2 : 1, wide = two ? 152 : 230, lines = (this.rows.size() + columns - 1) / columns;
        int left = (this.width - wide * columns - 6 * (columns - 1)) / 2, top = Math.max(32, (this.height - lines * 24 - 30) / 2);
        int title = this.font.width(this.title);
        this.addRenderableWidget(new StringWidget((this.width - title) / 2, Math.max(10, top - 22), title, 10, this.title, this.font));
        for (int i = 0; i < this.rows.size(); i++) {
            Row row = this.rows.get(i);
            this.addRenderableWidget(Button.builder(row.text(), button -> {
                row.next().run();
                this.save.run();
                button.setMessage(row.text());
            }).bounds(left + i % columns * (wide + 6), top + i / columns * 24, wide, 20).tooltip(Tooltip.create(Component.translatable("fastestway.option." + row.key() + ".info"))).build());
        }
        this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> this.onClose()).bounds(this.width / 2 - 75, top + lines * 24 + 10, 150, 20).build());
    }

    @Override
    public void onClose() { this.minecraft.gui.setScreen(this.parent); }
}
