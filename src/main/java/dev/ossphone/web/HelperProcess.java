package dev.ossphone.web;

import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Prepares a small program that runs beside the game, with the game's own Java and the mod's jar. Browsers and the
 * game's window do not go together well in one process, above all on macOS.
 */
public final class HelperProcess {
   private static final String OS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
   public static final boolean MAC = OS.startsWith("mac");
   public static final boolean WINDOWS = OS.startsWith("windows");

   private HelperProcess() {
   }

   /** Its errors go to {@code log}, and so does what it prints unless the caller reads that. */
   public static ProcessBuilder prepare(Class<?> main, List<String> options, List<Path> jars, List<String> args, Path log) throws IOException {
      Path java = Path.of(System.getProperty("java.home"), "bin", WINDOWS ? "javaw.exe" : "java");
      List<String> cmd = new ArrayList<>(List.of(java.toString(), "--enable-native-access=ALL-UNNAMED"));
      cmd.addAll(options);
      List<String> cp = new ArrayList<>();
      cp.add(jarOf(HelperProcess.class).toString());
      jars.forEach(p -> cp.add(p.toString()));
      cmd.add("-cp");
      cmd.add(String.join(File.pathSeparator, cp));
      cmd.add(main.getName());
      cmd.addAll(args);
      return new ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(log.toFile());
   }

   /** The jar (or folder) a class came from. */
   public static Path jarOf(Class<?> c) throws IOException {
      try {
         return Path.of(c.getProtectionDomain().getCodeSource().getLocation().toURI());
      } catch (URISyntaxException | RuntimeException e) {
         throw new IOException("Could not find the jar of " + c.getName(), e);
      }
   }
}
