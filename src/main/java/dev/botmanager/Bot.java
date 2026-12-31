package dev.botmanager;

import net.fabricmc.loader.api.FabricLoader;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/** Протокол 774 (Minecraft 1.21.11), только серверы без лицензии. */
public final class Bot implements Runnable {
    public static final Map<String, Bot> BOTS = new ConcurrentHashMap<>();
    public static final Map<String, String> SAVED = new ConcurrentSkipListMap<>();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("botmanager.txt");
    private static final int LOGIN = 0, CONFIG = 1, PLAY = 2;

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

    public final String name;
    public volatile int slot;
    public volatile String status = "вход";
    private final String host;
    private final int port;
    private final List<String> log = new ArrayList<>();
    private volatile Socket socket;
    private volatile OutputStream out;
    private volatile int state;
    private int compression, sequence;
    private boolean loaded, loginSent;

    private interface Body { void write(DataOutputStream d) throws IOException; }

    private Bot(String name, String host, int port) {
        this.name = name;
        this.host = host;
        this.port = port;
    }

    public static void save() {
        List<String> lines = new ArrayList<>();
        SAVED.forEach((n, p) -> lines.add(n + "\t" + p));
        try {
            Files.write(FILE, lines);
        } catch (IOException ignored) {
        }
    }

    public static void add(String name, String host, int port) {
        if (!name.matches("[A-Za-z0-9_]{3,16}") || BOTS.containsKey(name)) return;
        if (SAVED.putIfAbsent(name, "") == null) save();
        Bot bot = new Bot(name, host, port);
        BOTS.put(name, bot);
        Thread t = new Thread(bot, "Bot-" + name);
        t.setDaemon(true);
        t.start();
    }

    public synchronized List<String> log() {
        return new ArrayList<>(log);
    }

    synchronized void print(String line) {
        for (String s : line.split("\n")) log.add(s);
        while (log.size() > 100) log.remove(0);
    }

    public void close() {
        BOTS.remove(name, this);
        try {
            if (socket != null) socket.close();
        } catch (IOException ignored) {
        }
    }

    @Override
    public void run() {
        int fails = 0;
        while (BOTS.get(name) == this) {
            long start = System.currentTimeMillis();
            connect();
            if (BOTS.get(name) != this) break;
            fails = System.currentTimeMillis() - start > 60000 ? 0 : fails + 1;
            if (fails >= 5) {
                print("Перезаход остановлен");
                break;
            }
            status = "перезаход";
            print("Перезайду через 30 секунд");
            try {
                Thread.sleep(30000);
            } catch (InterruptedException e) {
                break;
            }
        }
        status = "не в сети";
    }

    private void connect() {
        state = LOGIN;
        compression = -1;
        loaded = false;
        loginSent = false;
        status = "вход";
        try (Socket s = new Socket()) {
            socket = s;
            s.connect(new InetSocketAddress(host, port), 10000);
            s.setSoTimeout(40000);
            out = s.getOutputStream();
            DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
            print("Подключаюсь...");
            send(0x00, d -> {
                writeVarInt(d, 774);
                writeString(d, host);
                d.writeShort(port);
                writeVarInt(d, 2);
            });
            UUID id = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
            send(0x00, d -> {
                writeString(d, name);
                writeUuid(d, id);
            });
            while (BOTS.get(name) == this) {
                byte[] frame = new byte[readVarInt(in)];
                in.readFully(frame);
                DataInputStream p = new DataInputStream(new ByteArrayInputStream(frame));
                if (compression >= 0 && readVarInt(p) > 0) {
                    p = new DataInputStream(new InflaterInputStream(p));
                }
                int packet = readVarInt(p);
                if (state == LOGIN) login(packet, p);
                else if (state == CONFIG) config(packet, p);
                else play(packet, p);
            }
        } catch (Exception e) {
            print("Отключён: " + e.getMessage());
        }
    }

