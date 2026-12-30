package com.fastestway;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** Knows the Nether portals around you. */
final class Portals {
    private static final int AROUND = 12;
    private static List<BlockPos> found = List.of();
    private static Level level;
    private static long next;

    private Portals() {}

    /** The nearest portal, or null. */
    static BlockPos near(BlockPos from, int blocks) {
        look();
        BlockPos best = null;
        for (BlockPos portal : found) if (portal.closerThan(from, blocks) && (best == null || portal.distSqr(from) < best.distSqr(from))) best = portal;
        return best;
    }

    /** Looks at all chunks around you, every five seconds. A chunk knows by itself if it has a portal, so this is very fast. */
    private static void look() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.level == level && System.currentTimeMillis() < next) return;
        level = mc.level;
        next = System.currentTimeMillis() + 5000;
        List<BlockPos> all = new ArrayList<>();
        int cx = mc.player.getBlockX() >> 4, cz = mc.player.getBlockZ() >> 4;
        for (int x = cx - AROUND; x <= cx + AROUND; x++) {
            for (int z = cz - AROUND; z <= cz + AROUND; z++) {
                if (!level.hasChunk(x, z)) continue;
                LevelChunk chunk = level.getChunk(x, z);
                LevelChunkSection[] sections = chunk.getSections();
                for (int i = 0; i < sections.length; i++) {
                    if (sections[i].hasOnlyAir() || !sections[i].maybeHas(state -> state.is(Blocks.NETHER_PORTAL))) continue;
                    int bottom = SectionPos.sectionToBlockCoord(level.getSectionYFromSectionIndex(i));
                    for (int j = 0; j < 4096; j++) {
                        int bx = j & 15, by = j >> 8, bz = j >> 4 & 15;
                        if (!sections[i].getBlockState(bx, by, bz).is(Blocks.NETHER_PORTAL)) continue;
                        BlockPos spot = new BlockPos((x << 4) + bx, bottom + by, (z << 4) + bz);
                        if (!level.getBlockState(spot.below()).is(Blocks.NETHER_PORTAL)) all.add(spot); // the lowest one
                    }
                }
            }
        }
        found = all;
    }
}
