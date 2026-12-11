package io.github.bingkkni.noloadingscreen.core;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Opt-in client-thread diagnostics. Enable with -Dnls.debug=true. */
public final class ClientDiagnostics {
	public static final boolean ENABLED = Boolean.getBoolean("nls.debug");
	private static final Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
	private static final Map<String, String> states = new HashMap<String, String>();
	private static final Set<String> seen = new HashSet<String>();
	private static String scope;

	private ClientDiagnostics() {}

	public static void begin(final String name) {
		if (!ENABLED) return;
		scope = name;
		counts.clear();
		seen.clear();
		event("begin", name);
	}

	public static void end(final String name) {
		if (!ENABLED || !name.equals(scope)) return;
		event("end", name + " " + counts);
		scope = null;
		counts.clear();
		seen.clear();
	}

	public static boolean first(final String name) {
		return ENABLED && scope != null && seen.add(name);
	}

	public static void count(final String name) {
		if (!ENABLED || scope == null) return;
		Integer previous = counts.get(name);
		counts.put(name, previous == null ? 1 : previous + 1);
	}

	public static void changed(final String name, final String value) {
		if (!ENABLED || value.equals(states.put(name, value))) return;
		event(name, value);
	}

	public static void event(final String name, final String value) {
		if (ENABLED) NoLoadingScreen.LOGGER.info("[nls-debug] {} {}", name, value);
	}
}
