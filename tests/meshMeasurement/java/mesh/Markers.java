package mesh;

public final class Markers {
    private Markers() {}
    // Only this test-owned class calls the native agent; renderers are never called by JNI.
    public static native long[] mark(String phase);
}
