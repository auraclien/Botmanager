package dev.botmanager;

import dev.botmanager.mixin.CommonAccessor;
import dev.botmanager.mixin.LoginAccessor;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.input.Input;
import net.minecraft.client.network.*;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.world.ClientChunkLoadProgress;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.NetworkingBackend;
import net.minecraft.network.listener.PacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.login.LoginHelloC2SPacket;
import net.minecraft.text.Text;
import net.minecraft.util.Uuids;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.CopyOnWriteArrayList;

public final class Sessions {
    public static final class Session {
        ClientConnection connection;
        final String nick;
        ClientWorld world;
        ClientPlayerEntity player;
        ClientPlayerInteractionManager manager;
        Screen screen;
        boolean needLogin, loginSent;
        int onlineTicks;
        final List<String> log = new ArrayList<>();

        Session(String nick) {
            this.nick = nick;
        }

        void capture(MinecraftClient mc) {
            world = mc.world;
            player = mc.player;
            manager = mc.interactionManager;
        }

        void restore(MinecraftClient mc) {
            mc.world = world;
            mc.player = player;
            mc.interactionManager = manager;
        }

        void print(String line) {
            log.add(line);
            while (log.size() > 100) log.remove(0);
        }
    }

    public static final Map<String, String> SAVED = new ConcurrentSkipListMap<>();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("botmanager.txt");

    public static Session main;
    private static Session active, running;
    private static final List<Session> BOTS = new CopyOnWriteArrayList<>();
    private static final Deque<String> QUEUE = new ArrayDeque<>();
    private static final Map<String, Integer> RETRY = new HashMap<>();
    private static final Map<String, Integer> FAILS = new HashMap<>();
    private static final Map<String, List<String>> LOGS = new HashMap<>();
    private static String address = "";
    private static int cooldown;

    static {
        try {
            if (Files.exists(FILE)) {
                for (String line : Files.readAllLines(FILE)) {
                    String[] p = line.split("\t", 2);
                    SAVED.put(p[0], p.length > 1 ? p[1] : "");
                }
            }
        } catch (IOException ignored) {
        }
    }

    public static void save() {
        List<String> lines = new ArrayList<>();
        SAVED.forEach((n, p) -> lines.add(n + "\t" + p));
        try {
            Files.write(FILE, lines);
        } catch (IOException ignored) {
        }
    }

    private static Session find(String nick) {
        for (Session s : BOTS) if (s.nick.equalsIgnoreCase(nick)) return s;
        return null;
    }

    public static boolean running(String nick) {
        return find(nick) != null || QUEUE.contains(nick) || RETRY.containsKey(nick);
    }

    public static String status(String nick) {
        Session s = find(nick);
        if (s != null) {
            if (s.player == null && !(s == active && MinecraftClient.getInstance().player != null)) return "вход";
            return "в игре " + s.onlineTicks / 1200 + "м";
        }
        if (QUEUE.contains(nick)) return "в очереди";
        return RETRY.containsKey(nick) ? "перезаход" : "выкл";
    }

    public static List<String> log(String nick) {
        return LOGS.getOrDefault(nick, List.of());
    }

    public static boolean controllingBot() {
        return active != null && active != main;
    }

    public static String controlled() {
        return controllingBot() ? active.nick : null;
    }

