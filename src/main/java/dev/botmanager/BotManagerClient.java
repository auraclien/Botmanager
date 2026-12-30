package dev.botmanager;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class BotManagerClient implements ClientModInitializer {
    private ButtonWidget windowButton;

    @Override
    public void onInitializeClient() {
        KeyBinding.Category category = KeyBinding.Category.create(Identifier.of("botmanager", "main"));
        KeyBinding menu = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.botmanager.menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, category));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (menu.wasPressed()) {
                if (client.currentScreen == null) client.setScreen(new BotScreen());
            }
            if (client.currentScreen instanceof BotScreen screen
                    && !Screens.getButtons(screen).contains(windowButton)) {
                windowButton = ButtonWidget.builder(Text.literal("Окно бота"), b -> {
                    try {
                        var field = BotScreen.class.getDeclaredField("selected");
                        field.setAccessible(true);
                        Object name = field.get(null);
                        Bot bot = name == null ? null : Bot.BOTS.get((String) name);
                        if (bot != null) client.setScreen(new BotWindow(bot));
                    } catch (ReflectiveOperationException ignored) {
                    }
                }).dimensions(screen.width / 2 + 5, 262, 204, 20).build();
                Screens.getButtons(screen).add(windowButton);
            }
        });
    }
}
