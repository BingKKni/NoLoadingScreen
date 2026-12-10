package io.github.bingkkni.noloadingscreen.verification;

/** Fabric 1.21.11 verification suite executed inside KnotClient on Java 21. */
public final class SharedVerification {
	private SharedVerification() {}

	public static void run() throws Exception {
		int feature = Runtime.version().feature();
		if (feature != 21) {
			throw new AssertionError("Fabric 1.21.11 verification must execute on Java 21, got Java " + feature);
		}
		SandboxVerification.run();
		LoadingWorkVerification.run();
		RetainedLightQueueVerification.run();
		SkinPreloadVerification.run();
		JoinClassWarmupVerification.run();
		Fabric12111BehaviorVerification.run();
	}
}
