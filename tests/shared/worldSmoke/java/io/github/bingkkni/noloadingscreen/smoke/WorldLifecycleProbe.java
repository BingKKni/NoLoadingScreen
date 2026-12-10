package io.github.bingkkni.noloadingscreen.smoke;

import io.github.bingkkni.noloadingscreen.core.*;
import io.github.bingkkni.noloadingscreen.core.platform.ImmersivePlatform;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.Blocks;

/** Read-only observations at engine boundaries, including saves too fast to sample in a frame. */
public final class WorldLifecycleProbe {
    private static boolean expectSave, captured, installed, finished;
    private static boolean immersive, completed;
    private static final List<Integer> stages = new ArrayList<>();
    private static int farSections, farGateCalls;
    private static boolean farGateSatisfied;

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
        installed |= SavingWorldView.saving() && SavingWorldView.visible();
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

    public static void beginImmersive() {
        stages.clear();
        completed = false;
        immersive = true;
        farSections = farGateCalls = 0;
        farGateSatisfied = false;
    }

    public static void transition(ImmersiveStage next) {
        if (!immersive) return;
        int order = next.order();
        check(order == stages.size() + 1, "Immersive transition order: " + stages + " -> " + next);
        stages.add(order);
        check(ImmersiveLoading.allowsCloudsPass() == (order >= 2), "Cloud work gate at " + next);
        check(ImmersiveLoading.allowsSkyPass() == (order >= 3), "Sky work gate at " + next);
        check(ImmersiveLoading.suppressesAmbientParticles() == (order < 7), "Particle work gate at " + next);
        Minecraft client = Minecraft.getInstance();
        if (order == 6) {
            farSections = ImmersivePlatform.countRenderedSections(client);
            check(farGateSatisfied, "Near terrain started without the actual far-terrain work gate");
        }
        if (order == 7) {
            check(client.level != null && client.player != null, "Stage 7 needs real world/player");
            check(client.level.hasChunkAt(client.player.blockPosition()), "Near spawn chunk absent at Stage 7");
            check(ImmersivePlatform.hasRenderedAllSections(client), "Near terrain work unfinished at Stage 7");
            // transitionTo returns before the engine applies its deferred block/entity attachments.
            check(!client.level.getBlockState(WorldImmersiveGpuSmoke.anvilPos).is(Blocks.ANVIL), "Anvil admitted before decorations stage");
            check(!client.level.getBlockState(WorldImmersiveGpuSmoke.grassPos).is(Blocks.SHORT_GRASS), "Grass admitted before decorations stage");
            check(!client.level.getBlockState(WorldImmersiveGpuSmoke.flowerPos).is(Blocks.POPPY), "Flower admitted before decorations stage");
            for (var entity : client.level.entitiesForRendering()) {
                check(entity.getCustomName() == null || !"NlsImmersiveMarker".equals(entity.getCustomName().getString()),
                    "Saved entity admitted before Stage 7 attachment");
            }
        }
        NoLoadingScreen.LOGGER.info("[world-gpu] observed actual transition {}", order);
    }

    public static void farGate(boolean ready) {
        if (!immersive) return;
        farGateCalls++;
        farGateSatisfied |= ready;
    }

    public static void completed() {
        if (!immersive) return;
        check(!ImmersiveLoading.active(), "Completion did not release immersive ownership");
        completed = true;
    }

    public static void verifyImmersive() {
        check(stages.equals(List.of(1, 2, 3, 4, 5, 6, 7)) && completed,
            "Incomplete immersive lifecycle: " + stages + " completed=" + completed);
        immersive = false;
        NoLoadingScreen.LOGGER.info("[world-gpu] transitions={} farVisibleSections={} farGateCalls={} completion verified", stages, farSections, farGateCalls);
    }
}
