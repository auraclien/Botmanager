package dev.botmanager;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;

public class BotScreen extends Screen {
    private static final int ROWS = 8;
    private static String selected;
    private static String nick = "";
    private static String message = "";
    private static int page;
    private String shown = "";

    public BotScreen() {
        super(Text.literal("BotManager"));
    }

    private static List<String> names() {
        List<String> list = new ArrayList<>(Bot.BOTS.keySet());
        list.sort(String::compareTo);
        return list;
    }

    private static String status(String name) {
        Bot bot = Bot.BOTS.get(name);
        if (bot == null) return "нет";
        List<String> log = bot.log();
        if (log.stream().anyMatch(s -> s.startsWith("Отключён"))) return "не в сети";
        if (log.contains("Зашёл на сервер") || log.size() >= 100) return "в игре";
        return "вход...";
    }

    private static String snapshot() {
        StringBuilder b = new StringBuilder();
        for (String n : names()) b.append(n).append(status(n));
        return b.toString();
    }

    @Override
    protected void init() {
        shown = snapshot();
        List<String> names = names();
        if (selected == null || !names.contains(selected)) selected = names.isEmpty() ? null : names.get(0);
        if (page * ROWS >= names.size()) page = 0;
        int left = width / 2 - 210;
        int right = width / 2 + 5;

        int y = 35;
        for (String n : names.subList(page * ROWS, Math.min(names.size(), (page + 1) * ROWS))) {
            String state = status(n);
            button((n.equals(selected) ? "> " : "") + n + " | " + state, left, y, 180, () -> {
                selected = n;
                clearAndInit();
            });
            button(state.equals("не в сети") ? "▶" : "■", left + 184, y, 20, () -> {
                Bot bot = Bot.BOTS.get(n);
                if (bot == null) return;
                bot.close();
                if (state.equals("не в сети")) add(n);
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

        field(right, 238, 140, 256, message, s -> message = s);
        button("Отправить", right + 144, 238, 60, () -> {
            Bot bot = selected == null ? null : Bot.BOTS.get(selected);
            if (bot != null) bot.say(message);
        });
    }

    private void add(String name) {
        if (client.getNetworkHandler() == null) return;
        if (client.getNetworkHandler().getConnection().getAddress() instanceof InetSocketAddress a) {
            Bot.add(name, a.getHostString(), a.getPort());
            if (Bot.BOTS.containsKey(name)) selected = name;
        }
    }

    private void field(int x, int y, int w, int max, String value, java.util.function.Consumer<String> save) {
        TextFieldWidget field = new TextFieldWidget(textRenderer, x, y, w, 20, Text.empty());
        field.setMaxLength(max);
        field.setText(value);
        field.setChangedListener(save);
        addDrawableChild(field);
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
        context.drawCenteredTextWithShadow(textRenderer,
                Text.literal("BotManager: ботов " + Bot.BOTS.size()), width / 2, 15, 0xFFFFFFFF);
        Bot bot = selected == null ? null : Bot.BOTS.get(selected);
        if (bot == null) return;
        List<String> lines = bot.log();
        int y = 37;
        for (String line : lines.subList(Math.max(0, lines.size() - 19), lines.size())) {
            context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(line, 205),
                    width / 2 + 5, y, 0xFFFFFFFF);
            y += 10;
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
