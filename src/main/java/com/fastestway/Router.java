package com.fastestway;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

/** Calculates how long every way takes, and looks if you have the things for it. */
final class Router {
    /**
     * @param inside for a way through the Nether: how you travel there
     * @param ready  you can go now, you have everything
     */
    record Route(Way way, Way inside, double seconds, boolean ready, boolean on, Component note) {
        Way travel() { return this.inside == null ? this.way : this.inside; }
    }

    /** How fast you are with Riptide 1, 2 and 3, in the water and in the rain. */
    static final double[] IN_WATER = {11, 14, 21}, IN_RAIN = {20, 30, 40};
    /** A way on the ground is never completely straight. */
    private static final double DETOUR = 1.12, NETHER_DETOUR = 1.3, SWIM = 5.2;

    private final LocalPlayer player;
    private final Inventory inventory;
    private final Level level;
    private final boolean nether;
    private double water, fast;

    private Router(Minecraft mc) {
        this.player = mc.player;
        this.level = mc.level;
        this.inventory = this.player.getInventory();
        this.nether = this.level.dimension() == Level.NETHER;
        this.fast = this.player.getAttributeValue(Attributes.MOVEMENT_SPEED) / (this.player.isSprinting() ? 1.3 : 1) / 0.1; // potions and beacons
        if (!(this.fast > 0.2 && this.fast < 10)) this.fast = 1;
    }

    /** Can you get there from here? Not from or to the End. */
    static boolean possible(Level level, Config.Place to) {
        String here = level.dimension().identifier().toString();
        if (here.equals(to.dimension)) return true;
        return (level.dimension() == Level.OVERWORLD || level.dimension() == Level.NETHER) && (to.nether() || to.dimension.equals("minecraft:overworld"));
    }

    /** All ways, the fastest that you can use now is the first. */
    static List<Route> routes(Minecraft mc, Config.Place to) {
        List<Route> routes = new ArrayList<>();
        if (mc.player == null || !possible(mc.level, to)) return routes;
        Router router = new Router(mc);
        boolean same = mc.level.dimension().identifier().toString().equals(to.dimension);
        double distance = Math.hypot(to.x + 0.5 - mc.player.getX(), to.z + 0.5 - mc.player.getZ());
        if (same) {
            router.water = router.nether ? 0 : router.water(to);
            for (Way way : Way.values()) {
                if (way == Way.NETHER ? !router.level.dimension().equals(Level.OVERWORLD) : way == Way.STRIDER ? !router.nether : router.nether && (way == Way.BOAT || way == Way.RIPTIDE)) continue;
                routes.add(way == Way.NETHER ? router.through(distance / 8) : router.route(way, distance));
            }
        } else { // from the Overworld into the Nether, or back
            double part = router.nether ? Math.hypot(to.x / 8.0 - mc.player.getX(), to.z / 8.0 - mc.player.getZ()) : Math.hypot(to.x - mc.player.getX() / 8, to.z - mc.player.getZ() / 8);
            for (Way way : new Way[] {Way.WALK, Way.SPRINT, Way.JUMP, Way.ELYTRA, Way.STRIDER}) {
                Route inside = router.inside(way, part);
                boolean portal = Portals.near(router.player.blockPosition(), router.nether ? 24 : 200) != null || router.obsidian(10);
                routes.add(new Route(Way.NETHER, way, inside.seconds() + (portal ? 12 : 60), inside.ready() && portal, inside.on(), portal ? inside.note() : Component.translatable("fastestway.need.obsidian", 10)));
            }
        }
        routes.sort(Comparator.comparing((Route route) -> !route.on()).thenComparing(route -> !route.ready()).thenComparingDouble(Route::seconds));
        return routes;
    }

    private boolean on(Way way) { return !FastestWay.config.off.contains(way); }

    private Route make(Way way, double seconds, boolean ready, String note, Object... values) { return new Route(way, null, seconds, ready, this.on(way), Component.translatable("fastestway." + note, values)); }

