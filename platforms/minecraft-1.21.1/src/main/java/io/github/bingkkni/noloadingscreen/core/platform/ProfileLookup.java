package io.github.bingkkni.noloadingscreen.core.platform;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.yggdrasil.ProfileResult;
import org.jspecify.annotations.Nullable;

/** Launcher profile lookup adapter for 1.21.1 Authlib. */
public final class ProfileLookup {
	private ProfileLookup() {}

	public static @Nullable GameProfile profile(final @Nullable Object result) {
		return result instanceof ProfileResult lookup ? lookup.profile() : null;
	}

	public static Object result(final GameProfile profile) {
		return new ProfileResult(profile);
	}
}
