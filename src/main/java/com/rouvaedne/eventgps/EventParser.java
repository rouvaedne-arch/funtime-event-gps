package com.rouvaedne.eventgps;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class EventParser {
    private static final long DEFAULT_EVENT_LIFETIME_MS = 10L * 60L * 1000L;

    private static final Pattern BRACKET_3D = Pattern.compile(
            "[\\[\\(]\\s*(-?\\d{1,6})\\s*[,;\\s]+(-?\\d{1,4})\\s*[,;\\s]+(-?\\d{1,6})\\s*[\\]\\)]");
    private static final Pattern LABELED_3D = Pattern.compile(
            "(?i)x\\s*[:=]?\\s*(-?\\d{1,6})[,;\\s]+y\\s*[:=]?\\s*(-?\\d{1,4})[,;\\s]+z\\s*[:=]?\\s*(-?\\d{1,6})");
    private static final Pattern LABELED_2D = Pattern.compile(
            "(?i)x\\s*[:=]?\\s*(-?\\d{1,6})[,;\\s]+z\\s*[:=]?\\s*(-?\\d{1,6})");
    private static final Pattern PLAIN_3D = Pattern.compile(
            "(?<![\\d-])(-?\\d{2,6})\\s+(-?\\d{1,3})\\s+(-?\\d{2,6})(?![\\d])");
    private static final Pattern MIN_TIMER = Pattern.compile("(?i)(\\d{1,2})\\s*мин");
    private static final Pattern SEC_TIMER = Pattern.compile("(?i)(\\d{1,3})\\s*сек");

    private static String pendingName = null;
    private static String pendingIcon = "pin";
    private static long pendingAtMs = 0L;
    private static boolean handlingMessage = false;

    record EventType(String title, String iconKey) {}

    private static EventType detectEventType(String lower) {
        if (lower.contains("маяк")) {
            if (lower.contains("загадоч")) return new EventType("Загадочный маяк", "beacon");
            return new EventType("Маяк-убийца", "beacon");
        }
        if (lower.contains("аирдроп") || lower.contains("аир-дроп") || lower.contains("аир дроп") || lower.contains("airdrop"))
            return new EventType("Аирдроп", "airdrop");
        if (lower.contains("метеор")) return new EventType("Метеоритный дождь", "meteor");
        if (lower.contains("вулкан")) return new EventType("Вулкан", "volcano");
        if (lower.contains("мистич") || lower.contains("мистик")) return new EventType("Мистический сундук", "mystic");
        if (lower.contains("гейзер")) return new EventType("Гейзер", "geyser");
        return null;
    }

    static int[] extractCoords(String text) {
        Matcher m = LABELED_3D.matcher(text);
        if (m.find()) {
            return new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3))};
        }
        m = BRACKET_3D.matcher(text);
        if (m.find()) {
            return new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3))};
        }
        m = LABELED_2D.matcher(text);
        if (m.find()) {
            return new int[]{Integer.parseInt(m.group(1)), 80, Integer.parseInt(m.group(2))};
        }
        m = PLAIN_3D.matcher(text);
        if (m.find()) {
            int y = Integer.parseInt(m.group(2));
            if (y >= -64 && y <= 320) {
                return new int[]{Integer.parseInt(m.group(1)), y, Integer.parseInt(m.group(3))};
            }
        }
        return null;
    }

    private static long parseCountdownMs(String lower) {
        long total = 0L;
        Matcher mm = MIN_TIMER.matcher(lower);
        if (mm.find()) total += Math.min(60, Integer.parseInt(mm.group(1))) * 60_000L;
        Matcher sm = SEC_TIMER.matcher(lower);
        if (sm.find()) total += Math.min(3600, Integer.parseInt(sm.group(1))) * 1000L;
        return total;
    }

    static void onChatMessage(String raw) {
        if (handlingMessage || !GpsStore.autoEvents || raw == null || raw.isBlank()) return;
        String clean = raw.replaceAll("§[0-9a-fk-orx]", "").trim();
        if (clean.isEmpty()) return;

        // Ignore own GPS notifications and obvious player chat lines
        if (clean.startsWith("[GPS]") || clean.startsWith("<") || clean.startsWith("Ⓖ") || clean.startsWith("Ⓛ")) return;

        handlingMessage = true;
        try {
            // Support multi-line messages delivered in a single Component (joined by \n)
            String[] lines = clean.split("\\r?\\n");
            for (String line : lines) {
                processLine(line.trim());
            }
        } finally {
            handlingMessage = false;
        }
    }

    private static void processLine(String clean) {
        if (clean.isEmpty()) return;
        String lower = clean.toLowerCase(Locale.ROOT);
        EventType detected = detectEventType(lower);
        int[] coords = extractCoords(clean);
        long countdownMs = parseCountdownMs(lower);
        long now = System.currentTimeMillis();

        // Case 1: Event name detected without coordinates (either multi-line broadcast header OR /event delay timer)
        if (detected != null && coords == null) {
            pendingName = detected.title();
            pendingIcon = detected.iconKey();
            pendingAtMs = now;
            GpsStore.upcomingEventName = detected.title();
            GpsStore.upcomingEventIcon = detected.iconKey();
            if (countdownMs > 0) {
                GpsStore.upcomingEventStartsAtMs = now + countdownMs;
            }
            return;
        }

        // Case 2: Timer line right after event name in /event delay ("До начала: 4 мин. 12 сек.")
        if (coords == null && countdownMs > 0 && pendingName != null && (now - pendingAtMs) <= 5000L) {
            GpsStore.upcomingEventName = pendingName;
            GpsStore.upcomingEventIcon = pendingIcon;
            GpsStore.upcomingEventStartsAtMs = now + countdownMs;
            return;
        }

        if (coords == null) return;

        // Case 3: Coordinates found! Match with event on this line or recent pending event header
        String title;
        String iconKey;
        if (detected != null) {
            title = detected.title();
            iconKey = detected.iconKey();
            pendingName = null;
        } else if (pendingName != null && (now - pendingAtMs) <= 5000L) {
            title = pendingName;
            iconKey = pendingIcon;
            pendingName = null;
        } else {
            return;
        }

        long durationMs = DEFAULT_EVENT_LIFETIME_MS;
        Minecraft client = Minecraft.getInstance();
        String dim = currentDimension(client);
        GpsStore.add(title, coords[0], coords[1], coords[2], iconKey, dim, true, durationMs);
        GpsStore.upcomingEventName = "";
        GpsStore.upcomingEventStartsAtMs = 0L;

        if (client.player != null) {
            client.player.sendOverlayMessage(Component.literal(
                    "§f[GPS] §f" + title + " §7[" + coords[0] + ", " + coords[1] + ", " + coords[2] + "]"));
            if (GpsStore.soundAlert) {
                client.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.65f, 1.25f);
            }
        }
    }

    static String currentDimension(Minecraft client) {
        if (client.level == null) return "overworld";
        return GpsStore.normalizeDim(client.level.dimension().toString());
    }
}
