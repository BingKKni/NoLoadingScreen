package io.github.bingkkni.noloadingscreen.smoke;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingPauseScreen;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;

/** Checks real menu construction before and after the placeholder is released. */
public final class LoadingPauseSmoke {
    private static boolean preview;
    private static boolean handoff;

    private LoadingPauseSmoke() {}

    public static void sample(final Minecraft client) {
        if (!preview && PlaceholderWorld.active() && ClientUi.screen(client) == null && ClientUi.overlay(client) == null) {
            verifyMenu(client);
            preview = true;
        }
    }

    public static void afterLogin(final Minecraft client) {
        if (!NoLoadingScreen.isLoading() || PlaceholderWorld.active() || client.player == null) return;
        Screen previous = ClientUi.screen(client);
        if (previous != null) ClientUi.setScreen(client, null);
        verifyMenu(client);
        handoff = true;
    }

    private static void verifyMenu(final Minecraft client) {
        client.pauseGame(false);
        Screen menu = ClientUi.screen(client);
        if (!(menu instanceof LoadingPauseScreen) || menu.isPauseScreen() || menu.children().size() != 1) {
            throw new AssertionError("Singleplayer loading exposed an unsafe pause menu: " + menu);
        }
        ClientUi.setScreen(client, new PauseScreen(true));
        if (ClientUi.screen(client) != menu) throw new AssertionError("Direct pause-screen request bypassed loading guard");
        menu.onClose();
        if (ClientUi.screen(client) != null) throw new AssertionError("Loading menu did not resume the scene");
    }

    public static void verifyComplete() {
        if (!preview || !handoff) throw new AssertionError("Loading menu phases were not exercised: preview=" + preview + " handoff=" + handoff);
        Minecraft client = Minecraft.getInstance();
        if (NoLoadingScreen.isLoading()) throw new AssertionError("Loading policy did not finish before gameplay");
        client.pauseGame(false);
        if (!(ClientUi.screen(client) instanceof PauseScreen)) throw new AssertionError("Ready gameplay did not restore the vanilla menu");
        ClientUi.screen(client).onClose();
        NoLoadingScreen.LOGGER.info("[world-gpu] Preview, post-promotion, and ready pause menus passed");
    }
}
