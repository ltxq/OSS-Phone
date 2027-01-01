package dev.ossphone.os.apps;

import dev.ossphone.OssConfig;
import dev.ossphone.Troubles;
import dev.ossphone.os.Device;
import dev.ossphone.os.Health;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Lang;
import dev.ossphone.os.Menu;
import dev.ossphone.os.Motion;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.text.DateFormat;
import java.util.Date;
import java.util.List;

/** Settings, Phone Check, Problems: what the phone noted of its own faults, to read and to copy for a report. */
final class FaultsPage {
   private static final String ISSUES = "https://github.com/ltxq/OSS-Phone/issues/new";
   private static final float TOP = 312.0F;
   private static final float ROW = 86.0F;
   private final Hits hits;
   private List<Troubles.Trouble> all = List.of();
   private int seen = -1;
   private int open = -1;
   private long openedAt;
   private long began;
   private long copied;
   private float scroll;
   private float most;

   FaultsPage(Hits hits) {
      this.hits = hits;
   }

   void open() {
      this.open = -1;
      this.scroll = 0.0F;
      this.began = System.nanoTime();
   }

   private static Color color(Troubles.Kind k) {
      return switch (k) {
         case CRASH, ERROR -> Ui.RED;
         case WARNING -> Ui.ORANGE;
         case SLOW -> Ui.BLUE;
      };
   }

   private static String name(Troubles.Kind k) {
      return switch (k) {
         case CRASH -> "The game crashed";
         case ERROR -> "Error";
         case WARNING -> "Warning";
         case SLOW -> "Slow";
      };
   }

   void render(Graphics2D g, PhoneOS os) {
      int now = Troubles.get().revision();
      if (now != this.seen) {
         this.seen = now;
         this.all = Troubles.get().all();
         this.open = this.open < this.all.size() ? this.open : -1;
      }

      float w = PhoneOS.W - Ui.INSET * 2.0F;
      float x = Ui.INSET + 16.0F;
      java.awt.Shape clip = g.getClip();
      g.clip(new java.awt.geom.Rectangle2D.Float(0.0F, TOP - 8.0F, PhoneOS.W, PhoneOS.H - TOP + 8.0F));
      this.list(g, os, w);
      g.setClip(clip);
      Ui.lines(g, os.fonts.regular(16.0F), Ui.SECONDARY, "The phone notes its own faults here and sends nothing by itself. Names, addresses and keys are left out. What you post on GitHub is public.", x, 158.0F, w - 32.0F, 21.0F);
      float part = (w - 20.0F) / 3.0F;
      boolean told = this.copied != 0L && System.nanoTime() - this.copied < 1_600_000_000L;
      HealthPage.button(g, os, Ui.INSET, 232.0F, part, told ? "Copied" : "Copy Report", told ? Ui.GREEN : Ui.BLUE, Color.WHITE);
      this.hits.add(Ui.INSET, 232.0F, part, 56.0F, () -> this.copy(os));
      HealthPage.button(g, os, Ui.INSET + part + 10.0F, 232.0F, part, "Report\u2026", Ui.CARD, Ui.BLUE);
      boolean tells = OssConfig.get().tellsFaults();
      this.hits.add(Ui.INSET + part + 10.0F, 232.0F, part, 56.0F, () -> os.show(new Menu().add("Copy and Open GitHub", Icons.SHARE, () -> {
         this.copy(os);
         Device.get().openLink(ISSUES);
      }).add(tells ? "Don't Notify Me" : "Notify Me", tells ? Icons.BLOCK : Icons.CHECK, () -> OssConfig.get().setTellsFaults(!tells)), 140.0F, 296.0F));
      HealthPage.button(g, os, Ui.INSET + (part + 10.0F) * 2.0F, 232.0F, part, dev.ossphone.os.Lang.of("Clear", "Clear (list)"), Ui.CARD, this.all.isEmpty() ? Ui.TERTIARY : Ui.RED);
      if (!this.all.isEmpty()) {
         this.hits.add(Ui.INSET + (part + 10.0F) * 2.0F, 232.0F, part, 56.0F, () -> {
            this.open = -1;
            this.scroll = 0.0F;
            Troubles.get().clear();
         });
      }
   }

