package io.github.bingkkni.noloadingscreen.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import io.github.bingkkni.noloadingscreen.core.platform.LoaderServices;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class NoLoadingScreenConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path PATH = LoaderServices.configDirectory().resolve("noloadingscreen.json");

	private static NoLoadingScreenConfig instance;

	/** Master switch; when false the mod restores vanilla behavior. */
	public boolean enabled = true;

	/** Keep vanilla loading status text (and singleplayer progress bar) while loading screens are hidden. */
	public boolean loadingOverlay = false;

	public static NoLoadingScreenConfig get() {
		if (instance == null) {
			instance = load();
		}
		return instance;
	}

	private static NoLoadingScreenConfig load() {
		return loadFrom(PATH);
	}

	public static NoLoadingScreenConfig loadFrom(final Path path) {
		if (Files.exists(path)) {
			try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
				NoLoadingScreenConfig loaded = GSON.fromJson(reader, NoLoadingScreenConfig.class);
				if (loaded != null) {
					return loaded;
				}
			} catch (IOException | RuntimeException e) {
				NoLoadingScreen.LOGGER.warn("Could not read {}, falling back to defaults", path, e);
			}
		}

		NoLoadingScreenConfig fresh = new NoLoadingScreenConfig();
		fresh.saveTo(path);
		return fresh;
	}

	public void save() {
		saveTo(PATH);
	}

	public void saveTo(final Path path) {
		try {
			Path parent = path.getParent();
			if (parent != null) Files.createDirectories(parent);
			try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
				GSON.toJson(this, writer);
			}
		} catch (IOException e) {
			NoLoadingScreen.LOGGER.error("Could not write {}", path, e);
		}
	}
}
