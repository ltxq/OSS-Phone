package dev.ossphone.tiktok.web;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * An ordinary, visible browser window that nothing controls: no headless mode and no DevTools connection. The page in
 * it does its own work. The window closes with the game.
 */
public final class PlainBrowser {
	private final BrowserProcess process;

	private PlainBrowser(BrowserProcess process) {
		this.process = process;
	}

	public static PlainBrowser open(Path executable, Path profile, String url, int width, int height) throws IOException {
		Files.createDirectories(profile);
		return new PlainBrowser(BrowserProcess.launchPlain(executable, profile, url, width, height));
	}

	public boolean alive() {
		return process.mainAlive();
	}

	public void close() {
		process.release();
	}
}
