package io.github.bingkkni.noloadingscreen.core.platform;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.services.ProfileResult;
import org.jspecify.annotations.Nullable;

/** 26.3（authlib 10）资料查询结果适配，ProfileResult 位于 services 包。 */
public final class ProfileLookup {
	private ProfileLookup() {}

	public static @Nullable GameProfile profile(final @Nullable Object result) {
		return result instanceof ProfileResult lookup ? lookup.profile() : null;
	}

	public static Object result(final GameProfile profile) {
		return new ProfileResult(profile);
	}
}
