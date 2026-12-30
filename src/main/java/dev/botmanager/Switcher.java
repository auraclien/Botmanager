package dev.botmanager;

import dev.botmanager.mixin.SessionAccessor;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.session.Session;
import net.minecraft.text.Text;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

public final class Switcher {
    private static ButtonWidget button;
    private static String next, old, host;
    private static int port, wait;
    private static ServerInfo server;

    public static void tick(MinecraftClient client) {
        if (client.currentScreen instanceof BotScreen screen && !Screens.getButtons(screen).contains(button)) {
            button = ButtonWidget.builder(Text.literal("Взять управление"), b -> take(client))
                    .dimensions(screen.width / 2 + 5, 262, 204, 20).build();
            Screens.getButtons(screen).add(button);
        }
        if (next != null && --wait <= 0) join(client);
    }

    private static String selected() {
        try {
            var field = BotScreen.class.getDeclaredField("selected");
            field.setAccessible(true);
            return (String) field.get(null);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static void take(MinecraftClient client) {
        String name = selected();
        Bot bot = name == null ? null : Bot.BOTS.get(name);
        if (bot == null || client.world == null || client.getCurrentServerEntry() == null) return;
        if (!(client.getNetworkHandler().getConnection().getAddress() instanceof InetSocketAddress a)) return;
        server = client.getCurrentServerEntry();
        host = a.getHostString();
        port = a.getPort();
        old = client.getSession().getUsername();
        next = name;
        wait = 100;
        bot.close();
        client.world.disconnect(Text.literal("BotManager"));
        client.disconnect(new TitleScreen(), false);
    }

    private static void join(MinecraftClient client) {
        String name = next;
        next = null;
        UUID id = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
        ((SessionAccessor) client).botmanager$setSession(
                new Session(name, id, "0", Optional.empty(), Optional.empty()));
        ConnectScreen.connect(new TitleScreen(), client, ServerAddress.parse(server.address), server, false, null);
        Bot.add(old, host, port);
    }
}
