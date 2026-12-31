package dev.botmanager;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;

public class BotScreen extends Screen {
    private static final int ROWS = 8;
    private static String selected;
    private static String nick = "", password = "", message = "";
    private static int page;
    private String shown = "";
    private int left, chatX, chatW;

    public BotScreen() {
        super(Text.literal("BotManager"));
    }

    private static String status(String name) {
        Bot bot = Bot.BOTS.get(name);
        return bot == null ? "выкл" : bot.status;
    }

    private static String snapshot() {
        StringBuilder b = new StringBuilder();
        for (String n : Bot.SAVED.keySet()) b.append(n).append(status(n));
        return b.toString();
    }

    @Override
    protected void init() {
        shown = snapshot();
        List<String> names = new ArrayList<>(Bot.SAVED.keySet());
        if (selected == null || !names.contains(selected)) selected = names.isEmpty() ? null : names.get(0);
        if (page * ROWS >= names.size()) page = 0;
        left = Math.max(10, width / 2 - 300);
        chatX = left + 214;
        chatW = Math.min(400, width - chatX - 10);

        int y = 35;
        for (String n : names.subList(page * ROWS, Math.min(names.size(), (page + 1) * ROWS))) {
            String state = status(n);
            boolean off = state.equals("выкл") || state.equals("не в сети");
            button((n.equals(selected) ? "> " : "") + n + " | " + state, left, y, 156, () -> {
                selected = n;
                password = Bot.SAVED.getOrDefault(n, "");
                nick = n;
                clearAndInit();
            });
            button(off ? "▶" : "■", left + 160, y, 20, () -> {
                Bot bot = Bot.BOTS.get(n);
                if (bot != null) bot.close();
                if (off) add(n);
                clearAndInit();
            });
            button("✖", left + 184, y, 20, () -> {
                Bot bot = Bot.BOTS.get(n);
                if (bot != null) bot.close();
                Bot.SAVED.remove(n);
                Bot.save();
                clearAndInit();
            });
            y += 22;
        }
        if (names.size() > ROWS) {
            button("Ещё боты", left, 213, 204, () -> {
                page++;
                clearAndInit();
            });
        }

        field(left, 238, 180, 16, nick, s -> nick = s);
        button("+", left + 184, 238, 20, () -> {
            add(nick.trim());
            clearAndInit();
        });
        field(left, 262, 120, 64, password, s -> password = s);
        button("Запомнить", left + 124, 262, 80, () -> {
            if (selected != null) {
                Bot.SAVED.put(selected, password.trim());
                Bot.save();
            }
        });
        button("Запустить всех", left, 286, 204, this::startAll);

        TextFieldWidget chat = field(chatX, 238, chatW - 110, 256, message, s -> message = s);
        button("", chatX + chatW - 106, 238, 22, () -> chat.setText(""));
        button("Отправить", chatX + chatW - 80, 238, 80, () -> {
            Bot bot = current();
            if (bot != null) bot.say(message);
        });
        button("Отправить всем", chatX, 262, chatW / 2 - 2, () -> Bot.BOTS.values().forEach(b -> b.say(message)));
        button("Окно бота", chatX + chatW / 2 + 2, 262, chatW / 2 - 2, () -> {
            Bot bot = current();
            if (bot != null) client.setScreen(new BotWindow(bot));
        });
    }

    private Bot current() {
        return selected == null ? null : Bot.BOTS.get(selected);
    }

    private void add(String name) {
        if (client.getNetworkHandler() == null) return;
        if (client.getNetworkHandler().getConnection().getAddress() instanceof InetSocketAddress a) {
            Bot.add(name, a.getHostString(), a.getPort());
            if (Bot.BOTS.containsKey(name)) selected = name;
        }
    }

    private void startAll() {
        if (client.getNetworkHandler() == null) return;
        if (!(client.getNetworkHandler().getConnection().getAddress() instanceof InetSocketAddress a)) return;
        Thread t = new Thread(() -> {
            for (String name : Bot.SAVED.keySet()) {
                if (Bot.BOTS.containsKey(name)) continue;
                Bot.add(name, a.getHostString(), a.getPort());
                try {
                    Thread.sleep(5000);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
        t.setDaemon(true);
        t.start();
    }

    private TextFieldWidget field(int x, int y, int w, int max, String value, java.util.function.Consumer<String> save) {
        TextFieldWidget field = new TextFieldWidget(textRenderer, x, y, w, 20, Text.empty());
        field.setMaxLength(max);
        field.setText(value);
        field.setChangedListener(save);
        return addDrawableChild(field);
    }

    private void button(String label, int x, int y, int w, Runnable action) {
        addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> action.run())
                .dimensions(x, y, w, 20).build());
    }

    @Override
    public void tick() {
        if (!shown.equals(snapshot())) clearAndInit();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        context.drawItem(new ItemStack(Items.LAVA_BUCKET), chatX + chatW - 103, 240);
        context.drawCenteredTextWithShadow(textRenderer,
                Text.literal("BotManager | поля слева: ник и пароль"), width / 2, 15, 0xFFFFFFFF);
        Bot bot = current();
        if (bot == null) return;
        List<OrderedText> lines = new ArrayList<>();
        for (String line : bot.log()) lines.addAll(textRenderer.wrapLines(Text.literal(line), chatW));
        int y = 37;
        for (OrderedText line : lines.subList(Math.max(0, lines.size() - 19), lines.size())) {
            context.drawTextWithShadow(textRenderer, line, chatX, y, 0xFFFFFFFF);
            y += 10;
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
