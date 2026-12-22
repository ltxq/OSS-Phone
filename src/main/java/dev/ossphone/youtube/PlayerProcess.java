package dev.ossphone.youtube;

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
final class PlayerProcess {
   private static final String OS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
   static final boolean MAC = OS.startsWith("mac");
   static final boolean WINDOWS = OS.startsWith("windows");

   private PlayerProcess() {
   }

   static ProcessBuilder prepare(Class<?> main, List<String> options, List<Path> jars, List<String> args, Path log) throws IOException {
      Path java = Path.of(System.getProperty("java.home"), "bin", WINDOWS ? "javaw.exe" : "java");
      List<String> cmd = new ArrayList<>(List.of(java.toString(), "-Xmx256m", "--enable-native-access=ALL-UNNAMED"));
      cmd.addAll(options);
      List<String> cp = new ArrayList<>();
      cp.add(jarOf(PlayerProcess.class).toString());
      jars.forEach(p -> cp.add(p.toString()));
      cmd.add("-cp");
      cmd.add(String.join(File.pathSeparator, cp));
      cmd.add(main.getName());
      cmd.addAll(args);
      return new ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(log.toFile());
   }

   /** The jar (or folder) a class came from. */
   static Path jarOf(Class<?> c) throws IOException {
      try {
         return Path.of(c.getProtectionDomain().getCodeSource().getLocation().toURI());
      } catch (URISyntaxException | RuntimeException e) {
         throw new IOException("Could not find the jar of " + c.getName(), e);
      }
   }
}
