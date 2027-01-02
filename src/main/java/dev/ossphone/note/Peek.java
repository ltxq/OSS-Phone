package dev.ossphone.note;

import dev.ossphone.comms.Pictures;
import dev.ossphone.os.Aside;
import dev.ossphone.os.Icons;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** What is seen of a note without opening it: in the list, on a card and on the home screen. */
public final class Peek {
   private static final int MOST = 60;
   private static final BufferedImage NONE = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
   private static final Map<String, BufferedImage> SMALL = new LinkedHashMap<>(32, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> e) {
         return this.size() > MOST;
      }
   };
   private static volatile int loaded;

   private Peek() {
   }

   /** Counts up when a picture has come. */
   public static int loaded() {
      return loaded;
   }

   /** One line of a note with the sign of its list, as far as it fits. */
   public static void line(Graphics2D g, PhoneOS.Fonts fonts, Font f, Color ink, Color accent, String line, float x, float y, float w) {
      Page.Head h = Page.head(line);
      String s = line.substring(h.length());
      float size = f.getSize2D();
      if (h.kind() != Page.Kind.NONE) {
         float in = h.step() * size * 0.9F;
         x += in;
         w -= in;
         float cy = y - size * 0.34F;
         switch (h.kind()) {
            case BULLET -> {
               g.setColor(ink);
               float d = size * 0.3F;
               g.fill(new Ellipse2D.Float(x + size * 0.3F, cy - d * 0.5F, d, d));
            }
            case NUMBER -> Ui.text(g, f, ink, h.number() + ".", x, y);
            default -> Lay.box(g, x + size * 0.46F, cy, size * 0.92F, h.kind() == Page.Kind.DONE, accent, Ui.alpha(ink, ink.getAlpha() * 3 / 5));
         }

         float room = Math.max(size * 1.3F, h.kind() == Page.Kind.NUMBER ? Ui.width(g, f, h.number() + ".") + size * 0.3F : 0.0F);
         x += room;
         w -= room;
      }

      s = Ui.fit(g, f, s.replace('\t', ' '), w);
      Ui.text(g, f, h.kind() == Page.Kind.DONE ? Ui.alpha(ink, ink.getAlpha() * 3 / 5) : ink, s, x, y);
   }

   /** The lines after the title that have something in them, at most so many. */
   public static List<String> lines(Note n, int most) {
      return Page.plain(n.text.length() > 3000 ? n.text.substring(0, 3000) : n.text).lines().filter(l -> !Notebook.bare(l).isEmpty()).skip(1).limit(most).toList();
   }

   /** The first picture of a note, cut to this shape; null while it is read or if it has none. */
   public static BufferedImage picture(Notebook book, Note n, int w, int h) {
      String value = n.marks().stream().filter(m -> m.kind().equals(Page.PICTURE)).map(Note.Mark::value).findFirst().orElse(null);
      if (value == null) {
         return null;
      }

      String key = value.split("\\|", 2)[0] + "@" + w + "x" + h;
      BufferedImage img;
      synchronized (SMALL) {
         img = SMALL.get(key);
         if (img == null) {
            SMALL.put(key, NONE);
         }
      }

      if (img == null) {
         Aside.later(() -> cut(book.picture(value), w, h)).thenAccept(p -> {
            if (p != null) {
               synchronized (SMALL) {
                  SMALL.put(key, p);
               }

               loaded++;
            }
         });
      }

      return img == NONE ? null : img;
   }

   private static BufferedImage cut(BufferedImage all, int w, int h) {
      if (all == null) {
         return null;
      }

      double k = Math.min(all.getWidth() / (double)w, all.getHeight() / (double)h);
      int cw = Math.max(1, (int)(w * k));
      int ch = Math.max(1, (int)(h * k));
      return Pictures.fit(all.getSubimage((all.getWidth() - cw) / 2, (all.getHeight() - ch) / 2, cw, ch), 2 * Math.max(w, h));
   }

   public static void picture(Graphics2D g, BufferedImage p, float x, float y, float w, float h, float round) {
      Shape clip = g.getClip();
      g.clip(Ui.round(x, y, w, h, round));
      java.awt.geom.AffineTransform at = java.awt.geom.AffineTransform.getTranslateInstance(x, y);
      at.scale(w / p.getWidth(), h / p.getHeight());
      g.drawImage(p, at, null);
      g.setClip(clip);
   }

   /** Small signs that end at {@code right}: locked, a reminder, how much is ticked. Gives back where they begin. */
   public static float signs(Graphics2D g, PhoneOS.Fonts fonts, Note n, float right, float cy, Color accent) {
      float x = right;
      if (n.locked()) {
         Icons.LOCK.draw(g, x - 9.0F, cy, 17.0F, Ui.SECONDARY);
         x -= 24.0F;
      }

      if (n.remind != 0L) {
         Signs.BELL.draw(g, x - 9.0F, cy, 18.0F, accent);
         x -= 24.0F;
      }

      int[] t = n.text.indexOf('\u2610') >= 0 || n.text.indexOf('\u2611') >= 0 ? Page.ticks(n.text) : new int[2];
      if (t[1] > 0) {
         Font f = fonts.system().semibold(15.0F);
         String s = t[0] + "/" + t[1];
         Color c = t[0] == t[1] ? Ui.GREEN : Ui.SECONDARY;
         Ui.right(g, f, c, s, x, cy + 5.5F);
         x -= Ui.width(g, f, s) + 8.0F;
      }

      return x;
   }
}
