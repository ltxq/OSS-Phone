package dev.ossphone.web;

import com.sun.jna.platform.win32.KnownFolders;
import com.sun.jna.platform.win32.Shell32Util;
import dev.ossphone.air.AirInbox;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Files that sites give. Nothing comes before the player said yes; then it goes into the computer's own folder for
 * downloads, never over a file that is there, and is never opened. Programs are always refused.
 */
public final class Downloads {
   public enum State { ASKING, RUNNING, OVER }

   /** Where a file comes from. Both may be called from any thread. */
   interface Source {
      void save(Item item, Path to);

      /** Not wanted, or no longer. */
      void stop();
   }

   public static final class Item {
      private final String name;
      private final String host;
      private final Source source;
      private volatile long size;
      private volatile long got;
      private volatile State state = State.ASKING;
      private volatile Path file;

      private Item(String name, String host, long size, Source source) {
         this.name = name;
         this.host = host;
         this.size = size;
         this.source = source;
      }

      public String name() {
         return this.name;
      }

      public String host() {
         return this.host;
      }

      /** Bytes, or 0 if nobody knows. */
      public long size() {
         return this.size;
      }

      public long got() {
         return this.got;
      }

      /** A program that is of use here, such as a mod: worth a word of warning. */
      public boolean care() {
         return SafeName.care(this.name);
      }

      void progress(long now, long all) {
         this.got = Math.max(0L, now);
         this.size = all > 0L ? all : this.size;
      }
   }

   private static final Logger LOGGER = LoggerFactory.getLogger("ossphone-web");
   private static final int MOST_QUESTIONS = 5;
   private static final int MOST_RUNNING = 3;
   /** So much stays free on the disk. */
   private static final long SPARE = 200_000_000L;
   private final List<Item> items = new ArrayList<>();
   private final BiConsumer<String, String> say;
   private volatile int revision;

   /** @param say gets what the player should know: about which file, and what */
   Downloads(BiConsumer<String, String> say) {
      this.say = say;
   }

   /** The computer's own folder for downloads. */
   public static Path folder() {
      String other = System.getProperty("ossphone.downloads");
      if (other != null && !other.isBlank()) {
         return Path.of(other).toAbsolutePath();
      }

      Path home = Path.of(System.getProperty("user.home", ".")).toAbsolutePath();
      try {
         if (HelperProcess.WINDOWS) {
            return Path.of(Shell32Util.getKnownFolderPath(KnownFolders.FOLDERID_Downloads));
         } else if (!HelperProcess.MAC) {
            for (String line : Files.readAllLines(home.resolve(".config").resolve("user-dirs.dirs"))) {
               if (line.startsWith("XDG_DOWNLOAD_DIR=")) {
                  Path p = Path.of(line.substring(17).replace("\"", "").replace("$HOME", home.toString()));
                  if (p.isAbsolute() && !p.equals(home)) {
                     return p;
                  }
               }
            }
         }
      } catch (IOException | RuntimeException | LinkageError e) {
         // The usual one.
      }

      return home.resolve("Downloads");
   }

   public int revision() {
      return this.revision;
   }

   private void changed() {
      this.revision++;
   }

   // ------------------------------------------------------------------ what the player sees

   /** What to ask about now, or null. */
   public synchronized Item question() {
      return this.items.stream().filter(i -> i.state == State.ASKING).findFirst().orElse(null);
   }

   /** Those that are on their way. */
   public synchronized List<Item> running() {
      return this.items.stream().filter(i -> i.state == State.RUNNING).toList();
   }

   public synchronized boolean busy() {
      return !this.items.isEmpty();
   }

   // ------------------------------------------------------------------ in and out

   /** A site wants to give a file. */
   void offer(String wished, String host, long size, Source source) {
      String name = SafeName.of(wished);
      if (SafeName.program(name)) {
         source.stop();
         this.say.accept(name, "Programs can't be downloaded on the phone.");
         return;
      }

      synchronized (this) {
         if (this.items.stream().filter(i -> i.state == State.ASKING).count() < MOST_QUESTIONS) {
            this.items.add(new Item(name, host, size, source));
            this.changed();
            return;
         }
      }

      source.stop();
   }

   /** The player's answer. No also stands for what else the same site has asked. */
   public void answer(Item item, boolean yes) {
      List<Item> away = new ArrayList<>();
      String why = null;
      Path to = null;
      synchronized (this) {
         if (item.state != State.ASKING) {
            return;
         }

         if (!yes) {
            this.items.stream().filter(i -> i.state == State.ASKING && i.host.equals(item.host)).forEach(away::add);
         } else if (this.running().size() >= MOST_RUNNING) {
            why = "Wait until the other downloads are done.";
            away.add(item);
         } else {
            try {
               to = SafeName.free(folder(), item.name);
               if (this.taken(to)) {
                  why = "This file is already being downloaded.";
                  away.add(item);
               } else if (Files.getFileStore(to.getParent()).getUsableSpace() < item.size + SPARE) {
                  why = "Not enough space on this computer.";
                  away.add(item);
               } else {
                  item.file = to;
                  item.state = State.RUNNING;
               }
            } catch (IOException | RuntimeException e) {
               LOGGER.warn("Could not use the downloads folder", e);
               why = "The downloads folder can't be used.";
               away.add(item);
            }
         }

         away.forEach(i -> i.state = State.OVER);
         this.items.removeAll(away);
         this.changed();
      }

      away.forEach(i -> i.source.stop());
      if (why != null) {
         this.say.accept(item.name, why);
      } else if (yes) {
         item.source.save(item, to);
      }
   }

