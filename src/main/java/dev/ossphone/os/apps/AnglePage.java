package dev.ossphone.os.apps;

import dev.ossphone.OssConfig;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import dev.ossphone.render.SelfieAngle;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;

/**
 * Settings, Video Call Angle: where the lens of a video call is. The picture is the one a friend would see, now, and is
 * turned by dragging it; the arm follows by itself.
 */
final class AnglePage {
   private static final Color LIMIT = new Color(255, 149, 0);
   private static final Color AT_LIMIT = new Color(214, 108, 0);

   private enum Preset {
      USUAL("Default", SelfieAngle.USUAL),
      LEVEL("Eye Level", new SelfieAngle(0.0F, 0.0F, 1.6F, 58.0F)),
      HIGH("From Above", new SelfieAngle(30.0F, 12.0F, 1.7F, 62.0F)),
      WIDE("Wide", new SelfieAngle(16.0F, 0.0F, 2.1F, 72.0F));

      final String label;
      final SelfieAngle angle;

      Preset(String label, SelfieAngle angle) {
         this.label = label;
         this.angle = angle;
      }
   }

   private static final String[] SLIDERS = {"Height", "Side", "Distance", "Zoom"};
   private static final Rectangle2D.Float PICTURE = new Rectangle2D.Float(20.0F, 132.0F, 255.0F, 454.0F);
   private static final float RIGHT_X = 291.0F;
   private static final float RIGHT_W = PhoneOS.W - 20.0F - RIGHT_X;
   private static final float PRESET_H = 82.0F;
   private static final float SLIDER_Y = 612.0F;
   private static final float SLIDER_H = 72.0F;
   private static final float TRACK_X = 48.0F;
   private static final float TRACK_W = PhoneOS.W - TRACK_X * 2.0F;

   private final Hits hits;
   /** What is being dragged: -1 nothing, 0 to 3 a slider, 4 the picture. */
   private int held = -1;
   private float fromX;
   private float fromY;
   private SelfieAngle start = SelfieAngle.USUAL;
   private int changes;

   AnglePage(Hits hits) {
      this.hits = hits;
   }

   private static OssConfig cfg() {
      return OssConfig.get();
   }

   /** For the row on the main page. */
   static String summary() {
      SelfieAngle now = cfg().selfieAngle();
      for (Preset p : Preset.values()) {
         if (p.angle.equals(now)) {
            return p.label;
         }
      }

      return "Custom";
   }

   void render(Graphics2D g, PhoneOS os) {
      SelfieAngle now = cfg().selfieAngle();
      this.picture(g, os);
      for (Preset p : Preset.values()) {
         this.preset(g, os, p, now);
      }

      String[] says = {"Drag the picture to", "turn the camera. This", "is what friends see."};
      for (int i = 0; i < says.length; i++) {
         Ui.center(g, os.fonts.regular(16.0F), Ui.SECONDARY, says[i], RIGHT_X + RIGHT_W * 0.5F, 527.0F + i * 22.0F);
      }

      Ui.card(g, SLIDER_Y - 10.0F, SLIDER_H * SLIDERS.length + 16.0F, Ui.CARD);
      for (int i = 0; i < SLIDERS.length; i++) {
         this.slider(g, os, i, now);
      }

      boolean changed = !now.equals(SelfieAngle.USUAL);
      Ui.card(g, 924.0F, 58.0F, Ui.CARD);
      Ui.center(g, os.fonts.regular(21.0F), changed ? Ui.RED : Ui.TERTIARY, "Reset", PhoneOS.W * 0.5F, 960.0F);
      if (changed) {
         this.hits.add(Ui.INSET, 924.0F, PhoneOS.W - Ui.INSET * 2.0F, 58.0F, () -> this.set(SelfieAngle.USUAL, true));
      }
   }

