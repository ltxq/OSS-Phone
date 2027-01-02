package dev.ossphone.draw;

import dev.ossphone.Offline;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;

/** Atelier: the way back, files, each brush, filter and shape, and with fingers; with a folder also pictures to look at. */
public final class DrawChecks {
   private static int bad;
   private static File out;
   private static PhoneOS os;
   private static PhoneApp app;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad += ok ? 0 : 1;
   }

   private static Sheet sheet(int w, int h) {
      Sheet s = new Sheet(w, h, 0xFFFFFFFF);
      s.layers.add(new Layer(w, h, "1"));
      s.redraw();
      return s;
   }

   private static void stroke(Sheet s, Brush b, float size, int color, boolean erase, float... xy) {
      Stroke k = new Stroke(s, b, new Guide(), size, b.opacity, color, erase, 1L);
      s.redraw(k.down(xy[0], xy[1]));
      for (int i = 2; i < xy.length; i += 2) {
         for (int n = 1; n <= 12; n++) {
            s.redraw(k.move(xy[i - 2] + (xy[i] - xy[i - 2]) * n / 12.0F, xy[i - 1] + (xy[i + 1] - xy[i - 1]) * n / 12.0F, 1.0F));
         }
      }

      s.redraw(k.up(1.0F));
      s.done(k.tiles());
   }

   private static void engine() throws Exception {
      for (Brush b : Brush.ALL) {
         Sheet s = sheet(200, 120);
         int[] base = s.now().px();
         if (!b.paints()) {
            for (int i = 0; i < base.length; i++) {
               base[i] = i % 200 / 9 % 2 == 0 ? 0xFF3060C0 : 0xFFF0C040;
            }
         }

         int[] was = base.clone();
         stroke(s, b, b.act == Brush.Act.PIXEL ? 3.0F : 30.0F, 0x2040C0, false, 40, 60, 100, 40, 160, 80);
         int[] now = s.now().px().clone();
         boolean fine = true;
         for (int c : now) {
            int a = c >>> 24;
            fine &= (c >> 16 & 255) <= a && (c >> 8 & 255) <= a && (c & 255) <= a;
         }

         boolean drew = !Arrays.equals(was, now);
         s.undo();
         boolean back = Arrays.equals(was, s.now().px());
         s.redo();
         boolean again = Arrays.equals(now, s.now().px());
         if (!fine || !drew || !back || !again) {
            check("the brush " + b.name + ": colors " + fine + ", draws " + drew + ", undo " + back + ", redo " + again, false);
         }
      }

      check(Brush.ALL.size() + " brushes", Brush.ALL.stream().map(b -> b.name).distinct().count() == Brush.ALL.size());
      Sheet s = sheet(160, 120);
      stroke(s, Brush.of("Felt Tip"), 20.0F, 0xC02040, false, 30, 30, 120, 90);
      for (Filter f : Filter.ALL) {
         int[] was = s.now().px().clone();
         float[] low = f.first();
         float[] high = f.first();
         for (int i = 0; i < low.length; i++) {
            low[i] = f.curves() ? 0.0F : f.knobs.get(i).least();
            high[i] = f.curves() ? 255.0F : f.knobs.get(i).most();
         }

         boolean ok = true;
         try {
            for (float[] k : new float[][]{f.first(), low, high}) {
               for (int c : f.on(s.now().px(), 160, 120, k, 0x3366CC, null)) {
                  int a = c >>> 24;
                  ok &= (c >> 16 & 255) <= a && (c >> 8 & 255) <= a && (c & 255) <= a;
               }
            }
         } catch (RuntimeException e) {
            e.printStackTrace(System.out);
            ok = false;
         }

         if (!ok || !Arrays.equals(was, s.now().px())) {
            check("the filter " + f.name, false);
         }
      }

      check(Filter.ALL.size() + " filters", true);
      // A stroke over itself is not darker than it may be.
      Brush b = Brush.of("Felt Tip").copy();
      b.opacity = 0.5F;
      s = sheet(100, 60);
      stroke(s, b, 20.0F, 0, false, 20, 30, 80, 30, 20, 30);
      check("one stroke is as clear as it is set", Math.abs((s.now().px()[30 * 100 + 50] >>> 24) - 128) <= 1);
      stroke(s, Brush.of("Felt Tip"), 20.0F, 0, true, 20, 30, 80, 30);
      check("the eraser takes all", s.now().px()[30 * 100 + 50] == 0);

      byte[] m = Flood.area(ring(s = sheet(100, 100), 0), 100, 100, 50, 50, 10, 0);
      check("the bucket stays inside", m[50 * 100 + 50] != 0 && m[2 * 100 + 2] == 0);
      m = Flood.area(ring(s, 3), 100, 100, 50, 50, 10, 0);
      check("it runs out of a hole", m[2 * 100 + 2] != 0);
      m = Flood.area(ring(s, 3), 100, 100, 50, 50, 10, 3);
      check("unless holes are closed", m[50 * 100 + 50] != 0 && m[2 * 100 + 2] == 0);

      // Lifted, moved there and back: the same.
      s = sheet(120, 120);
      stroke(s, Brush.of("Ink Pen"), 14.0F, 0x226688, false, 30, 30, 90, 80);
      int[] was = s.now().px().clone();
      Floating f = Floating.lift(s);
      f.at = shifted(f.copy(), 11, 5);
      f.show();
      boolean other = !Arrays.equals(was, s.now().px());
      f.at = shifted(f.copy(), -11, -5);
      f.show();
      check("what is moved stays sharp", other && Arrays.equals(was, s.now().px()));
      f.turn(1.0);
      f.show();
      s.redraw(f.tiles.restore());
      check("a move that is given up", Arrays.equals(was, s.now().px()));

      for (Figure g : Figure.values()) {
         java.util.List<float[]> free = java.util.List.of(new float[]{20, 20}, new float[]{80, 30}, new float[]{50, 90});
         check("the shape " + g.title, !Figure.trace(g.shape(20, 20, 90, 80, free)).isEmpty());
      }
   }

   private static int[] seen(Sheet s) {
      s.redraw();
      return Layer.pixels(s.whole(false)).clone();
   }

   private static int apart(int[] a, int[] b) {
      int most = a.length == b.length ? 0 : 999;
      for (int i = 0; i < Math.min(a.length, b.length); i++) {
         for (int k = 0; k < 32; k += 8) {
            most = Math.max(most, Math.abs((a[i] >>> k & 255) - (b[i] >>> k & 255)));
         }
      }

      return most;
   }

   private static String state(Sheet s) {
      StringBuilder b = new StringBuilder().append(s.at).append(s.onMask);
      for (Layer l : s.layers) {
         b.append('|').append(l.look.name).append(' ').append(l.look.folder).append(' ').append(l.look.visible).append(l.look.mask != null);
      }

      s.folders.forEach(f -> b.append('/').append(f.id).append(f.name).append(f.opacity).append(f.visible));
      return b.append(Arrays.hashCode(seen(s))).toString();
   }

   private static void layers() throws Exception {
      // A mask hides, the eraser shows again, and it goes with the layer.
      Sheet s = sheet(200, 120);
      Brush pen = Brush.of("Felt Tip");
      Arrays.fill(s.now().px(), 0xFF2040C0);
      s.redraw();
      int[] full = seen(s);
      s.mask();
      check("a new mask hides nothing", s.masking() && apart(full, seen(s)) == 0);
      stroke(s, pen, 30.0F, 0xFF0000, false, 40, 60, 160, 60);
      check("what is drawn on it is hidden", seen(s)[60 * 200 + 100] == 0xFFFFFFFF && seen(s)[10 * 200 + 10] == 0xFF2040C0 && s.layer().px()[60 * 200 + 100] == 0xFF2040C0);
      int[] cut = seen(s);
      stroke(s, pen, 40.0F, 0, true, 30, 60, 170, 60);
      check("rubbed out it is seen again", apart(full, seen(s)) == 0);
      s.undo();
      check("undo on a mask", apart(cut, seen(s)) == 0);
      s.onMask = false;
      s.undo();
      check("undo goes back to the mask it was on", s.onMask && apart(full, seen(s)) == 0);
      s.redo();
      s.turnMask();
      check("turned over", seen(s)[60 * 200 + 100] == 0xFF2040C0 && seen(s)[10 * 200 + 10] == 0xFFFFFFFF);
      s.undo();
      s.unmask(true);
      check("applied it looks the same", s.layer().look.mask == null && apart(cut, seen(s)) <= 1);
      s.undo();
      s.unmask(false);
      check("taken away all is seen", apart(full, seen(s)) == 0);

      // A folder is as clear as it is set, all of it at once.
      s = sheet(100, 100);
      s.add(new Layer(100, 100, "2"), 1);
      Arrays.fill(s.now().px(), 0xFFFF0000);
      Sheet.Folder f = s.fold("F");
      s.add(new Layer(100, 100, "3"), 2);
      Arrays.fill(s.now().px(), 0xFF0000FF);
      check("a new layer lies in the same folder", s.layer().look.folder == f.id && s.folders.size() == 1);
      s.folder(f.id).opacity = 50;
      int c = seen(s)[500];
      check("half of a folder", Math.abs((c >> 16 & 255) - 128) <= 2 && Math.abs((c & 255) - 255) <= 1);
      int[] was = seen(s);
      s.merge(s.folder(f.id));
      check("a folder made one layer", s.layers.size() == 2 && s.folders.isEmpty() && apart(was, seen(s)) <= 1);
      s.undo();
      s.folder(f.id).visible = false;
      check("a hidden folder", seen(s)[500] == 0xFFFFFFFF);

      // Anything in any order: folders stay whole, and the way back leads back.
      java.util.Random q = new java.util.Random(5);
      boolean whole = true;
      boolean back = true;
      for (int run = 0; run < 60; run++) {
         s = sheet(40, 30);
         java.util.List<String> states = new java.util.ArrayList<>();
         for (int i = 0; i < 40; i++) {
            String before = state(s);
            int steps = s.steps();
            Sheet.Folder any = s.folders.isEmpty() ? null : s.folders.get(q.nextInt(s.folders.size()));
            s.at = s.steps() == steps && q.nextInt(4) == 0 ? q.nextInt(s.layers.size()) : s.at;
            before = state(s);
            boolean room = s.count() + 2 < s.most();
            switch (q.nextInt(15)) {
               case 0, 1, 2 -> {
                  if (room) {
                     Layer l = new Layer(40, 30, "n" + i);
                     Arrays.fill(l.px(), 100, 700, 0xFF000000 | q.nextInt(0x1000000));
                     s.add(l, s.at + 1);
                  }
               }
               case 3 -> s.remove();
               case 4, 5 -> s.move(1);
               case 6, 7 -> s.move(-1);
               case 8 -> {
                  if (s.layer().look.folder == 0) {
                     s.fold("f" + i);
                  } else {
                     s.out();
                  }
               }
               case 9 -> {
                  if (any != null) {
                     s.move(any, q.nextBoolean() ? 1 : -1);
                  }
               }
               case 10 -> {
                  if (any != null && q.nextInt(3) == 0) {
                     s.remove(any);
                  }
               }
               case 11 -> {
                  if (any != null && q.nextInt(3) == 0) {
                     s.unfold(any);
                  }
               }
               case 12 -> {
                  if (any != null && q.nextInt(3) == 0) {
                     s.merge(any);
                  }
               }
               case 13 -> s.mergeDown();
               default -> {
                  if (room && s.layer().look.mask == null) {
                     s.mask();
                     stroke(s, pen, 9.0F, 0, false, 5, 15, 35, 15);
                  }
               }
            }

            java.util.Set<Integer> done = new java.util.HashSet<>();
            int last = 0;
            for (Layer l : s.layers) {
               int id = l.look.folder;
               whole &= id == 0 || s.folder(id) != null && (id == last || done.add(id));
               last = id;
            }

            whole &= s.at >= 0 && s.at < s.layers.size() && s.folders.size() == done.size();
            if (s.steps() == steps + 1) {
               states.add(before);
            } else if (s.steps() != steps) {
               states.clear();
            }
         }

         for (int i = states.size() - 1; i >= 0 && s.undo(); i--) {
            back &= plain(state(s)).equals(plain(states.get(i)));
         }
      }

      check("folders stay whole", whole);
      check("and every step leads back", back);

      // Curves
      Curve v = new Curve(0, 0, 1, 1);
      float[] t = new float[256];
      v.table(t, 0);
      boolean even = true;
      for (int i = 0; i < 256; i++) {
         even &= Math.abs(t[i] - i) < 0.01F;
      }

      check("a straight curve changes nothing", even && Arrays.equals(full, Filter.ALL.stream().filter(Filter::curves).findFirst().orElseThrow().on(full, 200, 120, Filter.ALL.stream().filter(Filter::curves).findFirst().orElseThrow().first(), 0, null)));
      int i = v.take(0.3F, 0.6F, 0.05F);
      v.move(i, 0.3F, 0.7F);
      v.take(0.6F, 0.72F, 0.05F);
      v.table(t, 0);
      boolean up = true;
      for (int n = 1; n < 256; n++) {
         up &= t[n] >= t[n - 1] - 0.01F;
      }

      check("a curve goes through its points and never beyond", i == 1 && Math.abs(t[76] - 178.5F) < 2.0F && up);
      v.move(1, 0.9F, 2.0F);
      check("a point stays between its neighbors", v.points.get(1)[0] < v.points.get(2)[0] && v.points.get(1)[1] == 1.0F);

      // How hard the pen presses.
      int[] light = pressed(0.15F);
      int[] hard = pressed(1.0F);
      int[] mouse = pressed(-1.0F);
      check("a pen that is pressed harder draws wider: " + light[0] + " and " + hard[0], light[0] * 2 < hard[0] && hard[0] >= mouse[0] - 1);
      check("and stronger", light[1] < hard[1]);
      Pen.want();
      Pen.frame();
      check("without a pen it is a mouse", Pen.force() == Pen.NONE && !Pen.rubs());
      Pen.stop();

      // What is written stays writable, until somebody draws on it.
      Words w = new Words();
      w.text = "สวัสดี";
      w.at = new float[][]{{10, 10}, {90, 10}, {90, 40}, {10, 40}};
      s = sheet(100, 100);
      Tiles all = new Tiles(s.now());
      all.all();
      s.now().px()[50] = 0xFF000000;
      s.done(all, w, null);
      s.remake(200, 200, true, java.awt.geom.AffineTransform.getScaleInstance(2, 2));
      check("text grows with the picture", s.now().look.words.at[2][0] == 180.0F);
      s.undo();
      stroke(s, pen, 8.0F, 0, false, 20, 20, 40, 40);
      boolean gone = s.now().look.words == null;
      s.undo();
      check("drawn on it is a picture, and undo makes it text again", gone && s.now().look.words == w);
   }

   /** What is chosen and the mask that is drawn on are not part of the steps. */
   private static String plain(String s) {
      return s.replaceFirst("^\\d+(true|false)", "");
   }

   /** How wide and how dark a line is in its middle. */
   private static int[] pressed(float force) {
      Sheet s = sheet(200, 100);
      Brush b = Brush.of("Felt Tip").copy();
      Stroke k = new Stroke(s, b, new Guide(), 30.0F, 1.0F, 0, false, 1L);
      k.pen(0.85F, 0.5F);
      k.force(force);
      s.redraw(k.down(20, 50));
      for (int x = 25; x <= 180; x += 5) {
         k.force(force);
         s.redraw(k.move(x, 50, 1.0F));
      }

      s.redraw(k.up(1.0F));
      int wide = 0;
      for (int y = 0; y < 100; y++) {
         wide += s.now().px()[y * 200 + 100] >>> 24 > 20 ? 1 : 0;
      }

      return new int[]{wide, s.now().px()[50 * 200 + 100] >>> 24};
   }

   private static void touched() throws Exception {
      os = Offline.phone();
      os.setInstalled("atelier", true);
      os.openApp("atelier");
      app = Offline.app(os);
      Offline.run(os, 1.2);
      tap(PhoneOS.W - 43, 123);
      tap(80, 260);
      Offline.run(os, 0.4);
      Editor e = editor();
      Sheet s = e.sheet;
      e.use(Brush.of("Ink Pen"));
      e.color(0x2F86FF);
      for (int i = 0; i <= 20; i++) {
         os.pen(i / 20.0F, false);
         if (i == 0) {
            app.press(60, 300, os);
         } else {
            app.drag(60 + i * 20, 300 + (i % 2) * 2, os);
         }
      }

      app.release(460, 300, os);
      os.pen(-1.0F, false);
      pull(60, 360, 460, 360);
      shot("21-pen");
      e.sheet.add(new Layer(s.w, s.h, "2"), 1);
      e.take(Editor.Tool.SHAPE);
      e.figure = Figure.STAR;
      e.filled = true;
      e.color(0xFF8A2B);
      pull(150, 420, 380, 640);
      s.mask();
      e.take(Editor.Tool.BRUSH);
      e.use(Brush.of("Airbrush"));
      e.hand().size = 120.0F;
      pull(150, 600, 380, 600);
      shot("22-mask");
      s.fold("ดาว");
      s.onMask = false;
      s.add(new Layer(s.w, s.h, "3"), 2);

      // Written, moved, drawn over, and written anew.
      e.sheet.at = 0;
      e.take(Editor.Tool.TEXT);
      Offline.run(os, 0.3);
      java.lang.reflect.Field f = Editor.class.getDeclaredField("words");
      f.setAccessible(true);
      check("it asks for the text", f.get(e) == null);
      os.back();
      Offline.run(os, 0.4);
      Words w = new Words();
      w.text = "สวัสดี OSS";
      w.color = 0xE8557A;
      w.second = 0xFFFFFF;
      w.thick = true;
      w.at = new float[][]{{200, 1000}, {800, 1000}, {800, 1200}, {200, 1200}};
      Layer l = new Layer(s.w, s.h, "4");
      l.look.words = w;
      s.add(l, 1);
      e.rewriteLayer();
      check("the text is taken up again", "สวัสดี OSS".equals(f.get(e)));
      java.lang.reflect.Method on = Editor.class.getDeclaredMethod("toScreen", float.class, float.class);
      on.setAccessible(true);
      float[] mid = (float[])on.invoke(e, 500.0F, 1100.0F);
      pull(mid[0], mid[1], mid[0], mid[1] + 12);
      shot("23-text");
      e.endFloating();
      check("and laid down as text", s.layer().look.words != null && s.layer().look.words.text.equals("สวัสดี OSS") && !s.layer().empty());
      int[] laid = s.layer().px().clone();
      e.take(Editor.Tool.MOVE);
      pull(mid[0], mid[1] + 12, mid[0] + 20, mid[1] - 30);
      e.endFloating();
      check("moved it is still text", s.layer().look.words != null && !Arrays.equals(laid, s.layer().px()));
      e.undo();
      check("moved back", Arrays.equals(laid, s.layer().px()));
      Panels p = e.panels;
      p.show(Panels.Kind.LAYERS);
      shot("24-layers");
      s.at = s.layers.size() - 2;
      s.onMask = s.layer().look.mask != null;
      shot("25-folder");
      p.close();
      s.onMask = false;
      s.at = 0;
      p.show(Panels.Kind.TUNE);
      shot("26-tune");
      p.close();
      int[] before = s.layer().px().clone();
      java.lang.reflect.Method m = Panels.class.getDeclaredMethod("begin", Filter.class);
      m.setAccessible(true);
      m.invoke(p, Filter.ALL.stream().filter(Filter::curves).findFirst().orElseThrow());
      Offline.run(os, 0.6);
      float top = 1092 - 506 + 62 + 4 + 48 + 4;
      pull(150, top + 170, 130, top + 90);
      Offline.run(os, 1.0);
      shot("27-curves");
      check("the curve is pulled", ((Curve[])Offline.get(p, "curves"))[0].points.size() == 3);
      p.close();
      check("given up, all is as it was", Arrays.equals(before, s.layer().px()));
      // Turned while drawing.
      e.take(Editor.Tool.BRUSH);
      e.use(Brush.of("Ink Pen"));
      e.held(dev.ossphone.os.Keys.of('T'), true);
      pull(460, 500, 400, 750, 270, 800);
      e.held(dev.ossphone.os.Keys.of('T'), false);
      double a = (Double)Offline.get(e, "turn");
      int steps = s.steps();
      pull(200, 400, 360, 400);
      check("turned with the key held, then drawn: " + Math.round(Math.toDegrees(a)) + "°", a > 0.5 && s.steps() == steps + 1);
      shot("28-turned");
      // Sideways the panels stand at the right.
      e.turnTo(0.0);
      os.setLandscape(true);
      Offline.run(os, 1.2);
      s.at = s.layers.size() - 2;
      p.show(Panels.Kind.LAYERS);
      shot("29-wide-layers");
      p.close();
      s.at = 0;
      m.invoke(p, Filter.ALL.stream().filter(Filter::curves).findFirst().orElseThrow());
      shot("30-wide-curves");
      p.close();
      p.show(Panels.Kind.TUNE);
      shot("31-wide-tune");
      p.close();
   }

   private static float[][] shifted(float[][] at, float x, float y) {
      for (float[] p : at) {
         p[0] += x;
         p[1] += y;
      }

      return at;
   }

   /** A box of a line, with a hole of so many pixels. */
   private static int[] ring(Sheet s, int hole) {
      int[] px = new int[10000];
      for (int i = 20; i <= 80; i++) {
         for (int t = 0; t < 3; t++) {
            px[(20 + t) * 100 + i] = px[(78 + t) * 100 + i] = px[i * 100 + 20 + t] = px[i * 100 + 78 + t] = 0xFF000000;
         }
      }

      for (int i = 0; i < hole; i++) {
         for (int t = 0; t < 3; t++) {
            px[(50 + i) * 100 + 78 + t] = 0;
         }
      }

      return px;
   }

   private static void files() throws Exception {
      Book book = new Book();
      Sheet s = sheet(300, 200);
      stroke(s, Brush.of("Watercolor"), 40.0F, 0x3388CC, false, 50, 50, 240, 150);
      Layer l = new Layer(300, 200, "Glanz");
      l.look.mode = Blend.Mode.SCREEN;
      l.look.opacity = 60;
      l.look.clip = true;
      s.add(l, 1);
      stroke(s, Brush.of("Glow"), 40.0F, 0xFFCC22, false, 100, 50, 200, 150);
      s.fold("Mappe").opacity = 70;
      s.folder(1).open = false;
      s.mask();
      stroke(s, Brush.of("Ink Pen"), 20.0F, 0, false, 60, 60, 200, 100);
      s.onMask = false;
      s.layers.get(0).look.words = new Words();
      s.layers.get(0).look.words.text = "หนึ่ง";
      s.layers.get(0).look.words.at = new float[][]{{1, 2}, {3, 2}, {3, 4}, {1, 4}};
      Book.Entry e = new Book.Entry(book.id(), "ภาพแรก", 300, 200);
      Book.Film film = new Book.Film();
      film.step(s);
      java.util.concurrent.CompletableFuture<Boolean> done = new java.util.concurrent.CompletableFuture<>();
      dev.ossphone.os.Aside.later(() -> null).join();
      book.save(e, s, film, done::complete);
      check("written", done.get());
      Sheet r = book.load(e.id);
      check("read again as it was", r.layers.size() == 2 && Arrays.equals(r.layers.get(0).px(), s.layers.get(0).px()) && Arrays.equals(r.layers.get(1).px(), s.layers.get(1).px()) && r.layers.get(1).look.mode == Blend.Mode.SCREEN && r.layers.get(1).look.opacity == 60 && r.layers.get(1).look.clip && r.at == 1);
      check("with its folder, mask and text", r.folders.size() == 1 && r.folders.get(0).name.equals("Mappe") && r.folders.get(0).opacity == 70 && !r.folders.get(0).open && r.layers.get(1).look.folder == r.folders.get(0).id
         && r.layers.get(0).look.mask == null && Arrays.equals(r.layers.get(1).look.mask.px(), s.layers.get(1).look.mask.px()) && r.layers.get(0).look.words.text.equals("หนึ่ง") && r.layers.get(0).look.words.at[2][1] == 4.0F && apart(seen(s), seen(r)) == 0);
      check("how it was made as well", book.film(e.id).frames.size() == 1);
      book.rename(e.id, "Zwei");
      String copy = book.duplicate(e, "Drei");
      check("renamed and copied", book.list().size() == 2 && book.list().stream().anyMatch(x -> x.name.equals("Zwei")) && book.list().stream().anyMatch(x -> x.name.equals("Drei")) && Arrays.equals(book.load(copy).layers.get(0).px(), s.layers.get(0).px()));
      book.delete(copy);
      check("deleted", book.list().size() == 1);
      book.putBack(copy);
      check("and put back", book.list().size() == 2);
      book.delete(copy);
      book.delete(e.id);
   }

   private static void shot(String name) throws Exception {
      Offline.run(os, 0.5);
      if (out != null) {
         Offline.save(Offline.draw(os, -1000.0F, -1000.0F), out, name);
      }
   }

   private static void tap(float x, float y) throws Exception {
      app.press(x, y, os);
      Offline.draw(os, -1000.0F, -1000.0F);
      app.release(x, y, os);
      Offline.draw(os, -1000.0F, -1000.0F);
   }

   private static void pull(float... xy) {
      app.press(xy[0], xy[1], os);
      for (int i = 2; i < xy.length; i += 2) {
         for (int n = 1; n <= 10; n++) {
            app.drag(xy[i - 2] + (xy[i] - xy[i - 2]) * n / 10.0F, xy[i - 1] + (xy[i + 1] - xy[i - 1]) * n / 10.0F, os);
         }
      }

      app.release(xy[xy.length - 2], xy[xy.length - 1], os);
   }

   private static Editor editor() throws Exception {
      return (Editor)Offline.get(app, "editor");
   }

   private static void fingers() throws Exception {
      os = Offline.phone();
      os.setInstalled("atelier", true);
      os.openApp("atelier");
      app = Offline.app(os);
      Offline.run(os, 1.2);
      shot("1-empty");
      tap(PhoneOS.W - 43, 123);
      shot("2-new");
      tap(80, 260);
      Offline.run(os, 0.4);
      check("a new drawing", editor() != null);
      Editor e = editor();
      int i = 0;
      for (String b : new String[]{"Ink Pen", "Pencil", "Watercolor", "Oil Paint", "Crayon", "Neon", "Petals", "Grass"}) {
         e.use(Brush.of(b));
         e.color(new int[]{0x1B1D23, 0x4A4E5A, 0x2F86FF, 0xE8557A, 0xFF8A2B, 0x22C8FF, 0xFF7FAE, 0x3FA650}[i]);
         float y = 290 + i * 46;
         pull(60, y, 180, y + 20, 300, y - 14, 450, y + 6);
         i++;
      }

      shot("3-strokes");
      Panels p = e.panels;
      for (Panels.Kind k : new Panels.Kind[]{Panels.Kind.TOOLS, Panels.Kind.BRUSHES, Panels.Kind.TUNE, Panels.Kind.COLOR, Panels.Kind.FIGURES, Panels.Kind.GUIDES, Panels.Kind.MORE, Panels.Kind.SIZE, Panels.Kind.MODES, Panels.Kind.FILTERS}) {
         p.show(k);
         Offline.run(os, k == Panels.Kind.BRUSHES ? 1.5 : 0.3);
         shot("4-" + k.name().toLowerCase(java.util.Locale.ROOT));
         p.close();
      }

      e.sheet.add(new Layer(e.sheet.w, e.sheet.h, "2"), 1);
      e.take(Editor.Tool.SHAPE);
      e.figure = Figure.STAR;
      e.filled = true;
      e.tone = Tone.DOTS;
      pull(300, 560, 440, 700);
      e.figure = Figure.BUBBLE;
      e.filled = false;
      e.use(Brush.of("Ink Pen"));
      pull(60, 560, 250, 720);
      shot("5-shapes");
      check("two shapes are two steps", e.sheet.undo() && e.sheet.undo() && e.sheet.now().empty() && e.sheet.redo() && e.sheet.redo());
      e.take(Editor.Tool.FILL);
      e.color(0xFFE08A);
      tap(150, 620);
      e.take(Editor.Tool.SELECT);
      pull(40, 540, 270, 540, 270, 740, 40, 740);
      shot("6-select");
      e.take(Editor.Tool.MOVE);
      pull(150, 620, 260, 400);
      shot("7-move");
      e.endFloating();
      p.show(Panels.Kind.LAYERS);
      shot("8-layers");
      p.close();
      e.filters();
      Offline.run(os, 0.4);
      tap(200, 1092 - 690 + 120);
      Offline.run(os, 1.0);
      shot("9-filter");
      tap(470, 1092 - 150 - 88 + 30);
      Offline.run(os, 0.5);
      check("the filter is done", !p.trying() && !p.open());
      e.guide.mirror = Guide.Mirror.KALEIDO;
      e.use(Brush.of("Neon"));
      e.color(0xA04BFF);
      pull(300, 420, 380, 380, 420, 480);
      shot("10-mirror");
      e.guide.mirror = Guide.Mirror.NONE;
      os.setLandscape(true);
      Offline.run(os, 1.2);
      shot("11-wide");
      p.show(Panels.Kind.COLOR);
      shot("12-wide-color");
      p.close();
      os.setLandscape(false);
      Offline.run(os, 1.0);
      app.back(os);
      Offline.run(os, 1.5);
      shot("13-gallery");
      check("back in the gallery", editor() == null);
      tap(120, 300);
      Offline.run(os, 1.5);
      check("opened again", editor() != null && editor().sheet.layers.size() == 2);
      if (out != null) {
         for (Brush.Group g : Brush.Group.values()) {
            int n = Brush.in(g).size();
            BufferedImage all = new BufferedImage(Samples.W + 150, n * 66, BufferedImage.TYPE_INT_RGB);
            Graphics2D q = all.createGraphics();
            q.setColor(Color.WHITE);
            q.fillRect(0, 0, all.getWidth(), all.getHeight());
            for (int k = 0; k < n; k++) {
               q.setColor(Color.BLACK);
               q.drawString(Brush.in(g).get(k).name, 8, k * 66 + 36);
               q.drawImage(Samples.make(Brush.in(g).get(k), false), 150, k * 66, null);
            }

            q.dispose();
            Offline.save(all, out, "b-" + g.name().toLowerCase(java.util.Locale.ROOT));
         }
      }
   }

   public static void main(String[] args) throws Exception {
      Offline.home();
      // The parts do not need each other: "engine", "layers", "touched", "files" or "fingers", or all of them without a word.
      String part = args.length > 0 ? args[0] : "";
      out = args.length > 1 ? new File(args[1]) : null;
      if (part.isEmpty() || part.equals("engine")) {
         engine();
      }

      if (part.isEmpty() || part.equals("layers")) {
         layers();
      }

      if (part.isEmpty() || part.equals("touched")) {
         touched();
      }

      if (part.isEmpty() || part.equals("files")) {
         files();
      }

      if (part.isEmpty() || part.equals("fingers")) {
         fingers();
      }

      System.out.println(bad == 0 ? "OK" : bad + " bad");
      System.exit(bad == 0 ? 0 : 1);
   }
}
