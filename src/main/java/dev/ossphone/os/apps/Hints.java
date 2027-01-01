package dev.ossphone.os.apps;

import dev.ossphone.kart.Kart;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.sport.Archery;
import dev.ossphone.sport.Bowling;
import dev.ossphone.sport.Golf;
import dev.ossphone.sport.Karts;
import dev.ossphone.sport.Match;
import dev.ossphone.sport.Tennis;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Line2D;

/**
 * Shows how it is done, with a mouse that does it, when it is the player's turn in Sports Hub and nothing happens for a
 * while, or when what they did was no throw at all. Gone as soon as they begin.
 */
final class Hints {
   /** Seconds to wait: before their first try, and later, when they know and may only be aiming. */
   private static final double FIRST = 5.0;
   private static final double LATER = 15.0;

   private final SportsApp app;
   private long since;
   private boolean knows;
   /** What was wrong with the last try, or null. */
   private String wrong;
   private int missed;
   private boolean swung;
   private boolean shows;
   private long shownAt;
   private String was = "";

   Hints(SportsApp app) {
      this.app = app;
   }

   /** Another game. */
   void fresh() {
      this.since = System.nanoTime();
      this.knows = false;
      this.wrong = null;
      this.missed = 0;
      this.swung = false;
      this.shows = false;
      this.was = "";
   }

   void pressed() {
      this.shows = false;
   }

   /** They did it right. */
   void done() {
      this.since = System.nanoTime();
      this.knows = true;
      this.wrong = null;
      this.swung = true;
      this.missed = 0;
      this.shows = false;
   }

   /** They tried, but nothing came of it. */
   void wrong(String how) {
      this.wrong = how;
   }

   /** Tennis: a point is over. */
   void point(boolean won) {
      this.missed = won || this.swung ? 0 : this.missed + 1;
      this.swung = false;
   }

   boolean shows() {
      return this.shows;
   }

   /** What to show now, or null: a drawing and a line. */
   private String[] what(Match m, double waited) {
      boolean late = this.wrong != null || waited > (this.knows ? LATER : FIRST);
      if (m instanceof Bowling b && b.phase == Bowling.Phase.AIM && b.turn() == 0) {
         return late ? new String[]{"flick", this.wrong != null ? this.wrong : "Hold and swipe up, fast!"} : null;
      }

      if (m instanceof Archery a && a.phase == Archery.Phase.AIM && a.turn() == 0) {
         return late ? new String[]{"aim", "Hold, move to aim, let go"} : null;
      }

      if (m instanceof Golf g && g.mine()) {
         return late ? new String[]{"pull", "Hold, pull down, let go"} : null;
      }

      if (m instanceof Tennis t && t.phase == Tennis.Phase.SERVE && t.server() == 0) {
         return late ? new String[]{"click", "Click to serve"} : null;
      }

      if (m instanceof Tennis t && this.missed >= 2 && (t.phase == Tennis.Phase.SERVE || t.phase == Tennis.Phase.POINT)) {
         return new String[]{"click", "Click when the ball comes close"};
      }

      return null;
   }

   /** Karts wait for nobody: only for one who stands still, or never steers. */
   private String[] what(Karts m) {
      if (m.race == null || m.race.over() || m.race.time < 0.0) {
         this.since = System.nanoTime();
         return null;
      }

      Kart me = m.race.me();
      double t = (System.nanoTime() - this.since) / 1.0E9;
      if (me.gas) {
         if (me.speed > 3.0) {
            this.since = System.nanoTime();
         }

         return m.race.time > 5.0 && m.race.time < 25.0 && !this.app.steers() ? new String[]{"steer", "Steer; hold Space to drift"} : null;
      }

      return t > 3.0 ? new String[]{"gas", "Hold W to drive"} : null;
   }

