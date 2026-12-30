package com.fastestway;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** The small box with the arrow, the distance and the time. */
final class Hud {
    private Hud() {}

    static void draw(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        Guide guide = Guide.now;
        if (guide == null || mc.player == null || mc.gui.screen() != null) return;
        Font font = mc.font;
        Vec3 goal = guide.goal();
        String name = !guide.to.name.isEmpty() ? guide.to.name : guide.to.chunk ? Component.translatable("fastestway.chunk", guide.to.chunkX(), guide.to.chunkZ()).getString() : guide.to.spot();
        String far = goal == null ? "" : Router.distance(guide.distance).getString();
        String line = (guide.seconds > 0 ? Router.time(guide.seconds) + "  " : "") + guide.way.title().getString();
        String step = guide.text().getString();
        int wide = Math.max(Math.max(font.width(name), font.width(far)), Math.max(font.width(line), font.width(step))) + 34, more = goal == null ? 0 : 11, high = 38 + more;
        int x = switch (FastestWay.config.corner) {
            case LEFT -> 4;
            case MIDDLE -> (g.guiWidth() - wide) / 2;
            case RIGHT -> g.guiWidth() - wide - 4;
        }, y = 4;
        g.fill(x, y, x + wide, y + high, 0xB0101318);
        g.fill(x, y, x + 2, y + high, 0xFF2FB9FF);
        g.text(font, name, x + 28, y + 5, 0xFFFFFFFF, false);
        g.text(font, far, x + 28, y + 16, 0xFFFFFFFF, false);
        g.text(font, line, x + 28, y + 16 + more, 0xFF7FE05A, false);
        g.text(font, step, x + 28, y + 27 + more, 0xFFB4BCC8, false);
        if (goal == null) {
            g.item(guide.way.icon.getDefaultInstance(), x + 7, y + 11);
            return;
        }
        double angle = Math.toDegrees(Math.atan2(goal.z - mc.player.getZ(), goal.x - mc.player.getX())) - 90;
        g.pose().pushMatrix();
        g.pose().translate(x + 15, y + high / 2F);
        g.pose().rotate((float) Math.toRadians(Mth.wrapDegrees(angle - mc.player.getYRot())));
        arrow(g, 1, 0xFF0B2A3C);
        arrow(g, 0, 0xFF2FB9FF);
        g.pose().popMatrix();
    }

    /** An arrow that points up, made of lines. */
    private static void arrow(GuiGraphicsExtractor g, int more, int color) {
        for (int i = 0; i < 8; i++) g.fill(-i - more, i - 9 - more, i + 1 + more, i - 8 + more, color);
        g.fill(-2 - more, -1 - more, 3 + more, 8 + more, color);
    }
}
