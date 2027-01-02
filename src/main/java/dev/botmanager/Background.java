package dev.botmanager;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;

public final class Background {
    private static Object get(String name) {
        try {
            var field = Sessions.class.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(null);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    /** true, пока обрабатывается аккаунт, которым ты сейчас не управляешь. */
    public static boolean active() {
        Object running = get("running");
        return running != null && running != get("active");
    }

    public static void screen(Screen screen) {
        Sessions.Session session = (Sessions.Session) get("running");
        if (screen == null || screen instanceof HandledScreen<?>) session.screen = screen;
    }
}
