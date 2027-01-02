package dev.botmanager.mixin;

import dev.botmanager.Sessions;
import net.minecraft.client.MinecraftClient;
import net.minecraft.network.NetworkThreadUtils;
import net.minecraft.network.OffThreadException;
import net.minecraft.network.PacketApplyBatcher;
import net.minecraft.network.listener.PacketListener;
import net.minecraft.network.packet.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(NetworkThreadUtils.class)
public class ThreadMixin {
    @Inject(method = "forceMainThread(Lnet/minecraft/network/packet/Packet;Lnet/minecraft/network/listener/PacketListener;Lnet/minecraft/network/PacketApplyBatcher;)V",
            at = @At("HEAD"))
    private static <T extends PacketListener> void botmanager$route(Packet<T> packet, T listener,
            PacketApplyBatcher batcher, CallbackInfo ci) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!client.isOnThread() && Sessions.isOurs(listener)) {
            client.execute(() -> Sessions.handle(packet, listener));
            throw OffThreadException.INSTANCE;
        }
    }
}
