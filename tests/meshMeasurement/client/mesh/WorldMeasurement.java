package mesh;

import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.platform.ClientReadiness;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;

/** Opens one copied existing save; measurement ends before the positive-control edit. */
public final class WorldMeasurement {
    private static int state;
    private static long started, activated, sampled, stableSince, controlStarted;
    private static long[] previous, end;
    private static boolean nested;
    private static BlockPos edit;

    public static void frame(Minecraft client) throws Exception {
        long now = System.nanoTime();
        if (nested || state == 3) return;
        nested = true;
        try {
            if (state == 0) {
                if (!(client.screen instanceof TitleScreen) || client.getOverlay() != null) return;
                NoLoadingScreenConfig.get().enabled = true;
                NoLoadingScreenConfig.get().loadWorld = true;
                NoLoadingScreenConfig.get().immersiveMode = Boolean.getBoolean("mesh.immersive");
                started = now;
                state = 1;
                Markers.mark("begin-before-preparation");
                client.createWorldOpenFlows().openWorld("measurement", () -> { throw new AssertionError("World open cancelled"); });
                return;
            }
            if (now - started > 180_000_000_000L) {
                Markers.mark("timeout-incomplete");
                throw new AssertionError("Measurement or positive control did not drain");
            }
            if (client.level == null || client.player == null || PlaceholderWorld.active()
                    || ImmersiveLoading.active() || !ClientReadiness.loaded(client.player)) return;
            if (activated == 0) {
                activated = now;
                Markers.mark("activation");
                System.out.println("MESH_ACTIVATION_CAMERA " + client.player.position() + " yaw=" + client.player.getYRot() + " pitch=" + client.player.getXRot());
            }
            if (now - sampled < 1_000_000_000L) return;
            sampled = now;
            long[] values = Markers.mark(state == 1 ? "drain-sample" : "control-sample");
            boolean quiet = previous != null && Arrays.equals(values, previous)
                    && values[0] == values[1] + values[2] + values[3];
            boolean drained = rendererDrained(client);
            if (!quiet || !drained) stableSince = now;
            previous = values;
            if (state == 1 && now - activated > 10_000_000_000L && now - stableSince > 5_000_000_000L) {
                end = Markers.mark("end-after-drain");
                System.out.println("MESH_CAMERA " + client.player.position() + " yaw=" + client.player.getYRot() + " pitch=" + client.player.getXRot());
                edit = client.player.blockPosition().relative(client.player.getDirection(), 3).above();
                var server = client.getSingleplayerServer();
                var dimension = client.level.dimension();
                server.execute(() -> {
                    var level = server.getLevel(dimension);
                    level.setBlockAndUpdate(edit, level.getBlockState(edit).is(Blocks.GOLD_BLOCK)
                            ? Blocks.DIAMOND_BLOCK.defaultBlockState() : Blocks.GOLD_BLOCK.defaultBlockState());
                });
                state = 2;
                controlStarted = now;
            } else if (state == 2 && now - controlStarted > 2_000_000_000L) {
                var block = client.level.getBlockState(edit);
                if (!block.is(Blocks.GOLD_BLOCK) && !block.is(Blocks.DIAMOND_BLOCK)) return;
                if (values[5] != 1 || values[6] != 2) throw new AssertionError("Hooks unvalidated");
                if (values[0] <= end[0] || values[1] <= end[1] || values[4] <= end[4]) return;
                long[] control = Markers.mark("positive-control-end");
                boolean pass = control[0] > end[0] && control[1] > end[1] && control[4] > end[4]
                        && control[5] == 1 && control[6] == 2;
                Files.writeString(Path.of("measurement-result.txt"), "drain=complete\npositive_control=" + pass + "\n");
                state = 3;
                if (!pass) throw new AssertionError("Hooks unvalidated or positive control missing");
                System.out.println("MESH_MEASUREMENT_PASS");
                client.stop();
            }
        } finally {
            nested = false;
        }
    }

    private static boolean rendererDrained(Minecraft client) throws Exception {
        if (Boolean.getBoolean("mesh.sodium")) {
            // Public read-only APIs; no field access or JNI calls into Sodium.
            Class<?> type = Class.forName("net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer");
            Object renderer = type.getMethod("instance").invoke(null);
            Object debug = type.getMethod("getDebugStrings").invoke(renderer);
            boolean complete = (boolean) type.getMethod("isTerrainRenderComplete").invoke(renderer);
            String gauges = debug.toString();
            complete &= gauges.matches("(?s).*Permits=0+ .*Busy=0+ [|].*");
            System.out.println("MESH_DRAIN complete=" + complete + " " + debug);
            return complete;
        }
        var dispatcher = client.levelRenderer.getSectionRenderDispatcher();
        boolean complete = client.levelRenderer.hasRenderedAllSections() && dispatcher.isQueueEmpty()
                && dispatcher.getToBatchCount() == 0 && dispatcher.getToUpload() == 0;
        System.out.println("MESH_DRAIN complete=" + complete + " " + dispatcher.getStats());
        return complete;
    }
}
