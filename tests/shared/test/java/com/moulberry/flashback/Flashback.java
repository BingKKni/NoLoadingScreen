package com.moulberry.flashback;

public final class Flashback {
	public static boolean inReplay;
	public static Object server;

	public static boolean isInReplay() {
		return inReplay;
	}

	public static Object getReplayServer() {
		return server;
	}
}
