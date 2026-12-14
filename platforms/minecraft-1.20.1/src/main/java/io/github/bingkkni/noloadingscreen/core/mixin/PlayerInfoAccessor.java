package io.github.bingkkni.noloadingscreen.core.mixin;

import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import java.util.Map;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** PlayerInfo 皮肤/披风纹理表与待加载标记访问器。 */
@Mixin(PlayerInfo.class)
public interface PlayerInfoAccessor {
	@Accessor("textureLocations")
	Map<MinecraftProfileTexture.Type, ResourceLocation> nls$textureLocations();

	@Accessor("pendingTextures")
	boolean nls$pendingTextures();
}