    public static void start(String nick) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!nick.matches("[A-Za-z0-9_]{3,16}") || running(nick)) return;
        if (nick.equalsIgnoreCase(mc.getSession().getUsername())) return;
        if (main == null || (BOTS.isEmpty() && QUEUE.isEmpty() && RETRY.isEmpty())) {
            ServerInfo current = mc.getCurrentServerEntry();
            if (current == null || mc.getNetworkHandler() == null) return;
            address = current.address;
            main = new Session(mc.getSession().getUsername());
            main.connection = mc.getNetworkHandler().getConnection();
            main.capture(mc);
            active = main;
        }
        if (SAVED.putIfAbsent(nick, "") == null) save();
        FAILS.remove(nick);
        QUEUE.add(nick);
    }

    public static void stop(String nick) {
        QUEUE.remove(nick);
        RETRY.remove(nick);
        Session s = find(nick);
        if (s == null) return;
        if (active == s) switchTo(main);
        BOTS.remove(s);
        s.connection.disconnect(Text.literal("Выход"));
    }

    private static void join(String nick) {
        MinecraftClient mc = MinecraftClient.getInstance();
        ServerAddress server = ServerAddress.parse(address);
        Optional<InetSocketAddress> resolved = AllowedAddressResolver.DEFAULT.resolve(server).map(Address::getInetSocketAddress);
        Session bot = new Session(nick);
        LOGS.put(nick, bot.log);
        if (resolved.isEmpty()) {
            bot.print("Адрес не найден");
            return;
        }
        bot.connection = new ClientConnection(NetworkSide.CLIENTBOUND);
        BOTS.add(bot);
        try {
            ClientConnection.connect(resolved.get(), NetworkingBackend.remote(false), bot.connection).syncUninterruptibly();
            ServerInfo info = new ServerInfo("Bot", address, ServerInfo.ServerType.OTHER);
            bot.connection.connect(server.getAddress(), server.getPort(), new ClientLoginNetworkHandler(bot.connection, mc,
                    info, null, false, null, text -> { }, new ClientChunkLoadProgress(), null));
            bot.connection.send(new LoginHelloC2SPacket(nick, Uuids.getOfflinePlayerUuid(nick)));
            bot.print("Подключаюсь...");
        } catch (Exception e) {
            BOTS.remove(bot);
            bot.print("Не удалось: " + e.getMessage());
        }
    }

    private static ClientConnection connectionOf(PacketListener listener) {
        if (listener instanceof ClientLoginNetworkHandler) return ((LoginAccessor) listener).botmanager$connection();
        if (listener instanceof ClientCommonNetworkHandler) return ((CommonAccessor) listener).botmanager$connection();
        return null;
    }

    private static Session owner(PacketListener listener) {
        ClientConnection c = connectionOf(listener);
        if (c == null) return null;
        for (Session s : BOTS) if (s.connection == c) return s;
        return main != null && main.connection == c && !BOTS.isEmpty() ? main : null;
    }

    public static boolean isOurs(PacketListener listener) {
        return owner(listener) != null;
    }

    public static boolean isBot(ClientConnection c) {
        for (Session s : BOTS) if (s.connection == c) return true;
        return false;
    }

    public static <T extends PacketListener> void handle(Packet<T> packet, T listener) {
        Session target = owner(listener);
        if (target == null) return;
        try {
            runAs(target, () -> packet.apply(listener));
        } catch (Exception e) {
            e.printStackTrace();
            target.print("Ошибка пакета: " + e);
        }
    }

    private static void runAs(Session target, Runnable action) {
        MinecraftClient mc = MinecraftClient.getInstance();
        Session holder = running != null ? running : active;
        if (target == holder) {
            action.run();
            return;
        }
        holder.capture(mc);
        Screen screen = mc.currentScreen;
        Entity camera = mc.getCameraEntity();
        Session before = running;
        target.restore(mc);
        running = target;
        ClientWorld world = target.world;
        try {
            action.run();
        } finally {
            Screen opened = mc.currentScreen;
            if (opened != screen && opened instanceof HandledScreen<?> && target != main) target.screen = opened;
            target.capture(mc);
            holder.restore(mc);
            running = before;
            if (target.world != world) {
                mc.worldRenderer.setWorld(holder.world);
                mc.particleManager.setWorld(holder.world);
            }
            if (mc.getCameraEntity() != camera) mc.setCameraEntity(camera);
            if (mc.currentScreen != screen) {
                mc.currentScreen = screen;
                if (screen == null) mc.mouse.lockCursor();
                else mc.mouse.unlockCursor();
            }
        }
    }

    public static void switchTo(Session target) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (target == null || target == active || running != null) return;
        if (target != main && target.player == null) return;
        active.capture(mc);
        KeyBinding.unpressAll();
        target.restore(mc);
        active = target;
        mc.worldRenderer.setWorld(target.world);
        mc.particleManager.setWorld(target.world);
        if (target.player != null) mc.setCameraEntity(target.player);
        mc.setScreen(null);
        Screen pending = target.screen;
        target.screen = null;
        if (pending instanceof HandledScreen<?> handled && target.player != null
                && handled.getScreenHandler() == target.player.currentScreenHandler) {
            mc.setScreen(pending);
        }
    }

    public static void control(String nick) {
        switchTo(find(nick));
    }

    public static void say(String nick, String message) {
        if (message.isBlank()) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        Session s = find(nick);
        if (s == null) return;
        ClientPlayerEntity player = s == active ? mc.player : s.player;
        if (player == null) {
            s.print("Бот ещё не на сервере");
            return;
        }
        if (message.startsWith("/")) player.networkHandler.sendChatCommand(message.substring(1));
        else player.networkHandler.sendChatMessage(message);
        s.print("> " + (message.matches("(?i)/(l|login|reg|register) .*") ? "(вход)" : message));
    }

    public static void sayAll(String message) {
        for (Session s : BOTS) say(s.nick, message);
    }

    /** true = сообщение бота, не показывать в чате игры. */
    public static boolean onChat(String line) {
        Session s = running != null ? running : active;
        if (s == null || s == main) return false;
        s.print(line);
        if (!s.loginSent && line.toLowerCase().contains("/login") && !SAVED.getOrDefault(s.nick, "").isEmpty()) {
            s.needLogin = true;
        }
        return s != active;
    }

    public static void tick() {
        if (main == null) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (active == main && mc.getNetworkHandler() != null) main.connection = mc.getNetworkHandler().getConnection();
        boolean mainGone = !main.connection.isOpen();
        if (mainGone) {
            if (active != main) switchTo(main);
            for (Session s : BOTS) s.connection.disconnect(Text.literal("Выход"));
            BOTS.clear();
            QUEUE.clear();
            RETRY.clear();
            main = null;
            active = null;
            return;
        }

        if (cooldown > 0) cooldown--;
        else if (!QUEUE.isEmpty()) {
            join(QUEUE.poll());
            cooldown = 80;
        }

        for (String nick : new ArrayList<>(RETRY.keySet())) {
            if (RETRY.merge(nick, -1, Integer::sum) <= 0) {
                RETRY.remove(nick);
                QUEUE.add(nick);
            }
        }

        for (Session s : BOTS) {
            if (!s.connection.isOpen()) {
                if (active == s) switchTo(main);
                var info = s.connection.getDisconnectionInfo();
                s.print("Отключён" + (info == null ? "" : ": " + info.reason().getString()));
                BOTS.remove(s);
                int fails = s.onlineTicks > 1200 ? 1 : FAILS.getOrDefault(s.nick, 0) + 1;
                FAILS.put(s.nick, fails);
                if (fails < 5) RETRY.put(s.nick, 600);
                continue;
            }
            if (s.player != null || s == active) s.onlineTicks++;
            if (s != active) runAs(s, () -> tickIdle(mc, s));
            if (s.needLogin && (s == active ? mc.player : s.player) != null) {
                s.needLogin = false;
                s.loginSent = true;
                say(s.nick, "/login " + SAVED.get(s.nick));
            }
        }
        if (main != active) runAs(main, () -> tickIdle(mc, main));
    }

    /** Фоновый аккаунт: обрабатывает соединение и физику без клавиатуры. */
    private static void tickIdle(MinecraftClient mc, Session s) {
        s.connection.tick();
        ClientPlayerEntity player = mc.player;
        if (player == null || mc.world == null) return;
        Input keyboard = player.input;
        player.input = new Input();
        mc.setCameraEntity(player);
        try {
            mc.world.tickEntity(player);
        } finally {
            player.input = keyboard;
        }
    }
}
