package com.rouvaedne.eventgps;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

final class GpsHud {
    private static boolean camResolved = false;
    private static Method mGetCam;
    private static Field fCam;
    private static Method mPos;
    private static Method mYRot;
    private static Method mXRot;
    private static Method mGetFov;

    private static void resolveCamera(Object gameRenderer) {
        if (camResolved) return;
        camResolved = true;
        Class<?> gc = gameRenderer.getClass();
        for (Method m : gc.getMethods()) {
            if (m.getParameterCount() == 0 && Camera.class.isAssignableFrom(m.getReturnType())) {
                mGetCam = m;
                break;
            }
        }
        if (mGetCam == null) {
            for (Field f : gc.getDeclaredFields()) {
                if (Camera.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    fCam = f;
                    break;
                }
            }
        }
        Class<?> cc = Camera.class;
        for (String name : new String[]{"position", "getPosition"}) {
            try {
                Method m = cc.getMethod(name);
                if (m.getParameterCount() == 0 && Vec3.class.isAssignableFrom(m.getReturnType())) {
                    mPos = m;
                    break;
                }
            } catch (Throwable ignored) {}
        }
        if (mPos == null) {
            for (Method m : cc.getMethods()) {
                if (m.getParameterCount() == 0 && Vec3.class.isAssignableFrom(m.getReturnType())) {
                    mPos = m;
                    break;
                }
            }
        }
        for (String name : new String[]{"yRot", "getYRot"}) {
            try {
                Method m = cc.getMethod(name);
                if (m.getParameterCount() == 0 && (m.getReturnType() == float.class || m.getReturnType() == Float.class)) {
                    mYRot = m;
                    break;
                }
            } catch (Throwable ignored) {}
        }
        for (String name : new String[]{"xRot", "getXRot"}) {
            try {
                Method m = cc.getMethod(name);
                if (m.getParameterCount() == 0 && (m.getReturnType() == float.class || m.getReturnType() == Float.class)) {
                    mXRot = m;
                    break;
                }
            } catch (Throwable ignored) {}
        }
        try {
            for (Method m : gc.getDeclaredMethods()) {
                if (m.getName().equals("getFov") && m.getParameterCount() == 3) {
                    m.setAccessible(true);
                    mGetFov = m;
                    break;
                }
            }
        } catch (Throwable ignored) {}
    }

    private static Camera fetchCamera(Object gameRenderer) {
        try {
            if (mGetCam != null) return (Camera) mGetCam.invoke(gameRenderer);
            if (fCam != null) return (Camera) fCam.get(gameRenderer);
        } catch (Throwable ignored) {}
        return null;
    }

    static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft client = Minecraft.getInstance();
        if (!GpsStore.show3dMarkers || client.player == null || client.level == null || client.gui.hud.isHidden()) {
            return;
        }
        if (GpsStore.WAYPOINTS.isEmpty()) return;

        resolveCamera(client.gameRenderer);
        Camera cam = fetchCamera(client.gameRenderer);
        float partialTick = delta.getGameTimeDeltaPartialTick(true);

        // Read frame-interpolated camera position & rotation (zero jitter + works in F5 back & front!)
        double ex, ey, ez;
        float yaw, pitch;
        try {
            Vec3 pos = (cam != null && mPos != null) ? (Vec3) mPos.invoke(cam) : null;
            if (pos != null && mYRot != null && mXRot != null) {
                ex = pos.x;
                ey = pos.y;
                ez = pos.z;
                yaw = ((Number) mYRot.invoke(cam)).floatValue();
                pitch = ((Number) mXRot.invoke(cam)).floatValue();
            } else {
                Vec3 eye = client.player.getEyePosition(partialTick);
                ex = eye.x;
                ey = eye.y;
                ez = eye.z;
                yaw = client.player.getViewYRot(partialTick);
                pitch = client.player.getViewXRot(partialTick);
            }
        } catch (Throwable t) {
            Vec3 eye = client.player.getEyePosition(partialTick);
            ex = eye.x;
            ey = eye.y;
            ez = eye.z;
            yaw = client.player.getViewYRot(partialTick);
            pitch = client.player.getViewXRot(partialTick);
        }

        double fovDeg = client.options.fov().get();
        if (cam != null && mGetFov != null) {
            try {
                Object res = mGetFov.invoke(client.gameRenderer, cam, partialTick, true);
                if (res instanceof Number n) {
                    double v = n.doubleValue();
                    if (v >= 20.0 && v <= 150.0) fovDeg = v;
                }
            } catch (Throwable ignored) {}
        }

        float guiScale = (float) client.getWindow().getGuiScale();
        int screenW = Math.round(g.guiWidth() * guiScale);
        int screenH = Math.round(g.guiHeight() * guiScale);
        boolean hiRes = screenW >= 1600;
        int fontSize = 14;

        double yawRad = Math.toRadians(yaw);
        double pitchRad = Math.toRadians(pitch);

