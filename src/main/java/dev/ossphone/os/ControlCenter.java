package dev.ossphone.os;

import dev.ossphone.OssConfig;
import dev.ossphone.air.Air;
import dev.ossphone.comms.Comms;
import dev.ossphone.game.Quiet;
import dev.ossphone.music.MusicPlayer;
import dev.ossphone.music.Spotify;
import dev.ossphone.os.apps.ClockApp;
import dev.ossphone.youtube.MeTube;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * The switches behind the top right corner: pulled down with a finger it comes along, and it goes away with a push up or
 * a tap beside them. All coordinates are those of the screen as it is held, upright or sideways.
 */
final class ControlCenter {
   private static final float MOVED = 12.0F;
   /** A pull this long brings it all the way. */
   private static final float PULL = 330.0F;
   private static final float FLICK = 500.0F;
   private static final long SAYS = 1_700_000_000L;
   private static final Color GLASS = new Color(255, 255, 255, 38);
   private static final Color LIT = new Color(255, 255, 255, 235);
   private static final Color OFF = new Color(255, 255, 255, 46);
   private static final Color FAINT = new Color(255, 255, 255, 150);

   private enum Finger { NONE, CORNER, PULLS, TAPS, SLIDES, PUSHES }

   private record Box(String what, float x, float y, float w, float h) {
      boolean has(float px, float py) {
         return px >= this.x && px <= this.x + this.w && py >= this.y && py <= this.y + this.h;
      }
   }

   private final PhoneOS os;
   private final Spring spring = new Spring(0.42F, 0.84F, 0.001F);
   private Finger finger = Finger.NONE;
   private boolean wide;
   private float fromX;
   private float fromY;
   private float fromPart;
   private float lastY;
   private long lastAt;
   private float speed;
   /** The one under the finger. */
   private Box on;
   private float slideFrom;
   private List<Box> boxes = List.of();
   /** What lies behind, blurred, as large as it is drawn. */
   private BufferedImage behind;
   private boolean stale = true;
   private String says = "";
   private long saysAt;
   private float mouseX = -1000.0F;
   private float mouseY = -1000.0F;

   ControlCenter(PhoneOS os) {
      this.os = os;
   }

   /** It takes the touches. */
   boolean open() {
      return this.finger == Finger.PULLS || this.spring.target > 0.5F;
   }

   boolean showing() {
      return this.finger == Finger.PULLS || this.finger == Finger.PUSHES || this.spring.x > 0.0F || this.spring.target > 0.0F;
   }

   boolean moving() {
      return this.finger == Finger.PULLS || this.finger == Finger.PUSHES || !this.spring.settled();
   }

   boolean held() {
      return this.finger != Finger.NONE;
   }

   void close() {
      this.spring.target = 0.0F;
      this.finger = Finger.NONE;
      this.on = null;
   }

   /** Gone at once. */
   void drop() {
      this.close();
      this.spring.snap(0.0F);
   }

   // ------------------------------------------------------------------ touch

   /** True if a pull may begin here: at the right end of the bar at the top. */
   static boolean corner(float x, float y, boolean wide) {
      return y >= 0.0F && y < (wide ? 40.0F : 62.0F) && x > (wide ? PhoneOS.LW * 0.72F : 344.0F) && x <= (wide ? PhoneOS.LW : PhoneOS.W);
   }

   void corner(float x, float y, long now, boolean wide) {
      this.finger = Finger.CORNER;
      this.wide = wide;
      this.begin(x, y, now);
   }

   private void begin(float x, float y, long now) {
      this.fromX = x;
      this.fromY = y;
      this.fromPart = this.spring.x;
      this.lastY = y;
      this.lastAt = now;
      this.speed = 0.0F;
   }

   void press(float x, float y, long now) {
      this.begin(x, y, now);
      this.on = this.at(x, y);
      this.finger = this.on != null && slider(this.on.what) ? Finger.SLIDES : Finger.TAPS;
      if (this.finger == Finger.SLIDES) {
         this.slideFrom = level(this.on.what);
      }
   }

