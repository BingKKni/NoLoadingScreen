package io.github.bingkkni.noloadingscreen.core.platform;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.yggdrasil.ProfileResult;
import org.jspecify.annotations.Nullable;

/** 封装不同 authlib 版本的 ProfileResult 档案结果读写。 */
public final class ProfileLookup {
	private ProfileLookup() {}

	// 提取 Minecraft#profileFuture 携带的 GameProfile
	public static @Nullable GameProfile profile(final @Nullable Object result) {
		return result instanceof ProfileResult lookup ? lookup.profile() : null;
	}

	// 构造与启动器查询一致的 ProfileResult 供测试夹具使用
	public static Object result(final GameProfile profile) {
		return new ProfileResult(profile);
	}
}