        double fx = -Math.sin(yawRad) * Math.cos(pitchRad);
        double fy = -Math.sin(pitchRad);
        double fz = Math.cos(yawRad) * Math.cos(pitchRad);

        double rx = -Math.cos(yawRad);
        double ry = 0.0;
        double rz = -Math.sin(yawRad);

        double ux = ry * fz - rz * fy;
        double uy = rz * fx - rx * fz;
        double uz = rx * fy - ry * fx;

        double focal = (screenH * 0.5) / Math.tan(Math.toRadians(fovDeg * 0.5));

        double pxPlayer = client.player.getX();
        double pyPlayer = client.player.getY();
        double pzPlayer = client.player.getZ();

        String currentDim = EventParser.currentDimension(client);
        long now = System.currentTimeMillis();

        GpsUi.begin(g, 0, 0);

        for (GpsStore.Waypoint wp : GpsStore.WAYPOINTS) {
            if (!wp.visible) continue;
            if (!wp.dimension.equals(currentDim)) continue;

            double dx = (wp.x + 0.5) - ex;
            double dy = (wp.y + 1.0) - ey;
            double dz = (wp.z + 0.5) - ez;

            int dist = (int) Math.round(Math.sqrt(
                    Math.pow(wp.x + 0.5 - pxPlayer, 2)
                            + Math.pow(wp.y - pyPlayer, 2)
                            + Math.pow(wp.z + 0.5 - pzPlayer, 2)));

            double camZ = dx * fx + dy * fy + dz * fz;
            double camX = dx * rx + dy * ry + dz * rz;
            double camY = dx * ux + dy * uy + dz * uz;

            boolean inFront = camZ > 0.25;
            double sx, sy;
            if (inFront) {
                sx = screenW * 0.5 + (camX / camZ) * focal;
                sy = screenH * 0.5 - (camY / camZ) * focal;
            } else {
                double len = Math.max(0.001, Math.hypot(camX, camY));
                sx = screenW * 0.5 + (camX / len) * screenW;
                sy = screenH * 0.5 + (camY < 0 ? screenH * 0.45 : -screenH * 0.45);
            }

            int marginX = hiRes ? 96 : 70;
            int marginY = hiRes ? 64 : 48;
            boolean onScreen = inFront && sx >= marginX && sx <= screenW - marginX
                    && sy >= marginY && sy <= screenH - marginY;

            if (!onScreen && !GpsStore.showEdgeArrows) continue;

            String arrow = "";
            if (!onScreen) {
                double cx = sx - screenW * 0.5;
                double cy = sy - screenH * 0.5;
                double scaleX = Math.abs(cx) > 1e-3 ? ((screenW * 0.5 - marginX) / Math.abs(cx)) : 1e9;
                double scaleY = Math.abs(cy) > 1e-3 ? ((screenH * 0.5 - marginY) / Math.abs(cy)) : 1e9;
                double s = Math.min(scaleX, scaleY);
                sx = screenW * 0.5 + cx * s;
                sy = screenH * 0.5 + cy * s;
                if (Math.abs(cx) >= Math.abs(cy)) {
                    arrow = cx < 0 ? "◀ " : " ▶";
                } else {
                    arrow = cy < 0 ? "▲ " : " ▼";
                }
            }

            String time = wp.timeLabel(now);
            String label = wp.name + " • " + dist + "м" + (time.isEmpty() ? "" : " • " + time);
            if (!arrow.isEmpty()) {
                label = arrow.startsWith(" ") ? label + arrow : arrow + label;
            }

            int iconSize = 20;
            int textW = GpsUi.width(label, GpsUi.BOLD, fontSize);
            int pillW = 8 + iconSize + 7 + textW + 12;
            int pillH = 28;
            int pinSize = 24;

            int centerX = (int) Math.round(sx);
            int centerY = (int) Math.round(sy);

            int pillY = onScreen ? (centerY - pinSize - pillH - 2) : (centerY - pillH / 2);
            int px = Math.max(8, Math.min(screenW - pillW - 8, centerX - pillW / 2));
            int py = Math.max(8, Math.min(screenH - pillH - (onScreen ? pinSize + 8 : 8), pillY));

            GpsUi.round(g, px, py, pillW, pillH, pillH / 2, GpsUi.BORDER);
            GpsUi.round(g, px + 1, py + 1, pillW - 2, pillH - 2, (pillH - 2) / 2, 0xE61D212A);
            GpsUi.icon(g, "ev_" + wp.iconKey, px + 8, py + (pillH - iconSize) / 2, 20, 0xFFFFFFFF);
            GpsUi.text(g, label, px + 8 + iconSize + 7, py + pillH / 2, GpsUi.BOLD, fontSize, GpsUi.WHITE);

            if (onScreen) {
                int pinX = px + (pillW - pinSize) / 2;
                int pinY = py + pillH + 2;
                GpsUi.icon(g, "marker_pin", pinX, pinY, 24, 0xFFFFFFFF);
            }
        }

        GpsUi.end(g);
    }
}
