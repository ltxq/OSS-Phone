package dev.ossphone.youtube;

import com.sun.jna.platform.win32.Advapi32Util;
import com.sun.jna.platform.win32.WinReg;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Full videos in the browser engine that is part of the system, so nothing has to be downloaded: WebKit on macOS
 * (MacWebKit), WebView2 on Windows (WindowsWebView). Someone may have removed WebView2, and either may turn out not to
 * work on a computer; then the phone offers the download instead (EmbedFiles).
 */
final class SystemPlayer {
   private static final Logger LOGGER = LoggerFactory.getLogger("ossphone-metube");
   private static final String WEBVIEW2 = "Microsoft\\EdgeUpdate\\ClientState\\{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}";
   /** It did not work on this computer; tried again the next time the game runs. */
   private static volatile boolean broken;

   private final Path dir;
   private Boolean present;

   SystemPlayer(Path dir) {
      this.dir = dir;
   }

   synchronized boolean usable() {
      if (broken || Boolean.getBoolean("ossphone.metube.nosystem")) {
         return false;
      }

      if (this.present == null) {
         this.present = PlayerProcess.MAC || PlayerProcess.WINDOWS && webView2() != null;
         LOGGER.info("MeTube: the system's own browser engine is {}", this.present ? "there" : "not there");
      }

      return this.present;
   }

   static void giveUp(String why) {
      LOGGER.warn("MeTube: the system's browser engine does not work here ({})", why);
      broken = true;
   }

   /** The library to load for WebView2, or null when it is not installed. */
   private static Path webView2() {
      String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
      String folder = arch.equals("aarch64") ? "arm64" : arch.equals("amd64") ? "x64" : "x86";
      try {
         for (WinReg.HKEY root : new WinReg.HKEY[]{WinReg.HKEY_LOCAL_MACHINE, WinReg.HKEY_CURRENT_USER}) {
            for (String software : new String[]{"SOFTWARE\\WOW6432Node\\", "SOFTWARE\\"}) {
               if (Advapi32Util.registryValueExists(root, software + WEBVIEW2, "EBWebView")) {
                  Path dll = Path.of(Advapi32Util.registryGetStringValue(root, software + WEBVIEW2, "EBWebView"),
                     "EBWebView", folder, "EmbeddedBrowserWebView.dll");
                  if (Files.isRegularFile(dll)) {
                     return dll;
                  }
               }
            }
         }
      } catch (RuntimeException | LinkageError e) {
         LOGGER.warn("Could not look for WebView2", e);
      }

      return null;
   }

   /** Starts the player process on a page; its pictures go to {@code frames}. It ends when its input is closed. */
   Process open(String page, String frames) throws IOException {
      Files.createDirectories(this.dir);
      List<Path> jna;
      try {
         ClassLoader loader = SystemPlayer.class.getClassLoader();
         jna = List.of(PlayerProcess.jarOf(Class.forName("com.sun.jna.Native", false, loader)),
            PlayerProcess.jarOf(Class.forName("com.sun.jna.platform.win32.User32", false, loader)));
      } catch (ClassNotFoundException e) {
         throw new IOException(e);
      }

      Path log = this.dir.resolve("player.log");
      if (PlayerProcess.MAC) {
         // Windows on macOS belong to the first thread.
         return PlayerProcess.prepare(MacWebKit.class, List.of("-XstartOnFirstThread", "-Djava.awt.headless=true"), jna,
            List.of(page, frames), log).start();
      }

      Path dll = webView2();
      if (dll == null) {
         throw new IOException("WebView2 is gone");
      }

      ProcessBuilder b = PlayerProcess.prepare(WindowsWebView.class, List.of(), jna,
         List.of(page, frames, dll.toString(), this.dir.resolve("webview2").toString()), log);
      // Its window is out of sight, which must not stop the video.
      b.environment().put("WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS", "--autoplay-policy=no-user-gesture-required"
         + " --disable-features=CalculateNativeWinOcclusion --disable-backgrounding-occluded-windows --disable-renderer-backgrounding");
      return b.start();
   }
}
