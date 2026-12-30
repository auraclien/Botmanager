package dev.botmanager;

import io.netty.buffer.Unpooled;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.text.Text;

import java.util.*;

public class BotWindow extends Screen {
    private static final class Data {
        int window, state;
        List<ItemStack> inventory = new ArrayList<>();
        List<ItemStack> menu = new ArrayList<>();
    }

    private static final Map<Bot, Data> DATA = new HashMap<>();
    private static final String[] MODES = {"ЛКМ", "ПКМ", "Выбросить"};
    private static int mode;
    private final Bot bot;
    private int shown;

    public BotWindow(Bot bot) {
        super(Text.literal("Окно бота " + bot.name));
        this.bot = bot;
    }

    static void receive(Bot bot, int packet, byte[] bytes) {
        MinecraftClient client = MinecraftClient.getInstance();
        client.execute(() -> {
            if (client.getNetworkHandler() == null) return;
            try {
                RegistryByteBuf buf = new RegistryByteBuf(Unpooled.wrappedBuffer(bytes),
                        client.getNetworkHandler().getRegistryManager());
                Data data = DATA.computeIfAbsent(bot, b -> new Data());
                int window = buf.readVarInt();
                if (packet == 0x39) {
                    data.window = window;
                    data.menu = new ArrayList<>();
                } else if (packet == 0x11) {
                    data.window = 0;
                } else if (packet == 0x12) {
                    data.state = buf.readVarInt();
                    int count = buf.readVarInt();
                    List<ItemStack> list = new ArrayList<>();
                    for (int i = 0; i < count; i++) list.add(ItemStack.OPTIONAL_PACKET_CODEC.decode(buf));
                    if (window == 0) data.inventory = list;
                    else data.menu = list;
                } else {
                    data.state = buf.readVarInt();
                    int slot = buf.readShort();
                    List<ItemStack> list = window == 0 ? data.inventory : data.menu;
                    ItemStack stack = ItemStack.OPTIONAL_PACKET_CODEC.decode(buf);
                    if (slot >= 0 && slot < list.size()) list.set(slot, stack);
                }
            } catch (Exception e) {
                bot.print("Не прочитал предметы: " + e.getMessage());
            }
        });
    }

    private Data data() {
        return DATA.computeIfAbsent(bot, b -> new Data());
    }

    private List<ItemStack> slots() {
        return data().window == 0 ? data().inventory : data().menu;
    }

    private int slotX(int i) {
        return width / 2 - 90 + i % 9 * 20;
    }

    private int slotY(int i) {
        return 55 + i / 9 * 20;
    }

    @Override
    protected void init() {
        shown = slots().size();
        for (int i = 0; i < shown; i++) {
            int slot = i;
            add("", slotX(i), slotY(i), 20, () -> bot.click(data().window, data().state, slot,
                    mode == 0 ? 0 : 1, mode == 2 ? 4 : 0));
        }
        int x = width / 2 - 140;
        add("Нажатие по слоту: " + MODES[mode], width / 2 - 100, 30, 200, () -> {
            mode = (mode + 1) % 3;
            clearAndInit();
        });

        int y = height - 75;
        add("Вперёд", x + 95, y, 90, () -> bot.walk(1, 0));
        add("Влево", x, y + 25, 90, () -> bot.walk(0, -1));
        add("Назад", x + 95, y + 25, 90, () -> bot.walk(-1, 0));
        add("Вправо", x + 190, y + 25, 90, () -> bot.walk(0, 1));

        add("Слот: " + (bot.slot + 1), x, y, 90, () -> {
            bot.hold((bot.slot + 1) % 9);
            clearAndInit();
        });
        add("ПКМ предметом", x + 190, y, 90, bot::use);
        add("ЛКМ рукой", x + 190, y - 25, 90, bot::swing);

        add("Выбросить всё", x, y + 50, 90, this::dropAll);
        add("Закрыть меню", x + 95, y + 50, 90, () -> {
            if (data().window != 0) bot.closeWindow(data().window);
            data().window = 0;
        });
        add("К ботам", x + 190, y + 50, 90, () -> client.setScreen(new BotScreen()));
    }

    private void add(String label, int x, int y, int w, Runnable action) {
        addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> action.run())
                .dimensions(x, y, w, 20).build());
    }

    private void dropAll() {
        int size = slots().size();
        int from = data().window == 0 ? 9 : size - 36;
        int to = data().window == 0 ? 45 : size;
        for (int i = Math.max(0, from); i < Math.min(to, size); i++) {
            if (!slots().get(i).isEmpty()) bot.click(data().window, data().state, i, 1, 4);
        }
    }

    @Override
    public void tick() {
        if (shown != slots().size()) clearAndInit();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 12, 0xFFFFFFFF);
        ItemStack hovered = ItemStack.EMPTY;
        List<ItemStack> list = slots();
        for (int i = 0; i < Math.min(shown, list.size()); i++) {
            int x = slotX(i), y = slotY(i);
            context.drawItem(list.get(i), x + 2, y + 2);
            context.drawStackOverlay(textRenderer, list.get(i), x + 2, y + 2);
            if (mouseX >= x && mouseX < x + 20 && mouseY >= y && mouseY < y + 20) hovered = list.get(i);
        }
        if (!hovered.isEmpty()) context.drawItemTooltip(textRenderer, hovered, mouseX, mouseY);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
