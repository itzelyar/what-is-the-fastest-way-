package com.fastestway;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Finds the best way over the ground (A*): around walls and lava, up and down hills, over small gaps, through water and up ladders. It works a
 * few milliseconds in every tick, so the game doesn't stop. When the goal is too far away, the way goes as far as you can see.
 */
final class PathFinder {
    private static final int LIMIT = 22000, FALL = 3;
    private static final byte SOLID = 1, FREE = 2, WATER = 3, CLIMB = 4, BAD = 5, LOW = 6, TALL = 7, UNKNOWN = 8;
    private static final Set<Block> DANGER = Set.of(Blocks.CACTUS, Blocks.SWEET_BERRY_BUSH, Blocks.WITHER_ROSE, Blocks.POWDER_SNOW, Blocks.CAMPFIRE, Blocks.SOUL_CAMPFIRE, Blocks.MAGMA_BLOCK, Blocks.COBWEB, Blocks.POINTED_DRIPSTONE);

    private static final class Node implements Comparable<Node> {
        final int x, y, z;
        Node from;
        double cost = Double.MAX_VALUE, total;
        boolean done;

        Node(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        @Override
        public int compareTo(Node other) { return Double.compare(this.total, other.total); }
    }

    private final Level level;
    private final int goalX, goalZ;
    private final Integer goalY;
    private final Long2ObjectOpenHashMap<Node> nodes = new Long2ObjectOpenHashMap<>();
    private final Long2ByteOpenHashMap blocks = new Long2ByteOpenHashMap();
    private final PriorityQueue<Node> open = new PriorityQueue<>();
    private final BlockPos.MutableBlockPos spot = new BlockPos.MutableBlockPos();
    private Node best, end;
    private double bestScore = Double.MAX_VALUE;
    private boolean finished;

    PathFinder(Level level, BlockPos start, int goalX, Integer goalY, int goalZ) {
        this.level = level;
        this.goalX = goalX;
        this.goalY = goalY;
        this.goalZ = goalZ;
        BlockPos from = start;
        for (int i = 0; i < 24 && !this.stand(from.getX(), from.getY(), from.getZ()); i++) from = from.below(); // you are in the air
        if (!this.stand(from.getX(), from.getY(), from.getZ())) from = start;
        Node first = this.node(from.getX(), from.getY(), from.getZ());
        first.cost = 0;
        first.total = this.guess(first);
        this.open.add(first);
        this.best = first;
    }

    /** @return true when it is ready */
    boolean work(long nanos) {
        long stop = System.nanoTime() + nanos;
        int count = 0;
        while (!this.finished) {
            if ((++count & 63) == 0 && System.nanoTime() > stop) return false;
            Node node = this.open.poll();
            if (node == null || this.nodes.size() > LIMIT) {
                this.finished = true;
                break;
            }
            if (node.done) continue;
            node.done = true;
            double left = this.guess(node), score = left + node.cost * 0.08;
            if (score < this.bestScore) {
                this.bestScore = score;
                this.best = node;
            }
            if (Math.abs(node.x - this.goalX) <= 1 && Math.abs(node.z - this.goalZ) <= 1 && (this.goalY == null || Math.abs(node.y - this.goalY) <= 2)) {
                this.end = node;
                this.finished = true;
                break;
            }
            this.next(node);
        }
        return true;
    }

    /** It goes all the way to the goal, not only as far as you can see. */
    boolean complete() { return this.end != null; }

    List<BlockPos> path() {
        List<BlockPos> path = new ArrayList<>();
        for (Node node = this.end != null ? this.end : this.best; node != null; node = node.from) path.add(new BlockPos(node.x, node.y, node.z));
        Collections.reverse(path);
        return path;
    }

    private double guess(Node node) {
        int dx = Math.abs(node.x - this.goalX), dz = Math.abs(node.z - this.goalZ);
        return Math.max(dx, dz) + 0.414 * Math.min(dx, dz) + (this.goalY == null ? 0 : Math.abs(node.y - this.goalY) * 0.7);
    }

