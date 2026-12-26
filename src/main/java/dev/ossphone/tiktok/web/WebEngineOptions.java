package dev.ossphone.tiktok.web;

import java.nio.file.Path;
import java.util.List;

/** {@code components}: the browser may load more parts of itself, such as languages for translating. */
public record WebEngineOptions(Path dataDir, String browserPathOverride, List<String> extraArgs, boolean components) {

	public WebEngineOptions(Path dataDir, String browserPathOverride, List<String> extraArgs) {
		this(dataDir, browserPathOverride, extraArgs, false);
	}

	public WebEngineOptions {
		if (dataDir == null) {
			dataDir = defaultDataDir();
		}
		dataDir = dataDir.toAbsolutePath().normalize();
		browserPathOverride = browserPathOverride == null ? "" : browserPathOverride.trim();
		extraArgs = extraArgs == null ? List.of() : List.copyOf(extraArgs);
	}

	public static Path defaultDataDir() {
		Path home = Path.of(System.getProperty("user.home", "."));
		return switch (Os.current()) {
			case WINDOWS -> {
				String local = System.getenv("LOCALAPPDATA");
				Path base = local == null || local.isBlank() ? home.resolve("AppData").resolve("Local") : Path.of(local);
				yield base.resolve("Doomscroll");
			}
			case MAC -> home.resolve("Library").resolve("Application Support").resolve("Doomscroll");
			case LINUX -> {
				String xdg = System.getenv("XDG_DATA_HOME");
				Path base = xdg == null || xdg.isBlank() ? home.resolve(".local").resolve("share") : Path.of(xdg);
				yield base.resolve("doomscroll");
			}
		};
	}
}
