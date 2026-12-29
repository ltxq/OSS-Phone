package dev.ossphone.web;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Names for files that sites give: they come from strangers, so nothing in them may lead out of the folder or hide what the file is. */
public final class SafeName {
   /** Start something on the computer when they are opened. The phone never keeps these. */
   private static final Set<String> PROGRAMS = Set.of(
      "exe", "msi", "msp", "mst", "msix", "msixbundle", "appx", "appxbundle", "appinstaller", "application", "appref-ms", "bat", "cmd", "com", "scr", "pif", "cpl", "dll", "sys", "drv", "ocx",
      "ps1", "ps1xml", "ps2", "psc1", "psc2", "psm1", "psd1", "vb", "vbs", "vbe", "js", "jse", "mjs", "ws", "wsf", "wsc", "wsh", "hta", "sct", "shb", "shs",
      "reg", "inf", "ins", "isp", "lnk", "url", "website", "scf", "chm", "hlp", "msc", "gadget", "job", "library-ms", "search-ms", "searchconnector-ms", "settingcontent-ms", "diagcab", "theme", "themepack", "xll", "xbap", "jnlp",
      "iso", "img", "vhd", "vhdx", "cab", "dmg", "pkg", "mpkg", "app", "command", "tool", "workflow", "scpt", "scptd", "applescript", "terminal", "webloc", "inetloc", "fileloc",
      "sh", "bash", "zsh", "csh", "ksh", "run", "bin", "elf", "appimage", "deb", "rpm", "flatpakref", "snap", "desktop", "py", "pyw", "pyc", "pyz", "pl", "rb");
   /** Useful in this game, but they are programs too: the question says so. */
   private static final Set<String> CARE = Set.of("jar", "apk", "docm", "dotm", "xlsm", "xltm", "xlam", "pptm", "potm", "ppsm", "ppam", "sldm");
   private static final Pattern RESERVED = Pattern.compile("(?i)(con|prn|aux|nul|com[0-9¹²³]|lpt[0-9¹²³]|conin\\$|conout\\$)(\\..*)?");
   private static final Pattern NAME_STAR = Pattern.compile("(?i)filename\\*\\s*=\\s*([\\w-]+)'[^']*'([^;\\s]+)");
   private static final Pattern NAME = Pattern.compile("(?i)filename\\s*=\\s*(?:\"((?:[^\"\\\\]|\\\\.)*)\"|([^;]+))");
   private static final int LONGEST = 100;

   private SafeName() {
   }

   /** Only a name, without anything a file system or a reader could take for something else. Never empty. */
   public static String of(String wished) {
      String s = wished == null ? "" : wished;
      s = s.substring(Math.max(s.lastIndexOf('/'), s.lastIndexOf('\\')) + 1);
      StringBuilder b = new StringBuilder();
      s.codePoints().forEach(c -> {
         int type = Character.getType(c);
         // Control, format (turns the direction of writing around) and unknown characters go, all spaces are plain ones.
         if (Character.isSpaceChar(c) || c == '\t') {
            b.append(' ');
         } else if (type != Character.CONTROL && type != Character.FORMAT && type != Character.SURROGATE && type != Character.PRIVATE_USE && type != Character.UNASSIGNED) {
            b.appendCodePoint("<>:\"|?*".indexOf(c) >= 0 ? '_' : c);
         }
      });
      // Windows leaves dots and spaces at the end out: "a.exe. " would be a.exe.
      s = b.toString().replaceAll("[. ]+$", "").replaceAll("^[. ]+", "");
      if (s.isEmpty()) {
         return "download";
      }

      String end = ending(s);
      if (s.length() > LONGEST) {
         String tail = end.isEmpty() || end.length() > 20 ? "" : "." + end;
         int cut = s.offsetByCodePoints(0, s.codePointCount(0, LONGEST - tail.length()));
         s = s.substring(0, Math.min(cut, s.length())).replaceAll("[. ]+$", "") + tail;
      }

      return RESERVED.matcher(s).matches() ? "_" + s : s;
   }

   /** "jar" of "map.v2.JAR", or "". */
   public static String ending(String name) {
      int dot = name.lastIndexOf('.');
      return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
   }

   public static boolean program(String name) {
      return PROGRAMS.contains(ending(name));
   }

   public static boolean care(String name) {
      return CARE.contains(ending(name));
   }

   public static boolean picture(String name) {
      return Set.of("png", "jpg", "jpeg", "gif", "webp", "avif", "bmp").contains(ending(name));
   }

   /** What a server calls the file, or else the end of its address, with an ending that fits its kind if it has none. */
   public static String of(String disposition, String url, String type) {
      String name = "";
      Matcher m = NAME_STAR.matcher(disposition == null ? "" : disposition);
      if (m.find()) {
         name = decoded(m.group(2));
      } else if ((m = NAME.matcher(disposition == null ? "" : disposition)).find()) {
         name = m.group(1) != null ? m.group(1).replaceAll("\\\\(.)", "$1") : m.group(2).strip();
      }

      if (name.isBlank()) {
         try {
            String path = URI.create(url).getRawPath();
            name = path == null ? "" : decoded(path.substring(path.lastIndexOf('/') + 1));
         } catch (IllegalArgumentException e) {
            name = "";
         }
      }

      name = of(name);
      if (ending(name).isEmpty()) {
         String kind = type == null ? "" : type.replaceAll(";.*", "").strip().toLowerCase(Locale.ROOT);
         name += switch (kind) {
            case "image/png" -> ".png";
            case "image/jpeg" -> ".jpg";
            case "image/gif" -> ".gif";
            case "image/webp" -> ".webp";
            case "application/pdf" -> ".pdf";
            case "application/zip" -> ".zip";
            case "text/plain" -> ".txt";
            case "audio/mpeg" -> ".mp3";
            case "video/mp4" -> ".mp4";
            default -> "";
         };
      }

      return name;
   }

   private static String decoded(String s) {
      try {
         return URLDecoder.decode(s.replace("+", "%2B"), StandardCharsets.UTF_8);
      } catch (IllegalArgumentException e) {
         return s;
      }
   }

   /** A name in the folder that is not taken: "map.zip", "map (2).zip" … */
   public static Path free(Path dir, String name) throws IOException {
      Files.createDirectories(dir);
      int dot = name.lastIndexOf('.');
      String before = dot <= 0 ? name : name.substring(0, dot);
      String after = dot <= 0 ? "" : name.substring(dot);
      Path p = dir.resolve(name);
      for (int i = 2; Files.exists(p, java.nio.file.LinkOption.NOFOLLOW_LINKS); i++) {
         p = dir.resolve(before + " (" + i + ")" + after);
      }

      if (!p.normalize().getParent().equals(dir.normalize())) {
         throw new IOException("not in the folder");
      }

      return p;
   }
}
