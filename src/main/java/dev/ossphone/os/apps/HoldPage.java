package dev.ossphone.os.apps;

import dev.ossphone.os.Lang;
import dev.ossphone.OssConfig;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import dev.ossphone.os.Wallpapers;
import dev.ossphone.render.Hold;
import dev.ossphone.render.Hold.Spot;
import dev.ossphone.render.Hold.Way;
import dev.ossphone.render.PhoneModel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Settings, Phone Position: where the phone is in view and how it is tilted, upright and sideways apart. The little
 * scene is worked out with the same numbers as the real thing ({@link Hold}), hand and arm included, and the real phone
 * moves along. All the ways it can be set keep the phone in the picture and in the hand.
 */
final class HoldPage {
   private static final float HIGH = (float)Math.tan(Math.toRadians(35.0));
   private static final float DEPTH = 0.68F;
   private static final Color LIMIT = new Color(255, 149, 0);
   private static final Color TRACK = Ui.TRACK;
   private static final Color SKIN = new Color(0xB98A6A);

   /** Sideways of the hand (x, tilt, turn) counts towards the hand that holds it. */
   private enum Preset {
      USUAL("Default", Way.USUAL, Way.USUAL),
      STRAIGHT("Straight", new Way(0.0F, 0.0F, 0.0F, 21.0F, 0.0F, 1.0F), new Way(0.0F, 0.0F, 0.0F, 18.0F, 0.0F, 1.0F)),
      CORNER("Corner", new Way(0.3F, -0.3F, 0.0F, 21.0F, 0.0F, 0.8F), new Way(0.3F, -0.3F, 0.0F, 18.0F, 0.0F, 0.8F)),
      CLOSE("Close", new Way(-0.05F, 0.0F, 0.0F, 10.0F, 0.0F, 1.2F), new Way(-0.05F, 0.04F, 0.0F, 10.0F, 0.0F, 1.2F));

      final String label;
      final Way upright;
      final Way sideways;

      Preset(String label, Way upright, Way sideways) {
         this.label = label;
         this.upright = upright;
         this.sideways = sideways;
      }

      Way way(boolean side) {
         return side ? this.sideways : this.upright;
      }
   }

   private static final String[] SLIDERS = {"Tilt", "Turn", "Lean back", "Size", "Zoomed in"};
   private static final float SLIDER_Y = 606.0F;
   private static final float HIDE_Y = 882.0F;
   private static final float RESET_Y = 954.0F;
   private static final float SLIDER_H = 52.0F;
   /** The sliders that count when the phone is flat on the screen. */
   private static final int SIZE = 3;
   private static final float TRACK_X = 48.0F;
   private static final float TRACK_W = PhoneOS.W - TRACK_X * 2.0F;

   private final Hits hits;
   private final Hold hold = new Hold();
   private final Hold small = new Hold();
   private boolean side;
   /** What is being dragged: -1 nothing, 0 to 4 a slider, PHONE the phone in the scene. */
   private int held = -1;
   private static final int ZOOM = 4;
   private static final int PHONE = 9;
   private float fromX;
   private float fromY;
   private Way start;
   private Spot spotStart = Spot.usual(false);
   private boolean atLimit;
   private int changes;
   private BufferedImage wall;
   private int wallOf = -1;

   HoldPage(Hits hits) {
      this.hits = hits;
   }

   private static OssConfig cfg() {
      return OssConfig.get();
   }

   private static int hand() {
      try {
         return cfg().leftHand() ? -1 : 1;
      } catch (RuntimeException | LinkageError e) {
         return -1;
      }
   }

   /** For the row on the main page. */
   static String summary() {
      if (cfg().stuck()) {
         return "On Screen";
      }

      return cfg().way(false).equals(Way.USUAL) && cfg().way(true).equals(Way.USUAL) && cfg().cover(false) == Hold.USUAL_COVER && cfg().cover(true) == Hold.USUAL_COVER_SIDEWAYS ? "Default" : "Custom";
   }

   private static float aspect() {
      return Math.max(1.0F, Math.min(3.6F, Device.get().viewAspect()));
   }

   /** The scene has the shape of the game window. */
   private static Rectangle2D.Float scene() {
      float w = Math.min(472.0F, 266.0F * aspect());
      float h = Math.min(266.0F, 472.0F / aspect());
      return new Rectangle2D.Float((PhoneOS.W - w) * 0.5F, 194.0F + (266.0F - h) * 0.5F, w, h);
   }

