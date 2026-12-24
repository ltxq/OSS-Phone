package dev.ossphone.cases;

import com.google.gson.Gson;
import dev.ossphone.OssConfig;
import dev.ossphone.comms.Comms;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** The player's case: what is worn now and the looks that were kept (config/ossphone-case.json). */
public final class Cases {
   public static final int MAX_SAVED = 12;
   private static final int WIDE = 512;
   private static final Cases ONE = new Cases();
   private final AtomicReference<Look> wanted = new AtomicReference<>();
   private volatile Dress dress;
   private List<String> saved = new ArrayList<>();
   private boolean loaded;
   private Thread worker;

   private static final class Stored {
      String look;
      List<String> saved;
   }

   private Cases() {
   }

   public static Cases get() {
      return ONE;
   }

   private static Path file() {
      return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("ossphone-case.json");
   }

   private synchronized void load() {
      if (this.loaded) {
         return;
      }

      this.loaded = true;
      Look l = null;
      try {
         Path f = file();
         if (Files.exists(f)) {
            Stored s = new Gson().fromJson(Files.readString(f), Stored.class);
            if (s != null) {
               l = Look.read(s.look);
               if (s.saved != null) {
                  s.saved.stream().filter(q -> Look.read(q) != null).limit(MAX_SAVED).forEach(this.saved::add);
               }
            }
         }
      } catch (IOException | RuntimeException | LinkageError e) {
         Comms.LOGGER.warn("OSS Phone: could not read ossphone-case.json");
      }

      l = l == null ? new Look() : l;
      l.phone = OssConfig.get().color();
      this.wear(l);
   }

   public void save() {
      this.load();
      Stored s = new Stored();
      synchronized (this) {
         s.look = this.look().write();
         s.saved = List.copyOf(this.saved);
      }

      try {
         Path f = file();
         Path part = f.resolveSibling(f.getFileName() + ".part");
         Files.writeString(part, new Gson().toJson(s));
         Files.move(part, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
      } catch (IOException | RuntimeException | LinkageError e) {
         Comms.LOGGER.warn("OSS Phone: could not save ossphone-case.json");
      }
   }

   private volatile Look now;
   private volatile String told;

   /** What the others get to know: not while it is still being changed. */
   public String told() {
      String t = this.told;
      if (t == null) {
         Look l = this.look();
         this.told = t = l.plain() ? "" : l.told();
      }

      return t;
   }

   /** The player is done changing it. */
   public void settle() {
      this.told = null;
      this.save();
   }

   /** What is worn now. Do not change it: {@link Look#copy}. */
   public Look look() {
      if (this.now == null) {
         this.load();
      }

      return this.now;
   }

   /** The same with its pictures; a moment behind, and null at the very start. Any thread. */
   public Dress dress() {
      if (this.now == null) {
         this.load();
      }

      return this.dress;
   }

   /** Puts it on. The pictures are made on a thread of their own. */
   public synchronized void wear(Look l) {
      this.now = l;
      if (l.phone != OssConfig.get().color()) {
         OssConfig.get().setColor(l.phone);
      }

      this.wanted.set(l);
      if (this.worker == null) {
         this.worker = new Thread(this::work, "OSS Phone case");
         this.worker.setDaemon(true);
         this.worker.setPriority(Thread.NORM_PRIORITY - 1);
         this.worker.start();
      }

      this.notifyAll();
   }

   private void work() {
      while (true) {
         try {
            Look l;
            synchronized (this) {
               while ((l = this.wanted.getAndSet(null)) == null) {
                  this.wait();
               }
            }

            this.dress = Dress.of(l, this.dress, WIDE);
         } catch (InterruptedException e) {
            return;
         } catch (RuntimeException | LinkageError | OutOfMemoryError e) {
            Comms.LOGGER.error("OSS Phone: could not draw the case", e);
         }
      }
   }

   public synchronized List<String> saved() {
      this.load();
      return List.copyOf(this.saved);
   }

   /** False if there is no room for one more. */
   public boolean keep(Look l) {
      synchronized (this) {
         this.load();
         String text = l.write();
         this.saved.remove(text);
         if (this.saved.size() >= MAX_SAVED) {
            return false;
         }

         this.saved.add(0, text);
      }

      this.save();
      return true;
   }

   public void drop(String text) {
      synchronized (this) {
         this.load();
         this.saved.remove(text);
      }

      this.save();
   }
}
