package dev.botmanager.mixin;

import dev.botmanager.Background;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InGameHud.class)
public class HudMixin {
    @Inject(method = "setTitle", at = @At("HEAD"), cancellable = true)
    private void botmanager$title(Text title, CallbackInfo ci) {
        if (Background.active()) ci.cancel();
    }

    @Inject(method = "setSubtitle", at = @At("HEAD"), cancellable = true)
    private void botmanager$subtitle(Text subtitle, CallbackInfo ci) {
        if (Background.active()) ci.cancel();
    }

    @Inject(method = "setOverlayMessage", at = @At("HEAD"), cancellable = true)
    private void botmanager$overlay(Text message, boolean tinted, CallbackInfo ci) {
        if (Background.active()) ci.cancel();
    }

    @Inject(method = "setTitleTicks", at = @At("HEAD"), cancellable = true)
    private void botmanager$ticks(int fadeIn, int stay, int fadeOut, CallbackInfo ci) {
        if (Background.active()) ci.cancel();
    }

    @Inject(method = "clearTitle", at = @At("HEAD"), cancellable = true)
    private void botmanager$clear(CallbackInfo ci) {
        if (Background.active()) ci.cancel();
    }
}
