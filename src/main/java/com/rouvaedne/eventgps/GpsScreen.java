package com.rouvaedne.eventgps;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.lang.reflect.Method;
import java.util.List;

final class GpsScreen extends Screen {
    private static final int W = 700;
    private static final int H = 472;
    private static final int ROWS_PER_PAGE = 5;

    private static final String[] PRESET_LABELS = {"Метка", "Маяк", "Аирдроп", "Метеор", "Вулкан", "Мистик", "Гейзер"};
    private static final String[] PRESET_FULL = {
            "Метка", "Маяк убийца", "Аирдроп", "Метеоритный дождь", "Вулкан", "Мистический сундук", "Гейзер"
    };
    private static final String[] PRESET_ICONS = {"pin", "beacon", "airdrop", "meteor", "volcano", "mystic", "geyser"};

    private static final String[] TOGGLE_LABELS = {"Авто-ивент", "/event 15с", "3D-метки", "Стрелки", "Звук"};

    private static int winOffsetX = 0;
    private static int winOffsetY = 0;

    private boolean dragging = false;
    private double grabX, grabY;

    private EditBox nameBox;
    private EditBox xBox;
    private EditBox yBox;
    private EditBox zBox;

    private String savedName = "Метка";
    private String savedX = "0";
    private String savedY = "70";
    private String savedZ = "0";

    private int editingId = -1;
    private int selectedPreset = 0;
    private int page = 0;
    private String statusMsg = "";
    private long statusUntil = 0L;

    GpsScreen() {
        super(Component.literal("FunTime Event GPS"));
        fillCurrentCoords();
    }

    @Override
    protected void init() {
        super.init();
        nameBox = makeBox(savedName, 22, false);
        xBox = makeBox(savedX, 7, true);
        yBox = makeBox(savedY, 5, true);
        zBox = makeBox(savedZ, 7, true);
    }

    private EditBox makeBox(String initial, int maxLen, boolean numericOnly) {
        EditBox box = new EditBox(this.font, -1000, -1000, 100, 20, Component.empty());
        box.setMaxLength(maxLen);
        box.setBordered(false);
        box.setValue(initial);
        box.setResponder(v -> {
            if (numericOnly && !v.isEmpty() && !v.equals("-") && !v.matches("-?\\d+")) {
                boolean neg = v.startsWith("-");
                String cleaned = (neg ? "-" : "") + v.replaceAll("[^0-9]", "");
                if (!cleaned.equals(v)) {
                    box.setValue(cleaned);
                    return;
                }
            }
            syncSaved();
        });
        addWidget(box);
        return box;
    }

    private void syncSaved() {
        if (nameBox != null) savedName = nameBox.getValue();
        if (xBox != null) savedX = xBox.getValue();
        if (yBox != null) savedY = yBox.getValue();
        if (zBox != null) savedZ = zBox.getValue();
    }

    private void setBoxValues(String name, String x, String y, String z) {
        if (name != null) {
            savedName = name;
            if (nameBox != null) nameBox.setValue(name);
        }
        if (x != null) {
            savedX = x;
            if (xBox != null) xBox.setValue(x);
        }
        if (y != null) {
            savedY = y;
            if (yBox != null) yBox.setValue(y);
        }
        if (z != null) {
            savedZ = z;
            if (zBox != null) zBox.setValue(z);
        }
    }

    private void focusBox(EditBox target) {
        EditBox[] all = {nameBox, xBox, yBox, zBox};
        for (EditBox b : all) {
            if (b != null) b.setFocused(b == target);
        }
        setFocused(target);
        if (target != null) {
            try {
                Method end = target.getClass().getMethod("moveCursorToEnd", boolean.class);
                end.invoke(target, false);
                Method hi = target.getClass().getMethod("setHighlightPos", int.class);
                hi.invoke(target, 0);
            } catch (Throwable ignored) {}
        }
    }

    private boolean isAnyBoxFocused() {
        return (nameBox != null && nameBox.isFocused())
                || (xBox != null && xBox.isFocused())
                || (yBox != null && yBox.isFocused())
                || (zBox != null && zBox.isFocused());
    }

