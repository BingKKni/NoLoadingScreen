package io.github.bingkkni.noloadingscreen.verification;

/** Shared 1.21.1 behavioral regression suite executed inside the CLIENT transformer on Java 21. */
public final class SharedVerification {
	private SharedVerification() {}

	public static void run() throws Exception {
		SandboxVerification.run();
		LoadingWorkVerification.run();
		RetainedLightQueueVerification.run();
		SkinPreloadVerification.run();
		JoinClassWarmupVerification.run();
		Minecraft1211BehaviorVerification.run();
	}
}
