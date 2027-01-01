package dev.ossphone.os.apps;

import dev.ossphone.Backup;
import dev.ossphone.OssPhone;
import dev.ossphone.Updates;
import dev.ossphone.comms.Comms;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Lang;
import dev.ossphone.os.Motion;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import dev.ossphone.web.Downloads;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.nio.file.Path;
import java.text.DateFormat;
import java.util.Date;

/** Settings, Backup: everything of the phone into one file, and back from it at the next start. */
final class BackupPage {
   private final Hits hits;
   private boolean big = true;
   private volatile long[] size;
   private volatile boolean working;
   private volatile boolean restoring;
   private volatile double part;
   private float shown;
   private volatile String said;
   private volatile boolean wrong;
   private volatile long saidAt;
   private volatile Path chosen;
   private volatile Backup.About about;
   private volatile int changes;

   BackupPage(Hits hits) {
      this.hits = hits;
   }

   void open() {
      this.said = null;
      this.chosen = null;
      this.about = null;
      this.size = null;
      Thread.ofVirtual().start(() -> {
         this.size = Backup.here().size();
         this.changes++;
      });
   }

   private static String account() {
      return Device.get().world().player();
   }

   /** Whose phone this is; null before the first world. */
   private static String me() {
      java.util.UUID id = Comms.get().me();
      return id == null ? null : id.toString();
   }

   private void say(String what, boolean wrong) {
      this.said = what;
      this.wrong = wrong;
      this.saidAt = System.nanoTime();
      this.changes++;
   }

   private interface Work {
      void run() throws java.io.IOException;
   }

   private synchronized void work(boolean restoring, Work w) {
      if (this.working) {
         return;
      }

      this.working = true;
      this.restoring = restoring;
      this.part = 0.0;
      this.shown = 0.0F;
      this.said = null;
      // A thread of the system: many small files keep a virtual one's carrier busy.
      Thread.ofPlatform().daemon(true).name("ossphone-backup").start(() -> {
         try {
            w.run();
         } catch (Backup.Trouble e) {
            this.say(e.getMessage(), true);
         } catch (java.io.IOException | RuntimeException e) {
            OssPhone.LOGGER.warn("OSS Phone: the backup failed", e);
            this.say(restoring ? "That file could not be read." : "The file could not be written.", true);
         } finally {
            this.working = false;
            this.changes++;
         }
      });
   }

   private void make() {
      boolean all = this.big;
      this.work(false, () -> {
         Path to = Backup.here().make(Downloads.folder(), Updates.version(), me(), account(), all, d -> this.part = d);
         this.say(Lang.f("Saved in Downloads: {}", to.getFileName().toString()), false);
      });
   }

   private void pick() {
      Device.get().pickFiles("Backup", new String[]{"zip"}, files -> {
         if (!files.isEmpty()) {
            this.work(true, () -> {
               this.about = Backup.here().look(files.get(0));
               this.chosen = files.get(0);
            });
         }
      });
   }

   private void restore() {
      Path from = this.chosen;
      this.work(true, () -> {
         Backup.here().stage(from, me(), d -> this.part = d);
         this.chosen = null;
         this.about = null;
      });
   }

   private static String bytes(long n) {
      return n < 1L << 20 ? Math.max(1L, n >> 10) + " KB" : n < 1L << 30 ? String.format(java.util.Locale.ROOT, "%.1f MB", n / 1048576.0) : String.format(java.util.Locale.ROOT, "%.2f GB", n / 1073741824.0);
   }

   void render(Graphics2D g, PhoneOS os) {
      float w = PhoneOS.W - Ui.INSET * 2.0F;
      float x = Ui.INSET + 16.0F;
      Font f = os.fonts.regular(17.0F);
      float y = Ui.lines(g, f, Ui.SECONDARY, "Settings, friends, messages, notes, scores, home screen, case and headphones in one file: for a new computer, or to be safe.", x, 164.0F, w - 32.0F, 23.0F) + 2.0F;
      long[] n = this.size;
      Ui.card(g, y, Ui.ROW, Ui.CARD);
      Ui.row(g, os, y, Ui.PINK, Icons.VIDEO, "Songs, Maps & Videos Too", null, false, false, false);
      Ui.toggle(g, PhoneOS.W - Ui.INSET - 84.0F, y + (Ui.ROW - 40.0F) * 0.5F, this.big);
      this.hits.add(Ui.INSET, y, w, Ui.ROW, () -> this.big = !this.big);
      y += Ui.ROW + 16.0F;
      boolean makes = this.working && !this.restoring;
      String size = n == null ? "" : "  \u00b7  " + bytes(this.big ? n[1] : n[0]);
      this.button(g, os, Ui.INSET, y, w, makes ? Lang.t("Saving\u2026") : Lang.t("Make a Backup") + size, Ui.BLUE, makes);
      this.hits.add(Ui.INSET, y, w, 56.0F, this::make);
      y += 84.0F;
      y = Ui.lines(g, f, Ui.SECONDARY, "Keep the file to yourself: it holds your messages and the key your friends know you by. Photos are in the game's screenshots folder and not in it.", x, y, w - 32.0F, 23.0F) + 8.0F;
      Backup.About a = this.about;
      if (Backup.here().waits()) {
         y = this.waiting(g, os, y, w);
      } else if (a != null) {
         y = this.offer(g, os, y, w, a);
      } else {
         boolean reads = this.working && this.restoring;
         this.button(g, os, Ui.INSET, y, w, Lang.t(reads ? "Reading\u2026" : "Restore from a File"), Ui.CARD, reads);
         this.hits.add(Ui.INSET, y, w, 56.0F, this::pick);
         y += 84.0F;
      }

      if (this.said != null) {
         double t = (System.nanoTime() - this.saidAt) / 1.0E9 / 0.45;
         Object[] still = Motion.scale(g, PhoneOS.W * 0.5F, y, 1.0F, 1.0F, Motion.out(t));
         g.translate(0.0, (1.0F - Motion.over(t)) * 18.0F);
         Ui.lines(g, os.fonts.semibold(18.0F), this.wrong ? Ui.RED : Ui.GREEN, this.said, x, y, w - 32.0F, 24.0F);
         Motion.back(g, still);
      }
   }

