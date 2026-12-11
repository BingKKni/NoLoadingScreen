package io.github.bingkkni.noloadingscreen.smoke;

import io.github.bingkkni.noloadingscreen.core.*;
import net.minecraft.client.Minecraft;

/** Read-only observations at engine boundaries, including saves and preload promotion. */
public final class WorldLifecycleProbe {
    private static boolean expectSave, captured, installed, finished;
    private static boolean preloading, preloadInstalled, preloadPromoting, preloadPromoted;

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void expectSave() {
        expectSave = true;
        captured = installed = finished = false;
        check(Minecraft.getInstance().getSingleplayerServer() != null, "Save must own a real integrated server");
    }

    public static void captured() {
        if (!expectSave) return;
        captured |= SavingWorldView.pending();
    }

    public static void installed() {
        if (!expectSave) return;
        installed |= SavingWorldView.saving() && SavingWorldView.retainingScene();
    }

    public static void finished() {
        if (!expectSave || !installed) return;
        finished |= !SavingWorldView.pending() && !SavingWorldView.saving() && !PlaceholderWorld.active();
    }

    public static void verifySave() {
        check(captured && installed && finished, "Real save ownership failed: captured=" + captured
            + " installed=" + installed + " finished=" + finished);
        check(!SavingWorldView.pending() && !SavingWorldView.saving(), "Save ownership leaked after disconnect");
        expectSave = false;
        NoLoadingScreen.LOGGER.info("[world-gpu] real save captured, installed, released");
    }

    public static void beginPreload() {
        preloading = true;
        preloadInstalled = false;
        preloadPromoting = false;
        preloadPromoted = false;
    }

    public static void preloadInstalled() {
        if (preloading) preloadInstalled = true;
    }

    public static void preloadPromoting() {
        if (preloading) preloadPromoting = true;
    }

    public static void preloadPromoted() {
        if (preloading) {
            check(!WorldPreload.active(), "Completion did not release WorldPreload ownership");
            preloadPromoted = true;
        }
    }

    public static void verifyPreload() {
        check(preloadInstalled && preloadPromoting && preloadPromoted,
            "Incomplete preload lifecycle: installed=" + preloadInstalled
                + " promoting=" + preloadPromoting + " promoted=" + preloadPromoted);
        preloading = false;
        NoLoadingScreen.LOGGER.info("[world-gpu] preload lifecycle verified");
    }
}