   private Box at(float x, float y) {
      for (Box b : this.boxes) {
         if (b.has(x, y)) {
            return b;
         }
      }

      return null;
   }

   /** False if it was no pull after all, and the press belongs to what is on the screen. */
   boolean drag(float x, float y, long now) {
      float dx = x - this.fromX;
      float dy = y - this.fromY;
      float sec = Math.max(0.001F, (now - this.lastAt) / 1.0E9F);
      this.speed = this.speed * 0.5F + (y - this.lastY) / sec * 0.5F;
      this.lastY = y;
      this.lastAt = now;
      if (this.finger == Finger.CORNER) {
         if (Math.hypot(dx, dy) < MOVED) {
            return true;
         }

         if (dy < Math.abs(dx) * 0.6F) {
            this.finger = Finger.NONE;
            return false;
         }

         this.finger = Finger.PULLS;
         this.stale = true;
         Device.get().tapped();
      }

      if (this.finger == Finger.TAPS && dy < -MOVED) {
         this.finger = Finger.PUSHES;
         this.on = null;
      }

      if (this.finger == Finger.SLIDES) {
         slide(this.on.what, this.slideFrom - dy / this.on.h, false);
      } else if (this.finger == Finger.PULLS || this.finger == Finger.PUSHES) {
         float part = this.fromPart + dy / PULL;
         // Further than open it only gives a little.
         this.spring.snap(Math.max(0.0F, part <= 1.0F ? part : 1.0F + (part - 1.0F) * 0.06F));
      }

      return true;
   }

   /** False if it was a tap in the corner, which belongs to what is on the screen. */
   boolean release(float x, float y, long now) {
      Finger was = this.finger;
      this.finger = Finger.NONE;
      float v = now - this.lastAt > 120_000_000L ? 0.0F : this.speed;
      Box b = this.on;
      this.on = null;
      switch (was) {
         case CORNER -> {
            return false;
         }
         case PULLS, PUSHES -> {
            boolean stay = v > FLICK || v > -FLICK && this.spring.x > (was == Finger.PULLS ? 0.35F : 0.75F);
            this.spring.v = Math.max(-6.0F, Math.min(6.0F, v / PULL));
            this.spring.target = stay ? 1.0F : 0.0F;
         }
         case SLIDES -> slide(b.what, level(b.what), true);
         case TAPS -> {
            if (b == null) {
               this.close();
            } else if (b.has(x, y)) {
               this.tap(b, x);
            }
         }
         default -> {
         }
      }

      return true;
   }

   void scroll(float x, float y, double amount) {
      Box b = this.at(x, y);
      if (b != null && slider(b.what)) {
         slide(b.what, level(b.what) - (float)amount * 0.05F, true);
      }
   }

   // ------------------------------------------------------------------ what they do

   private static OssConfig cfg() {
      return OssConfig.get();
   }

   private static boolean slider(String what) {
      return what.equals("bright") || what.equals("loud");
   }

   private static float level(String what) {
      return what.equals("bright") ? cfg().brightness() : MusicPlayer.get().volume();
   }

   private static void slide(String what, float to, boolean keep) {
      float v = Math.max(0.0F, Math.min(1.0F, to));
      if (what.equals("bright")) {
         cfg().setBrightness(v, keep);
      } else {
         // Whatever plays: the songs and the videos.
         MusicPlayer.get().setVolume(v);
         MeTube.get().setVolume(Math.round(v * 100.0F), keep);
         if (keep) {
            MusicPlayer.get().volumeChosen();
         }
      }
   }

   private static boolean lit(String what, PhoneOS os) {
      return switch (what) {
         case "air" -> Comms.get().air().mode() != Air.Mode.OFF;
         case "bell" -> cfg().soundMode() == OssConfig.SILENT;
         case "screen" -> cfg().alerts() == 1;
         case "turn" -> !os.landscapeWanted();
         case "dark" -> Ui.dark();
         case "quiet" -> cfg().quiet() != Quiet.OFF;
         case "torch" -> os.torchLit();
         default -> false;
      };
   }

