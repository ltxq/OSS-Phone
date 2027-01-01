package dev.ossphone;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * What went wrong in the phone, kept over restarts: each fault once, with how often and when. {@link TroubleTap} brings
 * everything here that the mod logs as a warning or an error, so nothing in the mod has to know of this. Nothing is ever
 * sent: the player reads it in Settings and may copy it. Names, addresses and keys are taken out before it is kept.
 */
public final class Troubles {
   public enum Kind { CRASH, ERROR, WARNING, SLOW }

   public static final class Trouble {
      public Kind kind;
      public String what;
      /** The place in our code, or the part of the phone it comes from. */
      public String where;
      public String trace;
      public int count;
      public long first;
      public long last;
      /** Of the mod, when it was last seen. */
      public String version;

      private String key() {
         return this.kind + "|" + this.where + "|" + this.what.replaceAll("\\d+", "#");
      }
   }

   static final int MOST = 40;
   private static final int WORDS = 300;
   private static final int LINES = 14;
   /** A fault that comes with every picture must not keep the disk busy. */
   private static final long SAVE_MS = 5_000L;
   private static final int CRASHES = 5;
   private static final long CRASH_BYTES = 400_000L;
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
   private static final Troubles INSTANCE = new Troubles();

   private record Rule(Pattern find, String put) {
   }

   private static final List<Rule> PRIVATE = List.of(
      new Rule(Pattern.compile("(?i)[a-z][a-z0-9+.-]*://[^\\s\"'<>]+"), "<address>"),
      new Rule(Pattern.compile("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+"), "<mail>"),
      new Rule(Pattern.compile("(?i)\\b[0-9a-f]{8}-?[0-9a-f]{4}-?[0-9a-f]{4}-?[0-9a-f]{4}-?[0-9a-f]{12}\\b"), "<id>"),
      new Rule(Pattern.compile("\\b\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?\\b"), "<ip>"),
      new Rule(Pattern.compile("(?i)([\\\\/](?:users|home)[\\\\/])[^\\\\/\\r\\n:\"']+"), "$1<user>"),
      new Rule(Pattern.compile("\\b(?=[A-Za-z_+/-]{0,40}\\d)[A-Za-z0-9_+/-]{32,}={0,2}(?![\\w.(])"), "<key>"));

   private final List<Trouble> all = new ArrayList<>();
   private Path file;
   private boolean dirty;
   private boolean saving;
   private volatile int revision;
   private Trouble fresh;

   Troubles() {
   }

   public static Troubles get() {
      return INSTANCE;
   }

   // ------------------------------------------------------------ life

   /** Reads what was kept, and looks whether the game crashed with us in it. */
   public synchronized void open(Path file, Path crashes) {
      this.file = file;
      long seen = 0L;
      try {
         List<Trouble> kept = SafeFile.read(file, s -> GSON.fromJson(s, new TypeToken<List<Trouble>>() {
         }));
         if (kept != null) {
            for (Trouble t : kept) {
               if (t != null && t.kind != null && t.what != null && t.where != null && this.all.size() < MOST) {
                  this.all.add(t);
               }
            }
         }

         seen = Files.exists(file) ? Files.getLastModifiedTime(file).toMillis() : System.currentTimeMillis();
         this.crashes(crashes, seen);
      } catch (IOException | RuntimeException e) {
         // It only helps to find faults; the phone works without.
      }

      // Also without a fault: its time says which crash reports were looked at.
      this.dirty = true;
      this.later();
   }

   private void crashes(Path folder, long since) throws IOException {
      if (!Files.isDirectory(folder)) {
         return;
      }

      List<Path> newer;
      try (Stream<Path> s = Files.list(folder)) {
         newer = s.filter(f -> f.getFileName().toString().endsWith(".txt") && time(f) > since).sorted(Comparator.comparingLong(Troubles::time).reversed()).limit(CRASHES).toList();
      }

      for (Path f : newer) {
         if (Files.size(f) <= CRASH_BYTES) {
            String[] found = crash(Files.readString(f, StandardCharsets.UTF_8));
            if (found != null) {
               this.add(Kind.CRASH, found[0], found[1], found[2], time(f));
            }
         }
      }
   }

   private static long time(Path f) {
      try {
         return Files.getLastModifiedTime(f).toMillis();
      } catch (IOException e) {
         return 0L;
      }
   }

   /** What, where and the trace of a crash report, or null if our code is not in its first trace. */
   static String[] crash(String report) {
      int at = report.indexOf("\n\tat ");
      if (at < 0) {
         return null;
      }

      int from = report.lastIndexOf("\n\n", at);
      int to = report.indexOf("\n\n", at);
      String trace = report.substring(Math.max(0, from), to < 0 ? report.length() : to).strip();
      String ours = trace.lines().map(String::strip).filter(l -> l.startsWith("at ") && ours(l)).findFirst().orElse(null);
      return ours == null ? null : new String[]{trace.lines().findFirst().orElse("Crash"), place(ours), trace};
   }

   static boolean ours(String line) {
      return line.contains("dev.ossphone.") || line.contains("$ossphone$");
   }

   /** {@code at dev.ossphone.os.Ui.text(Ui.java:20)} becomes {@code os.Ui.text:20}. */
   private static String place(String line) {
      String s = line.substring(line.indexOf("at ") + 3).strip();
      int open = s.indexOf('(');
      String code = open < 0 ? s : s.substring(0, open);
      int mod = code.indexOf("dev.ossphone.");
      code = mod < 0 ? code : code.substring(mod + 13);
      int colon = s.lastIndexOf(':');
      return code + (colon > open && open >= 0 ? ":" + s.substring(colon + 1).replaceAll("\\D.*", "") : "");
   }

   // ------------------------------------------------------------ noting

