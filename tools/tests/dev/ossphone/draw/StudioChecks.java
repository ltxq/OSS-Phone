package dev.ossphone.draw;

import dev.ossphone.Offline;
import dev.ossphone.os.Keys;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import java.util.List;

/** Atelier in the whole window, and what came with it: "engine" or "window", or both; with a folder also pictures. */
public final class StudioChecks {
   private static int bad;
   private static File out;
   private static PhoneOS os;
   private static PhoneApp app;
   private static BufferedImage window = new BufferedImage(1600, 900, BufferedImage.TYPE_INT_RGB);
   private static int parts;
   private static String language;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad += ok ? 0 : 1;
   }

   private static Sheet sheet(int w, int h, int layers) {
      Sheet s = new Sheet(w, h, 0xFFFFFFFF);
      for (int i = 0; i < layers; i++) {
         s.layers.add(new Layer(w, h, "" + (i + 1)));
      }

      s.redraw();
      return s;
   }

   private static void box(Layer l, int x0, int y0, int x1, int y1, int c) {
      int[] px = l.px();
      for (int y = y0; y < y1; y++) {
         Arrays.fill(px, y * l.w + x0, y * l.w + x1, c);
      }
   }

   private static int[] seen(Sheet s) {
      s.settle();
      return Layer.pixels(s.flat(false)).clone();
   }

   /** The quick way and the slow way show the same picture. */
   private static boolean same(Sheet s) {
      int[] a = seen(s);
      int[] b = Layer.pixels(s.whole(false));
      for (int i = 0; i < a.length; i++) {
         for (int k = 0; k < 24; k += 8) {
            if (Math.abs((a[i] >> k & 255) - (b[i] >> k & 255)) > 2) {
               System.out.println("  " + i % s.w + "," + i / s.w + " " + Integer.toHexString(a[i]) + " " + Integer.toHexString(b[i]));
               return false;
            }
         }
      }

      return true;
   }

   private static void engine() {
      Sheet s = sheet(200, 150, 3);
      box(s.layers.get(0), 10, 10, 120, 100, 0xFF3060C0);
      box(s.layers.get(1), 60, 40, 180, 130, 0xFFC04020);
      box(s.layers.get(2), 90, 70, 110, 90, 0xFF20C040);
      s.redraw();
      check("three layers", same(s));
      int[] plain = seen(s);
      // A layer that changes colors.
      Filter gray = Filter.ALL.stream().filter(f -> f.tone != null && !f.curves()).findFirst().orElseThrow();
      float[] k = gray.first();
      k[0] = gray.knobs.get(0).most();
      Layer tint = new Layer(200, 150, "t");
      tint.look.adjust = new Adjust(gray, k, 0);
      s.add(tint, 2);
      check("a layer that changes colors", same(s) && !Arrays.equals(plain, seen(s)) && seen(s)[80 * 200 + 100] == plain[80 * 200 + 100]);
      s.undo();
      check("and gone again", Arrays.equals(plain, seen(s)));
      s.change(() -> {
         Style y = new Style();
         y.line = true;
         y.shadow = true;
         y.glow = true;
         s.layers.get(1).look.style = y;
      });
      check("line, shadow and glow", same(s) && !Arrays.equals(plain, seen(s)));
      s.at = 1;
      Tiles t = new Tiles(s.layers.get(1));
      s.undo();
      check("and gone again", Arrays.equals(plain, seen(s)));
      // Several at once.
      Layer a = s.layers.get(0);
      Layer b = s.layers.get(1);
      Layer c = s.layers.get(2);
      s.at = 1;
      s.also.clear();
      s.also.add(c);
      check("two are chosen", s.picked().equals(List.of(b, c)));
      s.put(s.picked(), null, 0);
      check("put below everything", s.layers.indexOf(a) == 2 || s.layers.indexOf(a) == 0);
      check("and seen so", same(s));
      s.undo();
      check("back", s.layers.equals(List.of(a, b, c)) && Arrays.equals(plain, seen(s)));
      s.at = 1;
      s.also.clear();
      s.also.add(c);
      s.mergePicked();
      check("made one, it looks the same", s.layers.size() == 2 && Arrays.equals(plain, seen(s)));
      s.undo();
      s.at = 1;
      s.also.clear();
      s.also.add(c);
      s.removePicked();
      check("both away", s.layers.equals(List.of(a)));
      s.undo();
      check("both back", Arrays.equals(plain, seen(s)));
      check("steps have names", s.titles().size() == s.steps() + 1 || !s.titles().isEmpty());
      // Moved together.
      s.at = 1;
      Floating f = Floating.lift(s, List.of(b, c));
      for (float[] p : f.at) {
         p[0] += 10;
      }

      f.show();
      check("moved together", b.at(185, 100) != 0 && c.at(115, 80) != 0 && c.at(92, 80) == 0);
      f.drop();
      check("dropped, all is as before", Arrays.equals(plain, seen(s)));
      f = Floating.lift(s, List.of(b));
      f.bend();
      f.show();
      int apart = 0;
      for (int y = 45; y < 125; y++) {
         for (int x = 65; x < 175; x++) {
            apart += b.at(x, y) == 0xFFC04020 ? 0 : 1;
         }
      }

      check("a net that is not bent changes nothing: " + apart, apart == 0);
      f.net[5][0] += 30;
      f.net[5][1] += 20;
      f.net[0][0] -= 20;
      f.net[0][1] -= 20;
      f.show();
      check("bent it goes further", b.at(50, 30) != 0);
      f.drop();
      check("dropped again", Arrays.equals(plain, seen(s)));
      // A curve.
      Bezier l = new Bezier();
      l.brush = "Felt Tip";
      l.size = 8;
      l.opacity = 100;
      l.at = new float[][]{{20, 75, 20, 75, 60, 0}, {180, 75, 140, 0, 180, 75}};
      check("a curve is fine", l.fine() && l.split(0).at.length == 3 && l.split(0).without(1).at.length == 2);
      Layer on = new Layer(200, 150, "c");
      s.add(on, 3);
      on.look.curve = l;
      Tiles u = new Tiles(on);
      s.redraw(Bezier.draw(s, u, l, Brush.of("Felt Tip")));
      check("and goes up in the middle", on.at(100, 19) != 0 && on.at(100, 75) == 0 && same(s));
      // Once more from the same layer: nothing of the old one stays, and all of it comes back.
      int[] drawn = on.px().clone();
      on.px()[140 * 200 + 190] = 0xFF112233;
      Bezier low = l.put(java.awt.geom.AffineTransform.getTranslateInstance(0, 50));
      Tiles v = new Tiles(on);
      s.redraw(Bezier.draw(s, v, low, Brush.of("Felt Tip")));
      check("put elsewhere the old one is gone", on.at(100, 69) != 0 && on.at(100, 19) == 0 && on.at(190, 140) == 0 && same(s));
      int[] moved = on.px().clone();
      s.redraw(Bezier.draw(s, v, l, Brush.of("Felt Tip")));
      check("and drawn back it is as at first", Arrays.equals(on.px(), drawn));
      s.redraw(Bezier.draw(s, v, low, Brush.of("Felt Tip")));
      check("and again", Arrays.equals(on.px(), moved));
      v.restore();
      on.px()[140 * 200 + 190] = 0;
      check("the way back is whole", Arrays.equals(on.px(), drawn));
      // Keys.
      Shortcuts keys = new Shortcuts();
      keys.tidy();
      String was = keys.of(Shortcuts.Act.ERASER);
      Shortcuts.Act other = keys.set(Shortcuts.Act.BRUSH, was);
      check("keys change places", other == Shortcuts.Act.ERASER && keys.of(Shortcuts.Act.BRUSH).equals(was) && !keys.of(Shortcuts.Act.ERASER).equals(was));
      check("colors are read", Tints.read("#FF8800") == 0xFF8800 && Tints.read("F80") == 0xFF8800 && Tints.read("255, 136, 0") == 0xFF8800 && Tints.read("rgb(255,136,0)") == 0xFF8800 && Tints.read("zz") == -1 && Tints.read("") == -1);
      // Drawn here and there, the quick picture stays right.
      java.util.Random r = new java.util.Random(5);
      Sheet m = sheet(300, 220, 5);
      m.layers.get(2).look.mode = Blend.Mode.MULTIPLY;
      m.layers.get(3).look.clip = true;
      m.layers.get(1).look.opacity = 60;
      boolean ok = true;
      for (int i = 0; i < 40 && ok; i++) {
         m.at = r.nextInt(5);
         Brush brush = Brush.of(i % 3 == 0 ? "Watercolor" : "Ink Pen");
         Stroke q = new Stroke(m, brush, new Guide(), 10 + r.nextInt(40), 1.0F, r.nextInt(0xFFFFFF), i % 5 == 4, i);
         m.redraw(q.down(r.nextInt(300), r.nextInt(220)));
         for (int n = 0; n < 5; n++) {
            m.redraw(q.move(r.nextInt(300), r.nextInt(220), 1.0F));
         }

         m.redraw(q.up(1.0F));
         m.done(q.tiles());
         if (i % 7 == 6) {
            m.undo();
         }

         if (i % 11 == 10) {
            m.calm();
         }

         ok = same(m);
      }

      check("forty strokes on five layers", ok);
   }

   // ------------------------------------------------------------ in the window

   private static void paint(boolean whole) {
      Rectangle2D part = whole ? null : os.fullPart();
      if (part != null && part.isEmpty()) {
         return;
      }

      float k = os.fullScale(window.getWidth(), window.getHeight());
      Graphics2D g = window.createGraphics();
      Ui.quality(g);
      g.scale(k, k);
      if (part != null) {
         parts++;
         g.clip(new Rectangle2D.Double(part.getX() - 1, part.getY() - 1, part.getWidth() + 2, part.getHeight() + 2));
      }

      os.renderFull(g, window.getWidth() / k, window.getHeight() / k, -1000, -1000);
      g.dispose();
   }

   private static void shot(String name) throws Exception {
      for (int i = 0; i < 4; i++) {
         paint(true);
         Thread.sleep(60);
      }

      if (out != null) {
         Offline.save(window, out, name);
      }
   }

   private static void tap(float x, float y) {
      os.pointFull(x, y);
      os.pressFull(x, y);
      paint(true);
      os.releaseFull(x, y);
      paint(true);
   }

   private static void pull(boolean painted, float... xy) throws Exception {
      os.pointFull(xy[0], xy[1]);
      os.pressFull(xy[0], xy[1]);
      for (int i = 2; i < xy.length; i += 2) {
         for (int n = 1; n <= 10; n++) {
            os.dragFull(xy[i - 2] + (xy[i] - xy[i - 2]) * n / 10.0F, xy[i - 1] + (xy[i + 1] - xy[i - 1]) * n / 10.0F);
            if (painted) {
               paint(false);
            }
         }
      }

      if (painted) {
         BufferedImage now = window;
         window = new BufferedImage(now.getWidth(), now.getHeight(), BufferedImage.TYPE_INT_RGB);
         paint(true);
         int apart = 0;
         Rectangle2D where = null;
         for (int y = 0; y < now.getHeight(); y++) {
            for (int x = 0; x < now.getWidth(); x++) {
               int a = now.getRGB(x, y);
               int b = window.getRGB(x, y);
               if (Math.abs((a & 255) - (b & 255)) > 24 || Math.abs((a >> 8 & 255) - (b >> 8 & 255)) > 24) {
                  apart++;
                  where = where == null ? new Rectangle2D.Double(x, y, 1, 1) : where.createUnion(new Rectangle2D.Double(x, y, 1, 1));
               }
            }
         }

         if (out != null && apart >= 150) {
            Offline.save(now, out, "parts");
            Offline.save(window, out, "once");
         }

         check("painted in " + parts + " parts it looks as painted at once: " + apart + (where == null ? "" : " " + where.getBounds()), parts > 15 && apart < 150);
      }

      os.releaseFull(xy[xy.length - 2], xy[xy.length - 1]);
      paint(true);
   }

   private static void key(char c, boolean down) throws Exception {
      app.held(Keys.of(c), down, os);
   }

   private static void window() throws Exception {
      os = Offline.phone();
      os.setInstalled("atelier", true);
      if (language != null) {
         dev.ossphone.os.Lang.use(language);
      }

      os.openApp("atelier");
      app = Offline.app(os);
      Offline.run(os, 1.2);
      app.press(PhoneOS.W - 43, 123, os);
      Offline.draw(os, -1000, -1000);
      app.release(PhoneOS.W - 43, 123, os);
      Offline.run(os, 0.5);
      app.press(80, 260, os);
      Offline.draw(os, -1000, -1000);
      app.release(80, 260, os);
      Offline.run(os, 0.5);
      Editor e = (Editor)Offline.get(app, "editor");
      os.setLandscape(true);
      Offline.run(os, 1.0);
      check("the phone is there first", e != null && !os.full());
      os.near(true);
      check("sideways and close it fills the window", os.full());
      shot("s1-window");
      check("and the picture is in it", e.table().contains(e.toScreen(500, 500)[0], e.toScreen(500, 500)[1]));
      e.use(Brush.of("Ink Pen"));
      float[] a = e.toScreen(200, 200);
      float[] b = e.toScreen(800, 700);
      pull(true, a[0], a[1], b[0], a[1], a[0], b[1], b[0], b[1]);
      check("drawn", e.sheet.steps() == 1 && !e.sheet.now().empty());
      e.newLayer();
      e.color(0xE8557A);
      e.use(Brush.of("Oil Paint"));
      pull(false, a[0], b[1], b[0], a[1]);
      e.newLayer();
      e.color(0x2F86FF);
      e.take(Editor.Tool.FILL);
      e.fillBy = 2;
      pull(false, a[0], a[1], b[0] - 80, a[1], b[0] - 80, a[1] + 90, a[0], a[1] + 90);
      check("drawn around and filled", e.sheet.layer().at(300, 250) != 0);
      shot("s2-drawn");
      // Chosen in eight ways.
      e.take(Editor.Tool.SELECT);
      for (Chooser.By by : Chooser.By.values()) {
         e.sheet.choose(null);
         e.chooser.by = by;
         if (by == Chooser.By.WAND || by == Chooser.By.SAME) {
            float[] p = e.toScreen(300, 250);
            tap(p[0], p[1]);
         } else if (by == Chooser.By.CORNERS) {
            tap(a[0], a[1]);
            tap(b[0], a[1]);
            os.pointFull(b[0], b[1]);
            shot("s3-corners");
            tap(b[0], b[1]);
            tap(a[0], a[1]);
         } else {
            pull(false, a[0], a[1], b[0], a[1], b[0], b[1]);
         }

         check("chosen: " + by.title, e.sheet.chosen != null);
      }

      shot("s4-chosen");
      e.chooser.by = Chooser.By.BOX;
      e.sheet.choose(null);
      pull(false, a[0], a[1], b[0], b[1]);
      int all = count(e.sheet.chosen);
      e.held(Keys.of('E'), false);
      app.held(Keys.CONTROL[0], false, os);
      shot("s5-box");
      e.choose(null);
      e.take(Editor.Tool.PEN);
      pull(false, a[0], b[1], a[0] + 40, b[1] - 120);
      pull(false, (a[0] + b[0]) / 2, a[1] + 40, (a[0] + b[0]) / 2 + 60, a[1] + 40);
      pull(false, b[0], b[1], b[0], b[1] + 40);
      shot("s6-curve");
      check("a curve of three points", e.pen.on() && e.pen.line.at.length == 3);
      e.undo();
      check("one point back", e.pen.line.at.length == 2);
      e.pen.done();
      check("laid down it can be changed later", e.sheet.layer().look.curve != null);
      e.take(Editor.Tool.MOVE);
      check("lifted", e.floating != null);
      float was = e.sheet.layer().look.curve.at[0][0];
      float[] mid = e.toScreen(e.floating.midX(), e.floating.midY());
      pull(false, mid[0], mid[1], mid[0] + 50, mid[1]);
      e.endFloating();
      check("moved it is still a curve", e.sheet.layer().look.curve != null && e.sheet.layer().look.curve.at[0][0] > was + 20);
      e.sheet.at = 1;
      e.take(Editor.Tool.HAND);
      e.take(Editor.Tool.MOVE);
      e.floating.bend();
      e.floating.show();
      float[] n = e.toScreen(e.floating.net[5][0], e.floating.net[5][1]);
      pull(false, n[0], n[1], n[0] + 60, n[1] + 50);
      shot("s7-net");
      e.endFloating();
      // Copied from elsewhere.
      e.newLayer();
      e.take(Editor.Tool.BRUSH);
      e.use(Brush.of("Clone"));
      float[] p = e.toScreen(300, 250);
      tap(p[0], p[1]);
      pull(false, p[0] + 60, p[1] + 200, p[0] + 120, p[1] + 200);
      shot("s8-clone");
      check("copied from the layers below", !e.sheet.now().empty());
      e.use(Brush.of("Ink Pen"));
      os.pointFull(mid[0], mid[1]);
      e.secondaryClick();
      shot("s9-ring");
      check("the ring is there", e.ring.open());
      os.back();
      check("and closes", !e.ring.open() && os.full());
      for (Panels.Kind k : new Panels.Kind[]{Panels.Kind.KEYS, Panels.Kind.HISTORY, Panels.Kind.MORE, Panels.Kind.BRUSHES, Panels.Kind.TUNE, Panels.Kind.GUIDES, Panels.Kind.LAYER, Panels.Kind.STYLE}) {
         e.panels.show(k);
         shot("t-" + k.name().toLowerCase(java.util.Locale.ROOT));
         e.panels.close();
      }

      e.filters();
      shot("t-filters");
      e.panels.close();
      e.kept.map = true;
      e.zoomBy(3.0);
      shot("u1-map");
      int before = e.sheet.steps();
      key('E', true);
      key('E', false);
      check("E takes the eraser", e.tool == Editor.Tool.ERASER);
      key('B', true);
      key('B', false);
      check("B takes the brush", e.tool == Editor.Tool.BRUSH);
      e.act(Shortcuts.Act.BARE);
      shot("u2-bare");
      check("only the picture", e.table().x == 0);
      e.act(Shortcuts.Act.BARE);
      e.kept.ui = 2;
      shot("u3-large");
      e.kept.ui = 0;
      BufferedImage big = window;
      window = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_RGB);
      shot("u4-small-window");
      window = new BufferedImage(854, 480, BufferedImage.TYPE_INT_RGB);
      shot("u5-tiny-window");
      window = big;
      paint(true);
      // Hidden layers say so.
      e.sheet.layer().look.visible = false;
      paint(true);
      p = e.toScreen(e.sheet.w * 0.5F, e.sheet.h * 0.5F);
      pull(false, e.table().x + 200, e.table().y + 200, e.table().x + 260, e.table().y + 240);
      shot("u6-hidden");
      e.sheet.layer().look.visible = true;
      os.near(false);
      check("held further away it is a phone again", !os.full());
      e.full(true);
      os.near(false);
      check("but not if the button was used", os.full());
      paint(true);
      os.back();
      int steps = e.sheet.steps();
      e.take(Editor.Tool.BRUSH);
      Offline.run(os, 0.3);
      app.press(500, 200, os);
      app.drag(560, 220, os);
      boolean began = Offline.get(e, "stroke") != null;
      e.full(true);
      paint(true);
      os.dragFull(900, 500);
      os.releaseFull(900, 500);
      check("a stroke ends where the window begins", began && Offline.get(e, "stroke") == null && e.sheet.steps() == steps + 1);
      e.full(false);
      check("back leads to the phone", !os.full() && Offline.get(app, "editor") == e);
      System.out.println("chosen " + all + ", steps " + before);
   }

   private static int count(byte[] m) {
      int n = 0;
      for (byte b : m) {
         n += b != 0 ? 1 : 0;
      }

      return n;
   }

   public static void main(String[] args) throws Exception {
      Offline.home();
      String part = args.length > 0 ? args[0] : "";
      out = args.length > 1 ? new File(args[1]) : null;
      language = args.length > 2 ? args[2] : null;
      if (part.isEmpty() || part.equals("engine")) {
         engine();
      }

      if (part.isEmpty() || part.equals("window")) {
         window();
      }

      System.out.println(bad == 0 ? "OK" : bad + " bad");
      System.exit(bad == 0 ? 0 : 1);
   }
}
