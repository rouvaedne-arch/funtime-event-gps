package com.rouvaedne.eventgps;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

final class GpsUi {
    static final int BG = 0xF21B1F27;
    static final int CARD = 0xFF232833;
    static final int FIELD = 0xFF2B313E;
    static final int FIELD_FOCUS = 0xFF363E4F;
    static final int BORDER = 0xFF5D6678;
    static final int LINE = 0xFF3E4656;
    static final int HOVER = 0xFF3C4456;
    static final int WHITE = 0xFFF4F6FA;
    static final int SILVER = 0xFFD0D6E2;
    static final int SUB = 0xFF9BA4B5;
    static final int MUTED = 0xFF727C8E;
    static final int DARK = 0xFF15181F;

    static final String BOLD = "bold";
    static final String MEDIUM = "medium";

    static void begin(GuiGraphicsExtractor g, int originX, int originY) {
        float guiScale = (float) Minecraft.getInstance().getWindow().getGuiScale();
        g.pose().pushMatrix();
        g.pose().scale(1f / guiScale, 1f / guiScale);
        g.pose().translate(originX, originY);
    }

    static void end(GuiGraphicsExtractor g) {
        g.pose().popMatrix();
    }

    static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    static void fill(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int color) {
        g.fill(x1, y1, x2, y2, color);
    }

    static int alpha(int color, float factor) {
        int a = Math.round((color >>> 24) * factor);
        return (a << 24) | (color & 0xFFFFFF);
    }

    private static Identifier tex(String name) {
        return Identifier.fromNamespaceAndPath("funtimeeventgps", "textures/" + name + ".png");
    }

    private static void part(GuiGraphicsExtractor g, Identifier id, int x, int y, int w, int h,
                             int u, int v, int uw, int vh, int size, int color) {
        if (w <= 0 || h <= 0) return;
        g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, (float) u, (float) v, w, h, uw, vh, size, size, color);
    }

    static void round(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
        int left = x, top = y, right = x + w, bottom = y + h;
        int rad = Math.min(r, Math.min(w, h) / 2);
        if (rad <= 0) {
            g.fill(left, top, right, bottom, color);
            return;
        }
        Identifier id = tex("circle32");
        part(g, id, left, top, rad, rad, 0, 0, 32, 32, 64, color);
        part(g, id, right - rad, top, rad, rad, 32, 0, 32, 32, 64, color);
        part(g, id, left, bottom - rad, rad, rad, 0, 32, 32, 32, 64, color);
        part(g, id, right - rad, bottom - rad, rad, rad, 32, 32, 32, 32, 64, color);
        g.fill(left + rad, top, right - rad, top + rad, color);
        g.fill(left, top + rad, right, bottom - rad, color);
        g.fill(left + rad, bottom - rad, right - rad, bottom, color);
    }

    static void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int border, int fill) {
        round(g, x, y, w, h, r, border);
        round(g, x + 1, y + 1, w - 2, h - 2, Math.max(0, r - 1), fill);
    }

    static void glow(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int size, int glowColor) {
        int outer = size;
        int inner = Math.min(Math.max(r, size), Math.min(w, h) / 2);
        int left = x, top = y, right = x + w, bottom = y + h;
        int[] xs = {left - outer, left + inner, right - inner, right + outer};
        int[] ys = {top - outer, top + inner, bottom - inner, bottom + outer};
        int[] uv = {0, 64, 128, 192};
        Identifier id = tex("glow");
        int color = alpha(glowColor, 0.20f);
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                if (i == 1 && j == 1) continue;
                part(g, id, xs[i], ys[j], xs[i + 1] - xs[i], ys[j + 1] - ys[j],
                        uv[i], uv[j], 64, 64, 192, color);
            }
        }
    }

    private static Component styled(String text, String face, int fontSize) {
        FontDescription desc = new FontDescription.Resource(
                Identifier.fromNamespaceAndPath("funtimeeventgps", face + "_" + fontSize));
        return Component.literal(text).withStyle(Style.EMPTY.withFont(desc));
    }

    static int width(String text, String face, int fontSize) {
        return Minecraft.getInstance().font.width(styled(text, face, fontSize));
    }

    // Bitmap provider places baseline at (y + 7); our glyphs have baseline at cell y=14 (15px) or y=16 (17px)
    // and cap-height ~11px (15px) or ~13px (17px), so optical center is at y + 1.5 (15px) or y + 0.5 (17px).
    static void text(GuiGraphicsExtractor g, String text, int x, int cy, String face, int fontSize, int color) {
        int y = cy - (fontSize >= 17 ? 1 : 2);
        g.text(Minecraft.getInstance().font, styled(text, face, fontSize), x, y, color, false);
    }

    static void centered(GuiGraphicsExtractor g, String text, int cx, int cy, String face, int fontSize, int color) {
        text(g, text, cx - width(text, face, fontSize) / 2, cy, face, fontSize, color);
    }

    static String trim(String text, String face, int fontSize, int maxWidth) {
        if (width(text, face, fontSize) <= maxWidth) return text;
        String t = text;
        while (t.length() > 1 && width(t + "...", face, fontSize) > maxWidth) {
            t = t.substring(0, t.length() - 1);
        }
        return t + "...";
    }

    static void icon(GuiGraphicsExtractor g, String texName, int x, int y, int size, int tint) {
        g.blit(RenderPipelines.GUI_TEXTURED, tex(texName), x, y, 0f, 0f,
                size, size, size, size, size, size, tint);
    }
}
