package com.fastestway;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The settings. They are in config/fastestway.json, and you can change them in Mod Menu. */
final class Config {
    enum Corner { LEFT, MIDDLE, RIGHT }

    /** The ways that you turned off in the menu. */
    Set<Way> off = EnumSet.noneOf(Way.class);
    /** You type chunks in the menu, not blocks. */
    boolean chunks = false;
    boolean line = true;
    boolean walls = false;
    Corner corner = Corner.MIDDLE;

    /** Your saved places for every world and server, in config/fastestway_places.json */
    static final class Places {
        Map<String, List<Place>> worlds = new HashMap<>();
    }

    static final class Place {
        String name = "";
        int x, z;
        Integer y;
        String dimension = "minecraft:overworld";
        /** You typed a chunk, so everywhere in this chunk is right. */
        boolean chunk;

        Place() {}

        Place(String name, int x, Integer y, int z, String dimension) {
            this.name = name;
            this.x = x;
            this.y = y;
            this.z = z;
            this.dimension = dimension;
        }

        boolean nether() { return this.dimension.equals("minecraft:the_nether"); }

        /** The middle of a chunk. */
        static Place chunk(int x, int z, String dimension) {
            Place place = new Place("", x * 16 + 8, null, z * 16 + 8, dimension);
            place.chunk = true;
            return place;
        }

        int chunkX() { return Math.floorDiv(this.x, 16); }

        int chunkZ() { return Math.floorDiv(this.z, 16); }

        String spot() { return this.x + " " + (this.y == null ? "" : this.y + " ") + this.z; }
    }

    static List<Place> places(String world) { return FastestWay.places.worlds.computeIfAbsent(world, name -> new ArrayList<>()); }
}