    private void next(Node n) {
        byte here = this.look(n.x, n.y, n.z);
        boolean jump = this.open(n.x, n.y + 2, n.z);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                boolean corner = dx != 0 && dz != 0;
                int x = n.x + dx, z = n.z + dz;
                if (corner && !(this.body(n.x + dx, n.y, n.z) && this.body(n.x, n.y, n.z + dz))) continue;
                double far = corner ? 1.414 : 1;
                if (this.stand(x, n.y, z)) {
                    this.reach(n, x, n.y, z, far);
                    continue;
                }
                if (this.body(x, n.y, z)) { // no floor: down, or over the gap
                    for (int down = 1; down <= FALL + 1; down++) {
                        if (this.stand(x, n.y - down, z)) {
                            if (down <= FALL || this.look(x, n.y - down, z) == WATER) this.reach(n, x, n.y - down, z, far + 0.2 * down);
                            break;
                        }
                        if (!this.open(x, n.y - down, z)) break;
                    }
                    if (!corner && jump && here != WATER) {
                        for (int over = 2; over <= 4; over++) {
                            int gx = n.x + dx * over, gz = n.z + dz * over;
                            if (!this.body(gx, n.y, gz) || !this.open(gx, n.y + 2, gz)) break;
                            if (this.stand(gx, n.y, gz)) {
                                this.reach(n, gx, n.y, gz, over + 0.8);
                                break;
                            }
                            if (over <= 3 && this.stand(gx, n.y - 1, gz)) {
                                this.reach(n, gx, n.y - 1, gz, over + 0.8);
                                break;
                            }
                        }
                    }
                } else if (!corner && jump && this.stand(x, n.y + 1, z)) {
                    this.reach(n, x, n.y + 1, z, far + 0.5);
                }
            }
        }
        if (here == WATER || here == CLIMB) {
            if (this.stand(n.x, n.y + 1, n.z)) this.reach(n, n.x, n.y + 1, n.z, here == CLIMB ? 2.4 : 1.2);
            if (this.look(n.x, n.y - 1, n.z) == here) this.reach(n, n.x, n.y - 1, n.z, 1.2);
        } else if (this.look(n.x, n.y - 1, n.z) == CLIMB) this.reach(n, n.x, n.y - 1, n.z, 1.5);
    }

    private void reach(Node from, int x, int y, int z, double cost) {
        Node to = this.node(x, y, z);
        if (to.done) return;
        if (this.look(x, y, z) == WATER) cost *= 1.5;
        if (this.look(x + 1, y, z) == BAD || this.look(x - 1, y, z) == BAD || this.look(x, y, z + 1) == BAD || this.look(x, y, z - 1) == BAD) cost += 3; // not next to lava
        if (from.cost + cost >= to.cost) return;
        to.cost = from.cost + cost;
        to.from = from;
        to.total = to.cost + this.guess(to) * 1.05;
        this.open.add(to);
    }

    private Node node(int x, int y, int z) {
        long key = BlockPos.asLong(x, y, z);
        Node node = this.nodes.get(key);
        if (node == null) this.nodes.put(key, node = new Node(x, y, z));
        return node;
    }

    /** You can be here: your body fits, and there is a floor, water or a ladder. */
    private boolean stand(int x, int y, int z) {
        if (!this.body(x, y, z)) return false;
        byte feet = this.look(x, y, z);
        return feet == WATER || feet == CLIMB || feet == LOW || this.look(x, y - 1, z) == SOLID;
    }

    private boolean body(int x, int y, int z) {
        byte feet = this.look(x, y, z);
        return (feet == FREE || feet == WATER || feet == CLIMB || feet == LOW) && this.open(x, y + 1, z);
    }

    private boolean open(int x, int y, int z) {
        byte block = this.look(x, y, z);
        return block == FREE || block == WATER || block == CLIMB;
    }

    private byte look(int x, int y, int z) {
        long key = BlockPos.asLong(x, y, z);
        byte known = this.blocks.get(key);
        if (known == 0) this.blocks.put(key, known = this.see(x, y, z));
        return known;
    }

    private byte see(int x, int y, int z) {
        if (!this.level.hasChunk(x >> 4, z >> 4)) return UNKNOWN;
        BlockState state = this.level.getBlockState(this.spot.set(x, y, z));
        if (state.isAir()) return FREE;
        if (state.getFluidState().is(FluidTags.LAVA) || state.is(BlockTags.FIRE) || DANGER.contains(state.getBlock())) return BAD;
        if (state.is(BlockTags.CLIMBABLE)) return CLIMB;
        if (state.is(BlockTags.WOODEN_DOORS) || state.getBlock() instanceof FenceGateBlock) return FREE; // you can open them
        VoxelShape shape = state.getCollisionShape(this.level, this.spot);
        if (shape.isEmpty()) return state.getFluidState().is(FluidTags.WATER) ? WATER : FREE;
        double top = shape.max(Direction.Axis.Y);
        return top <= 0.6 ? LOW : top > 1.01 ? TALL : SOLID;
    }

    /** How high the line has to be above the lower side of this block. */
    double height(BlockPos pos) {
        byte block = this.look(pos.getX(), pos.getY(), pos.getZ());
        return block == LOW ? 0.65 : block == WATER ? 0.95 : 0.15;
    }
}