   private static String name(String what) {
      return switch (what) {
         case "air" -> "Air";
         case "show" -> "Show My Screen";
         case "bell" -> "Silent Mode";
         case "screen" -> "Alerts on the Game's Screen";
         case "turn" -> "Portrait Orientation Lock";
         case "dark" -> "Dark Mode";
         case "quiet" -> "Do Not Disturb";
         case "bright" -> "Brightness";
         case "loud" -> "Music and Videos";
         case "torch" -> "Flashlight";
         case "timer" -> "Timers";
         case "sums" -> "Calculator";
         case "camera" -> "Camera";
         case "power" -> "Lock";
         default -> "";
      };
   }

   private void tap(Box b, float x) {
      switch (b.what) {
         case "air" -> {
            Air air = Comms.get().air();
            air.setMode(air.mode() == Air.Mode.OFF ? Air.Mode.OPEN : Air.Mode.OFF);
         }
         case "show" -> {
            this.drop();
            Device.get().showScreen();
            return;
         }
         case "bell" -> cfg().setSoundMode(cfg().soundMode() == OssConfig.SILENT ? OssConfig.RING : OssConfig.SILENT);
         case "screen" -> cfg().setAlerts(cfg().alerts() == 1 ? 0 : 1);
         case "turn" -> this.os.setLandscape(!this.os.landscapeWanted());
         case "dark" -> {
            cfg().setLook(Ui.dark() ? 0 : 1);
            this.stale = true;
         }
         case "quiet" -> cfg().setQuiet(cfg().quiet() == Quiet.OFF ? Quiet.ON : Quiet.OFF);
         case "torch" -> this.os.toggleTorch();
         case "timer" -> {
            ClockApp.openTimers();
            this.os.go("clock");
            return;
         }
         case "sums" -> {
            this.os.go("calculator");
            return;
         }
         case "camera" -> {
            this.os.go("camera");
            return;
         }
         case "power" -> {
            this.drop();
            this.os.sideButton();
            return;
         }
         case "music" -> {
            if (this.os.installed("music")) {
               this.os.go("music");
            }

            return;
         }
         case "back", "play", "next" -> {
            this.play(b.what);
            return;
         }
         default -> {
            return;
         }
      }

      this.says = b.what;
      this.saysAt = System.nanoTime();
   }

   private void play(String what) {
      MusicPlayer m = MusicPlayer.get();
      Spotify.Now other = other();
      if (other != null) {
         Spotify s = Spotify.get();
         switch (what) {
            case "back" -> s.previous();
            case "next" -> s.next();
            default -> s.toggle();
         }
      } else if (m.current() != null) {
         switch (what) {
            case "back" -> m.previous();
            case "next" -> m.next();
            default -> m.toggle();
         }
      }
   }

   /** Spotify on this computer, if it is open and the phone itself plays nothing. */
   private static Spotify.Now other() {
      MusicPlayer m = MusicPlayer.get();
      if (m.playing()) {
         return null;
      }

      Spotify.Now now = Spotify.get().now();
      return now.open() && (now.playing() || m.current() == null) ? now : null;
   }

   // ------------------------------------------------------------------ drawing

