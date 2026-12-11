package io.github.bingkkni.noloadingscreen.smoke;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderInteraction;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Real save-loop rendering and offline interaction observations. */
public final class NativeFeedbackSmoke {
    public static int hands, particles, overlays, mined, arms, teleports, sounds, reloads;
    private static boolean savingAction;

    private NativeFeedbackSmoke() {}

    public static void prepareMovementFloor(final ServerLevel level, final BlockPos base) {
        for (int x = -8; x <= 8; x++) {
            for (int z = -8; z <= 8; z++) {
                BlockPos floor = base.offset(x, -1, z);
                level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
                for (int y = 1; y <= 4; y++) level.setBlockAndUpdate(floor.above(y), Blocks.AIR.defaultBlockState());
            }
        }
    }

    public static void installed() {
        savingAction = mined > 0;
    }

    public static void frame() {
        Minecraft client = Minecraft.getInstance();
        if (!SavingWorldView.retainingScene() || savingAction || !PlaceholderWorld.bind()) return;
        try {
            Vec3 eye = client.player.getEyePosition();
            BlockPos pos = BlockPos.containing(eye).above();
            if (!client.level.isLoaded(pos)) throw new AssertionError("Local mining fixture chunk is unavailable");
            var before = client.level.getBlockState(pos);
            client.level.setBlock(pos, Blocks.STONE.defaultBlockState(), 3);
            Vec3 aim = Vec3.atCenterOf(pos).subtract(eye);
            client.player.setYRot((float) Math.toDegrees(Math.atan2(-aim.x, aim.z)));
            client.player.setXRot((float) -Math.toDegrees(Math.atan2(aim.y, Math.hypot(aim.x, aim.z))));
            client.player.setOldPosAndRot();
            PlaceholderInteraction.swing(client.player);
            if (!client.level.getBlockState(pos).isAir()) throw new AssertionError("Saving scene did not mine the local block");
            client.level.setBlock(pos, before, 3);
            try {
                var field = io.github.bingkkni.noloadingscreen.core.PlaceholderBlockEffects.class.getDeclaredField("localParticles");
                field.setAccessible(true);
                var captured = (java.util.Map<?, ?>) field.get(null);
                if (captured.isEmpty()) throw new AssertionError("Mining debris was not captured");
                particles++;
            } catch (NoSuchFieldException modern) {
                try {
                    var field = io.github.bingkkni.noloadingscreen.core.PlaceholderBlockEffects.class.getDeclaredField("debris");
                    field.setAccessible(true);
                    Object debris = field.get(null);
                    if (debris == null || (boolean) debris.getClass().getMethod("isEmpty").invoke(debris)) {
                        throw new AssertionError("Mining debris was not captured");
                    }
                    particles++;
                } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
            } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
            client.player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
            mined++;
            savingAction = true;
        } finally {
            PlaceholderWorld.unbind();
        }
    }

    public static void verify() {
        if (hands == 0 || particles == 0 || overlays == 0 || mined == 0 || teleports == 0 || sounds == 0) {
            throw new AssertionError("Missing native feedback: hands=" + hands + " particles=" + particles + " overlay=" + overlays + " mined=" + mined + " teleports=" + teleports + " sounds=" + sounds);
        }
        NoLoadingScreen.LOGGER.info("[world-gpu] Save feedback passed (hands={}, arms={}, particles={}, sounds={}, overlays={}, mined={})", hands, arms, particles, sounds, overlays, mined);
        NoLoadingScreen.LOGGER.info("[world-gpu] Full terrain reloads after promotion: {}", reloads);
    }
}