   private void solve(Hold hold, Way way) {
      hold.cover(cfg().cover(false), cfg().cover(true));
      hold.solve(way, way, this.side ? 1.0F : 0.0F, this.held == ZOOM ? 1.0F : 0.0F, hand(), HIGH * aspect(), HIGH);
      if (cfg().stuck()) {
         this.flat(hold, cfg().spot(this.side), this.held == ZOOM ? 1.0F : 0.0F, HIGH * aspect());
      }
   }

   private void flat(Hold hold, Spot s, float zoom, float wide) {
      hold.flat(1.0F, s, s, this.side ? 1.0F : 0.0F, zoom, hand(), wide, HIGH);
   }

   private static int sliders() {
      return cfg().stuck() ? 2 : SLIDERS.length;
   }

   /** Which one is the i-th that shows. */
   private static int which(int i) {
      return cfg().stuck() ? SIZE + i : i;
   }

   void render(Graphics2D g, PhoneOS os) {
      Way way = cfg().way(this.side);
      boolean stuck = cfg().stuck();
      this.solve(this.hold, way);
      this.tabs(g, os);
      this.scene(g);
      String says = this.held == ZOOM ? "How much of your view it fills when you zoom in" : this.atLimit ? "That's as far as it goes" : (this.side ? "Drag the phone. Yours follows when it is sideways." : "Drag the phone. The real one moves along.");
      Ui.center(g, os.fonts.regular(16.0F), this.atLimit ? new Color(214, 108, 0) : Ui.SECONDARY, says, PhoneOS.W * 0.5F, 484.0F);
      this.presets(g, os, way);
      Ui.card(g, SLIDER_Y - 8.0F, SLIDER_H * sliders() + 14.0F, Ui.CARD);
      for (int i = 0; i < sliders(); i++) {
         this.slider(g, os, i, way);
      }

      if (stuck) {
         Ui.center(g, os.fonts.regular(17.0F), Ui.SECONDARY, "It lies flat on your screen, without a hand.", PhoneOS.W * 0.5F, SLIDER_Y + SLIDER_H * 2.0F + 40.0F);
      } else {
         Ui.card(g, HIDE_Y, 58.0F, Ui.CARD);
         Ui.text(g, os.fonts.regular(20.0F), Ui.LABEL, "Hide the item in this hand", TRACK_X - 6.0F, HIDE_Y + 36.0F);
         Ui.toggle(g, PhoneOS.W - TRACK_X - 50.0F, HIDE_Y + 13.0F, cfg().hideHeld());
         this.hits.add(Ui.INSET, HIDE_Y, PhoneOS.W - Ui.INSET * 2.0F, 58.0F, () -> {
            cfg().setHideHeld(!cfg().hideHeld());
            this.changes++;
         });
      }

      boolean changed = (stuck ? !cfg().spot(this.side).equals(Spot.usual(this.side)) : !way.equals(Way.USUAL)) || cfg().cover(this.side) != (this.side ? Hold.USUAL_COVER_SIDEWAYS : Hold.USUAL_COVER);
      Ui.card(g, RESET_Y, 58.0F, Ui.CARD);
      Ui.center(g, os.fonts.regular(21.0F), changed ? Ui.RED : Ui.TERTIARY, this.side ? "Reset Sideways" : "Reset Upright", PhoneOS.W * 0.5F, RESET_Y + 36.0F);
      if (changed) {
         this.hits.add(Ui.INSET, RESET_Y, PhoneOS.W - Ui.INSET * 2.0F, 58.0F, () -> {
            cfg().setCover(this.side, null, false);
            if (stuck) {
               this.spot(Spot.usual(this.side), true);
               return;
            }

            this.set(Way.USUAL, true);
         });
      }
   }

   private void tabs(Graphics2D g, PhoneOS os) {
      g.setColor(TRACK);
      g.fill(Ui.round(20.0F, 132.0F, 472.0F, 46.0F, 14.0F));
      g.setColor(Ui.CHOSEN);
      g.fill(Ui.round(this.side ? 257.0F : 23.0F, 135.0F, 232.0F, 40.0F, 12.0F));
      Ui.center(g, os.fonts.semibold(19.0F), Ui.LABEL, "Upright", 139.0F, 162.0F);
      Ui.center(g, os.fonts.semibold(19.0F), Ui.LABEL, "Sideways", 373.0F, 162.0F);
      this.hits.add(20.0F, 128.0F, 236.0F, 54.0F, () -> this.show(false));
      this.hits.add(256.0F, 128.0F, 236.0F, 54.0F, () -> this.show(true));
   }

