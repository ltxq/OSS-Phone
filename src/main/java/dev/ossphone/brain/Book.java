package dev.ossphone.brain;

import com.google.gson.Gson;
import dev.ossphone.SafeFile;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** What the games remember: the best of each, the days in a row, and the games that are not finished. */
final class Book {
   private static final Logger LOGGER = LoggerFactory.getLogger("ossphone");
   private static final Gson GSON = new Gson();
   private static final int LONGEST = 4000;

   private static final class Data {
      Map<String, Long> best = new HashMap<>();
      Map<String, String> kept = new HashMap<>();
      Map<String, Integer> level = new HashMap<>();
      long lastDay;
      int row;
      int longest;
      /** The last days on which one was played: one bit each, today the lowest. */
      int week;
   }

   private final Path file;
   private final Data data;
   private final AtomicReference<String> waiting = new AtomicReference<>();

   Book(Path file) {
      this.file = file;
      Data d = null;
      try {
         d = SafeFile.read(file, s -> GSON.fromJson(s, Data.class));
      } catch (RuntimeException e) {
         LOGGER.warn("Could not read the brain games' book", e);
      }

      this.data = d == null ? new Data() : d;
      this.data.best = clean(this.data.best);
      this.data.kept = clean(this.data.kept);
      this.data.kept.values().removeIf(v -> v.length() > LONGEST);
      this.data.level = clean(this.data.level);
      this.data.row = Math.max(0, this.data.row);
   }

   private static <T> Map<String, T> clean(Map<String, T> m) {
      Map<String, T> out = new HashMap<>();
      if (m != null) {
         m.forEach((k, v) -> {
            if (k != null && v != null) {
               out.put(k, v);
            }
         });
      }

      return out;
   }

   /** -1 if there is none. */
   long best(String game) {
      return this.data.best.getOrDefault(game, -1L);
   }

   /** True if it is a new best. */
   boolean offer(String game, long score, boolean less) {
      long was = this.best(game);
      if (score < 0L || was >= 0L && (less ? score >= was : score <= was) || was < 0L && !less && score == 0L) {
         return false;
      }

      this.data.best.put(game, score);
      return true;
   }

   String kept(String game) {
      return this.data.kept.get(game);
   }

   void keep(String game, String state) {
      if (state == null) {
         this.data.kept.remove(game);
      } else {
         this.data.kept.put(game, state);
      }
   }

   int level(String game, int most) {
      return Math.max(0, Math.min(most, this.data.level.getOrDefault(game, 0)));
   }

   void chose(String game, int level) {
      this.data.level.put(game, level);
   }

   /** One was played to its end. */
   void played(long today) {
      long gap = today - this.data.lastDay;
      if (gap == 0L) {
         return;
      }

      // A clock that was set back does not take the row away.
      this.data.row = gap == 1L || gap < 0L && this.data.row > 0 ? this.data.row + (gap == 1L ? 1 : 0) : 1;
      this.data.week = gap > 0L && gap < 31L ? this.data.week << (int)gap | 1 : 1;
      this.data.lastDay = today;
      this.data.longest = Math.max(this.data.longest, this.data.row);
   }

   int row(long today) {
      return today - this.data.lastDay > 1L ? 0 : this.data.row;
   }

   int longest() {
      return this.data.longest;
   }

   /** {@code back} days ago. */
   boolean on(long today, int back) {
      long bit = back - (today - this.data.lastDay);
      return bit >= 0L && bit < 31L && (this.data.week >> bit & 1) != 0;
   }

   /** Written beside the game; of several only the last. */
   void save() {
      if (this.waiting.getAndSet(GSON.toJson(this.data)) == null) {
         Thread.ofVirtual().name("ossphone-brain").start(this::write);
      }
   }

   synchronized void write() {
      String s = this.waiting.getAndSet(null);
      if (s != null) {
         try {
            SafeFile.write(this.file, s);
         } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not save the brain games' book", e);
         }
      }
   }
}