   void draw(Graphics2D g, PhoneOS os, Match m) {
      long now = System.nanoTime();
      String[] what = null;
      if (m.over) {
         this.since = now;
      } else if (m instanceof Karts k) {
         what = this.app.asksNothing() ? this.what(k) : null;
      } else if (!this.app.waiting()) {
         // Their finger is on it, or something else is asked: it begins anew after that.
         if (!this.app.busy()) {
            this.since = now;
         }
      } else {
         boolean theirs = this.what(m, 1.0E9) != null;
         if (!theirs) {
            this.since = now;
         }

         what = theirs ? this.what(m, (now - this.since) / 1.0E9) : null;
      }

      this.shows = what != null;
      if (what == null) {
         this.was = "";
         return;
      }

      if (!what[0].equals(this.was)) {
         this.was = what[0];
         this.shownAt = now;
      }

      double t = (now - this.shownAt) / 1.0E9;
      float in = (float)Math.min(1.0, t / 0.3);
      float vw = this.app.across();
      float vh = this.app.down();
      boolean wide = vw > vh;
      float cx = vw * 0.5F;
      float low = wide ? 474.0F : 990.0F;
      if (m instanceof Karts) {
         // The map and the speed are below.
         low = wide ? 190.0F : 310.0F;
      } else if (m instanceof Golf) {
         // The clubs are below.
         low = wide ? 380.0F : 905.0F;
      }

      SportsApp.loud(g, os.fonts.bold(wide ? 27.0F : m instanceof Karts ? 24.0F : 28.0F), SportsApp.GOLD, what[1], cx, low, in);
      float bottom = low - (wide ? 92.0F : 120.0F);
      float way = wide ? 150.0F : 260.0F;
      switch (what[0]) {
         case "flick" -> {
            // Pressed, a short wait, up in a moment, let go.
            double p = t % 1.7;
            double k = Math.max(0.0, Math.min(1.0, (p - 0.45) / 0.24));
            float x = cx + 110.0F;
            if (p < 1.25) {
               trail(g, x, bottom, x, bottom - way * (float)k, 1.0 - Math.max(0.0, (p - 0.75) / 0.5));
               this.app.mouse(g, x - 17.0F, bottom - way * (float)k - 12.0F, p > 0.2 && k < 1.0 ? 1 : 0);
            }
         }
         case "pull" -> {
            double p = t % 2.4;
            double k = Math.max(0.0, Math.min(1.0, (p - 0.4) / 0.9));
            float x = cx + 130.0F;
            float top = bottom - way * 0.75F;
            if (p < 2.1) {
               trail(g, x, top, x, top + way * 0.75F * (float)k, p > 1.6 ? 1.0 - (p - 1.6) / 0.5 : 1.0);
               this.app.mouse(g, x - 17.0F, top + way * 0.75F * (float)k - 12.0F, p > 0.2 && p < 1.6 ? 1 : 0);
            }
         }
         case "aim" -> {
            double p = t % 2.8;
            double k = Math.min(1.0, p / 2.0);
            float x = cx + 110.0F + (float)Math.sin(k * Math.PI * 2.0) * 34.0F;
            float y = bottom - 40.0F - (float)Math.sin(k * Math.PI) * 30.0F;
            this.app.mouse(g, x - 17.0F, y, p > 0.25 && p < 2.0 ? 1 : 0);
         }
         case "click" -> this.app.mouse(g, cx - 17.0F, bottom - 10.0F, t % 1.0 < 0.3 ? 1 : 0);
         case "steer" -> {
            boolean left = t % 1.6 < 0.8;
            float y = bottom + (wide ? 8.0F : 30.0F);
            this.app.key(g, os, "A", cx - 150.0F, y + (left ? 4.0F : 0.0F), 44.0F);
            this.app.key(g, os, "D", cx - 98.0F, y + (left ? 0.0F : 4.0F), 44.0F);
            this.app.key(g, os, "Space", cx - 30.0F, y, 130.0F);
         }
         default -> this.app.key(g, os, "W", cx - 24.0F, bottom + (wide ? 8.0F : 30.0F) + (t % 1.4 < 1.0 ? 4.0F : 0.0F), 48.0F);
      }
   }

   private static void trail(Graphics2D g, float x0, float y0, float x1, float y1, double a) {
      if (Math.abs(y1 - y0) < 2.0F) {
         return;
      }

      for (int i = 0; i < 8; i++) {
         g.setStroke(new BasicStroke(5.0F + i, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.setColor(new Color(255, 255, 255, (int)(Math.max(0.0, Math.min(1.0, a)) * (30 + i * 24))));
         g.draw(new Line2D.Float(x0 + (x1 - x0) * i / 8.0F, y0 + (y1 - y0) * i / 8.0F, x0 + (x1 - x0) * (i + 1) / 8.0F, y0 + (y1 - y0) * (i + 1) / 8.0F));
      }
   }
}
