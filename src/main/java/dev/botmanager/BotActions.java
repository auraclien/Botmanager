package dev.botmanager;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import org.lwjgl.glfw.GLFW;

public final class BotActions {
    private static String follow;
    private static String master = "";
    private static boolean attack;
    private static int jumpTicks;

    public static void handle(MinecraftClient client, String line) {
        client.options.pauseOnLostFocus = false;
        String[] p = line.split("\t", 2);
        String arg = p.length > 1 ? p[1] : "";
        if (p[0].equals("SHOW")) {
            stop(client);
            show(client);
            return;
        }
        ClientPlayerEntity player = client.player;
        if (player == null) return;
        switch (p[0]) {
            case "SAY" -> {
                if (arg.startsWith("/")) player.networkHandler.sendChatCommand(arg.substring(1));
                else if (!arg.isBlank()) player.networkHandler.sendChatMessage(arg);
            }
            case "FOLLOW" -> {
                follow = arg;
                master = arg;
            }
            case "STOP" -> stop(client);
            case "JUMP" -> jumpTicks = 5;
            case "SNEAK" -> client.options.sneakKey.setPressed(!client.options.sneakKey.isPressed());
            case "ATTACK" -> attack = !attack;
            case "LEAVE" -> {
                stop(client);
                player.networkHandler.getConnection().disconnect(Text.literal("BotManager"));
            }
            default -> { }
        }
    }

    public static void show(MinecraftClient client) {
        long window = client.getWindow().getHandle();
        GLFW.glfwIconifyWindow(window);
        GLFW.glfwRestoreWindow(window);
        GLFW.glfwFocusWindow(window);
    }

    public static void stop(MinecraftClient client) {
        follow = null;
        attack = false;
        jumpTicks = 0;
        client.options.forwardKey.setPressed(false);
        client.options.sprintKey.setPressed(false);
        client.options.jumpKey.setPressed(false);
        client.options.sneakKey.setPressed(false);
    }

    public static void tick(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (player == null || client.world == null || Net.isMaster) return;

        boolean jump = jumpTicks > 0;

        if (follow != null) {
            boolean moving = false;
            double dist = 0;
            for (PlayerEntity other : client.world.getPlayers()) {
                if (!other.getName().getString().equals(follow)) continue;
                double dx = other.getX() - player.getX();
                double dz = other.getZ() - player.getZ();
                dist = Math.sqrt(dx * dx + dz * dz);
                if (dist > 3) {
                    player.setYaw((float) Math.toDegrees(Math.atan2(-dx, dz)));
                    moving = true;
                }
                break;
            }
            client.options.forwardKey.setPressed(moving);
            client.options.sprintKey.setPressed(moving && dist > 8);
            if (moving && (player.horizontalCollision || player.isTouchingWater())) jump = true;
        }

        if (follow != null || jumpTicks > 0) client.options.jumpKey.setPressed(jump);
        if (jumpTicks > 0 && --jumpTicks == 0) client.options.jumpKey.setPressed(false);

        if (attack && client.interactionManager != null && player.getAttackCooldownProgress(0.5f) >= 1f
                && client.crosshairTarget instanceof EntityHitResult hit
                && !hit.getEntity().getName().getString().equals(master)) {
            client.interactionManager.attackEntity(player, hit.getEntity());
            player.swingHand(Hand.MAIN_HAND);
        }
    }
}
