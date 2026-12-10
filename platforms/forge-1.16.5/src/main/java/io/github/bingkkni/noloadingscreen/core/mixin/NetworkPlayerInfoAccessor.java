package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.network.play.NetworkPlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(NetworkPlayerInfo.class)
public interface NetworkPlayerInfoAccessor {
	@Accessor("pendingTextures")
	boolean nls$pendingTextures();
}
