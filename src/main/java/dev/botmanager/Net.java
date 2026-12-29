package dev.botmanager;

import net.minecraft.client.MinecraftClient;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Связь между окнами только внутри этого компьютера (127.0.0.1). */
public final class Net {
    private static final int PORT = 25599;
    public static final Map<String, PrintWriter> BOTS = new ConcurrentHashMap<>();
    public static volatile boolean isMaster = false;
    public static volatile boolean connected = false;
    private static volatile Socket botSocket;
    private static volatile PrintWriter toMaster;

    public static boolean becomeMaster() {
        if (isMaster) return true;
        try {
            ServerSocket server = new ServerSocket(PORT, 16, InetAddress.getByName("127.0.0.1"));
            isMaster = true;
            close(botSocket);
            daemon(() -> {
                while (true) {
                    try {
                        Socket s = server.accept();
                        daemon(() -> handleBot(s));
                    } catch (IOException e) {
                        return;
                    }
                }
            });
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static void handleBot(Socket s) {
        String name = null;
        PrintWriter out = null;
        try (s) {
            BufferedReader in = reader(s);
            name = in.readLine();
            if (name == null) return;
            out = writer(s);
            BOTS.put(name, out);
            String line;
            while ((line = in.readLine()) != null) {
                if (line.equals("BACK")) {
                    MinecraftClient c = MinecraftClient.getInstance();
                    c.execute(() -> BotActions.show(c));
                }
            }
        } catch (IOException ignored) {
        } finally {
            if (name != null && out != null) BOTS.remove(name, out);
        }
    }

    public static void startBotLoop() {
        daemon(() -> {
            while (true) {
                if (!isMaster) {
                    try (Socket s = new Socket("127.0.0.1", PORT)) {
                        botSocket = s;
                        MinecraftClient client = MinecraftClient.getInstance();
                        toMaster = writer(s);
                        toMaster.println(client.getSession().getUsername());
                        connected = true;
                        BufferedReader in = reader(s);
                        String line;
                        while ((line = in.readLine()) != null) {
                            String cmd = line;
                            client.execute(() -> BotActions.handle(client, cmd));
                        }
                    } catch (IOException ignored) {
                    }
                    if (connected) {
                        connected = false;
                        MinecraftClient client = MinecraftClient.getInstance();
                        client.execute(() -> BotActions.stop(client));
                    }
                }
                try {
                    Thread.sleep(2000);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
    }

    public static void back() {
        if (toMaster != null) toMaster.println("BACK");
    }

    /** target == null значит всем ботам. */
    public static void send(String target, String command) {
        BOTS.forEach((name, out) -> {
            if (target == null || target.equals(name)) out.println(command);
        });
    }

    private static BufferedReader reader(Socket s) throws IOException {
        return new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
    }

    private static PrintWriter writer(Socket s) throws IOException {
        return new PrintWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), true);
    }

    private static void close(Socket s) {
        try {
            if (s != null) s.close();
        } catch (IOException ignored) {
        }
    }

    private static void daemon(Runnable r) {
        Thread t = new Thread(r, "BotManager");
        t.setDaemon(true);
        t.start();
    }
}
