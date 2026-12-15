package com.rouvaedne.eventgps;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

final class GpsStore {
    static final class Waypoint {
        final int id;
        String name;
        int x, y, z;
        String iconKey; // pin, beacon, airdrop, meteor, volcano, mystic, geyser
        final String dimension;
        final boolean autoEvent;
        final long createdAtMs;
        final long expiresAtMs;
        boolean visible = true;

        Waypoint(int id, String name, int x, int y, int z, String iconKey, String dimension,
                 boolean autoEvent, long createdAtMs, long expiresAtMs) {
            this.id = id;
            this.name = name;
            this.x = x;
            this.y = y;
            this.z = z;
            this.iconKey = sanitizeIcon(iconKey);
            this.dimension = normalizeDim(dimension);
            this.autoEvent = autoEvent;
            this.createdAtMs = createdAtMs;
            this.expiresAtMs = expiresAtMs;
        }

        String timeLabel(long nowMs) {
            if (!autoEvent) return "";
            if (expiresAtMs > nowMs) {
                long sec = (expiresAtMs - nowMs) / 1000L;
                long m = sec / 60L;
                long s = sec % 60L;
                return String.format("%d:%02d", m, s);
            }
            long ageSec = Math.max(0L, (nowMs - createdAtMs) / 1000L);
            return (ageSec / 60L) + "м";
        }
    }

    static boolean autoEvents = true;
    static boolean autoEventDelay = true;
    static boolean show3dMarkers = true;
    static boolean showEdgeArrows = true;
    static boolean soundAlert = true;

    // Upcoming event info parsed from /event delay when coordinates aren't spawned yet
    static volatile String upcomingEventName = "";
    static volatile String upcomingEventIcon = "pin";
    static volatile long upcomingEventStartsAtMs = 0L;

    static final List<Waypoint> WAYPOINTS = new CopyOnWriteArrayList<>();
    private static final AtomicInteger NEXT_ID = new AtomicInteger(1);
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("funtime-event-gps.properties");

    static String sanitizeIcon(String key) {
        if (key == null) return "pin";
        return switch (key) {
            case "beacon", "airdrop", "meteor", "volcano", "mystic", "geyser", "pin" -> key;
            default -> "pin";
        };
    }

    static String normalizeDim(String dim) {
        if (dim == null) return "overworld";
        String d = dim.toLowerCase();
        if (d.contains("nether")) return "the_nether";
        if (d.contains("end")) return "the_end";
        return "overworld";
    }

    static Waypoint add(String name, int x, int y, int z, String iconKey, String dimension,
                        boolean autoEvent, long durationMs) {
        long now = System.currentTimeMillis();
        if (autoEvent) {
            for (Waypoint wp : WAYPOINTS) {
                if (wp.autoEvent && Math.abs(wp.x - x) <= 3 && Math.abs(wp.z - z) <= 3
                        && (now - wp.createdAtMs) < 30_000L) {
                    return wp;
                }
            }
        }
        long expires = durationMs > 0 ? now + durationMs : 0L;
        Waypoint wp = new Waypoint(NEXT_ID.getAndIncrement(), name, x, y, z, iconKey, dimension, autoEvent, now, expires);
        WAYPOINTS.add(0, wp);
        if (!autoEvent) save();
        return wp;
    }

    static boolean update(int id, String name, int x, int y, int z, String iconKey) {
        for (Waypoint wp : WAYPOINTS) {
            if (wp.id == id) {
                wp.name = name;
                wp.x = x;
                wp.y = y;
                wp.z = z;
                wp.iconKey = sanitizeIcon(iconKey);
                if (!wp.autoEvent) save();
                return true;
            }
        }
        return false;
    }

    static void remove(int id) {
        boolean removedManual = false;
        for (Waypoint wp : WAYPOINTS) {
            if (wp.id == id) {
                if (!wp.autoEvent) removedManual = true;
                WAYPOINTS.remove(wp);
                break;
            }
        }
        if (removedManual) save();
    }

    static void clearAutoEvents() {
        WAYPOINTS.removeIf(wp -> wp.autoEvent);
        upcomingEventName = "";
        upcomingEventStartsAtMs = 0L;
    }

    static void pruneExpired() {
        long now = System.currentTimeMillis();
        WAYPOINTS.removeIf(wp -> wp.autoEvent && wp.expiresAtMs > 0 && now > wp.expiresAtMs);
        if (upcomingEventStartsAtMs > 0 && now > upcomingEventStartsAtMs + 60_000L) {
            upcomingEventName = "";
            upcomingEventStartsAtMs = 0L;
        }
    }

    static void load() {
        if (!Files.exists(FILE)) return;
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(FILE)) {
            p.load(in);
        } catch (IOException ignored) {
            return;
        }
        autoEvents = Boolean.parseBoolean(p.getProperty("autoEvents", "true"));
        autoEventDelay = Boolean.parseBoolean(p.getProperty("autoEventDelay", "true"));
        show3dMarkers = Boolean.parseBoolean(p.getProperty("show3dMarkers", "true"));
        showEdgeArrows = Boolean.parseBoolean(p.getProperty("showEdgeArrows", "true"));
        soundAlert = Boolean.parseBoolean(p.getProperty("soundAlert", "true"));

        int count = parseInt(p.getProperty("wp.count", "0"), 0);
        WAYPOINTS.clear();
        long now = System.currentTimeMillis();
        for (int i = 0; i < count; i++) {
            String raw = p.getProperty("wp." + i);
            if (raw == null) continue;
            String[] parts = raw.split("\\|", -1);
            if (parts.length < 6) continue;
            String name = parts[0];
            int x = parseInt(parts[1], 0);
            int y = parseInt(parts[2], 70);
            int z = parseInt(parts[3], 0);
            String iconKey = sanitizeIcon(parts[4]);
            String dim = normalizeDim(parts[5]);
            boolean vis = parts.length < 7 || Boolean.parseBoolean(parts[6]);
            Waypoint wp = new Waypoint(NEXT_ID.getAndIncrement(), name, x, y, z, iconKey, dim, false, now, 0L);
            wp.visible = vis;
            WAYPOINTS.add(wp);
        }
    }

    static void save() {
        Properties p = new Properties();
        p.setProperty("autoEvents", Boolean.toString(autoEvents));
        p.setProperty("autoEventDelay", Boolean.toString(autoEventDelay));
        p.setProperty("show3dMarkers", Boolean.toString(show3dMarkers));
        p.setProperty("showEdgeArrows", Boolean.toString(showEdgeArrows));
        p.setProperty("soundAlert", Boolean.toString(soundAlert));

        int idx = 0;
        for (Waypoint wp : WAYPOINTS) {
            if (wp.autoEvent) continue;
            String safeName = wp.name.replace("|", " ").trim();
            p.setProperty("wp." + idx,
                    safeName + "|" + wp.x + "|" + wp.y + "|" + wp.z + "|" + wp.iconKey + "|" + wp.dimension + "|" + wp.visible);
            idx++;
        }
        p.setProperty("wp.count", Integer.toString(idx));
        try (OutputStream out = Files.newOutputStream(FILE)) {
            p.store(out, "FunTime Event GPS");
        } catch (IOException ignored) {
        }
    }

    private static int parseInt(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return def;
        }
    }
}
