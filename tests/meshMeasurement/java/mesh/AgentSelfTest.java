package mesh;

import java.util.Arrays;

interface Task<T> { T execute(int mode); }

public final class AgentSelfTest implements Task<String> {
    public String execute(int mode) {
        if (mode == 1) return null;
        if (mode == 2) throw new IllegalStateException("expected");
        return "mesh";
    }
    private static void upload(boolean skip) {
        if (skip) return;
        transfer();
    }
    private static void transfer() {}
    public static void main(String[] args) {
        Task<String> task = new AgentSelfTest();
        Markers.mark("begin");
        if (!"mesh".equals(task.execute(0))) throw new AssertionError();
        if (task.execute(1) != null) throw new AssertionError();
        try {
            task.execute(2);
            throw new AssertionError("exception missing");
        } catch (IllegalStateException expected) {}
        upload(true);
        upload(false);
        long[] actual = Markers.mark("end");
        long[] expected = {3, 1, 1, 1, 1, 1, 2};
        if (!Arrays.equals(actual, expected)) throw new AssertionError(Arrays.toString(actual));
        System.out.println("AgentSelfTest PASS " + Arrays.toString(actual));
    }
}
