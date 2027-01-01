package dev.ossphone.cases;

import dev.ossphone.Offline;
import dev.ossphone.OssConfig;
import dev.ossphone.headphones.Fitting;
import dev.ossphone.headphones.HeadLook;
import dev.ossphone.headphones.Headphones;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;

/** The windows for the case and the headphones without the game: pressed, undone, kept. Arguments: a folder for pictures, a language. */
public final class WindowChecks {
   private static int bad;
   private static File to;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad += ok ? 0 : 1;
   }

   private interface Step {
      void go(double dt);
   }

   private static void run(Step frame, double seconds) throws Exception {
      for (long end = System.nanoTime() + (long)(seconds * 1.0E9); System.nanoTime() < end;) {
         frame.go(0.016);
         Thread.sleep(8L);
      }
   }

   private static void shoot(List<Pane> panes, Step frame, String name) throws Exception {
      run(frame, 0.7);
      if (to == null) {
         return;
      }

      BufferedImage out = new BufferedImage(1600, 940, BufferedImage.TYPE_INT_RGB);
      java.awt.Graphics2D g = out.createGraphics();
      g.setColor(new java.awt.Color(0x5B6B7C));
      g.fillRect(0, 0, 1600, 940);
      for (Pane p : panes) {
         while (p.take() != null) {
         }

         p.dirty = true;
         frame.go(0.0);
         Pane.Frame f = null;
         for (int i = 0; i < 200 && f == null; i++) {
            Thread.sleep(10L);
            f = p.take();
         }

         if (f == null) {
            check(name + ": was painted", false);
            continue;
         }

         BufferedImage one = new BufferedImage(f.w, f.h, BufferedImage.TYPE_INT_ARGB);
         for (int i = 0; i < f.px.length; i++) {
            int v = f.px[i];
            one.setRGB(i % f.w, i / f.w, v & 0xFF00FF00 | (v & 0xFF) << 16 | v >>> 16 & 0xFF);
         }

         float s = ToolWindow.scaleFor(1600, 940);
         g.drawImage(one, Math.round(p.x * s), Math.round(p.y * s), null);
      }

      g.dispose();
      Offline.save(out, to, name);
   }

   private static void click(Fitting f, String id) throws Exception {
      float[] at = f.find(id);
      for (int i = 0; i < 12 && at == null; i++) {
         // Further down in the list.
         f.wheel(f.width() - 60.0F, 500.0F, -2.0);
         run(f::frame, 0.05);
         at = f.find(id);
      }

      if (at == null) {
         check("there is \"" + id + "\" to press", false);
         return;
      }

      f.press(at[0], at[1]);
      f.release(at[0], at[1]);
      run(f::frame, 0.45);
   }

   private static void click(Decorator d, String id) throws Exception {
      float[] at = d.find(id);
      if (at == null) {
         check("there is \"" + id + "\" to press", false);
         return;
      }

      d.press(at[0], at[1]);
      d.release(at[0], at[1]);
      run(d::frame, 0.45);
   }

   public static void main(String[] a) throws Exception {
      Offline.home();
      to = a.length > 0 ? new File(a[0]) : null;
      if (a.length > 1) {
         OssConfig.get().setLanguage(a[1]);
         dev.ossphone.os.Lang.use(a[1]);
      }

      String only = a.length > 2 ? a[2] : "";
      if (!only.equals("cases")) {
         looks();
         headphones();
      }

      if (!only.equals("head")) {
         cases();
      }

      System.out.println(bad == 0 ? "ALL PASS" : bad + " FAILED");
      System.exit(bad == 0 ? 0 : 1);
   }

   private static void looks() {
      Look l = new Look();
      String plain = l.write();
      check("without a pattern a look is written as before", plain.split(";", -1).length == 19);
      for (String id : Patterns.NAMES.keySet()) {
         l.style = 's';
         l.pattern = id;
         l.ink = 0x123456;
         Look q = Look.read(l.write());
         BufferedImage one = Art.canvas(128, 256);
         Art.bake(l, true, one);
         long seen = java.util.Arrays.stream(one.getRGB(0, 0, 128, 256, null, 0, 128)).filter(v -> v >>> 24 > 60).count();
         check(id + " comes back, is printed, and others see it", q != null && q.pattern.equals(id) && q.ink == 0x123456 && seen > 1200 && Outside.of(l.told()).stickers() != null
            && Dress.of(l, null, 128).on != null);
      }

      check("an unknown pattern is none", Look.read(plain + ";zebra;ffffff").pattern.isEmpty());
      Look b = l.copy();
      b.ink = 0xFF0000;
      check("another color is another picture", Dress.of(b, Dress.of(l, null, 128), 128).on != Dress.of(l, null, 128).on);
      l.style = 'n';
      check("without a case there is no print", !Art.any(l, true));
   }

   private static void headphones() throws Exception {
      HeadLook look = Headphones.look();
      Fitting f = new Fitting();
      f.size(1600, 940);
      f.frame(0.0);
      shoot(f.panes(), f::frame, "head-none");
      for (int i = 1; i < 4; i++) {
         click(f, "kind" + i);
         check("kind " + i + " is worn", look.kind.equals(HeadLook.KINDS[i]));
         shoot(f.panes(), f::frame, "head-" + look.kind);
      }

      int was = look.over.left.bud;
      click(f, "set 2");
      check("a set of colors is put on", look.over.left.bud != was && look.over.right.bud == look.over.left.bud);
      click(f, "save");
      check("it is kept", look.saved.size() == 1);
      click(f, "set 3");
      int third = look.over.left.bud;
      click(f, "undo");
      check("undo takes back one step", look.over.left.bud != third && look.over.left.bud != was);
      click(f, "undo");
      check("and one more", look.over.left.bud == was && look.saved.size() == 1);
      click(f, "redo");
      click(f, "redo");
      check("redo does it again", look.over.left.bud == third && f.find("redo") == null);
      click(f, "kind1");
      click(f, "saved 0");
      check("a kept look brings its kind", look.over() && look.over.left.bud != third);
      click(f, "toggle Engraved logo");
      check("the logo goes", !look.marked());
      click(f, "undo");
      check("and comes back", look.marked());
      click(f, "fold colors");
      run(f::frame, 0.5);
      shoot(f.panes(), f::frame, "head-colors");
      check("the colors of each part unfold", f.find("toggle Lock the pair") != null || f.find("ear0") != null);
      click(f, "tab fit");
      shoot(f.panes(), f::frame, "head-fit");
      click(f, "fold fit");
      float up = look.over.left.up;
      f.key(1, 0);
      f.key(1, 0);
      f.key(1, 0);
      check("arrow keys move the cup", look.over.left.up > up || look.over.left.up == look.limits("up")[1]);
      f.undo(false);
      check("some keys in a row are one step", look.over.left.up == up);
      shoot(f.panes(), f::frame, "head-fine");
      click(f, "tab phone");
      click(f, "spot back");
      check("the phone goes on the back", look.phone.spot.equals("back"));
      f.undo(false);
      check("which can be undone", !look.phone.spot.equals("back"));
      shoot(f.panes(), f::frame, "head-phone");
      for (int i = 0; i < 12; i++) {
         look.stiff = i / 20.0F;
         if (f.find("tab colors") != null) {
            click(f, "tab colors");
            f.wheel(f.width() - 60.0F, 300.0F, 60.0);
         }

         if (f.find("save") != null) {
            click(f, "save");
         }
      }

      check("no more than " + HeadLook.MAX_SAVED + " are kept", look.saved.size() == HeadLook.MAX_SAVED);
      String file = new com.google.gson.Gson().toJson(look);
      HeadLook back = new com.google.gson.Gson().fromJson(file, HeadLook.class).fixed();
      check("they come back from the file", back.saved.equals(look.saved) && back.kind.equals(look.kind));
      HeadLook old = new com.google.gson.Gson().fromJson("{\"kind\":\"in\",\"saved\":[null,\"nonsense\",\"in,1\"]}", HeadLook.class).fixed();
      check("nonsense in the file is left out", old.saved.isEmpty() && old.kind.equals("in"));
      f.close();
   }

   private static void cases() throws Exception {
      Decorator d = new Decorator();
      d.size(1600, 940);
      click(d, "style s");
      click(d, "pattern hearts");
      check("a pattern is printed on the case", d.look().pattern.equals("hearts") && Cases.get().look().patterned());
      shoot(d.panes(), d::frame, "case");
      d.wheel(d.width() - 60.0F, 300.0F, -30.0, 0.0);
      shoot(d.panes(), d::frame, "case-down");
      d.undo(false);
      check("undo takes it off", d.look().pattern.isEmpty());
      d.undo(true);
      click(d, "tab strap");
      click(d, "strap pearls");
      shoot(d.panes(), d::frame, "case-strap");
      click(d, "tab looks");
      click(d, "look ready 6");
      check("a ready look has its print", d.look().patterned());
      shoot(d.panes(), d::frame, "case-looks");
      d.wheel(d.width() - 60.0F, 300.0F, -40.0, 0.0);
      shoot(d.panes(), d::frame, "case-printed");
      for (int i = 0; i < 40; i++) {
         click(d, "dock Mix it up", 0.01);
         if (Look.read(d.look().write()) == null) {
            check("mixed looks can be read", false);
         }
      }

      d.close();
      Cases.get().settle();
   }

   private static void click(Decorator d, String id, double wait) throws Exception {
      float[] at = d.find(id);
      d.press(at[0], at[1]);
      d.release(at[0], at[1]);
      run(d::frame, wait);
   }
}
