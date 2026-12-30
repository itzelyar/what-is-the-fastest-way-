package com.fastestway;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoProperties;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Shows you the way: decides where to go next, and draws the line. */
final class Guide {
    /** The next goal, for example a portal. Without a goal you have to do something here. */
    private record Leg(BlockPos goal, boolean anyHeight, boolean last, Component text) {}

    static Guide now;

    final Config.Place to;
    final Way way;
    private final boolean nether;
    private final double start;
    private boolean inNether;
    private Leg leg;
    private PathFinder finder;
    private BlockPos finderGoal;
    private List<Vec3> path = List.of(), edges = List.of();
    private BlockPos pathGoal;
    private boolean complete;
    private int ticks, wait;
    double distance, seconds;

    Guide(Config.Place to, Router.Route route) {
        Minecraft mc = Minecraft.getInstance();
        this.to = to;
        this.way = route.travel();
        this.nether = route.way() == Way.NETHER;
        this.start = Math.hypot(to.x - mc.player.getX(), to.z - mc.player.getZ());
        this.inNether = mc.level.dimension() == Level.NETHER;
        this.leg = this.next(mc);
    }

    Component text() { return this.leg.text(); }

    Vec3 goal() { return this.leg.goal() == null ? null : Vec3.atBottomCenterOf(this.leg.goal()); }

    static void tick(Minecraft mc) {
        if (now == null) return;
        if (mc.player == null || mc.level == null) {
            now = null;
            return;
        }
        now.update(mc);
    }

    private void update(Minecraft mc) {
        this.ticks++;
        if (this.ticks % 10 == 1) {
            this.leg = this.next(mc);
            this.measure(mc);
            if (this.arrived(mc)) return;
        }
        BlockPos goal = this.leg.goal();
        if (goal == null) {
            this.path = this.edges = List.of();
            this.finder = null;
            return;
        }
        boolean near = goal.distToCenterSqr(mc.player.getX(), goal.getY(), mc.player.getZ()) < 40 * 40;
        if (this.way.ground || near && !mc.player.isFallFlying()) this.search(mc, goal);
        else {
            Vec3 from = mc.player.position().add(0, 0.6, 0), end = Vec3.atBottomCenterOf(goal);
            double far = Math.min(1, 90 / Math.max(1, from.distanceTo(end)));
            double y = this.leg.anyHeight() || this.way == Way.ELYTRA ? from.y : end.y;
            this.edges = this.path = List.of(from, new Vec3(from.x + (end.x - from.x) * far, from.y + (y - from.y) * far, from.z + (end.z - from.z) * far));
            this.finder = null;
        }
        if (FastestWay.config.line) this.draw(mc, goal);
    }

    // ---------------------------------------------------------------- where to go next

    private Leg next(Minecraft mc) {
        BlockPos me = mc.player.blockPosition();
        boolean here = mc.level.dimension().identifier().toString().equals(this.to.dimension);
        boolean inNether = mc.level.dimension() == Level.NETHER;
        double left = Math.hypot(this.to.x - mc.player.getX(), this.to.z - mc.player.getZ());
        boolean direct = here && (!this.nether || inNether || left < 200 || this.inNether && left < this.start / 2);
        this.inNether |= inNether;
        if (direct) return new Leg(new BlockPos(this.to.x, this.to.y == null ? this.ground(mc.level, this.to.x, this.to.z, me.getY()) : this.to.y, this.to.z), this.to.y == null, true, Component.translatable("fastestway.step.go"));
        if (!inNether) {
            if (this.nether && here) this.inNether = false;
            BlockPos portal = Portals.near(me, 200);
            return portal != null ? new Leg(portal, false, false, Component.translatable("fastestway.step.portal")) : new Leg(null, false, false, Component.translatable("fastestway.step.build"));
        }
        int x = Math.floorDiv(this.to.x, 8), z = Math.floorDiv(this.to.z, 8);
        BlockPos spot = new BlockPos(x, me.getY(), z), portal = Portals.near(spot, 40);
        if (portal != null && Math.hypot(portal.getX() - x, portal.getZ() - z) < 14) return new Leg(portal, false, false, Component.translatable("fastestway.step.portal"));
        if (Math.hypot(me.getX() - x, me.getZ() - z) < 5) return new Leg(null, false, false, Component.translatable("fastestway.step.build"));
        return new Leg(spot, true, false, Component.translatable("fastestway.step.nether", x, z, x >> 4, z >> 4));
    }

