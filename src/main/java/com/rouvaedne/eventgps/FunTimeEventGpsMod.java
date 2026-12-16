package com.rouvaedne.eventgps;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.lang.reflect.Method;

public class FunTimeEventGpsMod implements ClientModInitializer {
    static KeyMapping menuKey;
    static KeyMapping quickAddKey;
    private static KeyMapping.Category category;

    private static int tickCounter = 0;
    private static boolean wasConnected = false;
    private static int joinDelayTicks = -1; // 300 ticks = 15 seconds

    @Override
    public void onInitializeClient() {
        GpsStore.load();

        category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("funtimeeventgps", "main"));
        menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.funtimeeventgps.menu", InputConstants.Type.KEYBOARD,
                InputConstants.KEY_RSHIFT, category));
        quickAddKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.funtimeeventgps.quick_add", InputConstants.Type.KEYBOARD,
                InputConstants.UNKNOWN.getValue(), category));

        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) {
                EventParser.onChatMessage(message.getString());
            }
        });
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, ts) ->
                EventParser.onChatMessage(message.getString()));

        ClientTickEvents.END_CLIENT_TICK.register(this::tick);

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("funtimeeventgps", "gps_overlay"),
                (graphics, delta) -> GpsHud.render(graphics, delta));
    }

    private void tick(Minecraft client) {
        if (++tickCounter % 40 == 0) {
            GpsStore.pruneExpired();
        }

        boolean connected = client.player != null && client.level != null && client.getConnection() != null;
        if (connected && !wasConnected) {
            wasConnected = true;
            joinDelayTicks = GpsStore.autoEventDelay ? 300 : -1; // 15 seconds after joining server
        } else if (!connected && wasConnected) {
            wasConnected = false;
            joinDelayTicks = -1;
        }

        if (!connected) return;

        if (joinDelayTicks > 0) {
            joinDelayTicks--;
            if (joinDelayTicks == 0) {
                joinDelayTicks = -1;
                if (GpsStore.autoEventDelay) {
                    sendEventDelay(client);
                }
            }
        }

        while (menuKey.consumeClick()) {
            if (client.gui.screen() == null) {
                client.gui.setScreen(new GpsScreen());
            }
        }
        while (quickAddKey.consumeClick()) {
            int x = (int) Math.floor(client.player.getX());
            int y = (int) Math.floor(client.player.getY());
            int z = (int) Math.floor(client.player.getZ());
            GpsStore.add("Метка", x, y, z, "pin",
                    EventParser.currentDimension(client), false, 0L);
            client.player.sendOverlayMessage(Component.literal(
                    "§f[GPS] §fПоставлена метка §7[" + x + ", " + y + ", " + z + "]"));
        }
    }

    static void sendEventDelay(Minecraft client) {
        if (client.getConnection() == null) return;
        try {
            Method m = client.getConnection().getClass().getMethod("sendCommand", String.class);
            m.invoke(client.getConnection(), "event delay");
        } catch (Throwable ignored) {
        }
    }
}
