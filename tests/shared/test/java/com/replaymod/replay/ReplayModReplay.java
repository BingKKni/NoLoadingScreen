package com.replaymod.replay;

public final class ReplayModReplay {
	public static ReplayModReplay instance;
	public Object handler;
	public boolean fail;

	public Object getReplayHandler() {
		if (fail) throw new LinkageError("Mock API failure");
		return handler;
	}
}
