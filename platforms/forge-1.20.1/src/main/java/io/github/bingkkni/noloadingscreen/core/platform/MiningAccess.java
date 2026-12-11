package io.github.bingkkni.noloadingscreen.core.platform;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.BlockHitResult;

/** Uses Forge's public hit-context API so block particle extensions retain their full input. */
public final class MiningAccess {
    private MiningAccess() {}

    public static double reach(final Minecraft client, final LocalPlayer player) {
        return client.gameMode.getPickRange();
    }

    public static void crack(final Minecraft client, final BlockHitResult hit) {
        client.particleEngine.addBlockHitEffects(hit.getBlockPos(), hit);
    }
}
