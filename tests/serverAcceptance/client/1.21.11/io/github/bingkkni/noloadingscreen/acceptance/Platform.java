package io.github.bingkkni.noloadingscreen.acceptance;
import net.minecraft.client.Minecraft;
public final class Platform {
    public static long window(Minecraft client) { return client.getWindow().handle(); }
    public static void capture(Minecraft client, String name) {
        net.minecraft.client.Screenshot.grab(client.gameDirectory, name + ".png", client.getMainRenderTarget(), 1, message -> System.out.println("[proxy-acceptance] SCREENSHOT " + message.getString()));
    }
}
