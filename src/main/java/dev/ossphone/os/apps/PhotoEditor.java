package dev.ossphone.os.apps;

import dev.ossphone.camera.Looks;
import dev.ossphone.os.EmojiPanel;
import dev.ossphone.os.Hits;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.PhotoRoll;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import javax.imageio.ImageIO;

/** Changes a photo: light, filters, crop and turn, drawing and emoji. Saved as a new photo; the old one stays. */
final class PhotoEditor {
   private enum Tab {
      LIGHT("Adjust"), FILTER("Filters"), CROP("Crop"), DRAW("Draw"), EMOJI("Emoji");

      final String title;

      Tab(String title) {
         this.title = title;
      }
   }

   /** Something put on the photo; places are 0 to 1 of the whole photo as it is turned now, sizes of its shorter side. */
   private abstract static class Mark {
      abstract void turn();

      abstract void flip();

      abstract void draw(Graphics2D g, PhoneOS.Fonts fonts, float w, float h);
   }

   private static final class Stroke extends Mark {
      final Color color;
      final float size;
      final List<float[]> points = new ArrayList<>();

      Stroke(Color color, float size) {
         this.color = color;
         this.size = size;
      }

      @Override
      void turn() {
         this.points.replaceAll(p -> new float[]{1.0F - p[1], p[0]});
      }

      @Override
      void flip() {
         this.points.replaceAll(p -> new float[]{1.0F - p[0], p[1]});
      }

