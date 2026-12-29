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
    private static String selected; // null = главный аккаунт
    private static String nick = "";
    private static String message = "";
    private int knownBots;

    public BotScreen() {
        super(Text.literal("BotManager"));
    }

    @Override
    protected void init() {
        knownBots = Bot.BOTS.size();
        if (selected != null && !Bot.BOTS.containsKey(selected)) selected = null;
        int x = width / 2 - 100;

        field(x, 30, 16, nick, s -> nick = s);
        button("Добавить", x + 145, 30, 55, this::addBot);
        button(selected == null ? "Сейчас: главный (я)" : "Сейчас: " + selected, x, 55, 140, this::next);
        button("Удалить", x + 145, 55, 55, () -> {
            Bot bot = current();
            if (bot != null) bot.close();
            clearAndInit();
        });
        field(x, 80, 256, message, s -> message = s);
        button("Отправить", x + 145, 80, 55, this::sendMessage);
        button("Главный аккаунт", x, 105, 200, () -> {
            selected = null;
            clearAndInit();
        });
    }

    private void field(int x, int y, int max, String value, java.util.function.Consumer<String> save) {
        TextFieldWidget field = new TextFieldWidget(textRenderer, x, y, 140, 20, Text.empty());
        field.setMaxLength(max);
        field.setText(value);
        field.setChangedListener(save);
        addDrawableChild(field);
    }

    private void button(String label, int x, int y, int w, Runnable action) {
        addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> action.run())
                .dimensions(x, y, w, 20).build());
    }

    private Bot current() {
        return selected == null ? null : Bot.BOTS.get(selected);
    }

    private void sendMessage() {
        Bot bot = current();
        if (bot != null) {
            bot.say(message);
        } else if (client.player != null && !message.isBlank()) {
            if (message.startsWith("/")) client.player.networkHandler.sendChatCommand(message.substring(1));
            else client.player.networkHandler.sendChatMessage(message);
        }
    }

    private void addBot() {
        if (client.getNetworkHandler() == null) return;
        if (client.getNetworkHandler().getConnection().getAddress() instanceof InetSocketAddress a) {
            Bot.add(nick.trim(), a.getHostString(), a.getPort());
            if (Bot.BOTS.containsKey(nick.trim())) selected = nick.trim();
            clearAndInit();
        }
    }

    private void next() {
        List<String> names = new ArrayList<>(Bot.BOTS.keySet());
        names.sort(String::compareTo);
        int i = selected == null ? 0 : names.indexOf(selected) + 1;
        selected = i < names.size() ? names.get(i) : null;
        clearAndInit();
    }

    @Override
    public void tick() {
        if (knownBots != Bot.BOTS.size()) clearAndInit();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(textRenderer,
                Text.literal("BotManager: ботов " + Bot.BOTS.size()), width / 2, 15, 0xFFFFFFFF);
        Bot bot = current();
        if (bot == null) return;
        List<String> lines = bot.log();
        int rows = Math.max(1, Math.min(14, (height - 140) / 10));
        int y = 132;
        for (String line : lines.subList(Math.max(0, lines.size() - rows), lines.size())) {
            context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(line, 300),
                    width / 2 - 150, y, 0xFFFFFFFF);
            y += 10;
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