   private void show(boolean side) {
      this.side = side;
      this.atLimit = false;
      this.changes++;
   }

   // ------------------------------------------------------------ the scene

   private void scene(Graphics2D g0) {
      Rectangle2D.Float at = scene();
      Graphics2D g = (Graphics2D)g0.create();
      g.clip(Ui.round(at.x, at.y, at.width, at.height, 18.0F));
      float horizon = at.y + at.height * 0.58F;
      g.setPaint(new GradientPaint(0.0F, at.y, new Color(0x79A8FF), 0.0F, horizon, new Color(0xBFD6FF)));
      g.fill(at);
      g.setColor(new Color(255, 255, 255, 190));
      g.fill(new Rectangle2D.Float(at.x + at.width * 0.3F, at.y + 26.0F, 70.0F, 14.0F));
      g.setColor(new Color(0x6FA14A));
      g.fill(new Rectangle2D.Float(at.x, horizon, at.width, at.height));
      g.setColor(new Color(0x5E8C3E));
      for (int i = 0; i < 9; i++) {
         g.fill(new Rectangle2D.Float(at.x + i * 57 % at.width, horizon + 12.0F + i * 23 % 80, 26.0F, 8.0F));
      }

      float mid = at.x + at.width * 0.5F;
      g.setColor(new Color(0, 0, 0, 90));
      g.fill(new Rectangle2D.Float(mid - 62.0F, at.y + at.height - 17.0F, 124.0F, 15.0F));
      g.setColor(new Color(255, 255, 255, 220));
      g.fill(new Rectangle2D.Float(mid - 6.0F, at.y + at.height * 0.5F - 1.0F, 12.0F, 2.0F));
      g.fill(new Rectangle2D.Float(mid - 1.0F, at.y + at.height * 0.5F - 6.0F, 2.0F, 12.0F));
      this.phone(g, this.hold, at, true);
      if (cfg().stuck()) {
         // It may go anywhere in the picture.
         g.dispose();
         return;
      }

      g.setStroke(new BasicStroke(this.atLimit ? 5.0F : 2.5F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1.0F, this.atLimit ? null : new float[]{8.0F, 7.0F}, 0.0F));
      g.setColor(this.atLimit ? LIMIT : new Color(255, 255, 255, 190));
      // Where it may go.
      float half = at.width * 0.5F;
      float left = half * (hand() > 0 ? 1.0F + (this.side ? Hold.INNER_SIDEWAYS : Hold.INNER) : 1.0F - Hold.OUTER);
      float wide = half * (Hold.OUTER - (this.side ? Hold.INNER_SIDEWAYS : Hold.INNER));
      float top = at.height * 0.5F * (1.0F - Hold.TOP);
      g.draw(Ui.round(at.x + left - 2.0F, at.y + top + 2.0F, wide + 4.0F, at.height * 0.5F * (Hold.TOP - Hold.LOW), 14.0F));
      g.dispose();
   }

   /** Hand and phone as the eye sees them. */
   private void phone(Graphics2D g, Hold hold, Rectangle2D.Float at, boolean picture) {
      this.arm(g, hold, at);
      this.body(g, hold, at, picture);
   }

   private void arm(Graphics2D g, Hold hold, Rectangle2D.Float at) {
      Matrix4f arm = new Matrix4f(hold.hand).translate(-hand() * 5.0F / 16.0F, 2.0F / 16.0F, 0.0F).rotateZ(hand() * 0.1F).scale(1.0F / 16.0F);
      float x0 = hand() > 0 ? -3.0F : -1.0F;
      float x1 = x0 + 4.0F;
      face(g, arm, at, SKIN.darker(), x0, -2, -2, x0, -2, 2, x0, 10, 2, x0, 10, -2);
      face(g, arm, at, SKIN.darker(), x1, -2, -2, x1, -2, 2, x1, 10, 2, x1, 10, -2);
      face(g, arm, at, SKIN.darker(), x0, 10, -2, x1, 10, -2, x1, 10, 2, x0, 10, 2);
      face(g, arm, at, SKIN, x0, -2, 2, x1, -2, 2, x1, 10, 2, x0, 10, 2);
   }