    private int ground(Level level, int x, int z, int normal) { return level.hasChunk(x >> 4, z >> 4) && !level.dimensionType().hasCeiling() ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) : normal; }

    /** How far it still is, and how long it takes. */
    private void measure(Minecraft mc) {
        this.distance = this.leg.goal() == null ? 0 : Math.hypot(this.leg.goal().getX() + 0.5 - mc.player.getX(), this.leg.goal().getZ() + 0.5 - mc.player.getZ());
        this.seconds = 0;
        for (Router.Route route : Router.routes(mc, this.to)) if (this.leg.last() ? route.way() == this.way : route.way() == Way.NETHER && (route.inside() == this.way || this.nether)) this.seconds = route.seconds();
    }

    private boolean arrived(Minecraft mc) {
        boolean inside = this.to.chunk && mc.player.getBlockX() >> 4 == this.to.chunkX() && mc.player.getBlockZ() >> 4 == this.to.chunkZ();
        if (!this.leg.last() || this.distance > 3 && !inside || this.to.y != null && Math.abs(this.to.y - mc.player.getY()) > 5) return false;
        now = null;
        mc.player.sendOverlayMessage(Component.translatable("fastestway.there").withColor(0xFF7FE05A));
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.4F, 0.5F));
        return true;
    }

    // ---------------------------------------------------------------- the line on the ground

    private void search(Minecraft mc, BlockPos goal) {
        if (this.finder != null) {
            if (this.finder.work(3_000_000)) {
                List<Vec3> points = new ArrayList<>();
                for (BlockPos pos : this.finder.path()) points.add(new Vec3(pos.getX() + 0.5, pos.getY() + this.finder.height(pos), pos.getZ() + 0.5));
                this.edges = edges(points);
                this.path = points;
                this.pathGoal = this.finderGoal;
                this.complete = this.finder.complete();
                this.finder = null;
                this.wait = 30;
            }
            return;
        }
        if (this.wait-- > 0 && goal.equals(this.pathGoal)) return;
        int at = this.nearest(mc.player.position());
        boolean lost = at < 0 || this.path.get(at).distanceToSqr(mc.player.position()) > 5 * 5;
        if (lost || !goal.equals(this.pathGoal) || !this.complete && at > this.path.size() / 3 || this.wait < -100) {
            this.finder = new PathFinder(mc.level, mc.player.blockPosition(), goal.getX(), this.leg.anyHeight() ? null : (Integer) goal.getY(), goal.getZ());
            this.finderGoal = goal;
        }
    }

    private int nearest(Vec3 me) { return nearest(this.path, me); }

    private static int nearest(List<Vec3> path, Vec3 me) {
        int best = -1;
        for (int i = 0; i < path.size(); i++) if (best < 0 || path.get(i).distanceToSqr(me) < path.get(best).distanceToSqr(me)) best = i;
        return best;
    }

    /** The same line for drawing: when it goes up or down, it follows the side of the block instead of going through it. */
    private static List<Vec3> edges(List<Vec3> path) {
        List<Vec3> line = new ArrayList<>();
        for (int i = 0; i < path.size(); i++) {
            Vec3 b = path.get(i), a = i == 0 ? b : path.get(i - 1);
            double wide = Math.hypot(b.x - a.x, b.z - a.z);
            if (Math.abs(b.y - a.y) > 0.3 && wide > 0.1 && wide < 1.6) {
                double part = b.y > a.y ? 0.44 : 0.56; // a bit in front of the block
                Vec3 side = new Vec3(a.x + (b.x - a.x) * part, 0, a.z + (b.z - a.z) * part);
                line.add(new Vec3(side.x, a.y, side.z));
                line.add(new Vec3(side.x, b.y, side.z));
            }
            line.add(b);
        }
        return line;
    }

    private void draw(Minecraft mc, BlockPos goal) {
        List<Vec3> path = this.edges;
        int from = path.size() == 2 ? 0 : Math.max(0, nearest(path, mc.player.position()));
        double along = 0, light = (this.ticks * 0.45) % 7;
        for (int i = from; i + 1 < path.size() && along < 110; i++) {
            Vec3 a = path.get(i), b = path.get(i + 1);
            this.line(a, b, 0xFF2FB9FF, 9);
            double length = a.distanceTo(b);
            for (double spot = light - along % 7; spot < length; spot += 7) { // little lights that run in the right direction
                if (spot < 0) continue;
                Vec3 step = b.subtract(a).scale(1 / length);
                this.line(a.add(step.scale(spot)), a.add(step.scale(Math.min(length, spot + 0.9))), 0xFFFFFFFF, 12);
            }
            along += length;
        }
        if (mc.level.hasChunk(goal.getX() >> 4, goal.getZ() >> 4)) this.line(Vec3.atBottomCenterOf(goal), Vec3.atBottomCenterOf(goal).add(0, 80, 0), 0xB07FE05A, 12);
    }

    private void line(Vec3 a, Vec3 b, int color, float width) {
        GizmoProperties line = Gizmos.line(a, b, color, width);
        if (FastestWay.config.walls) line.setAlwaysOnTop();
    }
}