   /** Any thread. Never throws and never logs: it is called from the log. */
   void note(Kind kind, String part, String what, Throwable why) {
      try {
         String where = part;
         String trace = null;
         if (why != null) {
            StringBuilder s = new StringBuilder();
            String place = null;
            int depth = 0;
            for (Throwable t = why; t != null && depth < 4; t = t.getCause(), depth++) {
               s.append(depth == 0 ? "" : "Caused by: ").append(t).append('\n');
               int n = 0;
               for (StackTraceElement e : t.getStackTrace()) {
                  String line = "at " + e;
                  boolean own = ours(line);
                  if (own && place == null) {
                     place = place(line);
                  }

                  if (own || n < 4) {
                     s.append("  ").append(line).append('\n');
                     n++;
                  }

                  if (n >= LINES) {
                     break;
                  }
               }
            }

            where = place == null ? part : place;
            trace = s.toString();
         }

         this.add(kind, why == null || what != null && !what.isBlank() ? what : why.toString(), where, trace, System.currentTimeMillis());
      } catch (RuntimeException | LinkageError | StackOverflowError e) {
         // A fault in noting faults would be one too many.
      }
   }

   /** The phone's picture took far too long. */
   public void slow(String app, long ms) {
      this.add(Kind.SLOW, "A picture took " + ms + " ms", app, null, System.currentTimeMillis());
   }

   private synchronized void add(Kind kind, String what, String where, String trace, long at) {
      Trouble t = new Trouble();
      t.kind = kind;
      t.what = cut(hide(what == null ? "" : what), WORDS);
      t.where = cut(hide(where), 120);
      t.trace = trace == null ? null : cut(hide(trace), 4000);
      t.first = at;
      t.last = at;
      t.count = 1;
      t.version = Updates.version();
      Trouble was = this.all.stream().filter(o -> o.key().equals(t.key())).findFirst().orElse(null);
      if (was != null) {
         was.count++;
         was.last = Math.max(was.last, at);
         was.version = t.version;
         was.trace = was.trace == null ? t.trace : was.trace;
      } else {
         this.all.add(t);
         if (this.all.size() > MOST) {
            // The least of them goes: warnings before errors, and the oldest first.
            this.all.remove(this.all.stream().filter(o -> o != t).max(Comparator.comparing((Trouble o) -> o.kind).thenComparing(o -> -o.last)).orElse(t));
         }

         if (kind == Kind.ERROR || kind == Kind.CRASH) {
            this.fresh = t;
         }
      }

      this.revision++;
      this.dirty = true;
      this.later();
   }

   private static String cut(String s, int most) {
      return s.length() <= most ? s : s.substring(0, most) + "\u2026";
   }

   /** Without what says who and where the player is. */
   static String hide(String s) {
      String home = System.getProperty("user.home", "");
      String user = System.getProperty("user.name", "");
      String out = home.length() > 3 ? s.replace(home, "~").replace(home.replace('\\', '/'), "~") : s;
      for (Rule r : PRIVATE) {
         out = r.find.matcher(out).replaceAll(r.put);
      }

      return user.length() > 3 ? out.replaceAll("(?i)(?<![\\w.])" + Pattern.quote(user) + "(?![\\w.(])", "<user>") : out;
   }

   private void later() {
      if (this.file == null || this.saving) {
         return;
      }

      this.saving = true;
      Thread.ofVirtual().name("ossphone-troubles").start(() -> {
         try {
            Thread.sleep(SAVE_MS);
         } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
         }

         this.save();
      });
   }

   /** Also when the game ends. */
   public void save() {
      String text;
      Path to;
      synchronized (this) {
         this.saving = false;
         if (!this.dirty || this.file == null) {
            return;
         }

         this.dirty = false;
         text = GSON.toJson(this.all);
         to = this.file;
      }

      try {
         SafeFile.write(to, text);
      } catch (IOException | RuntimeException e) {
         // The log has it all the same.
      }
   }

   // ------------------------------------------------------------ for the screen

   public int revision() {
      return this.revision;
   }

   /** The latest first. Copies: they may be looked at on any thread. */
   public synchronized List<Trouble> all() {
      return this.all.stream().sorted(Comparator.comparingLong((Trouble t) -> t.last).reversed()).map(t -> GSON.fromJson(GSON.toJson(t), Trouble.class)).toList();
   }

   /** How many of them the player should know of: without mere warnings. */
   public synchronized int grave() {
      return (int)this.all.stream().filter(t -> t.kind == Kind.ERROR || t.kind == Kind.CRASH).count();
   }

   /** An error that was never seen before, once; else null. */
   public synchronized Trouble fresh() {
      Trouble t = this.fresh;
      this.fresh = null;
      return t;
   }

   public synchronized void clear() {
      this.all.clear();
      this.fresh = null;
      this.revision++;
      this.dirty = true;
      this.later();
   }

   /** All of it as text for whoever mends the phone. Always in English. */
   public String report(String about) {
      StringBuilder s = new StringBuilder(about).append('\n');
      List<Trouble> all = this.all();
      s.append("\nproblems: ").append(all.size()).append('\n');
      Map<Kind, String> names = Map.of(Kind.CRASH, "CRASH", Kind.ERROR, "ERROR", Kind.WARNING, "warning", Kind.SLOW, "slow");
      for (Trouble t : all) {
         s.append("\n[").append(names.get(t.kind)).append("] ").append(t.what).append("\n  in ").append(t.where).append(", ").append(t.count).append("x, last ")
            .append(Instant.ofEpochMilli(t.last).toString(), 0, 16).append("Z, version ").append(t.version).append('\n');
         if (t.trace != null) {
            s.append(t.trace.stripTrailing()).append('\n');
         }
      }

      return s.toString();
   }
}
