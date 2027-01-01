package dev.ossphone.cases;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.ArrayList;
import java.util.List;

/** A look with its pictures ready for the graphics card. Never changed once it is handed out. */
public final class Dress {
   /** Four sizes, each half the one before, as the card wants them: red in the lowest byte. */
   public record Sheet(int w, int h, int[][] levels) {
   }

   static final int LEVELS = 4;
   static final int CELL = 64;
   /** Cells across and down the picture with the letters. The first two are the handles of a chosen sticker. */
   static final int CELLS = 8;

   public final Look look;
   /** Under the case or on the bare phone; on the case; letters and pictures of beads. Null: there are none. */
   public final Sheet under;
   public final Sheet on;
   public final Sheet marks;
   final List<String> marked;
   private final String underKey;
   private final String onKey;

   private Dress(Look look, Sheet under, Sheet on, Sheet marks, List<String> marked, String underKey, String onKey) {
      this.look = look;
      this.under = under;
      this.on = on;
      this.marks = marks;
      this.marked = marked;
      this.underKey = underKey;
      this.onKey = onKey;
   }

   private static String key(Look look, boolean on, int wide) {
      StringBuilder s = new StringBuilder().append(look.cased()).append(wide);
      if (on && look.patterned()) {
         s.append(look.pattern).append(look.ink);
      }

      for (Look.Sticker q : look.stickers) {
         if ((look.cased() && !q.under) == on) {
            s.append('|').append(q.art).append(q.art.startsWith("i:") && !MyPictures.has(q.art.substring(2)) ? "?" : "").append(',').append(q.u).append(',').append(q.v).append(',').append(q.size).append(',').append(q.turn).append(q.edge);
         }
      }

      return s.toString();
   }

   private static List<String> marks(Look look) {
      java.util.LinkedHashSet<String> m = new java.util.LinkedHashSet<>();
      if (look.strap.equals("own") && look.own != null) {
         for (Look.Bead b : look.own) {
            if (!b.mark.isEmpty()) {
               m.add(b.mark);
            }
         }
      } else if (look.strap.equals("name")) {
         m.addAll(Look.letters(look.name.toUpperCase(java.util.Locale.ROOT)));
      }

      return new ArrayList<>(m);
   }

   /** @param before what was made last: its pictures are taken over where nothing changed; wide: pixels across the back */
   static Dress of(Look look, Dress before, int wide) {
      String under = key(look, false, wide);
      String on = key(look, true, wide);
      List<String> marks = marks(look);
      return new Dress(look,
         !Art.any(look, false) ? null : before != null && before.under != null && under.equals(before.underKey) ? before.under : bake(look, false, wide),
         !Art.any(look, true) ? null : before != null && before.on != null && on.equals(before.onKey) ? before.on : bake(look, true, wide),
         before != null && before.marks != null && marks.equals(before.marked) ? before.marks : cells(marks), marks, under, on);
   }

   /** For a phone in somebody's hand a few steps away. */
   public static Dress seen(Look look) {
      return of(look, null, 256);
   }

   private static Sheet bake(Look look, boolean on, int wide) {
      BufferedImage c = Art.canvas(wide, wide * 2);
      Art.bake(look, on, c);
      return sheet(c);
   }

   private static Sheet cells(List<String> marks) {
      BufferedImage c = Art.canvas(CELL * CELLS, CELL * CELLS);
      Graphics2D g = Art.graphics(c);
      handle(g, 0);
      handle(g, 1);
      for (int i = 0; i < marks.size(); i++) {
         int x = (i + 2) % CELLS * CELL;
         int y = (i + 2) / CELLS * CELL;
         String m = marks.get(i);
         if (Look.picture(m)) {
            g.drawImage(Art.bare(m), x + 4, y + 4, CELL - 8, CELL - 8, null);
         } else {
            g.translate(x + CELL / 2, y + CELL / 2);
            Art.letter(g, m, Color.WHITE, CELL * 1.02F);
            g.translate(-x - CELL / 2, -y - CELL / 2);
         }
      }

      g.dispose();
      return sheet(c);
   }