   private void lay(float areaW, float areaH) {
      this.wide = areaW > areaH;
      List<Box> all = new ArrayList<>();
      float c = this.wide ? 84.0F : 100.0F;
      float s = c + (this.wide ? 14.0F : 16.0F);
      float two = s + c;
      float x = this.wide ? (areaW - s * 4.0F - c) * 0.5F : (areaW - s * 3.0F - c) * 0.5F;
      float y = this.wide ? (areaH - s * 3.0F - c) * 0.5F : 146.0F;
      float mx = this.wide ? x : x + s * 2.0F;
      float my = this.wide ? y + s * 2.0F : y;
      // Four round ones on one plate.
      String[] four = {"air", "show", "bell", "screen"};
      float r = two * 0.36F;
      for (int i = 0; i < 4; i++) {
         float cx = x + two * (i % 2 == 0 ? 0.27F : 0.73F);
         float cy = y + two * (i < 2 ? 0.27F : 0.73F);
         all.add(new Box(four[i], cx - r * 0.5F, cy - r * 0.5F, r, r));
      }

      float third = two / 3.0F;
      all.add(new Box("back", mx, my + two * 0.62F, third, two * 0.38F));
      all.add(new Box("play", mx + third, my + two * 0.62F, third, two * 0.38F));
      all.add(new Box("next", mx + third * 2.0F, my + two * 0.62F, third, two * 0.38F));
      all.add(new Box("music", mx, my, two, two));
      float bx = this.wide ? x + s * 2.0F : x;
      float by = this.wide ? y : y + s * 2.0F;
      all.add(new Box("turn", bx, by, c, c));
      all.add(new Box("dark", bx + s, by, c, c));
      all.add(new Box("quiet", bx, by + s, two, c));
      float sx = this.wide ? bx : bx + s * 2.0F;
      float sy = this.wide ? by + s * 2.0F : by;
      all.add(new Box("bright", sx, sy, c, two));
      all.add(new Box("loud", sx + s, sy, c, two));
      String[] last = {"torch", "timer", "sums", "camera"};
      for (int i = 0; i < 4; i++) {
         all.add(new Box(last[i], this.wide ? x + s * 4.0F : x + s * i, this.wide ? y + s * i : y + s * 4.0F, c, c));
      }

      all.add(new Box("power", areaW - (this.wide ? 86.0F : 76.0F), this.wide ? 34.0F : 80.0F, 46.0F, 46.0F));
      this.boxes = all;
   }