   private boolean taken(Path to) {
      return this.items.stream().anyMatch(i -> to.equals(i.file));
   }

   /** The player does not want it any more. */
   public void cancel(Item item) {
      if (this.end(item)) {
         item.source.stop();
      }
   }

   private synchronized boolean end(Item item) {
      boolean was = item.state == State.RUNNING;
      item.state = State.OVER;
      this.items.remove(item);
      this.changed();
      return was;
   }

   void progress(Item item, long got, long size) {
      int before = (int)(item.got >> 19);
      item.progress(got, size);
      if (before != (int)(item.got >> 19)) {
         this.changed();
      }
   }

   void done(Item item, boolean ok) {
      if (!this.end(item)) {
         return;
      }

      if (!ok || !Files.isRegularFile(item.file)) {
         this.say.accept(item.name, "The download stopped.");
         return;
      }

      boolean photo = false;
      try {
         if (SafeName.picture(item.name) && Files.size(item.file) < PagePictures.MOST_BYTES) {
            photo = AirInbox.savePhoto(Files.readAllBytes(item.file), "web_") != null;
         }
      } catch (IOException | RuntimeException e) {
         LOGGER.warn("Could not add a downloaded picture to the photos", e);
      }

      this.say.accept(item.name, photo ? "Saved in Photos and in this computer's downloads." : "Saved in this computer's downloads.");
   }

   /** The page is gone, and with it what it was giving. */
   void lost(Object owner) {
      List<Item> gone;
      synchronized (this) {
         gone = this.items.stream().filter(i -> i.source instanceof FromPage f && f.page == owner).toList();
      }

      for (Item i : gone) {
         if (this.end(i)) {
            this.say.accept(i.name, "The download stopped.");
         }
      }
   }

   // ------------------------------------------------------------------ the two ways

   /** The page's engine has it, with whatever signing in it needed. */
   static final class FromPage implements Source {
      final PhonePage page;
      final long id;

      FromPage(PhonePage page, long id) {
         this.page = page;
         this.id = id;
      }

      @Override
      public void save(Item item, Path to) {
         this.page.saveDownload(this.id, to);
      }

      @Override
      public void stop() {
         this.page.stopDownload(this.id);
      }
   }

   synchronized Item of(PhonePage page, long id) {
      return this.items.stream().filter(i -> i.source instanceof FromPage f && f.page == page && f.id == id).findFirst().orElse(null);
   }

   /** Asks the server what it is first, then offers it. */
   void fetch(String url, String from, String agent) {
      if (!WebFetch.can(url)) {
         this.say.accept(PhoneBrowser.hostOf(url), "This file can't be downloaded on the phone.");
         return;
      }

      Thread.ofPlatform().daemon(true).name("ossphone-download").start(() -> {
         try {
            HttpResponse<InputStream> r = WebFetch.open(url, from, agent, "*/*");
            String name = SafeName.of(r.headers().firstValue("Content-Disposition").orElse(""), r.uri().toString(), r.headers().firstValue("Content-Type").orElse(""));
            this.offer(name, PhoneBrowser.hostOf(r.uri().toString()), r.headers().firstValueAsLong("Content-Length").orElse(0L), new Fetched(this, r.body()));
         } catch (IOException | InterruptedException | RuntimeException e) {
            LOGGER.debug("Could not download", e);
            this.say.accept(PhoneBrowser.hostOf(url), "This file can't be downloaded on the phone.");
         }
      });
   }

   private static final class Fetched implements Source {
      private final Downloads all;
      private final InputStream in;
      private volatile boolean stopped;

      Fetched(Downloads all, InputStream in) {
         this.all = all;
         this.in = in;
      }

      @Override
      public void save(Item item, Path to) {
         Thread.ofPlatform().daemon(true).name("ossphone-download").start(() -> {
            // Under another name until it is whole.
            Path part = to.resolveSibling(to.getFileName() + ".part");
            boolean ok = false;
            boolean mine = false;
            try (InputStream from = this.in; OutputStream out = Files.newOutputStream(part, StandardOpenOption.CREATE_NEW)) {
               mine = true;
               byte[] some = new byte[1 << 16];
               long got = 0L;
               long checked = 0L;
               int n;
               while (!this.stopped && (n = from.read(some)) >= 0) {
                  out.write(some, 0, n);
                  got += n;
                  this.all.progress(item, got, 0L);
                  if (got - checked > 50_000_000L) {
                     checked = got;
                     if (Files.getFileStore(part).getUsableSpace() < SPARE) {
                        throw new IOException("the disk is nearly full");
                     }
                  }
               }

               ok = !this.stopped && (item.size <= 0L || got == item.size);
            } catch (IOException | RuntimeException e) {
               LOGGER.debug("A download stopped", e);
            }

            try {
               if (ok) {
                  // Without REPLACE_EXISTING: never over another file.
                  Files.move(part, to);
               } else if (mine) {
                  Files.deleteIfExists(part);
               }
            } catch (IOException e) {
               ok = false;
               LOGGER.warn("Could not finish a download", e);
            }

            this.all.done(item, ok);
         });
      }

      @Override
      public void stop() {
         this.stopped = true;
         try {
            this.in.close();
         } catch (IOException e) {
            // It is over anyway.
         }
      }
   }
}
