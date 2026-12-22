package dev.ossphone.web;

import com.google.gson.JsonObject;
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
 * Web pages in the browser engine that is part of the system, so nothing has to be downloaded: WebKit on macOS
 * (MacWebKit), WebView2 on Windows (WindowsWebView). Someone may have removed WebView2, and either may turn out not to
 * work on a computer; callers then go on with something else.
 */
public final class SystemWeb {
   private static final Logger LOGGER = LoggerFactory.getLogger("ossphone-web");
   private static final String WEBVIEW2 = "Microsoft\\EdgeUpdate\\ClientState\\{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}";
   /** It did not work on this computer; tried again the next time the game runs. */
   private static volatile boolean broken;
   private static Boolean present;

   private SystemWeb() {
   }

   public static synchronized boolean usable() {
      if (broken || Boolean.getBoolean("ossphone.nosystemweb")) {
         return false;
      }

      if (present == null) {
         present = HelperProcess.MAC || HelperProcess.WINDOWS && webView2() != null;
         LOGGER.info("The system's own browser engine is {}", present ? "there" : "not there");
      }

      return present;
   }

   public static void giveUp(String why) {
      LOGGER.warn("The system's browser engine does not work here ({})", why);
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

   /** Starts a page process. Its log, and on Windows its cookies, are in {@code dir}. */
   public static WebHost open(Path dir, PageOptions options, WebHost.Listener listener) throws IOException {
      Files.createDirectories(dir);
      List<Path> jars;
      try {
         ClassLoader loader = SystemWeb.class.getClassLoader();
         jars = List.of(HelperProcess.jarOf(Class.forName("com.sun.jna.Native", false, loader)),
            HelperProcess.jarOf(Class.forName("com.sun.jna.platform.win32.User32", false, loader)),
            HelperProcess.jarOf(JsonObject.class));
      } catch (ClassNotFoundException e) {
         throw new IOException(e);
      }

      Path log = dir.resolve("player.log");
      // It only passes pictures on: little memory, and quickly started.
      List<String> small = List.of("-Xmx128m", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-Djava.awt.headless=true");
      ProcessBuilder b;
      if (HelperProcess.MAC) {
         // Windows on macOS belong to the first thread.
         List<String> mac = new java.util.ArrayList<>(small);
         mac.add("-XstartOnFirstThread");
         b = HelperProcess.prepare(MacWebKit.class, mac, jars, List.of(), log);
      } else {
         Path dll = webView2();
         if (dll == null) {
            throw new IOException("WebView2 is gone");
         }

         b = HelperProcess.prepare(WindowsWebView.class, small, jars, List.of(dll.toString(), dir.resolve("webview2").toString()), log);
         // Its window is out of sight, which must not stop the page.
         b.environment().put("WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS", "--autoplay-policy=no-user-gesture-required"
            + " --disable-features=CalculateNativeWinOcclusion --disable-backgrounding-occluded-windows --disable-renderer-backgrounding");
      }

      b.redirectErrorStream(false).redirectOutput(ProcessBuilder.Redirect.PIPE).redirectError(log.toFile());
      return new WebHost(b.start(), options, listener);
   }
}
