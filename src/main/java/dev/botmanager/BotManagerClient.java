package dev.botmanager;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

public class BotScreen extends Screen {
    private static String target; // null = все
    private static String typed = "";
    private int knownBots;
    private boolean portBusy;

    public BotScreen() {
        super(Text.literal("BotManager"));
    }

    @Override
    protected void init() {
        knownBots = Net.BOTS.size();
        int x = width / 2 - 100;
        if (!Net.isMaster && Net.connected) {
            button("Вернуться в главное окно", x, 70, 200, () -> {
                Net.back();
                close();
            });
            return;
        }
        if (!Net.isMaster) {
            button("Сделать это окно главным", x, 70, 200, () -> {
                portBusy = !Net.becomeMaster();
                clearAndInit();
            });
            return;
        }
        if (target != null && !Net.BOTS.containsKey(target)) target = null;
        button("Кому: " + (target == null ? "всем" : target), x, 45, 200, this::nextTarget);

        TextFieldWidget field = new TextFieldWidget(textRenderer, x, 70, 140, 20, Text.literal("Чат"));
        field.setMaxLength(256);
        field.setText(typed);
        field.setChangedListener(s -> typed = s);
        addDrawableChild(field);
        button("Отправить", x + 145, 70, 55, () -> Net.send(target, "SAY\t" + typed));

        button("За мной", x, 95, 98, () -> {
            if (client.player != null) Net.send(target, "FOLLOW\t" + client.player.getName().getString());
        });
        button("Стоп", x + 102, 95, 98, () -> Net.send(target, "STOP"));
        button("Прыжок", x, 120, 98, () -> Net.send(target, "JUMP"));
        button("Присесть вкл/выкл", x + 102, 120, 98, () -> Net.send(target, "SNEAK"));
        button("Атака вкл/выкл", x, 145, 98, () -> Net.send(target, "ATTACK"));
        button("Выйти с сервера", x + 102, 145, 98, () -> Net.send(target, "LEAVE"));
        button("Перейти в окно выбранного бота", x, 170, 200, () -> {
            if (target != null) {
                Net.send(target, "SHOW");
                close();
            }
        });
    }

    private void button(String label, int x, int y, int w, Runnable action) {
        addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> action.run())
                .dimensions(x, y, w, 20).build());
    }

    private void nextTarget() {
        List<String> names = new ArrayList<>(Net.BOTS.keySet());
        names.sort(String::compareTo);
        int i = target == null ? 0 : names.indexOf(target) + 1;
        target = i < names.size() ? names.get(i) : null;
        clearAndInit();
    }

    @Override
    public void tick() {
        if (knownBots != Net.BOTS.size()) clearAndInit();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        String status = Net.isMaster ? "Ботов подключено: " + Net.BOTS.size()
                : portBusy ? "Главное окно уже есть (или порт 25599 занят)"
                : Net.connected ? "Это окно — бот, подключено к главному"
                : "Главное окно ещё не выбрано";
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 15, 0xFFFFFFFF);
        context.drawCenteredTextWithShadow(textRenderer, Text.literal(status), width / 2, 30, 0xFFAAAAAA);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
