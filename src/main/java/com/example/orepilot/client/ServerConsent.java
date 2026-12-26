package com.example.orepilot.client;

import com.example.orepilot.config.ExecutionPolicy;
import com.example.orepilot.config.OrePilotConfig;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelResource;

import java.util.Collection;
import java.util.Locale;

/** A grant is tied to a live client connection, never to a persistent profile. */
final class ServerConsent {
    private Object connection;
    private String endpoint;
    private boolean accepted;
    private boolean shown;

    static boolean multiplayer(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        return server == null || server.isPublished();
    }

    static String worldId(Minecraft mc) {
        var local = mc.getSingleplayerServer();
        if (local != null)
            return "local/" + local.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        String endpoint = address(mc);
        // Unknown custom transports must never share another world's storage or queue.
        return endpoint.isBlank()
                ? "transient/" + java.util.UUID.randomUUID()
                : "remote/" + endpoint;
    }

    private static String address(Minecraft mc) {
        var server = mc.getCurrentServer();
        if (server != null && !server.ip.isBlank())
            return server.ip.trim().toLowerCase(Locale.ROOT);
        var listener = mc.getConnection();
        if (listener != null
                && listener.getConnection().getRemoteAddress()
                        instanceof java.net.InetSocketAddress address) {
            String host = address.getHostString().toLowerCase(Locale.ROOT);
            return (host.contains(":") ? "[" + host + "]" : host) + ":" + address.getPort();
        }
        return "";
    }

    static boolean listed(String endpoint, Collection<? extends String> allowed) {
        String address = endpoint.trim().toLowerCase(Locale.ROOT);
        if (address.isBlank()) return false;
        int colon = address.lastIndexOf(':');
        boolean port =
                colon > 0
                        && (address.indexOf(':') == colon || address.charAt(colon - 1) == ']')
                        && address.substring(colon + 1).matches("[0-9]+");
        String host = port ? address.substring(0, colon) : address;
        return allowed.stream()
                .map(String::trim)
                .anyMatch(s -> s.equalsIgnoreCase(address) || s.equalsIgnoreCase(host));
    }

    void reset() {
        connection = null;
        endpoint = null;
        accepted = shown = false;
    }

    private String endpoint(Minecraft mc) {
        return mc.hasSingleplayerServer() ? "localhost" : address(mc);
    }

    void bind(Object client, String server) {
        if (client != connection || !server.equals(endpoint)) {
            reset();
            connection = client;
            endpoint = server;
        }
    }

    boolean decide(Object client, String server, boolean grant) {
        if (client == null || client != connection || !server.equals(endpoint)) return false;
        accepted = grant;
        return true;
    }

    boolean permitted(
            Object client,
            String server,
            ExecutionPolicy policy,
            Collection<? extends String> allowed) {
        return accepted
                && client != null
                && client == connection
                && server.equals(endpoint)
                && (policy.current() != ExecutionPolicy.ALLOWLIST || listed(server, allowed));
    }

    void observe(Minecraft mc) {
        if (!multiplayer(mc)) {
            if (connection != null) reset();
            return;
        }
        bind(mc.getConnection(), endpoint(mc));
        if (!shown
                && mc.screen == null
                && mc.getOverlay() == null
                && mc.player != null
                && mc.player.isAlive()) {
            prompt(mc);
        }
    }

    boolean allowed(Minecraft mc) {
        if (!multiplayer(mc)) return true;
        return permitted(
                mc.getConnection(),
                endpoint(mc),
                OrePilotConfig.EXECUTION_POLICY.get(),
                OrePilotConfig.ALLOWED_SERVERS.get());
    }

    void prompt(Minecraft mc) {
        if (mc.screen instanceof ConfirmScreen || !multiplayer(mc)) return;
        bind(mc.getConnection(), endpoint(mc));
        if (connection == null) return;
        shown = true;
        String server = endpoint;
        var parent = mc.screen;
        Object current = connection;
        mc.setScreen(
                new ConfirmScreen(
                        ok -> {
                            if (current == mc.getConnection()
                                    && server.equals(endpoint(mc))
                                    && decide(current, server, ok)) mc.setScreen(parent);
                            else if (mc.screen instanceof ConfirmScreen) mc.setScreen(null);
                        },
                        Component.translatable("server.orepilot.title"),
                        Component.translatable(
                                "server.orepilot.notice",
                                server.isBlank()
                                        ? Component.translatable("server.orepilot.unknown")
                                        : server),
                        Component.translatable("server.orepilot.allow"),
                        Component.translatable("server.orepilot.decline")));
    }

    boolean accepted() {
        return accepted;
    }
}