    private void login(int packet, DataInputStream p) throws IOException {
        switch (packet) {
            case 0x00 -> throw new IOException(readString(p));
            case 0x01 -> throw new IOException("сервер требует лицензию или шифрование");
            case 0x03 -> compression = readVarInt(p);
            case 0x04 -> {
                int message = readVarInt(p);
                send(0x02, d -> {
                    writeVarInt(d, message);
                    d.writeBoolean(false);
                });
            }
            case 0x02 -> {
                send(0x03, d -> { });
                state = CONFIG;
                clientInfo();
            }
            default -> { }
        }
    }

    private void clientInfo() throws IOException {
        send(0x00, d -> {
            writeString(d, "ru_ru");
            d.writeByte(2);
            writeVarInt(d, 0);
            d.writeBoolean(true);
            d.writeByte(127);
            writeVarInt(d, 1);
            d.writeBoolean(false);
            d.writeBoolean(true);
            writeVarInt(d, 2);
        });
    }

    private void config(int packet, DataInputStream p) throws IOException {
        switch (packet) {
            case 0x02 -> throw new IOException(text(readNbt(p, p.readByte())));
            case 0x03 -> {
                send(0x03, d -> { });
                state = PLAY;
                status = "в игре";
                print("Зашёл на сервер");
            }
            case 0x04 -> {
                long k = p.readLong();
                send(0x04, d -> d.writeLong(k));
            }
            case 0x05 -> {
                int k = p.readInt();
                send(0x05, d -> d.writeInt(k));
            }
            case 0x09 -> resourcePack(0x06, p);
            case 0x0E -> send(0x07, d -> writeVarInt(d, 0));
            default -> { }
        }
    }

    private void play(int packet, DataInputStream p) throws IOException {
        switch (packet) {
            case 0x0B -> send(0x0A, d -> d.writeFloat(5f));
            case 0x11, 0x12, 0x14, 0x39 -> BotWindow.receive(this, packet, p.readAllBytes());
            case 0x20 -> throw new IOException(text(readNbt(p, p.readByte())));
            case 0x2B -> {
                long k = p.readLong();
                send(0x1B, d -> d.writeLong(k));
            }
            case 0x3B -> {
                int k = p.readInt();
                send(0x2C, d -> d.writeInt(k));
            }
            case 0x46 -> {
                int teleport = readVarInt(p);
                send(0x00, d -> writeVarInt(d, teleport));
                if (!loaded) {
                    loaded = true;
                    send(0x2B, d -> { });
                }
            }
            case 0x4F -> resourcePack(0x30, p);
            case 0x74 -> {
                send(0x0F, d -> { });
                state = CONFIG;
                loaded = false;
                clientInfo();
            }
            case 0x77 -> {
                Object message = readNbt(p, p.readByte());
                if (p.readBoolean()) return;
                String line = text(message);
                print(line);
                String password = SAVED.getOrDefault(name, "");
                if (!loginSent && !password.isEmpty() && line.toLowerCase().contains("/login")) {
                    loginSent = true;
                    say("/login " + password);
                }
            }
            default -> { }
        }
    }

    public void hold(int newSlot) {
        slot = newSlot;
        action(0x34, d -> d.writeShort(newSlot));
    }

    public void use() {
        int number = ++sequence;
        action(0x40, d -> {
            writeVarInt(d, 0);
            writeVarInt(d, number);
            d.writeFloat(0);
            d.writeFloat(0);
        });
    }

    public void swing() {
        action(0x3C, d -> writeVarInt(d, 0));
    }

    public void click(int window, int stateId, int clicked, int button, int mode) {
        action(0x11, d -> {
            writeVarInt(d, window);
            writeVarInt(d, stateId);
            d.writeShort(clicked);
            d.writeByte(button);
            writeVarInt(d, mode);
            writeVarInt(d, 0);
            d.writeBoolean(false);
        });
    }

    public void closeWindow(int window) {
        action(0x12, d -> writeVarInt(d, window));
    }

    private void action(int packet, Body body) {
        try {
            if (state == PLAY) send(packet, body);
        } catch (IOException e) {
            print("Ошибка: " + e.getMessage());
        }
    }

    private void resourcePack(int reply, DataInputStream p) throws IOException {
        UUID id = new UUID(p.readLong(), p.readLong());
        for (int result : new int[]{3, 0}) {
            send(reply, d -> {
                writeUuid(d, id);
                writeVarInt(d, result);
            });
        }
    }

