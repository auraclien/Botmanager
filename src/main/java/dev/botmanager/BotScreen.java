package dev.botmanager;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

public class BotScreen extends Screen {
    private static final int ROWS = 8;
    private static String selected;
    private static String nick = "", password = "", message = "";
    private static int page;
    private String shown = "";
    private int chatX, chatW;

    public BotScreen() {
        super(Text.literal("BotManager"));
    }

    private static String snapshot() {
        StringBuilder b = new StringBuilder();
        for (String n : Sessions.SAVED.keySet()) b.append(n).append(Sessions.status(n));
        return b.toString();
    }

    @Override
    protected void init() {
        shown = snapshot();
        List<String> names = new ArrayList<>(Sessions.SAVED.keySet());
        if (selected == null || !names.contains(selected)) selected = names.isEmpty() ? null : names.get(0);
        if (page * ROWS >= names.size()) page = 0;
        int left = Math.max(10, width / 2 - 300);
        chatX = left + 214;
        chatW = Math.min(400, width - chatX - 10);

        int y = 35;
        for (String n : names.subList(page * ROWS, Math.min(names.size(), (page + 1) * ROWS))) {
            button((n.equals(selected) ? "> " : "") + n + " | " + Sessions.status(n), left, y, 156, () -> {
                selected = n;
                nick = n;
                password = Sessions.SAVED.getOrDefault(n, "");
                clearAndInit();
            });
            button(Sessions.running(n) ? "■" : "▶", left + 160, y, 20, () -> {
                if (Sessions.running(n)) Sessions.stop(n);
                else Sessions.start(n);
                clearAndInit();
            });
            button("✖", left + 184, y, 20, () -> {
                Sessions.stop(n);
                Sessions.SAVED.remove(n);
                Sessions.save();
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
            Sessions.start(nick.trim());
            selected = nick.trim();
            clearAndInit();
        });
        field(left, 262, 120, 64, password, s -> password = s);
        button("Запомнить", left + 124, 262, 80, () -> {
            if (selected != null) {
                Sessions.SAVED.put(selected, password.trim());
                Sessions.save();
            }
        });
        button("Запустить всех", left, 286, 204, () -> Sessions.SAVED.keySet().forEach(Sessions::start));

        TextFieldWidget chat = field(chatX, 238, chatW - 110, 256, message, s -> message = s);
        button("", chatX + chatW - 106, 238, 22, () -> chat.setText(""));
        button("Отправить", chatX + chatW - 80, 238, 80, () -> {
            if (selected != null) Sessions.say(selected, message);
        });
        button("Отправить всем", chatX, 262, chatW / 2 - 2, () -> Sessions.sayAll(message));
        button("Взять управление", chatX + chatW / 2 + 2, 262, chatW / 2 - 2, () -> {
            if (selected != null) Sessions.control(selected);
        });
        String now = Sessions.controlled();
        if (now != null) {
            button("Вернуться на главный (сейчас " + now + ")", chatX, 286, chatW, () -> Sessions.switchTo(Sessions.main));
        }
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
        if (selected == null) return;
        List<OrderedText> lines = new ArrayList<>();
        for (String line : Sessions.log(selected)) lines.addAll(textRenderer.wrapLines(Text.literal(line), chatW));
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