    private void fillCurrentCoords() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            setBoxValues(null,
                    Integer.toString((int) Math.floor(mc.player.getX())),
                    Integer.toString((int) Math.floor(mc.player.getY())),
                    Integer.toString((int) Math.floor(mc.player.getZ())));
        }
    }

    private void showStatus(String msg) {
        statusMsg = msg;
        statusUntil = System.currentTimeMillis() + 3000L;
    }

    private static float guiScale() {
        return (float) Minecraft.getInstance().getWindow().getGuiScale();
    }

    private int originX() {
        int sw = Math.round(width * guiScale());
        return (sw - W) / 2 + winOffsetX;
    }

    private int originY() {
        int sh = Math.round(height * guiScale());
        return (sh - H) / 2 + winOffsetY;
    }

    private double lx(double mouse) {
        return mouse * guiScale() - originX();
    }

    private double ly(double mouse) {
        return mouse * guiScale() - originY();
    }

    private int[] toggleWidths() {
        int avail = W - 36 - 8 * 4;
        int[] widths = new int[5];
        int sum = 0;
        for (int i = 0; i < 5; i++) {
            widths[i] = GpsUi.width(TOGGLE_LABELS[i], GpsUi.MEDIUM, 14) + 32;
            sum += widths[i];
        }
        int extra = Math.max(0, (avail - sum) / 5);
        for (int i = 0; i < 5; i++) {
            widths[i] += extra;
        }
        return widths;
    }

    private boolean toggleState(int idx) {
        return switch (idx) {
            case 0 -> GpsStore.autoEvents;
            case 1 -> GpsStore.autoEventDelay;
            case 2 -> GpsStore.show3dMarkers;
            case 3 -> GpsStore.showEdgeArrows;
            default -> GpsStore.soundAlert;
        };
    }

    private void flipToggle(int idx) {
        switch (idx) {
            case 0 -> GpsStore.autoEvents = !GpsStore.autoEvents;
            case 1 -> GpsStore.autoEventDelay = !GpsStore.autoEventDelay;
            case 2 -> GpsStore.show3dMarkers = !GpsStore.show3dMarkers;
            case 3 -> GpsStore.showEdgeArrows = !GpsStore.showEdgeArrows;
            case 4 -> GpsStore.soundAlert = !GpsStore.soundAlert;
        }
        GpsStore.save();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        g.fill(0, 0, width, height, 0x72000000);

        int ox = originX();
        int oy = originY();
        int mx = (int) lx(mouseX);
        int my = (int) ly(mouseY);

        GpsUi.begin(g, ox, oy);

        GpsUi.glow(g, 0, 0, W, H, 16, 16, GpsUi.SILVER);
        GpsUi.round(g, 0, 0, W, H, 16, GpsUi.BORDER);
        GpsUi.round(g, 1, 1, W - 2, H - 2, 15, GpsUi.BG);

        // Header
        GpsUi.icon(g, "logo", 18, 12, 32, 0xFFFFFFFF);
        GpsUi.text(g, "FUNTIME EVENT GPS", 60, 20, GpsUi.BOLD, 17, GpsUi.WHITE);

        String subText = "Метки ивентов FunTime";
        int subColor = GpsUi.SUB;
        if (!GpsStore.upcomingEventName.isEmpty()) {
            long rem = (GpsStore.upcomingEventStartsAtMs - System.currentTimeMillis()) / 1000L;
            if (rem > 0) {
                subText = String.format("Следующий: %s • %d:%02d", GpsStore.upcomingEventName, rem / 60L, rem % 60L);
            } else {
                subText = "Ближайший ивент: " + GpsStore.upcomingEventName;
            }
            subColor = GpsUi.WHITE;
        }
        GpsUi.text(g, subText, 60, 40, GpsUi.MEDIUM, 14, subColor);

        boolean hoverClose = GpsUi.inside(mx, my, W - 44, 15, 28, 28);
        GpsUi.box(g, W - 44, 15, 28, 28, 14, hoverClose ? GpsUi.WHITE : GpsUi.LINE, hoverClose ? GpsUi.HOVER : GpsUi.CARD);
        GpsUi.centered(g, "X", W - 30, 29, GpsUi.BOLD, 14, hoverClose ? GpsUi.WHITE : GpsUi.SUB);

        GpsUi.fill(g, 1, 56, W - 1, 57, GpsUi.LINE);

        // Row 1: 5 non-overlapping Toggle Pills
        int ty = 66;
        int tx = 18;
        int[] tWidths = toggleWidths();
        for (int i = 0; i < 5; i++) {
            drawToggle(g, tx, ty, tWidths[i], TOGGLE_LABELS[i], toggleState(i), mx, my);
            tx += tWidths[i] + 8;
        }

        // Row 2: Create / Edit Waypoint Card
        int addY = 104;
        GpsUi.box(g, 18, addY, W - 36, 120, 12, editingId > 0 ? GpsUi.WHITE : GpsUi.LINE, GpsUi.CARD);

        int tileW = 86;
        int tileH = 54;
        int tileGap = 7;
        int tileX = 28;
        int tileY = addY + 10;
        for (int i = 0; i < PRESET_LABELS.length; i++) {
            boolean sel = (i == selectedPreset);
            boolean hov = GpsUi.inside(mx, my, tileX, tileY, tileW, tileH);
            GpsUi.box(g, tileX, tileY, tileW, tileH, 9,
                    sel ? GpsUi.WHITE : (hov ? GpsUi.BORDER : GpsUi.LINE),
                    sel ? GpsUi.FIELD_FOCUS : GpsUi.FIELD);
            GpsUi.icon(g, "ev_" + PRESET_ICONS[i], tileX + (tileW - 20) / 2, tileY + 8, 20,
                    sel ? 0xFFFFFFFF : 0xFFD0D6E2);
            GpsUi.centered(g, PRESET_LABELS[i], tileX + tileW / 2, tileY + 41, GpsUi.MEDIUM, 14,
                    sel ? GpsUi.WHITE : GpsUi.SUB);
            tileX += tileW + tileGap;
        }

        // Input fields row
        int fy = addY + 76;
        drawField(g, 28, fy, 176, "Имя", nameBox);
        drawField(g, 210, fy, 78, "X", xBox);
        drawField(g, 294, fy, 64, "Y", yBox);
        drawField(g, 364, fy, 78, "Z", zBox);

        drawBtn(g, 450, fy, 62, 32, "Здесь", GpsUi.FIELD, GpsUi.LINE, GpsUi.SUB, mx, my);
        drawBtn(g, 518, fy, 66, 32, "Буфер", GpsUi.FIELD, GpsUi.LINE, GpsUi.SUB, mx, my);

        String saveLabel = editingId > 0 ? "Сохр." : "+ Метка";
        boolean hovAdd = GpsUi.inside(mx, my, 590, fy, 82, 32);
        GpsUi.box(g, 590, fy, 82, 32, 8, GpsUi.WHITE, hovAdd ? GpsUi.SILVER : GpsUi.WHITE);
        GpsUi.centered(g, saveLabel, 631, fy + 16, GpsUi.BOLD, 14, GpsUi.DARK);

        // Row 3: Active Waypoints List
        int listY = 234;
        List<GpsStore.Waypoint> list = GpsStore.WAYPOINTS;
        int totalPages = Math.max(1, (list.size() + ROWS_PER_PAGE - 1) / ROWS_PER_PAGE);
        if (page >= totalPages) page = totalPages - 1;

        String listHeader = editingId > 0
                ? "РЕДАКТИРОВАНИЕ МЕТКИ (Сохр. или Esc)"
                : "АКТИВНЫЕ МЕТКИ (" + list.size() + ")";
        GpsUi.text(g, listHeader, 22, listY + 8, GpsUi.BOLD, 14, editingId > 0 ? GpsUi.WHITE : GpsUi.SILVER);

        if (System.currentTimeMillis() < statusUntil && !statusMsg.isEmpty()) {
            int sw = GpsUi.width(statusMsg, GpsUi.MEDIUM, 14);
            GpsUi.text(g, statusMsg, W - 22 - sw, listY + 8, GpsUi.MEDIUM, 14, GpsUi.WHITE);
        }

        int rowY = listY + 24;
        if (list.isEmpty()) {
            GpsUi.box(g, 18, rowY, W - 36, 156, 12, GpsUi.LINE, GpsUi.CARD);
            GpsUi.centered(g, "Пока нет активных меток", W / 2, rowY + 62, GpsUi.BOLD, 17, GpsUi.SUB);
            GpsUi.centered(g, "Нажми «+ Метка» выше или дождись ивента / ответа /event delay",
                    W / 2, rowY + 88, GpsUi.MEDIUM, 14, GpsUi.MUTED);
        } else {
            int start = page * ROWS_PER_PAGE;
            int end = Math.min(list.size(), start + ROWS_PER_PAGE);
            long now = System.currentTimeMillis();
            for (int i = start; i < end; i++) {
                GpsStore.Waypoint wp = list.get(i);
                int ry = rowY + (i - start) * 32;
                boolean isEd = (wp.id == editingId);
                boolean hovRow = GpsUi.inside(mx, my, 18, ry, W - 36, 28);
                GpsUi.box(g, 18, ry, W - 36, 28, 8,
                        isEd ? GpsUi.WHITE : (hovRow ? GpsUi.BORDER : GpsUi.LINE),
                        wp.visible ? GpsUi.CARD : 0xFF171A21);

                GpsUi.icon(g, "ev_" + wp.iconKey, 24, ry + 4, 20, wp.visible ? 0xFFFFFFFF : 0x889BA4B5);
                String title = GpsUi.trim(wp.name, GpsUi.BOLD, 14, 195);
                GpsUi.text(g, title, 49, ry + 14, GpsUi.BOLD, 14, wp.visible ? GpsUi.WHITE : GpsUi.MUTED);

                String coords = wp.x + ", " + wp.y + ", " + wp.z;
                GpsUi.text(g, coords, 254, ry + 14, GpsUi.MEDIUM, 14, GpsUi.SUB);

                String distStr = distTo(wp);
                String timeStr = wp.timeLabel(now);
                String meta = timeStr.isEmpty() ? distStr : distStr + " • " + timeStr;
                GpsUi.text(g, meta, 405, ry + 14, GpsUi.MEDIUM, 14, GpsUi.SILVER);

                drawBtn(g, W - 172, ry + 3, 48, 22, "Изм.",
                        isEd ? GpsUi.FIELD_FOCUS : GpsUi.FIELD,
                        isEd ? GpsUi.WHITE : GpsUi.LINE,
                        isEd ? GpsUi.WHITE : GpsUi.SILVER, mx, my);

                drawBtn(g, W - 118, ry + 3, 58, 22, wp.visible ? "Видна" : "Скрыта",
                        wp.visible ? GpsUi.FIELD_FOCUS : GpsUi.FIELD,
                        wp.visible ? GpsUi.BORDER : GpsUi.LINE,
                        wp.visible ? GpsUi.WHITE : GpsUi.MUTED, mx, my);

                drawBtn(g, W - 56, ry + 3, 28, 22, "X",
                        GpsUi.FIELD, GpsUi.LINE, GpsUi.SUB, mx, my);
            }
        }

        // Footer
        GpsUi.fill(g, 1, H - 44, W - 1, H - 43, GpsUi.LINE);
        drawBtn(g, 18, H - 35, 144, 26, "Очистить ивенты", GpsUi.CARD, GpsUi.LINE, GpsUi.SUB, mx, my);
        drawBtn(g, 170, H - 35, 120, 26, "/event delay", GpsUi.CARD, GpsUi.BORDER, GpsUi.SILVER, mx, my);

        if (totalPages > 1) {
            drawBtn(g, W - 110, H - 35, 28, 26, "<", GpsUi.CARD, GpsUi.LINE, GpsUi.WHITE, mx, my);
            GpsUi.centered(g, (page + 1) + "/" + totalPages, W - 64, H - 22, GpsUi.MEDIUM, 14, GpsUi.SUB);
            drawBtn(g, W - 46, H - 35, 28, 26, ">", GpsUi.CARD, GpsUi.LINE, GpsUi.WHITE, mx, my);
        }

        GpsUi.end(g);
    }

    private String distTo(GpsStore.Waypoint wp) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return "";
        double d = Math.sqrt(
                Math.pow(wp.x - mc.player.getX(), 2)
                        + Math.pow(wp.y - mc.player.getY(), 2)
                        + Math.pow(wp.z - mc.player.getZ(), 2));
        return Math.round(d) + "м";
    }

    private void drawToggle(GuiGraphicsExtractor g, int x, int y, int w, String label, boolean on, int mx, int my) {
        boolean hov = GpsUi.inside(mx, my, x, y, w, 28);
        GpsUi.box(g, x, y, w, 28, 14,
                on ? GpsUi.SILVER : (hov ? GpsUi.BORDER : GpsUi.LINE),
                on ? GpsUi.FIELD_FOCUS : GpsUi.CARD);
        GpsUi.round(g, x + 10, y + 10, 8, 8, 4, on ? GpsUi.WHITE : GpsUi.MUTED);
        GpsUi.text(g, label, x + 23, y + 14, GpsUi.MEDIUM, 14, on ? GpsUi.WHITE : GpsUi.SUB);
    }

    private void drawField(GuiGraphicsExtractor g, int x, int y, int w, String prefix, EditBox box) {
        boolean focused = box != null && box.isFocused();
        String val = box != null ? box.getValue() : "";
        GpsUi.box(g, x, y, w, 32, 8, focused ? GpsUi.WHITE : GpsUi.LINE, focused ? GpsUi.FIELD_FOCUS : GpsUi.FIELD);
        String pfx = prefix.equals("Имя") ? "" : prefix + ": ";
        int pfxW = pfx.isEmpty() ? 0 : GpsUi.width(pfx, GpsUi.MEDIUM, 14);
        int textX = x + 7;
        if (!pfx.isEmpty()) {
            GpsUi.text(g, pfx, textX, y + 16, GpsUi.MEDIUM, 14, GpsUi.SUB);
        }
        String shownVal = GpsUi.trim(val, GpsUi.MEDIUM, 14, w - 14 - pfxW);
        String cursor = (focused && (System.currentTimeMillis() / 450L) % 2 == 0) ? "|" : "";
        GpsUi.text(g, shownVal + cursor, textX + pfxW, y + 16, GpsUi.MEDIUM, 14, GpsUi.WHITE);
    }

    private void drawBtn(GuiGraphicsExtractor g, int x, int y, int w, int h, String label,
                         int fill, int border, int textCol, int mx, int my) {
        boolean hov = GpsUi.inside(mx, my, x, y, w, h);
        GpsUi.box(g, x, y, w, h, 8, hov ? GpsUi.SILVER : border, hov ? GpsUi.HOVER : fill);
        GpsUi.centered(g, label, x + w / 2, y + h / 2, GpsUi.MEDIUM, 14, hov ? GpsUi.WHITE : textCol);
    }

    private void submitWaypoint() {
        syncSaved();
        try {
            int x = Integer.parseInt(savedX.trim());
            int y = Integer.parseInt(savedY.trim());
            int z = Integer.parseInt(savedZ.trim());
            String nm = savedName.trim().isEmpty() ? PRESET_FULL[selectedPreset] : savedName.trim();
            if (editingId > 0) {
                GpsStore.update(editingId, nm, x, y, z, PRESET_ICONS[selectedPreset]);
                editingId = -1;
                showStatus("Метка сохранена: " + nm);
            } else {
                GpsStore.add(nm, x, y, z, PRESET_ICONS[selectedPreset],
                        EventParser.currentDimension(Minecraft.getInstance()), false, 0L);
                showStatus("Метка создана: " + nm);
            }
            focusBox(null);
        } catch (NumberFormatException e) {
            showStatus("Ошибка: введи целые числа X / Y / Z");
        }
    }

    private void loadForEdit(GpsStore.Waypoint wp) {
        editingId = wp.id;
        setBoxValues(wp.name, Integer.toString(wp.x), Integer.toString(wp.y), Integer.toString(wp.z));
        selectedPreset = 0;
        for (int i = 0; i < PRESET_ICONS.length; i++) {
            if (PRESET_ICONS[i].equals(wp.iconKey)) {
                selectedPreset = i;
                break;
            }
        }
        focusBox(xBox);
        showStatus("Редактирование: " + wp.name);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(event, doubleClick);
        double mx = lx(event.x());
        double my = ly(event.y());

        if (GpsUi.inside(mx, my, W - 44, 15, 28, 28)) {
            onClose();
            return true;
        }

        // 5 toggles
        int ty = 66;
        int tx = 18;
        int[] tWidths = toggleWidths();
        for (int i = 0; i < 5; i++) {
            if (GpsUi.inside(mx, my, tx, ty, tWidths[i], 28)) {
                flipToggle(i);
                return true;
            }
            tx += tWidths[i] + 8;
        }

        // 7 icon preset tiles
        int addY = 104;
        int tileW = 86, tileH = 54, tileGap = 7;
        int tileX = 28, tileY = addY + 10;
        for (int i = 0; i < PRESET_LABELS.length; i++) {
            if (GpsUi.inside(mx, my, tileX, tileY, tileW, tileH)) {
                selectedPreset = i;
                if (editingId <= 0) setBoxValues(PRESET_FULL[i], null, null, null);
                focusBox(null);
                return true;
            }
            tileX += tileW + tileGap;
        }

        // Input fields
        int fy = addY + 76;
        if (GpsUi.inside(mx, my, 28, fy, 176, 32)) { focusBox(nameBox); return true; }
        if (GpsUi.inside(mx, my, 210, fy, 78, 32)) { focusBox(xBox); return true; }
        if (GpsUi.inside(mx, my, 294, fy, 64, 32)) { focusBox(yBox); return true; }
        if (GpsUi.inside(mx, my, 364, fy, 78, 32)) { focusBox(zBox); return true; }
        focusBox(null);

        if (GpsUi.inside(mx, my, 450, fy, 62, 32)) {
            fillCurrentCoords();
            showStatus("Подставлены твои координаты");
            return true;
        }

        if (GpsUi.inside(mx, my, 518, fy, 66, 32)) {
            String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
            int[] c = EventParser.extractCoords(clip == null ? "" : clip);
            if (c != null) {
                setBoxValues(null, Integer.toString(c[0]), Integer.toString(c[1]), Integer.toString(c[2]));
                showStatus("Координаты вставлены из буфера");
            } else {
                showStatus("В буфере не найдены координаты");
            }
            return true;
        }

        if (GpsUi.inside(mx, my, 590, fy, 82, 32)) {
            submitWaypoint();
            return true;
        }

        // Waypoints list buttons
        int rowY = 258;
        List<GpsStore.Waypoint> list = GpsStore.WAYPOINTS;
        int start = page * ROWS_PER_PAGE;
        int end = Math.min(list.size(), start + ROWS_PER_PAGE);
        for (int i = start; i < end; i++) {
            GpsStore.Waypoint wp = list.get(i);
            int ry = rowY + (i - start) * 32;
            if (GpsUi.inside(mx, my, W - 172, ry + 3, 48, 22)) {
                loadForEdit(wp);
                return true;
            }
            if (GpsUi.inside(mx, my, W - 118, ry + 3, 58, 22)) {
                wp.visible = !wp.visible;
                if (!wp.autoEvent) GpsStore.save();
                return true;
            }
            if (GpsUi.inside(mx, my, W - 56, ry + 3, 28, 22)) {
                if (editingId == wp.id) editingId = -1;
                GpsStore.remove(wp.id);
                showStatus("Метка удалена");
                return true;
            }
        }

        // Footer
        if (GpsUi.inside(mx, my, 18, H - 35, 144, 26)) {
            GpsStore.clearAutoEvents();
            showStatus("Авто-ивенты очищены");
            return true;
        }
        if (GpsUi.inside(mx, my, 170, H - 35, 120, 26)) {
            FunTimeEventGpsMod.sendEventDelay(Minecraft.getInstance());
            showStatus("Отправлено: /event delay");
            return true;
        }
        int totalPages = Math.max(1, (list.size() + ROWS_PER_PAGE - 1) / ROWS_PER_PAGE);
        if (totalPages > 1) {
            if (GpsUi.inside(mx, my, W - 110, H - 35, 28, 26) && page > 0) { page--; return true; }
            if (GpsUi.inside(mx, my, W - 46, H - 35, 28, 26) && page < totalPages - 1) { page++; return true; }
        }

        if (GpsUi.inside(mx, my, 0, 0, W, H)) {
            dragging = true;
            grabX = event.x() * guiScale() - winOffsetX;
            grabY = event.y() * guiScale() - winOffsetY;
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (dragging && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            float gs = guiScale();
            int maxX = Math.max(80, Math.round(width * gs * 0.45f));
            int maxY = Math.max(60, Math.round(height * gs * 0.45f));
            winOffsetX = Math.max(-maxX, Math.min(maxX, (int) Math.round(event.x() * gs - grabX)));
            winOffsetY = Math.max(-maxY, Math.min(maxY, (int) Math.round(event.y() * gs - grabY)));
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) dragging = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int k = event.key();
        if (isAnyBoxFocused()) {
            if (k == InputConstants.KEY_ESCAPE) {
                focusBox(null);
                editingId = -1;
                return true;
            }
            if (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER) {
                submitWaypoint();
                return true;
            }
            if (k == InputConstants.KEY_TAB) {
                if (nameBox.isFocused()) focusBox(xBox);
                else if (xBox.isFocused()) focusBox(yBox);
                else if (yBox.isFocused()) focusBox(zBox);
                else focusBox(nameBox);
                return true;
            }
            return super.keyPressed(event);
        }
        if (k == InputConstants.KEY_ESCAPE && editingId > 0) {
            editingId = -1;
            showStatus("Редактирование отменено");
            return true;
        }
        if (FunTimeEventGpsMod.menuKey.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