   private void body(Graphics2D g, Hold hold, Rectangle2D.Float at, boolean picture) {
      float back = -PhoneModel.THICK * 0.5F;
      Path2D.Float body = outline(hold.phone, at, 0.0F, 13.0F, back);
      g.setColor(new Color(cfgFrame()));
      g.fill(body);
      g.setColor(new Color(0x17171A));
      g.fill(outline(hold.phone, at, 0.0F, 13.0F, -back));
      Path2D.Float glass = outline(hold.phone, at, PhoneModel.BEZEL, 10.5F, -back);
      if (!picture) {
         g.setColor(new Color(0x7FA9FF));
         g.fill(glass);
         return;
      }

      float w = PhoneModel.WIDTH * 0.5F - PhoneModel.BEZEL;
      float h = PhoneModel.HEIGHT * 0.5F - PhoneModel.BEZEL;
      BufferedImage wall = this.wall();
      Shape clip = g.getClip();
      g.clip(glass);
      // In strips, each a little narrower or wider than the last: the far end of the phone is smaller.
      int strips = 16;
      int rows = wall.getHeight() / strips;
      g.setColor(new Color(wall.getRGB(wall.getWidth() / 2, wall.getHeight() / 2)));
      g.fill(glass);
      for (int i = 0; i < strips; i++) {
         float from = h - 2.0F * h * i / strips;
         // Each reaches half into the next, which is drawn over it: no seams.
         int tall = Math.min(rows * 3 / 2, wall.getHeight() - i * rows);
         float to = from - 2.0F * h * tall / wall.getHeight();
         float[] a = seen(hold.phone, at, -w, from, -back);
         float[] b = seen(hold.phone, at, w, from, -back);
         float[] c = seen(hold.phone, at, -w, to, -back);
         BufferedImage part = wall.getSubimage(0, i * rows, wall.getWidth(), tall);
         g.drawImage(part, new AffineTransform((b[0] - a[0]) / part.getWidth(), (b[1] - a[1]) / part.getWidth(), (c[0] - a[0]) / tall, (c[1] - a[1]) / tall, a[0], a[1]), null);
      }

      // A few apps, so that one sees which way up it is.
      for (int i = 0; i < 12; i++) {
         float x = -w + 6.0F + i % 4 * 14.6F;
         float y = h - 28.0F - i / 4 * 17.0F;
         g.setColor(i % 5 == 0 ? Ui.GREEN : (i % 3 == 0 ? Ui.ORANGE : Color.WHITE));
         g.fill(shape(hold.phone, at, -back, x, y, x + 10.0F, y, x + 10.0F, y - 10.0F, x, y - 10.0F));
      }

      g.setColor(Color.BLACK);
      g.fill(shape(hold.phone, at, -back, -10.0F, h - 3.0F, 10.0F, h - 3.0F, 10.0F, h - 9.0F, -10.0F, h - 9.0F));
      g.setClip(clip);
   }

   private static int cfgFrame() {
      return cfg().frameColor();
   }

   private BufferedImage wall() {
      int which = cfg().wallpaper();
      if (this.wall == null || this.wallOf != which) {
         this.wall = Wallpapers.make(which, 120, 256);
         this.wallOf = which;
      }

      return this.wall;
   }

   private static float[] onto(Vector3f p, Rectangle2D.Float at) {
      return new float[]{at.x + at.width * 0.5F * (1.0F + p.x / (-p.z * HIGH * at.width / at.height)), at.y + at.height * 0.5F * (1.0F - p.y / (-p.z * HIGH))};
   }

   private static float[] seen(Matrix4f m, Rectangle2D.Float at, float x, float y, float z) {
      return onto(m.transformPosition(new Vector3f(x, y, z)), at);
   }

   private static Path2D.Float shape(Matrix4f m, Rectangle2D.Float at, float z, float... xy) {
      Path2D.Float p = new Path2D.Float();
      for (int i = 0; i < xy.length; i += 2) {
         float[] s = seen(m, at, xy[i], xy[i + 1], z);
         if (i == 0) {
            p.moveTo(s[0], s[1]);
         } else {
            p.lineTo(s[0], s[1]);
         }
      }

      p.closePath();
      return p;
   }

