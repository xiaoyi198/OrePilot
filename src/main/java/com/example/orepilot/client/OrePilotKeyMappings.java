package com.example.orepilot.client;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.settings.KeyConflictContext;

import org.lwjgl.glfw.GLFW;

import java.util.List;

final class OrePilotKeyMappings {
    private record Shortcut(KeyMapping key, Runnable action) {}

    private static Shortcut key(String name, int code, Runnable action) {
        return new Shortcut(
                new KeyMapping(
                        "key.orepilot." + name,
                        KeyConflictContext.IN_GAME,
                        InputConstants.Type.KEYSYM,
                        code,
                        "key.categories.orepilot"),
                action);
    }

    private static final AutomationController CONTROL = AutomationController.INSTANCE;
    private static final List<Shortcut> ALL =
            List.of(
                    key(
                            "open_dashboard",
                            GLFW.GLFW_KEY_O,
                            () ->
                                    Minecraft.getInstance()
                                            .setScreen(new OrePilotDashboardScreen(null))),
                    key("toggle", GLFW.GLFW_KEY_K, CONTROL::toggle),
                    key("home", GLFW.GLFW_KEY_UNKNOWN, CONTROL::home),
                    key("deposit", GLFW.GLFW_KEY_UNKNOWN, CONTROL::deposit),
                    key("stock", GLFW.GLFW_KEY_UNKNOWN, CONTROL::stock),
                    key("setup", GLFW.GLFW_KEY_UNKNOWN, CONTROL::setHome),
                    key("look", GLFW.GLFW_KEY_UNKNOWN, CONTROL::addOreFromCrosshair),
                    key("stop", GLFW.GLFW_KEY_UNKNOWN, CONTROL::stop),
                    key("depot", GLFW.GLFW_KEY_UNKNOWN, () -> DepotScreen.open(null, false)),
                    key("items", GLFW.GLFW_KEY_UNKNOWN, () -> DepotScreen.open(null, true)),
                    key("sort", GLFW.GLFW_KEY_UNKNOWN, () -> DepotActions.execute("sort")),
                    key(
                            "queue",
                            GLFW.GLFW_KEY_UNKNOWN,
                            () -> Minecraft.getInstance().setScreen(new QueueScreen(null))),
                    key("run_queue", GLFW.GLFW_KEY_UNKNOWN, CONTROL::startQueue),
                    key(
                            "demand",
                            GLFW.GLFW_KEY_UNKNOWN,
                            () -> Minecraft.getInstance().setScreen(new DemandScreen(null))),
                    key(
                            "work",
                            GLFW.GLFW_KEY_UNKNOWN,
                            () -> Minecraft.getInstance().setScreen(new FieldScreen(null))),
                    key(
                            "reports",
                            GLFW.GLFW_KEY_UNKNOWN,
                            () -> Minecraft.getInstance().setScreen(new ReportScreen(null))));

    static void register(net.minecraftforge.client.event.RegisterKeyMappingsEvent event) {
        ALL.forEach(s -> event.register(s.key));
    }

    static boolean interrupt(int keyCode, int scanCode) {
        for (var shortcut : ALL) {
            if (!shortcut.key.matches(keyCode, scanCode)) continue;
            switch (shortcut.key.getName()) {
                case "key.orepilot.toggle" -> {
                    CONTROL.pause();
                    return true;
                }
                case "key.orepilot.stop" -> {
                    CONTROL.stop();
                    return true;
                }
            }
        }
        return false;
    }

    static void poll(Minecraft mc) {
        for (var shortcut : ALL) {
            if (shortcut.key.consumeClick()) {
                while (shortcut.key.consumeClick()) {
                    /* collapse keyboard repeat */
                }
                if (mc.player != null && mc.level != null && mc.screen == null)
                    shortcut.action.run();
            }
        }
    }
}
