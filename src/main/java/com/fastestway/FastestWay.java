package com.fastestway;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;

/** You type coordinates, and it tells you the fastest way to get there. */
public final class FastestWay implements ClientModInitializer {
    static Config config = new Config();
    static Config.Places places = new Config.Places();
    static KeyMapping openKey;

    @Override
    public void onInitializeClient() {
        config = Store.load("fastestway", Config.class, Config::new);
        config.off.remove(null);
        places = Store.load("fastestway_places", Config.Places.class, Config.Places::new);
        openKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.fastestway.open", InputConstants.Type.KEYSYM, InputConstants.KEY_N, KeyMapping.Category.register(id("fastestway"))));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (openKey.consumeClick()) if (mc.player != null && mc.gui.screen() == null) mc.gui.setScreen(new FinderScreen());
            Guide.tick(mc);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((connection, mc) -> Guide.now = null);
        net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().put("fastestway:go", (java.util.function.Consumer<int[]>) FinderScreen::open);
        HudElementRegistry.addLast(id("way"), (g, delta) -> Hud.draw(g));
    }

    static Identifier id(String name) { return Identifier.fromNamespaceAndPath("fastestway", name); }

    /** Every world and every server has its own places. */
    static String world() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getSingleplayerServer() != null) return "world: " + mc.getSingleplayerServer().getWorldData().getLevelName();
        return mc.getCurrentServer() == null ? "server" : "server: " + mc.getCurrentServer().ip;
    }

    static void save() { Store.save("fastestway", config); }

    static void savePlaces() { Store.save("fastestway_places", places); }

    static Screen options(Screen parent) {
        return new OptionsScreen(parent, List.of(
                OptionsScreen.Row.toggle("line", () -> config.line, on -> config.line = on),
                OptionsScreen.Row.toggle("walls", () -> config.walls, on -> config.walls = on),
                OptionsScreen.Row.choice("corner", Config.Corner.class, () -> config.corner, corner -> config.corner = corner)),
                FastestWay::save);
    }
}