   /** The phone's rounded outline, some millimetres inside. */
   private static Path2D.Float outline(Matrix4f m, Rectangle2D.Float at, float inset, float round, float z) {
      float w = PhoneModel.WIDTH * 0.5F - inset;
      float h = PhoneModel.HEIGHT * 0.5F - inset;
      float[] xy = new float[56];
      for (int i = 0; i < 28; i++) {
         int corner = i / 7;
         double angle = Math.toRadians(corner * 90.0 + i % 7 * 15.0);
         xy[i * 2] = (corner == 0 || corner == 3 ? w - round : round - w) + round * (float)Math.cos(angle);
         xy[i * 2 + 1] = (corner < 2 ? h - round : round - h) + round * (float)Math.sin(angle);
      }

      return shape(m, at, z, xy);
   }

   /** One side of the arm, cut off just before the eye. */
   private static void face(Graphics2D g, Matrix4f m, Rectangle2D.Float at, Color color, float... p) {
      List<Vector3f> out = new ArrayList<>();
      float near = -0.05F;
      for (int i = 0; i < 4; i++) {
         int j = (i + 1) % 4;
         Vector3f a = m.transformPosition(new Vector3f(p[i * 3], p[i * 3 + 1], p[i * 3 + 2]));
         Vector3f b = m.transformPosition(new Vector3f(p[j * 3], p[j * 3 + 1], p[j * 3 + 2]));
         if (a.z <= near) {
            out.add(a);
         }

         if (a.z <= near != b.z <= near) {
            out.add(new Vector3f(a).lerp(b, (near - a.z) / (b.z - a.z)));
         }
      }

      if (out.size() < 3) {
         return;
      }

      Path2D.Float path = new Path2D.Float();
      for (int i = 0; i < out.size(); i++) {
         float[] s = onto(out.get(i), at);
         if (i == 0) {
            path.moveTo(s[0], s[1]);
         } else {
            path.lineTo(s[0], s[1]);
         }
      }

      path.closePath();
      g.setColor(color);
      g.fill(path);
   }

   // ------------------------------------------------------------ presets and sliders

   private void presets(Graphics2D g, PhoneOS os, Way way) {
      Preset[] all = Preset.values();
      // The last one is no way of holding it, but flat on the screen.
      for (int i = 0; i <= all.length; i++) {
         Preset p = i < all.length ? all[i] : null;
         float x = 20.0F + i * 95.5F;
         g.setColor(Ui.CARD);
         g.fill(Ui.round(x, 500.0F, 90.0F, 86.0F, 16.0F));
         Rectangle2D.Float at = new Rectangle2D.Float(x + 7.0F, 509.0F, 76.0F, 45.0F);
         Graphics2D in = (Graphics2D)g.create();
         in.clip(Ui.round(at.x, at.y, at.width, at.height, 8.0F));
         in.setColor(new Color(0xCFE0FF));
         in.fill(at);
         in.setColor(new Color(0xA9C68F));
         in.fill(new Rectangle2D.Float(at.x, at.y + 27.0F, at.width, 20.0F));
         Way w = p == null ? Way.USUAL : p.way(this.side);
         this.small.solve(w, w, this.side ? 1.0F : 0.0F, 0.0F, hand(), HIGH * at.width / at.height, HIGH);
         if (p == null) {
            this.flat(this.small, Spot.usual(this.side), 0.0F, HIGH * at.width / at.height);
            this.body(in, this.small, at, false);
         } else {
            this.phone(in, this.small, at, false);
         }

         in.dispose();
         if (p == null ? cfg().stuck() : !cfg().stuck() && w.equals(way)) {
            g.setColor(Ui.BLUE);
            g.setStroke(new BasicStroke(3.0F));
            g.draw(Ui.round(x + 1.0F, 501.0F, 88.0F, 84.0F, 15.0F));
         }

         java.awt.Font f = os.fonts.regular(14.0F);
         Ui.center(g, f, Ui.LABEL, Ui.fit(g, f, Lang.t(p == null ? "On Screen" : p == Preset.CLOSE ? Lang.of(p.label, "Close (near)") : p.label), 84.0F), x + 45.0F, 575.0F);
         this.hits.add(x, 500.0F, 90.0F, 86.0F, () -> {
            cfg().setStuck(p == null);
            if (p != null) {
               this.set(w, true);
            }

            this.atLimit = false;
            this.changes++;
         });
      }
   }