    private Route route(Way way, double d) {
        double dry = d * (1 - this.water) * (this.nether ? NETHER_DETOUR : DETOUR), wet = d * this.water;
        double run = Way.JUMP.speed * this.fast;
        return switch (way) {
            case WALK -> this.make(way, dry / (way.speed * this.fast) + wet / 2.2, true, "note.always");
            case SPRINT -> this.make(way, dry / (way.speed * this.fast) + wet / SWIM, this.player.getFoodData().getFoodLevel() > 6 || this.player.isCreative(), this.player.getFoodData().getFoodLevel() > 6 ? "note.always" : "need.food");
            case JUMP -> this.make(way, dry / run + wet / SWIM, this.player.getFoodData().getFoodLevel() > 6 || this.player.isCreative(), this.player.getFoodData().getFoodLevel() > 6 ? "note.hungry" : "need.food");
            case BOAT -> {
                boolean boat = this.player.getVehicle() instanceof AbstractBoat || this.has(ItemTags.BOATS);
                yield this.water < 0.25 ? this.make(way, d / way.speed, false, "need.water") : this.make(way, wet / way.speed + dry / run, boat, boat ? "note.have" : "need.boat");
            }
            case ICE -> this.make(way, d / way.speed, false, "need.ice");
            case HORSE -> {
                boolean riding = this.player.getVehicle() instanceof AbstractHorse;
                double speed = riding ? ((LivingEntity) this.player.getVehicle()).getAttributeValue(Attributes.MOVEMENT_SPEED) * 42.16 : way.speed;
                yield this.make(way, dry / speed + wet / 3, riding, riding ? "note.have" : "need.horse");
            }
            case MINECART -> this.make(way, d / way.speed, this.player.getVehicle() instanceof AbstractMinecart, "need.rails");
            case ELYTRA -> {
                boolean wings = this.player.getItemBySlot(EquipmentSlot.CHEST).has(DataComponents.GLIDER) || this.find(stack -> stack.has(DataComponents.GLIDER)) != null;
                double reach = 0;
                for (int i = 0; i < this.inventory.getContainerSize(); i++) {
                    Fireworks rocket = this.inventory.getItem(i).get(DataComponents.FIREWORKS);
                    if (rocket != null) reach += this.inventory.getItem(i).getCount() * (35.0 + 20 * rocket.flightDuration());
                }
                int rockets = (int) Math.ceil(d / 55 * (this.nether ? 1.3 : 1));
                yield this.make(way, d / (way.speed * (this.nether ? 0.75 : 1)) + 5, wings && reach >= d, !wings ? "need.elytra" : reach >= d ? "note.rockets" : "need.rockets", rockets);
            }
            case RIPTIDE -> {
                int best = 0;
                for (int i = 0; i < this.inventory.getContainerSize(); i++) best = Math.max(best, this.riptide(this.inventory.getItem(i)));
                boolean rain = this.level.isRaining();
                int row = Math.clamp((best == 0 ? 3 : best) - 1, 0, 2);
                double seconds = rain ? d / IN_RAIN[row] : this.water < 0.25 ? d / IN_WATER[row] : wet / IN_WATER[row] + dry / run;
                yield this.make(way, seconds, best > 0 && (rain || this.water >= 0.25), best == 0 ? "need.riptide" : rain ? "note.rain" : this.water >= 0.25 ? "note.have" : "need.rain");
            }
            case STRIDER -> this.make(way, d / way.speed, this.player.getVehicle() instanceof Strider, "need.strider");
            case NETHER -> this.through(d / 8);
        };
    }

    private Route inside(Way way, double d) {
        double water = this.water;
        this.water = 0;
        Route route = this.route(way, d * NETHER_DETOUR / DETOUR);
        this.water = water;
        return route;
    }

    /** One block in the Nether is eight blocks here. But you need two portals. */
    private Route through(double d) {
        Route best = null;
        for (Way way : new Way[] {Way.WALK, Way.SPRINT, Way.JUMP, Way.ELYTRA}) {
            Route inside = this.inside(way, d);
            if (inside.on() && inside.ready() && (best == null || inside.seconds() < best.seconds())) best = inside;
        }
        if (best == null) best = this.inside(Way.WALK, d);
        boolean portal = Portals.near(this.player.blockPosition(), 200) != null;
        int need = portal ? 10 : 20;
        boolean ready = this.obsidian(need);
        return new Route(Way.NETHER, best.way(), best.seconds() + 2 * 6 + (portal ? 20 : 40), ready, this.on(Way.NETHER), ready ? Component.translatable("fastestway.note.nether", best.way().title()) : Component.translatable("fastestway.need.obsidian", need));
    }

    private boolean obsidian(int need) { return this.player.isCreative() || this.inventory.countItem(Items.OBSIDIAN) >= need; }

    private boolean has(net.minecraft.tags.TagKey<net.minecraft.world.item.Item> tag) { return this.find(stack -> stack.is(tag)) != null; }

    private ItemStack find(java.util.function.Predicate<ItemStack> right) {
        for (int i = 0; i < this.inventory.getContainerSize(); i++) if (!this.inventory.getItem(i).isEmpty() && right.test(this.inventory.getItem(i))) return this.inventory.getItem(i);
        return null;
    }

    private int riptide(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        return this.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(Enchantments.RIPTIDE).map(riptide -> EnchantmentHelper.getItemEnchantmentLevel(riptide, stack)).orElse(0);
    }

    /** Which part of the straight line is water, as far as you can see it. */
    private double water(Config.Place to) {
        double dx = to.x - this.player.getX(), dz = to.z - this.player.getZ(), length = Math.hypot(dx, dz);
        int seen = 0, wet = 0;
        for (double i = 0; i < Math.min(length, 400); i += 6) {
            BlockPos spot = BlockPos.containing(this.player.getX() + dx / length * i, 0, this.player.getZ() + dz / length * i);
            if (!this.level.hasChunk(spot.getX() >> 4, spot.getZ() >> 4)) break;
            seen++;
            int y = this.level.getHeight(Heightmap.Types.MOTION_BLOCKING, spot.getX(), spot.getZ());
            if (this.level.getFluidState(new BlockPos(spot.getX(), y - 1, spot.getZ())).is(FluidTags.WATER)) wet++;
        }
        return seen == 0 ? 0 : (double) wet / seen;
    }

    /** "1200 blocks (75 chunks)" */
    static Component distance(double blocks) {
        double chunks = blocks / 16;
        return Component.translatable("fastestway.distance", Math.round(blocks), chunks < 10 ? String.format(java.util.Locale.ROOT, "%.1f", chunks) : Long.toString(Math.round(chunks)));
    }

    static String time(double seconds) {
        long all = Math.max(1, Math.round(seconds));
        return all < 3600 ? "%d:%02d".formatted(all / 60, all % 60) : "%d:%02d:%02d".formatted(all / 3600, all / 60 % 60, all % 60);
    }
}