   /** The round handles of a chosen sticker: 0 takes it away, 1 turns and sizes it. */
   private static void handle(Graphics2D g, int which) {
      int x = which * CELL;
      g.setColor(new Color(0, 0, 0, 60));
      g.fill(new java.awt.geom.Ellipse2D.Float(x + 5, 7, 54, 54));
      g.setColor(Color.WHITE);
      g.fill(new java.awt.geom.Ellipse2D.Float(x + 6, 5, 52, 52));
      g.setColor(which == 0 ? new Color(0xE5484D) : new Color(0x1D6FE8));
      g.setStroke(new java.awt.BasicStroke(5.5F, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
      float cx = x + 32;
      float cy = 31;
      if (which == 0) {
         g.draw(new java.awt.geom.Line2D.Float(cx - 9, cy - 9, cx + 9, cy + 9));
         g.draw(new java.awt.geom.Line2D.Float(cx - 9, cy + 9, cx + 9, cy - 9));
      } else {
         java.awt.geom.Path2D.Float p = new java.awt.geom.Path2D.Float();
         p.moveTo(cx - 10, cy);
         p.lineTo(cx - 10, cy - 10);
         p.lineTo(cx, cy - 10);
         p.moveTo(cx + 10, cy);
         p.lineTo(cx + 10, cy + 10);
         p.lineTo(cx, cy + 10);
         p.moveTo(cx - 9, cy - 9);
         p.lineTo(cx + 9, cy + 9);
         g.draw(p);
      }
   }

   /** The smaller sizes count a clear corner for what it is, so that no dark rim comes round what is stuck on. */
   public static Sheet sheet(BufferedImage c) {
      int w = c.getWidth();
      int h = c.getHeight();
      int[] argb = ((DataBufferInt)c.getRaster().getDataBuffer()).getData();
      int[][] out = new int[LEVELS][];
      for (int l = 0; l < LEVELS; l++) {
         int lw = Math.max(1, w >> l);
         int lh = Math.max(1, h >> l);
         if (l > 0) {
            int bw = Math.max(1, w >> l - 1);
            int[] from = argb;
            argb = new int[lw * lh];
            for (int y = 0; y < lh; y++) {
               for (int x = 0; x < lw; x++) {
                  argb[y * lw + x] = mean(from[y * 2 * bw + x * 2], from[y * 2 * bw + x * 2 + 1], from[(y * 2 + 1) * bw + x * 2], from[(y * 2 + 1) * bw + x * 2 + 1]);
               }
            }
         }

         out[l] = card(argb, lw, lh);
      }

      return new Sheet(w, h, out);
   }

   private static int mean(int a, int b, int c, int d) {
      int aa = a >>> 24;
      int ba = b >>> 24;
      int ca = c >>> 24;
      int da = d >>> 24;
      int all = aa + ba + ca + da;
      if (all == 0) {
         return 0;
      }

      int out = (all + 2) / 4 << 24;
      for (int s = 0; s <= 16; s += 8) {
         out |= ((a >> s & 255) * aa + (b >> s & 255) * ba + (c >> s & 255) * ca + (d >> s & 255) * da) / all << s;
      }

      return out;
   }

   /** Swaps red and blue, and gives clear pixels the color of their neighbour: the card mixes them in at the edges. */
   private static int[] card(int[] argb, int w, int h) {
      int[] out = new int[argb.length];
      for (int i = 0; i < argb.length; i++) {
         int v = argb[i];
         if (v >>> 24 == 0) {
            int x = i % w;
            int n = x > 0 && argb[i - 1] >>> 24 != 0 ? argb[i - 1] : x < w - 1 && argb[i + 1] >>> 24 != 0 ? argb[i + 1] : i >= w && argb[i - w] >>> 24 != 0 ? argb[i - w] : i + w < argb.length && argb[i + w] >>> 24 != 0 ? argb[i + w] : 0xFFFFFF;
            v = n & 0xFFFFFF;
         }

         out[i] = v & 0xFF00FF00 | (v & 0xFF) << 16 | v >>> 16 & 0xFF;
      }

      return out;
   }
}