   private void picture(Graphics2D g0, PhoneOS os) {
      Graphics2D g = (Graphics2D)g0.create();
      g.clip(Ui.round(PICTURE.x, PICTURE.y, PICTURE.width, PICTURE.height, 22.0F));
      g.setColor(Ui.BLANK);
      g.fill(PICTURE);
      BufferedImage img = Device.get().callPicture();
      if (img != null) {
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         g.drawImage(img, Math.round(PICTURE.x), Math.round(PICTURE.y), Math.round(PICTURE.width), Math.round(PICTURE.height), null);
      } else {
         Ui.center(g, os.fonts.regular(17.0F), Ui.SECONDARY, "Starting the camera\u2026", PICTURE.x + PICTURE.width * 0.5F, PICTURE.y + PICTURE.height * 0.5F);
      }

      g.dispose();
   }

   /** Seen from the side: the head, and the lens at the end of the arm. */
   private void preset(Graphics2D g, PhoneOS os, Preset p, SelfieAngle now) {
      float y = 132.0F + p.ordinal() * (PRESET_H + 10.0F);
      Shape card = Ui.round(RIGHT_X, y, RIGHT_W, PRESET_H, 16.0F);
      g.setColor(Ui.CARD);
      g.fill(card);
      float hx = RIGHT_X + 24.0F;
      float hy = y + 47.0F;
      double u = Math.toRadians(p.angle.up());
      float far = 26.0F * p.angle.distance() / 1.65F;
      float lx = hx + (float)Math.cos(u) * far;
      float ly = hy - (float)Math.sin(u) * far;
      g.setColor(Ui.TERTIARY);
      g.setStroke(new BasicStroke(3.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new Line2D.Float(hx, hy + 12.0F, lx, ly));
      g.setColor(Ui.SECONDARY);
      g.fill(Ui.round(hx - 9.0F, hy - 12.0F, 18.0F, 18.0F, 4.0F));
      g.setColor(Ui.BLUE);
      g.fill(new Ellipse2D.Float(lx - 5.0F, ly - 5.0F, 10.0F, 10.0F));
      Ui.text(g, os.fonts.regular(18.0F), Ui.LABEL, p.label, RIGHT_X + 74.0F, y + 48.0F);
      if (p.angle.equals(now)) {
         g.setColor(Ui.BLUE);
         g.setStroke(new BasicStroke(3.0F));
         g.draw(Ui.round(RIGHT_X + 1.0F, y + 1.0F, RIGHT_W - 2.0F, PRESET_H - 2.0F, 15.0F));
      }

      this.hits.add(RIGHT_X, y, RIGHT_W, PRESET_H, () -> this.set(p.angle, true));
   }

   // ------------------------------------------------------------ sliders

   /** Least, usual and most of each slider; zoom goes from wide to narrow. */
   private static final float[][] ENDS = {
      {SelfieAngle.LOWEST, SelfieAngle.USUAL.up(), SelfieAngle.HIGHEST},
      {-SelfieAngle.MOST_SIDE, SelfieAngle.USUAL.side(), SelfieAngle.MOST_SIDE},
      {SelfieAngle.NEAREST, SelfieAngle.USUAL.distance(), SelfieAngle.FARTHEST},
      {SelfieAngle.WIDEST, SelfieAngle.USUAL.view(), SelfieAngle.NARROWEST}
   };

   /** A slider's place, -1 to 1; the usual is in the middle. */
   private static float place(int slider, SelfieAngle a) {
      float v = a.numbers()[slider];
      float[] e = ENDS[slider];
      boolean more = e[2] > e[0] ? v >= e[1] : v <= e[1];
      return more ? (v - e[1]) / (e[2] - e[1]) : -(v - e[1]) / (e[0] - e[1]);
   }

   private static SelfieAngle placed(int slider, SelfieAngle a, float at) {
      float[] e = ENDS[slider];
      float[] n = a.numbers();
      n[slider] = at >= 0.0F ? e[1] + at * (e[2] - e[1]) : e[1] - at * (e[0] - e[1]);
      return SelfieAngle.of(n);
   }

   private static String value(int slider, SelfieAngle a) {
      switch (slider) {
         case 0:
            int up = Math.round(a.up());
            return up == 0 ? "level" : Math.abs(up) + "\u00b0 " + (up > 0 ? "up" : "down");
         case 1:
            int side = Math.round(a.side());
            return side == 0 ? "middle" : Math.abs(side) + "\u00b0 " + (side > 0 ? "right" : "left");
         case 2:
            return Math.round(a.distance() / SelfieAngle.USUAL.distance() * 100.0F) + "%";
         default:
            return Math.round(Math.tan(Math.toRadians(SelfieAngle.USUAL.view() * 0.5)) / Math.tan(Math.toRadians(a.view() * 0.5)) * 100.0) + "%";
      }
   }

   private void slider(Graphics2D g, PhoneOS os, int i, SelfieAngle now) {
      float y = SLIDER_Y + i * SLIDER_H;
      float at = place(i, now);
      boolean most = Math.abs(at) > 0.999F;
      Ui.text(g, os.fonts.regular(20.0F), Ui.LABEL, SLIDERS[i], TRACK_X - 6.0F, y + 26.0F);
      Ui.right(g, os.fonts.regular(19.0F), most ? AT_LIMIT : Ui.SECONDARY, value(i, now) + (most ? (at < 0.0F && i > 1 ? " (least)" : " (most)") : ""), PhoneOS.W - TRACK_X + 6.0F, y + 26.0F);
      float mid = TRACK_X + TRACK_W * 0.5F;
      float knob = mid + at * TRACK_W * 0.5F;
      g.setColor(Ui.TRACK);
      g.fill(Ui.round(TRACK_X, y + 44.0F, TRACK_W, 6.0F, 6.0F));
      g.setColor(new Color(0xB8B8C0));
      g.fill(new Rectangle2D.Float(mid - 1.0F, y + 39.0F, 2.0F, 16.0F));
      g.setColor(most ? LIMIT : Ui.BLUE);
      g.fill(Ui.round(Math.min(mid, knob), y + 44.0F, Math.abs(knob - mid), 6.0F, 6.0F));
      g.setColor(new Color(0, 0, 0, 40));
      g.fill(new Ellipse2D.Float(knob - 14.0F, y + 34.0F, 28.0F, 28.0F));
      g.setColor(Color.WHITE);
      g.fill(new Ellipse2D.Float(knob - 13.0F, y + 33.0F, 26.0F, 26.0F));
   }

   // ------------------------------------------------------------ dragging

   private void set(SelfieAngle angle, boolean keep) {
      cfg().setSelfieAngle(angle, keep);
      this.changes++;
   }

   /** True if something was taken hold of. */
   boolean press(float x, float y) {
      this.held = -1;
      this.start = cfg().selfieAngle();
      this.fromX = x;
      this.fromY = y;
      if (y >= SLIDER_Y && y < SLIDER_Y + SLIDER_H * SLIDERS.length) {
         this.held = (int)((y - SLIDER_Y) / SLIDER_H);
      } else if (PICTURE.contains(x, y)) {
         this.held = 4;
      }

      if (this.held < 0) {
         return false;
      }

      Device.get().steadyMouse(true);
      this.drag(x, y);
      return true;
   }

   void drag(float x, float y) {
      if (this.held < 0) {
         return;
      }

      if (this.held < 4) {
         float at = Math.max(-1.0F, Math.min(1.0F, (x - TRACK_X - TRACK_W * 0.5F) / (TRACK_W * 0.5F)));
         this.set(placed(this.held, this.start, Math.abs(at) < 0.05F ? 0.0F : at), false);
      } else if (x != this.fromX || y != this.fromY) {
         // The player in the picture turns the way the finger goes.
         float side = this.start.side() + (x - this.fromX) * 0.25F;
         this.set(new SelfieAngle(this.start.up() + (y - this.fromY) * 0.2F, Math.abs(side) < 1.5F ? 0.0F : side, this.start.distance(), this.start.view()), false);
      }
   }

   void release() {
      if (this.held >= 0) {
         this.held = -1;
         this.set(cfg().selfieAngle(), true);
         Device.get().steadyMouse(false);
      }
   }

   /** Changes with every new picture. */
   int stateHash() {
      return this.changes * 31 + System.identityHashCode(Device.get().callPicture());
   }
}