      @Override
      void draw(Graphics2D g, PhoneOS.Fonts fonts, float w, float h) {
         g.setColor(this.color);
         g.setStroke(new BasicStroke(this.size * Math.min(w, h), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         Path2D.Float path = new Path2D.Float();
         float[] p = this.points.get(0);
         path.moveTo(p[0] * w, p[1] * h);
         path.lineTo(p[0] * w + 0.01F, p[1] * h);
         for (int i = 1; i < this.points.size(); i++) {
            float[] a = this.points.get(i - 1);
            float[] b = this.points.get(i);
            path.quadTo(a[0] * w, a[1] * h, (a[0] + b[0]) * 0.5F * w, (a[1] + b[1]) * 0.5F * h);
         }

         float[] end = this.points.get(this.points.size() - 1);
         path.lineTo(end[0] * w, end[1] * h);
         g.draw(path);
      }
   }

   private static final class Sticker extends Mark {
      final String emoji;
      float x;
      float y;
      float size = 0.22F;

      Sticker(String emoji, float x, float y) {
         this.emoji = emoji;
         this.x = x;
         this.y = y;
      }

      @Override
      void turn() {
         float old = this.x;
         this.x = 1.0F - this.y;
         this.y = old;
      }

      @Override
      void flip() {
         this.x = 1.0F - this.x;
      }

      @Override
      void draw(Graphics2D g, PhoneOS.Fonts fonts, float w, float h) {
         float px = this.size * Math.min(w, h);
         Font f = fonts.regular(px / 1.24F);
         Ui.text(g, f, Color.WHITE, this.emoji, this.x * w - Ui.width(g, f, this.emoji) * 0.5F, this.y * h + f.getSize2D() * 0.36F);
      }
   }

   private static final Color[] COLORS = {
      Color.WHITE, Color.BLACK, new Color(255, 59, 48), new Color(255, 204, 0), new Color(52, 199, 89), new Color(0, 122, 255), new Color(191, 90, 242)
   };
   private static final float[] SIZES = {0.008F, 0.018F, 0.04F};
   private static final String[] LIGHTS = {"Brightness", "Contrast", "Saturation", "Warmth"};
   private static final String[] SHAPES = {"Free", "1:1", "3:4", "4:3", "9:16", "16:9"};
   private static final float[] RATIOS = {0.0F, 1.0F, 0.75F, 4.0F / 3.0F, 9.0F / 16.0F, 16.0F / 9.0F};
   private static final float TOP = 142.0F;
   private static final float LOW = 652.0F;
   private static final float SMALLEST = 0.08F;
   private final Hits hits = new Hits();
   private final Consumer<Path> done;
   private final PhoneOS.Fonts fonts;
   private final EmojiPanel panel = new EmojiPanel();
   private final List<Mark> marks = new ArrayList<>();
   private BufferedImage full;
   private BufferedImage small;
   private int turns;
   private boolean flipped;
   private int filter;
   private final float[] light = new float[4];
   private float[] crop = {0.0F, 0.0F, 1.0F, 1.0F};
   private int ratio;
   private Tab tab = Tab.LIGHT;
   private int color = 2;
   private int size = 1;
   private BufferedImage base;
   private int baseHow;
   private BufferedImage[] samples;
   private volatile String note;
   private volatile boolean saving;
   private volatile int revision;
   // Where the photo is on the screen: the whole of it, also what is cut off.
   private float ox;
   private float oy;
   private float ow = 1.0F;
   private float oh = 1.0F;
   private int slider = -1;
   private int corner = -1;
   private float[] cropFrom;
   private float dragX;
   private float dragY;
   private Stroke stroke;
   private Sticker held;

   PhotoEditor(BufferedImage photo, PhoneOS.Fonts fonts, Consumer<Path> done) {
      this.fonts = fonts;
      this.done = done;
      this.full = Looks.rgb(photo);
      float k = Math.min(1.0F, 900.0F / Math.max(photo.getWidth(), photo.getHeight()));
      this.small = Looks.scaled(photo, Math.max(1, Math.round(photo.getWidth() * k)), Math.max(1, Math.round(photo.getHeight() * k)));
   }

   // ------------------------------------------------------------ the photo

   private static BufferedImage turned(BufferedImage img, int turns, boolean flip) {
      if (turns == 0 && !flip) {
         return img;
      }

      int w = img.getWidth();
      int h = img.getHeight();
      boolean side = turns % 2 == 1;
      BufferedImage out = new BufferedImage(side ? h : w, side ? w : h, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = out.createGraphics();
      // First turned, then mirrored as it is seen.
      if (flip) {
         g.translate(out.getWidth(), 0);
         g.scale(-1.0, 1.0);
      }

      g.translate(out.getWidth() * 0.5, out.getHeight() * 0.5);
      g.transform(java.awt.geom.AffineTransform.getQuadrantRotateInstance(turns));
      g.translate(-w * 0.5, -h * 0.5);
      g.drawImage(img, 0, 0, null);
      g.dispose();
      return out;
   }

   private BufferedImage worked(BufferedImage img) {
      return Looks.filter(turned(img, this.turns, this.flipped), this.filter, new Looks.Light(this.light[0], this.light[1], this.light[2], this.light[3]));
   }

   private BufferedImage base() {
      int how = Arrays.hashCode(new Object[]{this.turns, this.flipped, this.filter, Arrays.hashCode(this.light)});
      if (this.base == null || how != this.baseHow) {
         this.base = this.worked(this.small);
         this.baseHow = how;
      }

      return this.base;
   }

   private boolean changed() {
      return this.turns != 0 || this.flipped || this.filter != 0 || !this.marks.isEmpty() || !Arrays.equals(this.light, new float[4]) || !Arrays.equals(this.crop, new float[]{0.0F, 0.0F, 1.0F, 1.0F});
   }

   private void save() {
      if (this.saving) {
         return;
      }

      if (!this.changed()) {
         this.done.accept(null);
         return;
      }

      this.saving = true;
      this.note = "Saving\u2026";
      // Everything is drawn from what is set now; the screen changes nothing while it is saved.
      Thread.ofVirtual().start(() -> {
         try {
            BufferedImage img = this.worked(this.full);
            if (img == this.full) {
               img = Looks.cut(img, new int[]{0, 0, img.getWidth(), img.getHeight()});
            }

            Graphics2D g = img.createGraphics();
            Ui.quality(g);
            for (Mark m : this.marks) {
               m.draw(g, this.fonts, img.getWidth(), img.getHeight());
            }

            g.dispose();
            int x = Math.round(this.crop[0] * img.getWidth());
            int y = Math.round(this.crop[1] * img.getHeight());
            int w = Math.max(1, Math.min(img.getWidth() - x, Math.round(this.crop[2] * img.getWidth())));
            int h = Math.max(1, Math.min(img.getHeight() - y, Math.round(this.crop[3] * img.getHeight())));
            Path p = PhotoRoll.fresh("ossphone_", ".png");
            ImageIO.write(Looks.cut(img, new int[]{x, y, w, h}), "png", p.toFile());
            this.done.accept(p);
         } catch (Exception | OutOfMemoryError e) {
            this.note = "Couldn't save the photo";
            this.saving = false;
         }

         this.revision++;
      });
   }

   // ------------------------------------------------------------ drawing

   private boolean panelShown;

   int hover(float mx, float my) {
      return this.panelShown ? this.panel.hover(mx, my) : 0;
   }

   void render(Graphics2D g, PhoneOS os, float mx, float my) {
      this.panelShown = false;
      this.hits.clear();
      g.setColor(Color.BLACK);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      BufferedImage img = this.base();
      boolean cropping = this.tab == Tab.CROP;
      float[] c = cropping ? new float[]{0.0F, 0.0F, 1.0F, 1.0F} : this.crop;
      float pw = img.getWidth() * c[2];
      float ph = img.getHeight() * c[3];
      float room = cropping ? 28.0F : 0.0F;
      float k = Math.min((PhoneOS.W - 2.0F * room) / pw, (LOW - TOP - 2.0F * room) / ph);
      this.ow = img.getWidth() * k;
      this.oh = img.getHeight() * k;
      float vw = pw * k;
      float vh = ph * k;
      float vx = (PhoneOS.W - vw) * 0.5F;
      float vy = (TOP + LOW - vh) * 0.5F;
      this.ox = vx - c[0] * this.ow;
      this.oy = vy - c[1] * this.oh;
      Shape old = g.getClip();
      g.clip(new Rectangle2D.Float(vx, vy, vw, vh));
      g.drawImage(img, Math.round(this.ox), Math.round(this.oy), Math.round(this.ow), Math.round(this.oh), null);
      Graphics2D on = (Graphics2D)g.create();
      on.translate(this.ox, this.oy);
      for (Mark m : this.marks) {
         m.draw(on, this.fonts, this.ow, this.oh);
      }

      if (this.stroke != null) {
         this.stroke.draw(on, this.fonts, this.ow, this.oh);
      }

      on.dispose();
      g.setClip(old);
      if (cropping) {
         this.frame(g);
      }

      // What goes on and off the photo.
      Font bold = os.fonts.semibold(19.0F);
      Ui.text(g, bold, Color.WHITE, "Cancel", 24.0F, 108.0F);
      this.hits.add(0.0F, 72.0F, 120.0F, 62.0F, () -> this.done.accept(null));
      Ui.right(g, bold, this.saving ? Ui.GRAY : Ui.YELLOW, "Save", PhoneOS.W - 24.0F, 108.0F);
      this.hits.add(PhoneOS.W - 120.0F, 72.0F, 120.0F, 62.0F, this::save);
      if (this.note != null) {
         Ui.center(g, os.fonts.semibold(16.0F), Color.WHITE, this.note, PhoneOS.W * 0.5F, 108.0F);
      } else if (!this.marks.isEmpty()) {
         Ui.center(g, bold, Color.WHITE, "Undo", PhoneOS.W * 0.5F, 108.0F);
         this.hits.add(PhoneOS.W * 0.5F - 50.0F, 72.0F, 100.0F, 62.0F, () -> {
            if (!this.saving) {
               this.marks.remove(this.marks.size() - 1);
            }
         });
      }

      if (this.tab == Tab.EMOJI) {
         this.panelShown = true;
         this.panel.render(g, os, this.hits, mx, my, PhoneOS.HOME_BAR_ZONE - EmojiPanel.HEIGHT + 34.0F, e -> {
            Sticker s = new Sticker(e, this.crop[0] + this.crop[2] * 0.5F, this.crop[1] + this.crop[3] * 0.5F);
            s.size *= Math.min(this.crop[2], this.crop[3]);
            this.marks.add(s);
         });
      } else {
         switch (this.tab) {
            case LIGHT -> this.lights(g, os);
            case FILTER -> this.filters(g, os, img);
            case CROP -> this.crops(g, os);
            default -> this.brushes(g, os);
         }
      }

      // Tabs under the photo.
      float tw = PhoneOS.W / (float)Tab.values().length;
      Font f = os.fonts.semibold(16.0F);
      for (Tab t : Tab.values()) {
         float x = t.ordinal() * tw;
         Ui.center(g, f, t == this.tab ? Ui.YELLOW : new Color(200, 200, 204), t.title, x + tw * 0.5F, 684.0F);
         this.hits.add(x, LOW, tw, 48.0F, () -> {
            this.tab = t;
            if (t == Tab.EMOJI) {
               this.panel.opened();
            }
         });
      }
   }

   private void lights(Graphics2D g, PhoneOS os) {
      for (int i = 0; i < LIGHTS.length; i++) {
         float y = 740.0F + i * 72.0F;
         Ui.text(g, os.fonts.regular(16.0F), Color.WHITE, LIGHTS[i], 36.0F, y);
         int v = Math.round(this.light[i] * 100.0F);
         Ui.right(g, os.fonts.regular(16.0F), v == 0 ? Ui.GRAY : Ui.YELLOW, (v > 0 ? "+" : "") + v, PhoneOS.W - 36.0F, y);
         float ty = y + 24.0F;
         g.setColor(new Color(70, 70, 74));
         g.fill(Ui.round(36.0F, ty - 2.5F, PhoneOS.W - 72.0F, 5.0F, 2.5F));
         float mid = PhoneOS.W * 0.5F;
         float at = mid + this.light[i] * (mid - 48.0F);
         g.setColor(Ui.YELLOW);
         g.fill(Ui.round(Math.min(mid, at), ty - 2.5F, Math.abs(at - mid), 5.0F, 2.5F));
         g.setColor(Color.WHITE);
         g.fill(new Ellipse2D.Float(at - 12.0F, ty - 12.0F, 24.0F, 24.0F));
      }
   }

   private void filters(Graphics2D g, PhoneOS os, BufferedImage img) {
      if (this.samples == null) {
         BufferedImage few = Looks.cut(this.small, Looks.middle(this.small.getWidth(), this.small.getHeight(), 1.0F, 1.0F), 88, 88);
         this.samples = new BufferedImage[Looks.FILTERS.length];
         for (int i = 0; i < this.samples.length; i++) {
            this.samples[i] = Looks.filter(few, i, Looks.Light.NONE);
         }
      }

      for (int i = 0; i < this.samples.length; i++) {
         float x = 24.0F + i % 5 * 94.0F;
         float y = 730.0F + i / 5 * 132.0F;
         if (i == this.filter) {
            g.setColor(Ui.YELLOW);
            g.fill(Ui.round(x - 3.0F, y - 3.0F, 94.0F, 94.0F, 14.0F));
         }

         Shape old = g.getClip();
         g.clip(Ui.round(x, y, 88.0F, 88.0F, 11.0F));
         g.drawImage(this.samples[i], (int)x, (int)y, null);
         g.setClip(old);
         Ui.center(g, os.fonts.regular(14.0F), i == this.filter ? Ui.YELLOW : Color.WHITE, Looks.FILTERS[i], x + 44.0F, y + 110.0F);
         int index = i;
         this.hits.add(x - 3.0F, y - 3.0F, 94.0F, 120.0F, () -> this.filter = index);
      }
   }

   private void crops(Graphics2D g, PhoneOS os) {
      float w = 74.0F;
      for (int i = 0; i < SHAPES.length; i++) {
         float x = 14.0F + i * 81.0F;
         this.button(g, os, SHAPES[i], x, 736.0F, w, i == this.ratio);
         int index = i;
         this.hits.add(x, 730.0F, w, 58.0F, () -> {
            this.ratio = index;
            this.fitRatio();
         });
      }

      float bw = 150.0F;
      this.button(g, os, "Turn", 14.0F, 830.0F, bw, false);
      this.hits.add(14.0F, 824.0F, bw, 58.0F, () -> {
         if (this.flipped) {
            // Seen from behind, a turn goes the other way round.
            this.turns = (this.turns + 3) % 4;
         } else {
            this.turns = (this.turns + 1) % 4;
         }

         this.marks.forEach(Mark::turn);
         this.crop = new float[]{1.0F - this.crop[1] - this.crop[3], this.crop[0], this.crop[3], this.crop[2]};
         if (this.ratio > 0) {
            this.fitRatio();
         }
      });
      this.button(g, os, "Flip", 181.0F, 830.0F, bw, this.flipped);
      this.hits.add(181.0F, 824.0F, bw, 58.0F, () -> {
         this.flipped = !this.flipped;
         this.marks.forEach(Mark::flip);
         this.crop[0] = 1.0F - this.crop[0] - this.crop[2];
      });
      this.button(g, os, "Reset", 348.0F, 830.0F, bw, false);
      this.hits.add(348.0F, 824.0F, bw, 58.0F, () -> {
         this.ratio = 0;
         this.crop = new float[]{0.0F, 0.0F, 1.0F, 1.0F};
      });
      Ui.center(g, os.fonts.regular(15.0F), Ui.GRAY, "Drag a corner, or the middle to move it", PhoneOS.W * 0.5F, 926.0F);
   }

   private void button(Graphics2D g, PhoneOS os, String text, float x, float y, float w, boolean on) {
      g.setColor(on ? Ui.YELLOW : new Color(50, 50, 54));
      g.fill(Ui.round(x, y, w, 46.0F, 23.0F));
      Ui.center(g, os.fonts.semibold(16.0F), on ? Color.BLACK : Color.WHITE, text, x + w * 0.5F, y + 29.0F);
   }

   private void brushes(Graphics2D g, PhoneOS os) {
      for (int i = 0; i < COLORS.length; i++) {
         float cx = 50.0F + i * 69.0F;
         if (i == this.color) {
            g.setColor(Ui.YELLOW);
            g.setStroke(new BasicStroke(3.0F));
            g.draw(new Ellipse2D.Float(cx - 26.0F, 734.0F, 52.0F, 52.0F));
         }

         g.setColor(COLORS[i]);
         g.fill(new Ellipse2D.Float(cx - 20.0F, 740.0F, 40.0F, 40.0F));
         if (i == 1) {
            g.setColor(Ui.GRAY);
            g.setStroke(new BasicStroke(1.5F));
            g.draw(new Ellipse2D.Float(cx - 20.0F, 740.0F, 40.0F, 40.0F));
         }

         int index = i;
         this.hits.add(cx - 34.0F, 726.0F, 68.0F, 68.0F, () -> this.color = index);
      }

      for (int i = 0; i < SIZES.length; i++) {
         float cx = PhoneOS.W * 0.5F + (i - 1) * 100.0F;
         g.setColor(i == this.size ? Ui.YELLOW : new Color(50, 50, 54));
         g.fill(new Ellipse2D.Float(cx - 27.0F, 833.0F, 54.0F, 54.0F));
         float r = 4.0F + i * 5.0F;
         g.setColor(i == this.size ? Color.BLACK : Color.WHITE);
         g.fill(new Ellipse2D.Float(cx - r, 860.0F - r, r * 2.0F, r * 2.0F));
         int index = i;
         this.hits.add(cx - 45.0F, 820.0F, 90.0F, 80.0F, () -> this.size = index);
      }

      Ui.center(g, os.fonts.regular(15.0F), Ui.GRAY, "Draw on the photo", PhoneOS.W * 0.5F, 938.0F);
   }

   private void frame(Graphics2D g) {
      float x = this.ox + this.crop[0] * this.ow;
      float y = this.oy + this.crop[1] * this.oh;
      float w = this.crop[2] * this.ow;
      float h = this.crop[3] * this.oh;
      java.awt.geom.Area out = new java.awt.geom.Area(new Rectangle2D.Float(this.ox, this.oy, this.ow, this.oh));
      out.subtract(new java.awt.geom.Area(new Rectangle2D.Float(x, y, w, h)));
      g.setColor(new Color(0, 0, 0, 150));
      g.fill(out);
      g.setColor(new Color(255, 255, 255, 90));
      g.setStroke(new BasicStroke(1.0F));
      for (int i = 1; i < 3; i++) {
         g.draw(new java.awt.geom.Line2D.Float(x + w * i / 3.0F, y, x + w * i / 3.0F, y + h));
         g.draw(new java.awt.geom.Line2D.Float(x, y + h * i / 3.0F, x + w, y + h * i / 3.0F));
      }

      g.setColor(Color.WHITE);
      g.setStroke(new BasicStroke(2.0F));
      g.draw(new Rectangle2D.Float(x, y, w, h));
      g.setStroke(new BasicStroke(6.0F, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
      for (int i = 0; i < 4; i++) {
         float cx = i % 2 == 0 ? x : x + w;
         float cy = i < 2 ? y : y + h;
         float sx = i % 2 == 0 ? 22.0F : -22.0F;
         float sy = i < 2 ? 22.0F : -22.0F;
         Path2D.Float p = new Path2D.Float();
         p.moveTo(cx + sx, cy);
         p.lineTo(cx, cy);
         p.lineTo(cx, cy + sy);
         g.draw(p);
      }
   }

   /** The largest piece of the chosen shape around the middle of the one there was. */
   private void fitRatio() {
      float r = RATIOS[this.ratio];
      if (r <= 0.0F) {
         return;
      }

      BufferedImage img = this.base();
      float each = r * img.getHeight() / img.getWidth();
      float w = Math.min(1.0F, each);
      float h = w / each;
      float cx = this.crop[0] + this.crop[2] * 0.5F;
      float cy = this.crop[1] + this.crop[3] * 0.5F;
      this.crop = new float[]{clamp(cx - w * 0.5F, 0.0F, 1.0F - w), clamp(cy - h * 0.5F, 0.0F, 1.0F - h), w, h};
   }

   private static float clamp(float v, float a, float b) {
      return Math.max(a, Math.min(b, v));
   }

   // ------------------------------------------------------------ input

   private float[] place(float x, float y) {
      return new float[]{(x - this.ox) / this.ow, (y - this.oy) / this.oh};
   }

   /** The sticker under a point, the topmost first. */
   private Sticker stickerAt(float x, float y) {
      float side = Math.min(this.ow, this.oh);
      for (int i = this.marks.size() - 1; i >= 0; i--) {
         if (this.marks.get(i) instanceof Sticker s && Math.hypot(s.x * this.ow + this.ox - x, s.y * this.oh + this.oy - y) < Math.max(22.0F, s.size * side * 0.55F)) {
            return s;
         }
      }

      return null;
   }

   boolean press(float x, float y) {
      if (this.saving) {
         return false;
      }

      this.dragX = x;
      this.dragY = y;
      if (this.tab == Tab.LIGHT && y > 744.0F && y < 744.0F + LIGHTS.length * 72.0F) {
         this.slider = Math.min(LIGHTS.length - 1, (int)((y - 730.0F) / 72.0F));
         this.drag(x, y);
         return true;
      }

      if (y > TOP - 8.0F && y < LOW) {
         if (this.tab == Tab.CROP) {
            this.corner = 4;
            float best = 44.0F;
            for (int i = 0; i < 4; i++) {
               float cx = this.ox + (this.crop[0] + (i % 2 == 0 ? 0.0F : this.crop[2])) * this.ow;
               float cy = this.oy + (this.crop[1] + (i < 2 ? 0.0F : this.crop[3])) * this.oh;
               float d = (float)Math.hypot(cx - x, cy - y);
               if (d < best) {
                  best = d;
                  this.corner = i;
               }
            }

            this.cropFrom = this.crop.clone();
            return true;
         }

         this.held = this.stickerAt(x, y);
         if (this.held == null && this.tab == Tab.DRAW) {
            this.stroke = new Stroke(COLORS[this.color], SIZES[this.size] * Math.min(this.crop[2], this.crop[3]));
            this.stroke.points.add(this.place(x, y));
         }

         return true;
      }

      this.hits.press(x, y);
      this.revision++;
      return false;
   }

   void drag(float x, float y) {
      if (this.slider >= 0) {
         float mid = PhoneOS.W * 0.5F;
         float v = clamp((x - mid) / (mid - 48.0F), -1.0F, 1.0F);
         this.light[this.slider] = Math.abs(v) < 0.04F ? 0.0F : v;
      } else if (this.corner >= 0) {
         this.dragCrop((x - this.dragX) / this.ow, (y - this.dragY) / this.oh);
      } else if (this.held != null) {
         this.held.x = clamp(this.held.x + (x - this.dragX) / this.ow, 0.0F, 1.0F);
         this.held.y = clamp(this.held.y + (y - this.dragY) / this.oh, 0.0F, 1.0F);
         this.dragX = x;
         this.dragY = y;
      } else if (this.stroke != null) {
         this.stroke.points.add(this.place(x, y));
      }

      this.revision++;
   }

   private void dragCrop(float dx, float dy) {
      float[] c = this.cropFrom;
      if (this.corner == 4) {
         this.crop = new float[]{clamp(c[0] + dx, 0.0F, 1.0F - c[2]), clamp(c[1] + dy, 0.0F, 1.0F - c[3]), c[2], c[3]};
         return;
      }

      boolean left = this.corner % 2 == 0;
      boolean top = this.corner < 2;
      // The opposite corner stays.
      float fx = left ? c[0] + c[2] : c[0];
      float fy = top ? c[1] + c[3] : c[1];
      float mostW = left ? fx : 1.0F - fx;
      float mostH = top ? fy : 1.0F - fy;
      float w = clamp(c[2] + (left ? -dx : dx), SMALLEST, mostW);
      float h = clamp(c[3] + (top ? -dy : dy), SMALLEST, mostH);
      float r = RATIOS[this.ratio];
      if (r > 0.0F) {
         float each = r * this.base().getHeight() / this.base().getWidth();
         w = Math.min(Math.max(w, h * each), Math.min(mostW, mostH * each));
         h = w / each;
      }

      this.crop = new float[]{left ? fx - w : fx, top ? fy - h : fy, w, h};
   }

   void release() {
      if (this.stroke != null) {
         this.marks.add(this.stroke);
      }

      this.stroke = null;
      this.slider = -1;
      this.corner = -1;
      this.held = null;
      this.revision++;
   }

   void scroll(float x, float y, double amount) {
      if (this.tab == Tab.EMOJI && y > LOW + 48.0F) {
         this.panel.scroll(amount);
      } else {
         Sticker s = this.stickerAt(x, y);
         if (s != null && !this.saving) {
            s.size = clamp(s.size * (float)Math.pow(1.12, amount), 0.04F, 1.2F);
         }
      }

      this.revision++;
   }

   int revision() {
      return this.revision + this.hits.revision() * 31;
   }
}