   /** A slider's place, -1 to 1; tilt and turn as the eye sees them, whichever hand it is in. */
   private float place(int slider, Way w) {
      return switch (slider) {
         case ZOOM -> (cfg().cover(this.side) - Hold.LEAST_COVER) / (1.0F - Hold.LEAST_COVER) * 2.0F - 1.0F;
         case 0 -> hand() * w.tilt() / Hold.MOST_TILT;
         case 1 -> hand() * w.turn() / Hold.MOST_TURN;
         case 2 -> w.lean() / Hold.MOST_LEAN;
         case SIZE -> cfg().stuck() ? (cfg().spot(this.side).size() - Spot.LEAST) / (1.0F - Spot.LEAST) * 2.0F - 1.0F : (w.size() - 1.0F) / (Hold.MOST_SIZE - 1.0F);
         default -> (w.size() - 1.0F) / (Hold.MOST_SIZE - 1.0F);
      };
   }

   private static Way placed(int slider, Way w, float at) {
      return switch (slider) {
         case 0 -> new Way(w.x(), w.y(), hand() * at * Hold.MOST_TILT, w.turn(), w.lean(), w.size());
         case 1 -> new Way(w.x(), w.y(), w.tilt(), hand() * at * Hold.MOST_TURN, w.lean(), w.size());
         case 2 -> new Way(w.x(), w.y(), w.tilt(), w.turn(), at * Hold.MOST_LEAN, w.size());
         default -> new Way(w.x(), w.y(), w.tilt(), w.turn(), w.lean(), 1.0F + at * (Hold.MOST_SIZE - 1.0F));
      };
   }

   private static String value(int slider, float at) {
      if (slider == ZOOM) {
         return Math.round((Hold.LEAST_COVER + (at + 1.0F) * 0.5F * (1.0F - Hold.LEAST_COVER)) * 100.0F) + "%";
      }

      if (slider == SIZE && cfg().stuck()) {
         return Math.round((Spot.LEAST + (at + 1.0F) * 0.5F * (1.0F - Spot.LEAST)) * 100.0F) + "%";
      }

      if (slider == SIZE) {
         return Math.round(100.0F + at * (Hold.MOST_SIZE - 1.0F) * 100.0F) + "%";
      }

      int degrees = Math.round(at * (slider == 1 ? Hold.MOST_TURN : slider == 0 ? Hold.MOST_TILT : Hold.MOST_LEAN));
      if (degrees == 0) {
         return "0°";
      }

      return slider == 2 ? degrees + "°" : Math.abs(degrees) + "° " + (degrees > 0 ? "right" : "left");
   }

   private void slider(Graphics2D g, PhoneOS os, int row, Way way) {
      int i = which(row);
      float y = SLIDER_Y + row * SLIDER_H;
      float at = place(i, way);
      boolean most = Math.abs(at) > 0.999F;
      Ui.text(g, os.fonts.regular(20.0F), Ui.LABEL, SLIDERS[i], TRACK_X - 6.0F, y + 17.0F);
      Ui.right(g, os.fonts.regular(19.0F), most ? new Color(214, 108, 0) : Ui.SECONDARY, value(i, at) + (most ? (i >= 3 && at < 0.0F ? " (least)" : " (most)") : ""), PhoneOS.W - TRACK_X + 6.0F, y + 17.0F);
      float mid = TRACK_X + TRACK_W * 0.5F;
      float knob = mid + at * TRACK_W * 0.5F;
      g.setColor(TRACK);
      g.fill(Ui.round(TRACK_X, y + 32.0F, TRACK_W, 6.0F, 6.0F));
      g.setColor(new Color(0xB8B8C0));
      g.fill(new Rectangle2D.Float(mid - 1.0F, y + 27.0F, 2.0F, 16.0F));
      g.setColor(most ? LIMIT : Ui.BLUE);
      g.fill(Ui.round(Math.min(mid, knob), y + 32.0F, Math.abs(knob - mid), 6.0F, 6.0F));
      g.setColor(new Color(0, 0, 0, 40));
      g.fill(new Ellipse2D.Float(knob - 14.0F, y + 22.0F, 28.0F, 28.0F));
      g.setColor(Color.WHITE);
      g.fill(new Ellipse2D.Float(knob - 13.0F, y + 21.0F, 26.0F, 26.0F));
   }

