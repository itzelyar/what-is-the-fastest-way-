package com.fastestway;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.Level;

/** The menu: on the left your places, on the right all ways with their time. */
final class FinderScreen extends Screen {
    private static final int ROW = 24, PLACE = 13, WHITE = 0xFFFFFFFF, GRAY = 0xFF8D95A3, GREEN = 0xFF7FE05A, BLUE = 0xFF2FB9FF, RED = 0xFFFF7A66;
    /** What you typed the last time, it is still there when you open the menu again. */
    private static String lastX = "", lastY = "", lastZ = "", lastDimension = "", lastName = "";

    /** The place that you chose. In chunks the numbers aren't exact, but this is. */
    private static Config.Place exact;

    /** Something you can click on. */
    private record Spot(int x, int y, int w, int h, Consumer<Integer> press) {
        boolean has(double mx, double my) { return mx >= this.x && mx < this.x + this.w && my >= this.y && my < this.y + this.h; }
    }

    private EditBox x, y, z, name;
    private int left, top, wide, high, scroll, placeScroll, ticks;
    private List<Router.Route> routes = List.of();
    private Config.Place target;
    private List<Spot> spots = new ArrayList<>();
    private boolean filling;

    /** Another mod wants to show the way to a place, like Better Chat. */
    static void open(int[] spot) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.player == null) return;
        lastDimension = mc.level.dimension().identifier().toString();
        exact = new Config.Place("", spot[0], spot[1], spot[2], lastDimension);
        boolean chunks = FastestWay.config.chunks;
        lastX = Integer.toString(chunks ? exact.chunkX() : exact.x);
        lastY = chunks ? "" : Integer.toString(exact.y);
        lastZ = Integer.toString(chunks ? exact.chunkZ() : exact.z);
        mc.gui.setScreen(new FinderScreen());
    }

    FinderScreen() { super(Component.translatable("fastestway.title")); }

    @Override
    protected void init() {
        this.wide = Math.min(360, this.width - 8);
        this.high = Math.min(232, this.height - 8);
        this.left = (this.width - this.wide) / 2;
        this.top = (this.height - this.high) / 2;
        if (lastDimension.isEmpty() || !Router.possible(this.minecraft.level, new Config.Place("", 0, null, 0, lastDimension))) lastDimension = this.here(); // or you came out of the End
        int bx = this.left + 8, by = this.top + 21, w = (this.wide - 16 - 84 - 3 * 14) / 3;
        this.x = this.number(bx + 10, by, w, lastX, "x", text -> lastX = text);
        this.y = this.number(bx + 10 + w + 14, by, w, lastY, "y", text -> lastY = text);
        this.z = this.number(bx + 10 + 2 * (w + 14), by, w, lastZ, "z", text -> lastZ = text);
        this.name = new EditBox(this.font, this.left + 8, this.top + this.high - 20, 66, 13, Component.translatable("fastestway.name"));
        this.name.setHint(Component.translatable("fastestway.name").withColor(GRAY));
        this.name.setMaxLength(24);
        this.addRenderableWidget(this.name);
        this.setInitialFocus(this.x);
        this.arrange();
        this.calculate();
    }

    /** For chunks you only need X and Z. Next to them you see which block it is. */
    private void arrange() {
        boolean chunks = FastestWay.config.chunks;
        int step = this.x.getWidth() + 14;
        this.y.visible = !chunks;
        this.z.setX(this.x.getX() + step * (chunks ? 1 : 2));
    }

    /** Blocks or chunks. The place stays the same. */
    private void units() {
        Config.Place place = this.target;
        FastestWay.config.chunks = !FastestWay.config.chunks;
        FastestWay.save();
        this.arrange();
        if (place != null) this.show(place);
        this.calculate();
    }

    private void show(Config.Place place) {
        exact = place;
        if (FastestWay.config.chunks) this.fill(Integer.toString(place.chunkX()), "", Integer.toString(place.chunkZ()));
        else this.fill(Integer.toString(place.x), place.y == null ? "" : Integer.toString(place.y), Integer.toString(place.z));
    }

    private String here() { return this.minecraft.level.dimension().identifier().toString(); }

    private EditBox number(int x, int y, int w, String text, String hint, Consumer<String> change) {
        EditBox box = new EditBox(this.font, x, y, w, 14, Component.literal(hint));
        box.setMaxLength(40);
        box.setValue(text);
        box.setHint(Component.translatable("fastestway.hint." + hint).withColor(0xFF5E6675));
        int[] before = {text.length()};
        box.setResponder(typed -> {
            change.accept(typed);
            boolean pasted = typed.length() > before[0] + 1;
            before[0] = typed.length();
            if (this.filling) return;
            String[] all = numbers(box);
            if (all.length > 1 && pasted) this.fill(all); // "100 64 -200" in one box
            else if (all.length > 1 && box == this.x) this.others(all);
            this.calculate();
        });
        return this.addRenderableWidget(box);
    }

    /** Two numbers are X and Z, three are X, Y and Z. */
    private void fill(String... all) {
        this.filling = true;
        this.x.setValue(all[0]);
        this.others(all);
    }

    /** You type everything in the first box, so the other two show the right numbers. */
    private void others(String[] all) {
        this.filling = true;
        this.y.setValue(all.length > 2 ? all[1] : "");
        this.z.setValue(all.length > 2 ? all[2] : all[1]);
        this.filling = false;
    }

    private void choose(Config.Place place) {
        this.show(place);
        lastDimension = place.dimension;
        lastName = place.name;
        this.scroll = 0;
        this.calculate();
    }

    private static String[] numbers(EditBox box) { return box.getValue().strip().split("[\\s,;/]+"); }

    private static Integer read(String text) {
        try {
            return (int) Math.floor(Double.parseDouble(text));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void calculate() {
        if (this.x == null || this.y == null || this.z == null) return;
        String[] all = numbers(this.x);
        boolean one = all.length > 1; // you type everything in the first box
        Integer px = read(all[0]), py = read(!one ? this.y.getValue().strip() : all.length > 2 ? all[1] : ""), pz = read(!one ? this.z.getValue().strip() : all[Math.min(2, all.length - 1)]);
        boolean chunks = FastestWay.config.chunks;
        int most = chunks ? 1_875_000 : 30_000_000;
        if (px == null || pz == null || Math.abs((long) px) > most || Math.abs((long) pz) > most) this.target = null;
        else if (!chunks) this.target = new Config.Place("", px, py, pz, lastDimension);
        else if (exact != null && !exact.chunk && exact.chunkX() == px && exact.chunkZ() == pz && exact.dimension.equals(lastDimension)) this.target = new Config.Place("", exact.x, exact.y, exact.z, lastDimension);
        else this.target = Config.Place.chunk(px, pz, lastDimension);
        if (this.target != null) {
            for (Config.Place place : this.places()) if (place.x == this.target.x && place.z == this.target.z && place.dimension.equals(lastDimension)) this.target.name = place.name;
            this.routes = Router.routes(this.minecraft, this.target);
        } else this.routes = List.of();
    }

    @Override
    public void tick() {
        if (!this.x.isFocused() && numbers(this.x).length > 1) this.fill(numbers(this.x));
        if (++this.ticks % 20 == 0) this.calculate();
    }

    /** Your places, and the place where you died. */
    private List<Config.Place> places() {
        List<Config.Place> list = new ArrayList<>();
        this.minecraft.player.getLastDeathLocation().ifPresent(death -> list.add(new Config.Place(Component.translatable("fastestway.death").getString(), death.pos().getX(), death.pos().getY(), death.pos().getZ(), death.dimension().identifier().toString())));
        list.addAll(Config.places(FastestWay.world()));
        return list;
    }

    private void save() {
        BlockPos me = this.minecraft.player.blockPosition();
        List<Config.Place> mine = Config.places(FastestWay.world());
        String name = this.name.getValue().isBlank() ? Component.translatable("fastestway.place", mine.size() + 1).getString() : this.name.getValue().strip();
        Config.Place place = this.target == null ? new Config.Place(name, me.getX(), me.getY(), me.getZ(), this.here()) : new Config.Place(name, this.target.x, this.target.y, this.target.z, this.target.dimension);
        place.chunk = this.target != null && this.target.chunk;
        mine.add(place);
        FastestWay.savePlaces();
        this.name.setValue("");
        this.choose(place);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        this.spots = new ArrayList<>();
        int l = this.left, t = this.top, r = l + this.wide, b = t + this.high;
        g.fill(l, t, r, b, 0xF014171D);
        g.fill(l, t, r, t + 1, BLUE);
        g.text(this.font, this.title, l + 8, t + 7, WHITE, false);
        if (Guide.now != null) this.button(g, r - 62, t + 4, 54, 13, Component.translatable("fastestway.stop"), mouseX, mouseY, 0xFF8E3B32, i -> {
            Guide.now = null;
        });
        g.text(this.font, "X", this.x.getX() - 9, t + 24, GRAY, false);
        boolean chunks = FastestWay.config.chunks;
        if (!chunks) g.text(this.font, "Y", this.y.getX() - 9, t + 24, GRAY, false);
        else if (this.target != null) g.text(this.font, this.cut("= " + this.target.x + " " + this.target.z, this.x.getWidth() + 12), this.z.getX() + this.z.getWidth() + 4, t + 24, GREEN, false);
        this.button(g, r - 124, t + 4, 58, 13, Component.translatable(chunks ? "fastestway.chunks" : "fastestway.blocks"), mouseX, mouseY, chunks ? 0xFF7A5A1E : 0xFF2B4A66, i -> this.units());
        if (mouseX >= r - 124 && mouseX < r - 66 && mouseY >= t + 4 && mouseY < t + 17) g.setTooltipForNextFrame(this.font, Component.translatable(chunks ? "fastestway.chunks.info" : "fastestway.blocks.info"), mouseX, mouseY);
        g.text(this.font, "Z", this.z.getX() - 9, t + 24, GRAY, false);
        boolean nether = lastDimension.equals("minecraft:the_nether"), other = !nether && !lastDimension.equals("minecraft:overworld");
        this.button(g, r - 86, t + 21, 78, 14, Component.translatable(other ? "fastestway.dimension.other" : nether ? "fastestway.dimension.nether" : "fastestway.dimension.overworld"), mouseX, mouseY, nether ? 0xFF6B2B2B : 0xFF2E5C34, i -> {
            if (!this.here().equals("minecraft:overworld") && !this.here().equals("minecraft:the_nether")) return; // you can only leave the End through its portal
            lastDimension = nether || other ? "minecraft:overworld" : "minecraft:the_nether";
            this.calculate();
        });
        this.drawPlaces(g, l + 8, t + 42, 104, b, mouseX, mouseY);
        this.drawRoutes(g, l + 120, t + 42, r - 8, b - 6, mouseX, mouseY);
        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    private void button(GuiGraphicsExtractor g, int x, int y, int w, int h, Component text, int mouseX, int mouseY, int color, Consumer<Integer> press) {
        Spot spot = new Spot(x, y, w, h, press);
        g.fill(x, y, x + w, y + h, color);
        if (spot.has(mouseX, mouseY)) g.fill(x, y, x + w, y + h, 0x30FFFFFF);
        g.text(this.font, text, x + (w - this.font.width(text)) / 2, y + (h - 7) / 2, WHITE, false);
        this.spots.add(spot);
    }

    private void drawPlaces(GuiGraphicsExtractor g, int x, int y, int w, int bottom, int mouseX, int mouseY) {
        g.text(this.font, Component.translatable("fastestway.places"), x, y, GRAY, false);
        List<Config.Place> places = this.places();
        int from = y + 12, rows = (bottom - 26 - from) / PLACE, saved = places.size() - Config.places(FastestWay.world()).size();
        this.placeScroll = Math.clamp(this.placeScroll, 0, Math.max(0, places.size() - rows));
        for (int i = 0; i < rows && i + this.placeScroll < places.size(); i++) {
            int index = i + this.placeScroll, top = from + i * PLACE;
            Config.Place place = places.get(index);
            boolean on = this.target != null && this.target.x == place.x && this.target.z == place.z, over = mouseX >= x && mouseX < x + w && mouseY >= top && mouseY < top + PLACE - 1;
            g.fill(x, top, x + w, top + PLACE - 1, on ? 0xFF24445A : over ? 0xFF2A303B : 0xFF1E222A);
            g.fill(x, top, x + 2, top + PLACE - 1, index < saved ? RED : place.nether() ? 0xFFB04A3A : GREEN);
            g.text(this.font, this.cut(place.name, w - 18), x + 5, top + 2, WHITE, false);
            if (over && index >= saved) {
                g.text(this.font, "x", x + w - 9, top + 2, mouseX >= x + w - 12 ? RED : GRAY, false);
                this.spots.add(new Spot(x + w - 12, top, 12, PLACE - 1, button -> {
                    Config.places(FastestWay.world()).remove(index - saved);
                    FastestWay.savePlaces();
                }));
            }
            if (over) g.setComponentTooltipForNextFrame(this.font, List.of(Component.literal(place.spot()), Component.translatable("fastestway.chunk", place.chunkX(), place.chunkZ()).withColor(0xFFAAAAAA)), mouseX, mouseY);
            this.spots.add(new Spot(x, top, w, PLACE - 1, button -> this.choose(place)));
        }
        this.button(g, x + 68, bottom - 20, w - 68, 13, Component.translatable("fastestway.save"), mouseX, mouseY, 0xFF2E5C34, button -> this.save());
    }

    private void drawRoutes(GuiGraphicsExtractor g, int x, int y, int right, int bottom, int mouseX, int mouseY) {
        if (this.routes.isEmpty()) {
            Component text = Component.translatable(this.target != null ? "fastestway.impossible" : FastestWay.config.chunks ? "fastestway.type_chunks" : "fastestway.type");
            int line = y + 14;
            for (var part : this.font.split(text, right - x)) {
                g.text(this.font, part, x, line, GRAY, false);
                line += 11;
            }
            return;
        }
        double distance = Math.hypot(this.target.x - this.minecraft.player.getX(), this.target.z - this.minecraft.player.getZ());
        g.text(this.font, Component.translatable("fastestway.ways", Router.distance(distance)), x, y, GRAY, false);
        int from = y + 12, rows = (bottom - from) / ROW, last = Math.max(0, this.routes.size() - rows);
        this.scroll = Math.clamp(this.scroll, 0, last);
        for (int i = 0; i < rows && i + this.scroll < this.routes.size(); i++) {
            Router.Route route = this.routes.get(i + this.scroll);
            int top = from + i * ROW;
            boolean best = i + this.scroll == 0 && route.ready() && route.on(), over = mouseX >= x && mouseX < right - 6 && mouseY >= top && mouseY < top + ROW - 2;
            g.fill(x, top, right - 6, top + ROW - 2, best ? 0xFF234A2B : over ? 0xFF2A303B : 0xFF1E222A);
            if (best) g.fill(x, top, x + 2, top + ROW - 2, GREEN);
            g.item(route.way().icon.getDefaultInstance(), x + 5, top + 3);
            if (!route.on() || !route.ready()) g.fill(x + 5, top + 3, x + 21, top + 19, 0xA01E222A);
            int color = !route.on() ? 0xFF565D6A : route.ready() ? WHITE : 0xFF9AA2B0, end = right - 26;
            String time = Router.time(route.seconds());
            g.text(this.font, time, end - this.font.width(time), top + 7, !route.on() ? 0xFF565D6A : best ? GREEN : color, false);
            int room = end - this.font.width(time) - x - 30;
            g.text(this.font, this.cut((route.way() == Way.NETHER && !this.target.nether() == (this.minecraft.level.dimension() == Level.OVERWORLD) ? route.way().title() : route.travel().title()).getString(), room), x + 25, top + 3, color, false);
            g.text(this.font, this.cut((route.on() ? route.note() : Component.translatable("fastestway.off")).getString(), room), x + 25, top + 13, !route.on() ? 0xFF565D6A : route.ready() ? 0xFF8FB89A : 0xFFC98A62, false);
            int bx = right - 20, by = top + 6; // the box to turn a way on or off
            g.fill(bx, by, bx + 10, by + 10, 0xFF4A5160);
            g.fill(bx + 1, by + 1, bx + 9, by + 9, route.on() ? GREEN : 0xFF14171D);
            this.spots.add(new Spot(bx - 3, top, 18, ROW - 2, button -> {
                Way way = route.way() == Way.NETHER && route.inside() != null && !this.sameDimension() ? route.inside() : route.way();
                if (!FastestWay.config.off.remove(way)) FastestWay.config.off.add(way);
                FastestWay.save();
                this.calculate();
            }));
            this.spots.add(new Spot(x, top, right - 6 - x, ROW - 2, button -> {
                Guide.now = new Guide(this.target, route);
                this.onClose();
            }));
            if (over) g.setComponentTooltipForNextFrame(this.font, mouseX >= bx - 3 ? List.of(Component.translatable("fastestway.toggle")) : List.of(route.on() ? route.note() : Component.translatable("fastestway.off"), Component.translatable("fastestway.click").withColor(BLUE)), mouseX, mouseY);
        }
        int track = rows * ROW - 2, knob = last == 0 ? track : Math.max(12, track * rows / this.routes.size());
        g.fill(right - 3, from, right, from + track, 0xFF1E222A);
        if (last > 0) g.fill(right - 3, from + (track - knob) * this.scroll / last, right, from + (track - knob) * this.scroll / last + knob, 0xFF5E6675);
    }

    private boolean sameDimension() { return this.here().equals(this.target.dimension); }

    private String cut(String text, int room) { return this.font.width(text) <= room ? text : this.font.plainSubstrByWidth(text, Math.max(0, room - 6)) + "..."; }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        for (Spot spot : this.spots) {
            if (!spot.has(event.x(), event.y())) continue;
            this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            spot.press().accept(event.button());
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX < this.left + 116) this.placeScroll -= (int) Math.signum(scrollY);
        else this.scroll -= (int) Math.signum(scrollY);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN && !this.routes.isEmpty() && this.getFocused() != this.name) { // the fastest way
            Guide.now = new Guide(this.target, this.routes.getFirst());
            this.onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
