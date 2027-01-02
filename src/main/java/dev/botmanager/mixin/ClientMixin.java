package dev.botmanager.mixin;

import dev.botmanager.Background;
import dev.botmanager.Sessions;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftClient.class)
public class ClientMixin {
    @Inject(method = "openGameMenu", at = @At("HEAD"), cancellable = true, require = 0)
    private void botmanager$back(boolean pauseOnly, CallbackInfo ci) {
        if (Sessions.controllingBot()) {
            Sessions.switchTo(Sessions.main);
            ci.cancel();
        }
    }

    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void botmanager$screen(Screen screen, CallbackInfo ci) {
        if (Background.active()) {
            Background.screen(screen);
            ci.cancel();
        }
    }
}