   // ------------------------------------------------------------ dragging

   private void set(Way way, boolean keep) {
      cfg().setWay(this.side, way, keep);
      if (keep) {
         this.atLimit = false;
      }

      this.changes++;
   }

   private void spot(Spot s, boolean keep) {
      cfg().setSpot(this.side, s, keep);
      this.changes++;
   }

   /** True if something was taken hold of. */
   boolean press(float x, float y) {
      this.held = -1;
      this.start = cfg().way(this.side);
      this.fromX = x;
      this.fromY = y;
      this.spotStart = cfg().spot(this.side);
      if (y >= SLIDER_Y && y < SLIDER_Y + SLIDER_H * sliders()) {
         this.held = which((int)((y - SLIDER_Y) / SLIDER_H));
      } else if (scene().contains(x, y)) {
         this.held = PHONE;
         // From where it really is: an edge may have stopped it on the way to where it was sent.
         this.solve(this.hold, this.start);
         this.start = new Way(this.hold.x, this.hold.y, this.start.tilt(), this.start.turn(), this.start.lean(), this.start.size());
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

      if (this.held == ZOOM) {
         float at = Math.max(0.0F, Math.min(1.0F, (x - TRACK_X) / TRACK_W));
         cfg().setCover(this.side, Hold.LEAST_COVER + at * (1.0F - Hold.LEAST_COVER), false);
         this.changes++;
         return;
      }

      if (this.held == SIZE && cfg().stuck()) {
         float at = Math.max(0.0F, Math.min(1.0F, (x - TRACK_X) / TRACK_W));
         this.spot(new Spot(this.spotStart.x(), this.spotStart.y(), Spot.LEAST + at * (1.0F - Spot.LEAST)), false);
         return;
      }

      if (this.held < PHONE) {
         float at = Math.max(-1.0F, Math.min(1.0F, (x - TRACK_X - TRACK_W * 0.5F) / (TRACK_W * 0.5F)));
         this.set(placed(this.held, this.start, Math.abs(at) < 0.05F ? 0.0F : at), false);
         return;
      }

      if (x == this.fromX && y == this.fromY) {
         return;
      }

      Rectangle2D.Float at = scene();
      if (cfg().stuck()) {
         Spot s = this.spotStart;
         float[] h = Hold.half(s, this.side ? 1.0F : 0.0F, HIGH * aspect(), HIGH);
         float sx = s.x() + hand() * (x - this.fromX) / (at.width * 0.5F) / Math.max(0.05F, 1.0F - h[0]);
         float sy = s.y() - (y - this.fromY) / (at.height * 0.5F) / Math.max(0.05F, 1.0F - h[1]);
         this.spot(new Spot(Math.max(-1.0F, Math.min(1.0F, sx)), Math.max(-1.0F, Math.min(1.0F, sy)), s.size()), false);
         return;
      }

      float wx = this.start.x() + hand() * (x - this.fromX) / (at.width * 0.5F) * HIGH * aspect() * DEPTH;
      float wy = this.start.y() - (y - this.fromY) / (at.height * 0.5F) * HIGH * DEPTH;
      if (Math.hypot(wx, wy) < 0.02) {
         wx = 0.0F;
         wy = 0.0F;
      }

      Way want = new Way(wx, wy, this.start.tilt(), this.start.turn(), this.start.lean(), this.start.size());
      this.solve(this.hold, want);
      this.atLimit = Math.hypot(this.hold.x - want.x(), this.hold.y - want.y()) > 0.004;
      this.set(new Way(this.hold.x, this.hold.y, want.tilt(), want.turn(), want.lean(), want.size()), false);
   }

   void release() {
      if (this.held >= 0) {
         this.held = -1;
         if (cfg().stuck()) {
            this.spot(cfg().spot(this.side), true);
            cfg().setCover(this.side, cfg().cover(this.side), true);
            Device.get().steadyMouse(false);
            return;
         }

         this.set(cfg().way(this.side), true);
      }

      Device.get().steadyMouse(false);
   }

   int stateHash() {
      return this.changes * 31 + (this.side ? 7 : 0) + hand() + Math.round(aspect() * 100.0F) * 131;
   }
}