   /** Over everything but a banner. */
   void draw(Graphics2D g, float areaW, float areaH, float mx, float my, float dt) {
      if (this.finger != Finger.PULLS && this.finger != Finger.PUSHES) {
         this.spring.step(dt);
      }

      if (!this.showing()) {
         this.behind = null;
         this.stale = true;
         return;
      }

      boolean turned = areaW > areaH != this.wide;
      this.lay(areaW, areaH);
      this.mouseX = mx;
      this.mouseY = my;
      float part = Math.max(0.0F, this.spring.x);
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      Composite old = g.getComposite();
      AffineTransform at = g.getTransform();
      double k = Math.hypot(at.getScaleX(), at.getShearY());
      int pw = (int)Math.ceil(areaW * k);
      int ph = (int)Math.ceil(areaH * k);
      if (this.stale || turned || this.behind == null || this.behind.getWidth() != pw) {
         this.stale = false;
         this.behind = this.blurred(this.os.capture(this.wide), pw, ph);
      }

      g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.min(1.0F, part * 1.3F)));
      if (this.wide) {
         g.drawImage(this.behind, 0, 0, (int)Math.ceil(areaW), (int)Math.ceil(areaH), null);
      } else {
         g.setTransform(AffineTransform.getTranslateInstance(at.getTranslateX(), at.getTranslateY()));
         g.drawImage(this.behind, 0, 0, null);
         g.setTransform(at);
      }

      float clear = Math.max(0.0F, Math.min(1.0F, (part - 0.12F) / 0.6F));
      if (clear > 0.0F) {
         g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, clear));
         if (!this.wide) {
            this.os.drawStatusBar(g, true);
         }

         // They grow out of the corner the finger pulled at.
         float size = 0.82F + 0.18F * part;
         g.translate(areaW - 30.0F, 0.0);
         g.scale(size, size);
         g.translate(30.0F - areaW, (Math.min(1.0F, part) - 1.0F) * 60.0F);
         this.all(g);
         g.setTransform(at);
         this.line(g, areaW);
      }

      g.setComposite(old);
   }

   private BufferedImage blurred(BufferedImage small, int w, int h) {
      BufferedImage soft = Wallpapers.blur(small);
      BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = out.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.drawImage(soft, 0, 0, w, h, null);
      g.setColor(new Color(16, 16, 24, 118));
      g.fillRect(0, 0, w, h);
      g.dispose();
      return out;
   }

   private Box box(String what) {
      return this.boxes.stream().filter(b -> b.what.equals(what)).findFirst().orElseThrow();
   }

   private void all(Graphics2D g) {
      Box a = this.box("air");
      Box d = this.box("screen");
      Box m = this.box("music");
      float edge = (m.w - (d.x + d.w - a.x)) * 0.5F;
      plate(g, a.x - edge, a.y - edge, m.w, m.h, GLASS);
      this.music(g, m);
      for (Box b : this.boxes) {
         if (b.what.equals("music") || b.what.equals("back") || b.what.equals("play") || b.what.equals("next")) {
            continue;
         }

         AffineTransform old = g.getTransform();
         if (b == this.on || this.on != null && b.what.equals(this.on.what)) {
            float s = slider(b.what) ? 1.04F : 0.92F;
            g.translate(b.x + b.w * 0.5F, b.y + b.h * 0.5F);
            g.scale(s, s);
            g.translate(-b.x - b.w * 0.5F, -b.y - b.h * 0.5F);
         }

         this.one(g, b);
         g.setTransform(old);
      }
   }

   private static void plate(Graphics2D g, float x, float y, float w, float h, Color c) {
      g.setColor(c);
      g.fill(Ui.round(x, y, w, h, Math.min(38.0F, Math.min(w, h) * 0.36F)));
   }

   private void one(Graphics2D g, Box b) {
      float cx = b.x + b.w * 0.5F;
      float cy = b.y + b.h * 0.5F;
      boolean lit = lit(b.what, this.os);
      switch (b.what) {
         case "air", "show", "bell", "screen" -> {
            Color on = b.what.equals("bell") ? Ui.RED : b.what.equals("screen") ? Ui.GREEN : Ui.BLUE;
            g.setColor(lit ? on : OFF);
            g.fill(new Ellipse2D.Float(b.x, b.y, b.w, b.h));
            float s = b.w * 0.5F;
            switch (b.what) {
               case "air" -> waves(g, cx, cy, s);
               case "show" -> Icons.HAND.draw(g, cx, cy, s, Color.WHITE);
               case "bell" -> bell(g, cx, cy, s, lit);
               default -> Icons.BUBBLE.draw(g, cx, cy, s, Color.WHITE);
            }
         }
         case "bright", "loud" -> {
            float v = level(b.what);
            plate(g, b.x, b.y, b.w, b.h, GLASS);
            // Cut as a shape, not with a clip: that has steps at the corners.
            java.awt.geom.Area full = new java.awt.geom.Area(Ui.round(b.x, b.y, b.w, b.h, Math.min(38.0F, b.w * 0.36F)));
            full.intersect(new java.awt.geom.Area(new java.awt.geom.Rectangle2D.Float(b.x, b.y + b.h * (1.0F - v), b.w, b.h * v)));
            g.setColor(LIT);
            g.fill(full);
            float iy = b.y + b.h - b.w * 0.42F;
            Color c = v * b.h > b.w * 0.42F ? new Color(110, 110, 118) : Color.WHITE;
            (b.what.equals("bright") ? Icons.SUN : Icons.SPEAKER).draw(g, cx, iy, b.w * 0.36F, c);
         }
         case "quiet" -> {
            plate(g, b.x, b.y, b.w, b.h, lit ? LIT : GLASS);
            float r = b.h * 0.27F;
            float ix = b.x + b.h * 0.42F;
            g.setColor(lit ? Ui.INDIGO : OFF);
            g.fill(new Ellipse2D.Float(ix - r, cy - r, r * 2.0F, r * 2.0F));
            Icons.MOON.draw(g, ix, cy, r * 1.05F, Color.WHITE);
            float tx = ix + r + 12.0F;
            Font f = this.os.fonts.semibold(19.0F);
            List<String> lines = Ui.lines(g, f, Lang.t("Do Not Disturb"), b.x + b.w - tx - 8.0F);
            int n = Math.min(3, lines.size());
            for (int i = 0; i < n; i++) {
               Ui.text(g, f, lit ? Color.BLACK : Color.WHITE, Ui.fit(g, f, lines.get(i), b.x + b.w - tx - 6.0F), tx, cy + 7.0F + (i - (n - 1) * 0.5F) * 23.0F);
            }
         }
         case "power" -> {
            g.setColor(OFF);
            g.fill(new Ellipse2D.Float(b.x, b.y, b.w, b.h));
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(3.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(Ui.arc(cx, cy + 1.0F, 10.0F, 125.0F, 290.0F));
            g.draw(Ui.line(cx, cy - 12.0F, cx, cy - 1.0F));
         }
         default -> {
            plate(g, b.x, b.y, b.w, b.h, lit ? LIT : GLASS);
            float s = b.w * 0.42F;
            Color c = lit ? new Color(28, 28, 32) : Color.WHITE;
            switch (b.what) {
               case "turn" -> turn(g, cx, cy, s, lit ? Ui.RED : c);
               case "dark" -> dark(g, cx, cy, s, c);
               case "torch" -> {
                  AffineTransform old = g.getTransform();
                  g.translate(cx, cy);
                  g.scale(s / 32.0, s / 32.0);
                  PhoneOS.torch(g, 0.0F, 0.0F, lit ? Ui.BLUE : c);
                  g.setTransform(old);
               }
               case "timer" -> Icons.TIMER.draw(g, cx, cy, s, c);
               case "sums" -> sums(g, cx, cy, s, c);
               default -> camera(g, cx, cy, s, c);
            }
         }
      }
   }

   private void music(Graphics2D g, Box b) {
      plate(g, b.x, b.y, b.w, b.h, GLASS);
      MusicPlayer m = MusicPlayer.get();
      MusicPlayer.Song song = m.current();
      Spotify.Now other = other();
      boolean any = other != null || song != null;
      boolean plays = other != null ? other.playing() : m.playing();
      String title = other != null ? other.title() : song != null ? song.title : Lang.t("Nothing playing");
      String by = other != null ? other.artist() : song == null || song.artist == null ? "" : song.artist;
      float pad = b.w * 0.09F;
      float cover = b.w * 0.27F;
      float ty = b.y + pad + cover + 25.0F;
      HomeWidgets.cover(g, other != null ? Spotify.get().cover() : any ? m.cover() : null, b.x + pad, b.y + pad, cover);
      Lang.written(() -> {
         Font tf = this.os.fonts.thaiBold(18.0F);
         Font bf = this.os.fonts.thai(16.0F);
         Ui.text(g, tf, Color.WHITE, Ui.fit(g, tf, title, b.w - pad * 2.0F), b.x + pad, ty);
         Ui.text(g, bf, FAINT, Ui.fit(g, bf, by, b.w - pad * 2.0F), b.x + pad, ty + 21.0F);
      });
      Color c = any ? Color.WHITE : new Color(255, 255, 255, 90);
      for (String what : new String[]{"back", "play", "next"}) {
         Box k = this.box(what);
         float cx = k.x + k.w * 0.5F;
         float cy = b.y + b.h * 0.84F;
         float s = (this.on != null && this.on.what.equals(what) ? 0.8F : 1.0F) * b.w * 0.13F;
         if (!what.equals("play")) {
            skip(g, cx, cy, s, what.equals("next") ? 1.0F : -1.0F, c);
         } else if (plays) {
            g.setColor(c);
            g.fill(Ui.round(cx - s * 0.42F, cy - s * 0.52F, s * 0.3F, s * 1.04F, 3.0F));
            g.fill(Ui.round(cx + s * 0.12F, cy - s * 0.52F, s * 0.3F, s * 1.04F, 3.0F));
         } else {
            Icons.PLAY.draw(g, cx, cy, s * 1.2F, c);
         }
      }
   }

   /** What a switch is called: of the one that was just tapped, or the one under the mouse. */
   private void line(Graphics2D g, float areaW) {
      String s = "";
      if (System.nanoTime() - this.saysAt < SAYS && !this.says.isEmpty()) {
         s = Lang.t(name(this.says)) + ": " + Lang.t(lit(this.says, this.os) ? "On" : "Off");
      } else {
         Box b = this.at(this.mouseX, this.mouseY);
         if (b != null) {
            s = Lang.t(name(b.what));
            if (slider(b.what)) {
               s += " " + Math.round(level(b.what) * 100.0F) + "%";
            }
         }
      }

      if (!s.isEmpty()) {
         String text = s;
         Font f = this.os.fonts.thaiBold(19.0F);
         Lang.written(() -> Ui.text(g, f, Color.WHITE, Ui.fit(g, f, text, 370.0F), this.wide ? (areaW - Ui.width(g, f, text)) * 0.5F : 36.0F, this.wide ? 36.0F : 110.0F));
      }
   }

   private static BasicStroke line(float w) {
      return new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
   }

   private static void waves(Graphics2D g, float cx, float cy, float s) {
      g.setColor(Color.WHITE);
      g.fill(new Ellipse2D.Float(cx - s * 0.1F, cy - s * 0.02F, s * 0.2F, s * 0.2F));
      g.setStroke(line(s * 0.09F));
      for (float r : new float[]{0.25F, 0.4F, 0.55F}) {
         g.draw(Ui.arc(cx, cy + s * 0.08F, s * r, -45.0F, 270.0F));
      }
   }

   private static void bell(Graphics2D g, float cx, float cy, float s, boolean struck) {
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx - s * 0.42F, cy + s * 0.24F);
      p.curveTo(cx - s * 0.24F, cy + s * 0.08F, cx - s * 0.32F, cy - s * 0.42F, cx, cy - s * 0.42F);
      p.curveTo(cx + s * 0.32F, cy - s * 0.42F, cx + s * 0.24F, cy + s * 0.08F, cx + s * 0.42F, cy + s * 0.24F);
      p.closePath();
      g.setColor(Color.WHITE);
      g.fill(p);
      g.fill(new Ellipse2D.Float(cx - s * 0.12F, cy + s * 0.29F, s * 0.24F, s * 0.17F));
      if (struck) {
         g.setStroke(line(s * 0.2F));
         g.setColor(Ui.RED);
         g.draw(Ui.line(cx - s * 0.42F, cy - s * 0.42F, cx + s * 0.44F, cy + s * 0.44F));
         g.setStroke(line(s * 0.09F));
         g.setColor(Color.WHITE);
         g.draw(Ui.line(cx - s * 0.42F, cy - s * 0.42F, cx + s * 0.44F, cy + s * 0.44F));
      }
   }

   /** A padlock with an arrow around it. */
   private static void turn(Graphics2D g, float cx, float cy, float s, Color c) {
      g.setColor(c);
      g.setStroke(line(s * 0.09F));
      g.draw(Ui.arc(cx, cy, s * 0.56F, 80.0F, -310.0F));
      Path2D.Float tip = new Path2D.Float();
      double a = Math.toRadians(130.0);
      float x = cx + (float)Math.cos(a) * s * 0.56F;
      float y = cy - (float)Math.sin(a) * s * 0.56F;
      tip.moveTo(x + s * 0.2F, y - s * 0.14F);
      tip.lineTo(x - s * 0.1F, y - s * 0.12F);
      tip.lineTo(x + s * 0.02F, y + s * 0.18F);
      tip.closePath();
      g.fill(tip);
      g.fill(Ui.round(cx - s * 0.21F, cy - s * 0.04F, s * 0.42F, s * 0.32F, s * 0.07F));
      g.setStroke(line(s * 0.075F));
      g.draw(Ui.arc(cx, cy - s * 0.1F, s * 0.13F, 0.0F, 180.0F));
      g.draw(Ui.line(cx - s * 0.13F, cy - s * 0.1F, cx - s * 0.13F, cy));
      g.draw(Ui.line(cx + s * 0.13F, cy - s * 0.1F, cx + s * 0.13F, cy));
   }

   /** A circle, half of it full. */
   private static void dark(Graphics2D g, float cx, float cy, float s, Color c) {
      float r = s * 0.5F;
      g.setColor(c);
      g.setStroke(line(s * 0.09F));
      g.draw(new Ellipse2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F));
      g.fill(new java.awt.geom.Arc2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F, -90.0F, 180.0F, java.awt.geom.Arc2D.PIE));
   }

   private static void sums(Graphics2D g, float cx, float cy, float s, Color c) {
      java.awt.geom.Area body = new java.awt.geom.Area(Ui.round(cx - s * 0.38F, cy - s * 0.52F, s * 0.76F, s * 1.04F, s * 0.15F));
      body.subtract(new java.awt.geom.Area(Ui.round(cx - s * 0.26F, cy - s * 0.4F, s * 0.52F, s * 0.22F, s * 0.05F)));
      for (int i = 0; i < 9; i++) {
         float d = s * 0.13F;
         body.subtract(new java.awt.geom.Area(new Ellipse2D.Float(cx + (i % 3 - 1) * s * 0.195F - d * 0.5F, cy + (i / 3) * s * 0.18F - s * 0.02F - d * 0.5F, d, d)));
      }

      g.setColor(c);
      g.fill(body);
   }

   private static void camera(Graphics2D g, float cx, float cy, float s, Color c) {
      java.awt.geom.Area body = new java.awt.geom.Area(Ui.round(cx - s * 0.55F, cy - s * 0.3F, s * 1.1F, s * 0.74F, s * 0.16F));
      body.add(new java.awt.geom.Area(Ui.round(cx - s * 0.22F, cy - s * 0.44F, s * 0.44F, s * 0.3F, s * 0.09F)));
      float r = s * 0.24F;
      body.subtract(new java.awt.geom.Area(new Ellipse2D.Float(cx - r, cy + s * 0.06F - r, r * 2.0F, r * 2.0F)));
      r = s * 0.15F;
      body.add(new java.awt.geom.Area(new Ellipse2D.Float(cx - r, cy + s * 0.06F - r, r * 2.0F, r * 2.0F)));
      g.setColor(c);
      g.fill(body);
   }

   private static void skip(Graphics2D g, float cx, float cy, float s, float way, Color c) {
      g.setColor(c);
      for (float x : new float[]{-0.55F, 0.02F}) {
         Path2D.Float p = new Path2D.Float();
         p.moveTo(cx + way * x * s, cy - s * 0.38F);
         p.lineTo(cx + way * (x + 0.57F) * s, cy);
         p.lineTo(cx + way * x * s, cy + s * 0.38F);
         p.closePath();
         g.fill(p);
      }
   }

   // ------------------------------------------------------------------ redrawing

   int hover(float x, float y) {
      Box b = this.at(x, y);
      return b == null ? 1 : 2 + b.what.hashCode();
   }

   int hash() {
      int h = Math.round(cfg().brightness() * 100.0F);
      if (!this.showing()) {
         return h;
      }

      h = h * 31 + (this.on == null ? 0 : this.on.what.hashCode()) + (System.nanoTime() - this.saysAt < SAYS ? 5 : 0);
      h = h * 31 + Math.round(MusicPlayer.get().volume() * 200.0F);
      for (String what : new String[]{"air", "bell", "screen", "turn", "dark", "quiet", "torch"}) {
         h = h * 2 + (lit(what, this.os) ? 1 : 0);
      }

      return h * 31 + MusicPlayer.get().revision() + Spotify.get().revision() * 127 + 3;
   }
}