   private float offer(Graphics2D g, PhoneOS os, float y, float w, Backup.About a) {
      String when = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Lang.locale()).format(new Date(a.at));
      boolean other = a.account != null && me() != null && !a.account.equals(me());
      Ui.card(g, y, other ? 236.0F : 190.0F, Ui.CARD);
      float x = Ui.INSET + 18.0F;
      Font nf = os.fonts.semibold(22.0F);
      Ui.text(g, nf, Ui.LABEL, Ui.fit(g, nf, a.name == null ? "OSS Phone" : a.name, w - 36.0F), x, y + 38.0F);
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, Ui.fit(g, os.fonts.regular(17.0F), when + "  \u00b7  " + a.version + "  \u00b7  " + bytes(a.bytes), w - 36.0F), x, y + 64.0F);
      float ty = Ui.lines(g, os.fonts.regular(16.0F), Ui.SECONDARY, "It takes the place of what is on this phone. That is kept in the game's folder, in ossphone-before-restore.", x, y + 92.0F, w - 36.0F, 21.0F);
      if (other) {
         Ui.lines(g, os.fonts.regular(16.0F), Ui.ORANGE, "It is from another account: friends will ask to check your key.", x, ty + 2.0F, w - 36.0F, 21.0F);
      }

      float half = (w - 48.0F) * 0.5F;
      float by = y + (other ? 236.0F : 190.0F) + 12.0F;
      boolean works = this.working;
      HealthPage.button(g, os, Ui.INSET, by, half + 18.0F, "Not Now", Ui.CARD, Ui.BLUE);
      this.button(g, os, Ui.INSET + half + 30.0F, by, half + 18.0F, Lang.t("Restore"), Ui.BLUE, works);
      if (!works) {
         this.hits.add(Ui.INSET, by, half + 18.0F, 56.0F, () -> {
            this.about = null;
            this.chosen = null;
         });
         this.hits.add(Ui.INSET + half + 30.0F, by, half + 18.0F, 56.0F, this::restore);
      }

      return by + 88.0F;
   }

   private float waiting(Graphics2D g, PhoneOS os, float y, float w) {
      Ui.card(g, y, 92.0F, Ui.CARD);
      g.setColor(Ui.GREEN);
      g.fill(new java.awt.geom.Ellipse2D.Float(Ui.INSET + 18.0F, y + 26.0F, 40.0F, 40.0F));
      g.setColor(Color.WHITE);
      g.setStroke(new java.awt.BasicStroke(4.0F, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
      HealthPage.tick(g, Ui.INSET + 38.0F, y + 46.0F, 20.0F, 1.0F);
      Font f = os.fonts.semibold(20.0F);
      Ui.text(g, Ui.smaller(g, f, Lang.t("Restart the game to finish"), w - 90.0F), Ui.LABEL, "Restart the game to finish", Ui.INSET + 74.0F, y + 42.0F);
      Ui.text(g, Ui.smaller(g, os.fonts.regular(16.0F), Lang.t("What you do until then is not kept."), w - 90.0F), Ui.SECONDARY, "What you do until then is not kept.", Ui.INSET + 74.0F, y + 66.0F);
      HealthPage.button(g, os, Ui.INSET, y + 104.0F, w, "Don't Restore", Ui.CARD, Ui.RED);
      this.hits.add(Ui.INSET, y + 104.0F, w, 56.0F, () -> {
         try {
            Backup.here().cancel();
         } catch (java.io.IOException e) {
            this.say("The file could not be written.", true);
         }
      });
      return y + 192.0F;
   }

   /** A button that fills up while its work goes on. */
   private void button(Graphics2D g, PhoneOS os, float x, float y, float w, String s, Color back, boolean works) {
      boolean plain = back == Ui.CARD;
      g.setColor(works ? Ui.FILL : back);
      g.fill(Ui.round(x, y, w, 56.0F, 14.0F));
      if (works) {
         this.shown += ((float)this.part - this.shown) * 0.12F;
         java.awt.Shape clip = g.getClip();
         g.clip(Ui.round(x, y, w, 56.0F, 14.0F));
         g.setColor(Ui.BLUE);
         g.fill(new java.awt.geom.Rectangle2D.Float(x, y, w * this.shown, 56.0F));
         g.setClip(clip);
      }

      Font f = Ui.smaller(g, os.fonts.semibold(21.0F), s, w - 24.0F);
      Ui.center(g, f, works ? Ui.LABEL : plain ? Ui.BLUE : Color.WHITE, s, x + w * 0.5F, y + 36.0F);
   }

   int stateHash() {
      return Motion.beat(this.working || this.said != null && System.nanoTime() - this.saidAt < 600_000_000L) * 31 + this.changes;
   }
}
