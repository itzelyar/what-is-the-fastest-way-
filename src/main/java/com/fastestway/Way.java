package com.fastestway;

import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** All the ways to travel. The speed is in blocks per second. */
enum Way {
    WALK(Items.LEATHER_BOOTS, 4.32, true),
    SPRINT(Items.IRON_BOOTS, 5.61, true),
    JUMP(Items.RABBIT_FOOT, 7.13, true),
    BOAT(Items.OAK_BOAT, 8, false),
    ICE(Items.BLUE_ICE, 72.7, false),
    HORSE(Items.SADDLE, 9.7, true),
    MINECART(Items.MINECART, 8, false),
    ELYTRA(Items.ELYTRA, 30, false),
    RIPTIDE(Items.TRIDENT, 20, false),
    STRIDER(Items.WARPED_FUNGUS_ON_A_STICK, 4.1, false),
    NETHER(Items.OBSIDIAN, 0, false);

    final Item icon;
    final double speed;
    /** You are on the ground, so there can be a line on the ground. */
    final boolean ground;

    Way(Item icon, double speed, boolean ground) {
        this.icon = icon;
        this.speed = speed;
        this.ground = ground;
    }

    Component title() { return Component.translatable("fastestway.way." + this.name().toLowerCase(Locale.ROOT)); }
}