   private void copy(PhoneOS os) {
      Device.get().copy(Troubles.get().report(Health.report(os)));
      this.copied = System.nanoTime();
   }

   private void list(Graphics2D g, PhoneOS os, float w) {
      if (this.all.isEmpty()) {
         Icons.CHECK.draw(g, PhoneOS.W * 0.5F, TOP + 130.0F, 54.0F, Ui.GREEN);
         Ui.center(g, os.fonts.semibold(23.0F), Ui.LABEL, "No problems noted", PhoneOS.W * 0.5F, TOP + 206.0F);
         this.most = 0.0F;
         return;
      }

      double t = (System.nanoTime() - this.began) / 1.0E9;
      this.scroll = Math.max(0.0F, Math.min(this.most, this.scroll));
      float y = TOP - this.scroll;
      DateFormat when = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Lang.locale());
      Font nf = os.fonts.regular(19.0F);
      Font sf = os.fonts.regular(15.0F);
      Font tf = os.fonts.regular(13.0F);
      for (int i = 0; i < this.all.size(); i++) {
         Troubles.Trouble one = this.all.get(i);
         List<String> trace = List.of();
         float more = 0.0F;
         if (i == this.open) {
            trace = Ui.wrap(g, tf, one.what + "\n" + one.where + (one.trace == null ? "" : "\n" + one.trace.strip()), w - 36.0F);
            trace = trace.subList(0, Math.min(40, trace.size()));
            more = (trace.size() * 17.0F + 16.0F) * Motion.ease((System.nanoTime() - this.openedAt) / 1.0E9 / 0.3);
         }

         float h = ROW + more;
         double in = Motion.late(t, Math.min(i, 10), 0.05, 0.4);
         if (in > 0.0 && y + h > TOP - 20.0F && y < PhoneOS.H) {
            Object[] still = Motion.scale(g, PhoneOS.W * 0.5F, y, 1.0F, 1.0F, Motion.out(in * 1.5));
            g.translate(0.0, (1.0F - Motion.out(in)) * 24.0F);
            Ui.card(g, y, h, Ui.CARD);
            g.setColor(color(one.kind));
            g.fill(new Ellipse2D.Float(Ui.INSET + 18.0F, y + 24.0F, 14.0F, 14.0F));
            Ui.text(g, nf, Ui.LABEL, Ui.fit(g, nf, one.what.replace('\n', ' '), w - 62.0F), Ui.INSET + 44.0F, y + 37.0F);
            String count = one.count > 1 ? "  \u00b7  " + one.count + "\u00d7" : "";
            Ui.text(g, sf, Ui.SECONDARY, Ui.fit(g, sf, Lang.t(name(one.kind)) + count + "  \u00b7  " + when.format(new Date(one.last)) + "  \u00b7  " + one.version, w - 62.0F), Ui.INSET + 44.0F, y + 63.0F);
            java.awt.Shape clip = g.getClip();
            g.clip(new java.awt.geom.Rectangle2D.Float(Ui.INSET, y, w, h));
            for (int k = 0; k < trace.size(); k++) {
               Ui.text(g, tf, Ui.SECONDARY, trace.get(k), Ui.INSET + 18.0F, y + ROW + 8.0F + k * 17.0F);
            }

            g.setClip(clip);
            Motion.back(g, still);
            int which = i;
            float top = Math.max(y, TOP);
            if (y + h > top) {
               this.hits.add(Ui.INSET, top, w, y + h - top, () -> {
                  this.open = this.open == which ? -1 : which;
                  this.openedAt = System.nanoTime();
               });
            }
         }

         y += h + 10.0F;
      }

      this.most = Math.max(0.0F, y + this.scroll + 40.0F - PhoneOS.H);
   }

   void scroll(double amount) {
      this.scroll -= (float)amount * 60.0F;
      this.hits.bump();
   }

   int stateHash() {
      long now = System.nanoTime();
      boolean moves = now - this.began < 1_200_000_000L || now - this.openedAt < 400_000_000L || this.copied != 0L && now - this.copied < 1_700_000_000L;
      return Motion.beat(moves) * 31 + Troubles.get().revision();
   }
}
