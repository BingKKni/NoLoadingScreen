package io.github.bingkkni.noloadingscreen.core.platform;

/** 1.21.11 已移除全局纹理矩阵，回滚为空操作。 */
public final class TextureState {
	private static final Runnable NO_GLOBAL_MATRIX = () -> {};
	private TextureState() {}
	public static Runnable rollback() { return NO_GLOBAL_MATRIX; }
}