    public void say(String message) {
        if (message.isBlank()) return;
        if (state != PLAY) {
            print("Бот ещё не на сервере");
            return;
        }
        if (message.startsWith("/")) {
            action(0x06, d -> writeString(d, message.substring(1)));
        } else {
            action(0x08, d -> {
                writeString(d, message);
                d.writeLong(System.currentTimeMillis());
                d.writeLong(0);
                d.writeBoolean(false);
                writeVarInt(d, 0);
                d.write(new byte[3]);
                d.writeByte(0);
            });
        }
        print("> " + (message.matches("(?i)/(l|login|reg|register) .*") ? "(вход)" : message));
    }

    private synchronized void send(int packet, Body body) throws IOException {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(raw);
        writeVarInt(d, packet);
        body.write(d);
        byte[] data = raw.toByteArray();
        ByteArrayOutputStream framed = new ByteArrayOutputStream();
        DataOutputStream f = new DataOutputStream(framed);
        if (compression >= 0) {
            if (data.length >= compression) {
                writeVarInt(f, data.length);
                try (DeflaterOutputStream z = new DeflaterOutputStream(f)) {
                    z.write(data);
                }
            } else {
                writeVarInt(f, 0);
                f.write(data);
            }
            data = framed.toByteArray();
        }
        ByteArrayOutputStream full = new ByteArrayOutputStream();
        writeVarInt(new DataOutputStream(full), data.length);
        full.write(data);
        out.write(full.toByteArray());
        out.flush();
    }

    private static void writeVarInt(DataOutputStream d, int v) throws IOException {
        while ((v & ~0x7F) != 0) {
            d.writeByte((v & 0x7F) | 0x80);
            v >>>= 7;
        }
        d.writeByte(v);
    }

    private static int readVarInt(DataInputStream in) throws IOException {
        int value = 0;
        for (int shift = 0; shift < 35; shift += 7) {
            int b = in.readUnsignedByte();
            value |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return value;
        }
        throw new IOException("плохой пакет");
    }

    private static void writeString(DataOutputStream d, String s) throws IOException {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        writeVarInt(d, b.length);
        d.write(b);
    }

    private static String readString(DataInputStream in) throws IOException {
        byte[] b = new byte[readVarInt(in)];
        in.readFully(b);
        return new String(b, StandardCharsets.UTF_8);
    }

    private static void writeUuid(DataOutputStream d, UUID id) throws IOException {
        d.writeLong(id.getMostSignificantBits());
        d.writeLong(id.getLeastSignificantBits());
    }

    private static Object readNbt(DataInputStream in, int type) throws IOException {
        switch (type) {
            case 1 -> { return in.readByte(); }
            case 2 -> { return in.readShort(); }
            case 3 -> { return in.readInt(); }
            case 4 -> { return in.readLong(); }
            case 5 -> { return in.readFloat(); }
            case 6 -> { return in.readDouble(); }
            case 7, 11, 12 -> {
                int size = type == 7 ? 1 : type == 11 ? 4 : 8;
                in.readFully(new byte[in.readInt() * size]);
                return null;
            }
            case 8 -> { return in.readUTF(); }
            case 9 -> {
                int element = in.readByte();
                int n = in.readInt();
                List<Object> list = new ArrayList<>();
                for (int i = 0; i < n; i++) list.add(readNbt(in, element));
                return list;
            }
            case 10 -> {
                Map<String, Object> map = new HashMap<>();
                int t;
                while ((t = in.readByte()) != 0) {
                    String key = in.readUTF();
                    map.put(key, readNbt(in, t));
                }
                return map;
            }
            default -> throw new IOException("плохой NBT");
        }
    }

    private static String text(Object o) {
        StringBuilder b = new StringBuilder();
        if (o instanceof String s) b.append(s);
        else if (o instanceof List<?> list) list.forEach(v -> b.append(text(v)));
        else if (o instanceof Map<?, ?> m) {
            for (String key : new String[]{"", "text", "translate", "with", "extra"}) {
                if (m.containsKey(key)) b.append(text(m.get(key)));
            }
        }
        return b.toString().replaceAll("§.", "");
    }
}
