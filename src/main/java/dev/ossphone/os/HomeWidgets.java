package dev.ossphone.os;

import dev.ossphone.music.MusicPlayer;
import dev.ossphone.os.apps.NotesApp;
import dev.ossphone.os.apps.WeatherApp;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.text.BreakIterator;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Draws the widgets. Each is painted once and then kept as a picture, until what it shows changes. */
final class HomeWidgets {
   static final List<String> FONTS = List.of("Regular", "Light", "Heavy", "Serif", "Mono", "Pixel");
   private static final Color RED = new Color(255, 93, 85);
   private static final Color HAND = new Color(255, 138, 31);
   private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);
   private static final Lang.Dates DAY = new Lang.Dates("EEEE");
   private static final Lang.Dates MONTH = new Lang.Dates("MMMM");
   private static final Lang.Dates DATE = new Lang.Dates("d MMMM");
   private static final Lang.Dates LONG = new Lang.Dates("EEEE, MMMM d");
   private static final int KEPT = 48;

   private record Key(int look, int w, int h, int live, int px) {
   }

   private static final Map<Key, BufferedImage> DONE = new LinkedHashMap<>(32, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<Key, BufferedImage> eldest) {
         return this.size() > KEPT;
      }
   };

   private HomeWidgets() {
   }

   static float width(int w) {
      return w * HomeGrid.PITCH_X - 38.67F;
   }

   static float height(int h) {
      return h == 1 ? PhoneOS.ICON : h * PhoneOS.ROW_PITCH - 41.3F;
   }

   /** Changes when it would show something else. */
   static int live(HomeLayout.Widget d) {
      return switch (d.type) {
         case "clock" -> d.face == 0 ? (int)(System.currentTimeMillis() / 1000L) : d.face == 1 ? (int)(System.currentTimeMillis() / 60000L) : Device.get().world().clock().hashCode();
         case "time" -> d.game ? Device.get().world().clock().hashCode() + (int)Device.get().world().day() : (int)(System.currentTimeMillis() / 60000L);
         case "calendar" -> LocalDate.now().hashCode();
         case "weather" -> {
            Device.World w = Device.get().world();
            yield ((w.biome().hashCode() * 31 + w.tempC()) * 31 + w.condition().hashCode()) * 31 + (int)(w.dayTicks() / 1000L) * 2 + (w.night() ? 1 : 0);
         }
         case "music" -> {
            MusicPlayer m = MusicPlayer.get();
            yield ((m.current() == null ? 0 : m.current().title.hashCode() * 31 + (int)m.time()) * 31 + (m.playing() ? 1 : 0)) * 31 + System.identityHashCode(m.cover());
         }
         case "notes" -> NotesApp.newest().hashCode();
         case "coords" -> {
            Device.World w = Device.get().world();
            yield ((w.x() * 31 + w.y()) * 31 + w.z()) * 31 + w.dimension().hashCode() + w.biome().hashCode();
         }
         default -> 0;
      };
   }

   /** With its top left corner at (x, y). */
   static void draw(Graphics2D g, PhoneOS os, HomeLayout.Widget d, int w, int h, float x, float y) {
      AffineTransform t = g.getTransform();
      double k = Math.hypot(t.getScaleX(), t.getShearY());
      float bw = width(w);
      float bh = height(h);
      int px = Math.max(1, (int)Math.ceil(bw * k));
      int py = Math.max(1, (int)Math.ceil(bh * k));
      Key key = new Key(d.hash(), w, h, live(d) * 31 + os.fonts.revision() + (d.text == null ? 0 : Emoji.made()), px);
      BufferedImage done;
      synchronized (DONE) {
         done = DONE.get(key);
      }

      if (done == null) {
         // Without its picture it is only for now.
         boolean whole = d.pic == null || HomePictures.get(d.pic.img) != null || HomePictures.missing(d.pic.img);
         done = paint(os, d, w, h, px, py, k);
         if (whole) {
            synchronized (DONE) {
               DONE.put(key, done);
            }
         }
      }

      if (t.getShearX() == 0.0 && t.getShearY() == 0.0) {
         g.setTransform(AffineTransform.getTranslateInstance(Math.round(t.getTranslateX() + x * k) - 1L, Math.round(t.getTranslateY() + y * k) - 1L));
         g.drawImage(done, 0, 0, null);
      } else {
         g.translate(x, y);
         g.scale(1.0 / k, 1.0 / k);
         g.drawImage(done, -1, -1, null);
      }

      g.setTransform(t);
   }

   private static BufferedImage paint(PhoneOS os, HomeLayout.Widget d, int w, int h, int px, int py, double k) {
      // With a clear edge around it: a turned picture has steps where it ends.
      BufferedImage out = new BufferedImage(px + 2, py + 2, BufferedImage.TYPE_INT_ARGB_PRE);
      Graphics2D g = out.createGraphics();
      Ui.quality(g);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      g.translate(1.0, 1.0);
      g.scale(k, k);
      float bw = width(w);
      float bh = height(h);
      if (d.op > 0.0F) {
         Color top;
         Color bottom;
         if (d.bg == null) {
            Device.World world = Device.get().world();
            top = WeatherLook.top(world);
            bottom = WeatherLook.bottom(world);
         } else {
            top = new Color(d.bg[0]);
            bottom = new Color(d.bg[1]);
         }

         g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, d.op));
         g.setPaint(new GradientPaint(0.0F, 0.0F, top, bw * 0.25F, bh, bottom));
         g.fill(new Rectangle2D.Float(0.0F, 0.0F, bw + 1.0F, bh + 1.0F));
         g.setComposite(AlphaComposite.SrcOver);
      }

      if (d.pic != null) {
         if (!HomePictures.draw(g, d.pic, bw, bh)) {
            g.setColor(new Color(120, 126, 140, 90));
            g.fill(new Rectangle2D.Float(0.0F, 0.0F, bw + 1.0F, bh + 1.0F));
         }
      }

      if (d.dim > 0.0F) {
         g.setColor(new Color(0.0F, 0.0F, 0.0F, d.dim));
         g.fill(new Rectangle2D.Float(0.0F, 0.0F, bw + 1.0F, bh + 1.0F));
      }

      Color ink = new Color(d.ink);
      switch (d.type) {
         case "clock" -> clock(g, os, d, ink, w, h, bw, bh);
         case "time" -> time(g, os, d, ink, h, bw, bh);
         case "calendar" -> calendar(g, os, ink, w, h, bw, bh);
         case "weather" -> weather(g, os, ink, w, h, bw, bh);
         case "music" -> music(g, os, ink, w, h, bw, bh);
         case "notes" -> notes(g, os, ink, h, bw, bh);
         case "coords" -> coords(g, os, ink, w, h, bw, bh);
         default -> {
         }
      }

      if (d.text != null) {
         words(g, os, d.text, bw, bh);
      }

      g.setComposite(AlphaComposite.DstIn);
      // Soft corners: a clip would leave steps.
      BufferedImage mask = new BufferedImage(px + 2, py + 2, BufferedImage.TYPE_INT_ARGB_PRE);
      Graphics2D m = mask.createGraphics();
      Ui.quality(m);
      m.translate(1.0, 1.0);
      m.scale(k, k);
      m.setColor(Color.WHITE);
      m.fill(Ui.round(0.0F, 0.0F, bw, bh, Math.min(d.rad, bh * 0.5F)));
      m.dispose();
      g.setTransform(new AffineTransform());
      g.drawImage(mask, 0, 0, null);
      g.dispose();
      return out;
   }

   private static Color soft(Color c) {
      return Ui.alpha(c, 170);
   }

   /** The largest of the letters, up to {@code size}, with which it is not wider. */
   private static Font fit(Graphics2D g, java.util.function.Function<Float, Font> font, float size, String s, float most) {
      float is = Ui.width(g, font.apply(size), s);
      return is <= most ? font.apply(size) : font.apply(Math.max(8.0F, (float)Math.floor(size * most / is)));
   }

   private static void clock(Graphics2D g, PhoneOS os, HomeLayout.Widget d, Color ink, int w, int h, float bw, float bh) {
      LocalDateTime now = LocalDateTime.now();
      if (d.face == 0 && h > 1) {
         float s = Math.min(bw, bh) - 26.0F;
         AffineTransform at = g.getTransform();
         g.translate(bw * 0.5F, bh * 0.5F);
         g.scale(s / 100.0, s / 100.0);
         for (int i = 0; i < 12; i++) {
            boolean big = i % 3 == 0;
            hand(g, i * 30, -45.0F, big ? -37.0F : -41.0F, big ? 3.0F : 1.5F, big ? ink : Ui.alpha(ink, 128));
         }

         hand(g, (now.getHour() % 12 + now.getMinute() / 60.0) * 30.0, 4.0F, -23.0F, 5.0F, ink);
         hand(g, (now.getMinute() + now.getSecond() / 60.0) * 6.0, 4.0F, -37.0F, 3.5F, ink);
         hand(g, now.getSecond() * 6.0, 7.0F, -40.0F, 1.3F, HAND);
         g.setColor(HAND);
         g.fill(new Ellipse2D.Float(-3.0F, -3.0F, 6.0F, 6.0F));
         g.setTransform(at);
         return;
      }

      boolean game = d.face == 2;
      Device.World world = game ? Device.get().world() : null;
      String t = game ? world.clock() : TIME.format(now);
      String day = game ? Lang.f("Day {}", world.day()) : DAY.format(now);
      String more = game ? world.night() ? "Night" : "Daytime" : DATE.format(now);
      if (h == 1) {
         Ui.text(g, os.fonts.bold(46.0F), ink, t, 26.0F, bh * 0.5F + 16.0F);
         Ui.right(g, os.fonts.semibold(19.0F), ink, day, bw - 26.0F, bh * 0.5F - 5.0F);
         Ui.right(g, os.fonts.semibold(19.0F), soft(ink), more, bw - 26.0F, bh * 0.5F + 21.0F);
         return;
      }

      Font f = fit(g, os.fonts::bold, w == 2 ? 66.0F : h == 4 ? 150.0F : 128.0F, t, bw - 30.0F);
      float up = f.getSize2D();
      Ui.center(g, f, ink, t, bw * 0.5F, bh * 0.5F + up * 0.2F);
      Font s = os.fonts.semibold(w == 2 ? 18.0F : 25.0F);
      Ui.center(g, s, ink, w == 2 ? day : day + ", " + more, bw * 0.5F, bh * 0.5F + up * 0.2F + (w == 2 ? 34.0F : 44.0F));
   }

   /** Large digits right on the wallpaper, as on the lock screen; how large, in which letters and where is the player's. */
   private static void time(Graphics2D g, PhoneOS os, HomeLayout.Widget d, Color ink, int h, float bw, float bh) {
      Device.World world = d.game ? Device.get().world() : null;
      LocalDateTime now = LocalDateTime.now();
      String t = d.game ? world.clock() : TIME.format(now);
      String date = d.day == 2 ? "" : d.game ? Lang.f("Day {}", world.day()) : LONG.format(now);
      boolean soft = d.op < 0.4F && d.pic == null;
      Font df = os.fonts.semibold(h == 1 ? 20.0F : 24.0F);
      if (h == 1) {
         // In one row: the date stands beside it.
         float dw = date.isEmpty() ? 0.0F : Ui.width(g, df, date) + 18.0F;
         Font f = fit(g, s -> digits(os, d.font, s, t), Math.min(76.0F, 58.0F * d.big), t, bw - 32.0F - dw);
         float tw = Ui.width(g, f, t);
         float x = side(d.align, 16.0F, bw - 32.0F, tw + dw);
         glow(g, f, ink, t, x, bh * 0.5F + f.getSize2D() * 0.365F, soft);
         glow(g, df, ink, date, x + tw + 18.0F, bh * 0.5F + 7.0F, soft);
         return;
      }

      String[] rows = d.face == 1 ? t.split(":") : new String[]{t};
      float forDate = date.isEmpty() ? 0.0F : 54.0F;
      float high = rows.length * 0.73F + (rows.length - 1) * 0.17F;
      float size = Math.min((d.face == 1 && h == 4 ? 210.0F : 118.0F) * d.big, (bh - 14.0F - forDate) / high);
      for (String s : rows) {
         size = Math.min(size, fit(g, z -> digits(os, d.font, z, t), size, s, bw - 24.0F).getSize2D());
      }

      float y = (bh - forDate - size * high) * 0.5F;
      if (d.day == 0 && !date.isEmpty()) {
         df = fit(g, os.fonts::semibold, 24.0F, date, bw - 24.0F);
         glow(g, df, ink, date, side(d.align, 12.0F, bw - 24.0F, Ui.width(g, df, date)), y + 18.0F, soft);
         y += forDate;
      }

      Font f = digits(os, d.font, size, t);
      for (String s : rows) {
         glow(g, f, ink, s, side(d.align, 12.0F, bw - 24.0F, Ui.width(g, f, s)), y + size * 0.73F, soft);
         y += size * 0.9F;
      }

      if (d.day == 1 && !date.isEmpty()) {
         df = fit(g, os.fonts::semibold, 24.0F, date, bw - 24.0F);
         glow(g, df, ink, date, side(d.align, 12.0F, bw - 24.0F, Ui.width(g, df, date)), y - size * 0.17F + 44.0F, soft);
      }
   }

   private static Font digits(PhoneOS os, String name, float size, String s) {
      return name.isEmpty() ? os.fonts.bold(size) : font(os, name, size, s);
   }

   private static float side(int align, float x, float room, float w) {
      return align == 0 ? x : align == 1 ? x + (room - w) * 0.5F : x + room - w;
   }

   /** With a soft shadow it can be read on any wallpaper. */
   private static void glow(Graphics2D g, Font f, Color ink, String s, float x, float y, boolean soft) {
      if (soft) {
         Ui.text(g, f, new Color(0, 0, 0, 46), s, x, y + 2.2F);
         Ui.text(g, f, new Color(0, 0, 0, 40), s, x - 1.0F, y + 1.4F);
         Ui.text(g, f, new Color(0, 0, 0, 40), s, x + 1.0F, y + 1.4F);
         Ui.text(g, f, new Color(0, 0, 0, 70), s, x, y + 1.0F);
      }

      Ui.text(g, f, ink, s, x, y);
   }

   private static void hand(Graphics2D g, double turn, float from, float to, float thick, Color c) {
      AffineTransform at = g.getTransform();
      g.rotate(Math.toRadians(turn));
      g.setStroke(new BasicStroke(thick, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.setColor(c);
      g.draw(new Line2D.Float(0.0F, from, 0.0F, to));
      g.setTransform(at);
   }

   private static void calendar(Graphics2D g, PhoneOS os, Color ink, int w, int h, float bw, float bh) {
      LocalDate now = LocalDate.now();
      if (h == 1) {
         Ui.text(g, os.fonts.bold(24.0F), ink, DAY.format(now), 26.0F, bh * 0.5F + 9.0F);
         Ui.right(g, os.fonts.semibold(22.0F), ink, DATE.format(now), bw - 26.0F, bh * 0.5F + 8.0F);
         return;
      }

      if (h == 4) {
         Ui.text(g, os.fonts.bold(30.0F), ink, MONTH.format(now) + " " + now.getYear(), 28.0F, 56.0F);
         month(g, os, ink, now, 20.0F, 78.0F, bw - 40.0F, bh - 96.0F, 21.0F);
         return;
      }

      float mid = bh * 0.5F;
      Ui.text(g, os.fonts.bold(19.0F), RED, DAY.format(now), 24.0F, mid - 50.0F);
      Ui.text(g, os.fonts.regular(88.0F), ink, String.valueOf(now.getDayOfMonth()), 18.0F, mid + 36.0F);
      Ui.text(g, os.fonts.regular(19.0F), soft(ink), MONTH.format(now), 24.0F, mid + 68.0F);
      if (w == 4) {
         month(g, os, ink, now, 158.0F, 14.0F, bw - 174.0F, bh - 26.0F, 14.5F);
      }
   }

   private static void month(Graphics2D g, PhoneOS os, Color ink, LocalDate now, float x, float y, float w, float h, float size) {
      Font f = os.fonts.semibold(size);
      int first = now.withDayOfMonth(1).getDayOfWeek().getValue() % 7;
      int rows = 1 + (first + now.lengthOfMonth() + 6) / 7;
      float cw = w / 7.0F;
      float ch = h / rows;
      for (int i = 0; i < 7; i++) {
         Ui.center(g, f, Ui.alpha(ink, 130), Lang.letter(i), x + (i + 0.5F) * cw, y + ch * 0.5F + size * 0.36F);
      }

      for (int d = 1; d <= now.lengthOfMonth(); d++) {
         int at = first + d - 1;
         float cx = x + (at % 7 + 0.5F) * cw;
         float cy = y + (at / 7 + 1.5F) * ch;
         boolean today = d == now.getDayOfMonth();
         if (today) {
            float r = Math.min(size * 0.92F, ch * 0.5F);
            g.setColor(RED);
            g.fill(new Ellipse2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F));
         }

         Ui.center(g, f, today ? Color.WHITE : ink, String.valueOf(d), cx, cy + size * 0.36F);
      }
   }

   private static void hours(Graphics2D g, PhoneOS os, Device.World w, Color ink, float bw, float y) {
      float cw = (bw - 32.0F) / 5.0F;
      for (int i = 0; i < 5; i++) {
         Device.World at = WeatherApp.in(w, i);
         float x = 16.0F + (i + 0.5F) * cw;
         Ui.center(g, os.fonts.semibold(16.0F), soft(ink), i == 0 ? "Now" : at.clock().substring(0, 2), x, y);
         WeatherLook.glyph(at).draw(g, x, y + 24.0F, 24.0F, sky(at, ink));
         Ui.center(g, os.fonts.bold(17.0F), ink, at.tempC() + "\u00b0", x, y + 57.0F);
      }
   }

   private static Color sky(Device.World w, Color ink) {
      return w.condition().equals("Clear") && !w.night() ? WeatherLook.glyphColor(w) : ink;
   }

   private static void weather(Graphics2D g, PhoneOS os, Color ink, int w, int h, float bw, float bh) {
      Device.World now = Device.get().world();
      String range = "H:" + (now.tempC() + 4) + "\u00b0  L:" + (now.tempC() - 6) + "\u00b0";
      Font place = os.fonts.semibold(19.0F);
      if (h == 1) {
         WeatherLook.glyph(now).draw(g, 48.0F, bh * 0.5F, 36.0F, sky(now, ink));
         Ui.text(g, os.fonts.bold(36.0F), ink, now.tempC() + "\u00b0", 82.0F, bh * 0.5F + 13.0F);
         Ui.right(g, place, ink, Ui.fit(g, place, now.biome(), 240.0F), bw - 24.0F, bh * 0.5F - 5.0F);
         Ui.right(g, os.fonts.regular(18.0F), soft(ink), WeatherLook.label(now), bw - 24.0F, bh * 0.5F + 20.0F);
         return;
      }

      String biome = Ui.fit(g, place, now.biome(), w == 2 ? 150.0F : 250.0F);
      Ui.text(g, place, ink, biome, 18.0F, 34.0F);
      Icons.LOCATION.draw(g, 26.0F + Ui.width(g, place, biome), 28.0F, 11.0F, ink);
      Ui.text(g, os.fonts.light(58.0F), ink, now.tempC() + "\u00b0", 14.0F, 94.0F);
      Font f = os.fonts.semibold(17.0F);
      if (w == 2) {
         WeatherLook.glyph(now).draw(g, 32.0F, 132.0F, 26.0F, sky(now, ink));
         Ui.text(g, f, ink, WeatherLook.label(now), 18.0F, 166.0F);
         Ui.text(g, f, ink, range, 18.0F, 188.0F);
         return;
      }

      WeatherLook.glyph(now).draw(g, bw - 34.0F, 28.0F, 26.0F, sky(now, ink));
      Ui.right(g, f, ink, WeatherLook.label(now), bw - 20.0F, 66.0F);
      Ui.right(g, f, ink, range, bw - 20.0F, 90.0F);
      if (h == 2) {
         hours(g, os, now, ink, bw, 128.0F);
         return;
      }

      hours(g, os, now, ink, bw, 146.0F);
      String[][] rows = {{"Game time", now.clock()}, {"Day", String.valueOf(now.day())}, {"Dimension", Lang.known(now.dimension())}, {"Position", now.x() + ", " + now.y() + ", " + now.z()}};
      for (int i = 0; i < rows.length; i++) {
         float y = 226.0F + i * 55.0F;
         g.setColor(Ui.alpha(ink, 60));
         g.fill(new Rectangle2D.Float(20.0F, y, bw - 40.0F, 1.0F));
         Ui.text(g, os.fonts.regular(20.0F), soft(ink), rows[i][0], 20.0F, y + 35.0F);
         Ui.right(g, os.fonts.semibold(20.0F), ink, rows[i][1], bw - 20.0F, y + 35.0F);
      }
   }

   /** The middle of the button that plays and pauses. */
   static float[] button(int w, int h) {
      return h == 1 ? new float[]{width(4) - 44.0F, height(1) * 0.5F} : w == 2 ? new float[]{width(2) - 42.0F, 56.0F} : h == 2 ? new float[]{218.0F, 162.0F} : new float[]{width(4) - 60.0F, 356.0F};
   }

   private static void music(Graphics2D g, PhoneOS os, Color ink, int w, int h, float bw, float bh) {
      MusicPlayer m = MusicPlayer.get();
      MusicPlayer.Song song = m.current();
      String title = song == null ? "Nothing playing" : song.title;
      String by = song == null ? "Open Music" : song.artist == null || song.artist.isBlank() ? "Unknown artist" : song.artist;
      Font tf = os.fonts.thaiBold(h == 4 ? 25.0F : 20.0F);
      Font bf = os.fonts.thai(h == 4 ? 20.0F : 16.0F);
      float cover = h == 1 ? 58.0F : w == 2 ? 76.0F : h == 2 ? 166.0F : 256.0F;
      float cx = h == 1 ? 13.0F : w == 2 ? 18.0F : h == 2 ? 20.0F : (bw - cover) * 0.5F;
      float cy = h == 1 ? (bh - cover) * 0.5F : w == 2 ? 18.0F : h == 2 ? 20.0F : 30.0F;
      cover(g, m.cover(), cx, cy, cover);
      float tx = h == 1 ? 86.0F : w == 2 ? 18.0F : h == 2 ? 206.0F : 36.0F;
      float ty = h == 1 ? bh * 0.5F - 3.0F : w == 2 ? 132.0F : h == 2 ? 58.0F : 342.0F;
      float room = h == 1 ? bw - 160.0F : w == 2 ? bw - 36.0F : h == 2 ? bw - 228.0F : bw - 150.0F;
      Ui.text(g, tf, ink, Ui.fit(g, tf, title, room), tx, ty);
      Ui.text(g, bf, soft(ink), Ui.fit(g, bf, by, room), tx, ty + (h == 4 ? 30.0F : 24.0F));
      if (h > 1) {
         float ly = w == 2 ? 180.0F : h == 2 ? 112.0F : 410.0F;
         float lw = h == 4 ? bw - 72.0F : room;
         double part = song == null || m.duration() <= 0.0 ? 0.0 : Math.min(1.0, m.time() / m.duration());
         g.setColor(Ui.alpha(ink, 80));
         g.fill(Ui.round(tx, ly, lw, 5.0F, 2.5F));
         g.setColor(ink);
         g.fill(Ui.round(tx, ly, (float)(lw * part), 5.0F, 2.5F));
      }

      if (song != null) {
         float[] b = button(w, h);
         if (m.playing()) {
            g.setColor(ink);
            g.fill(Ui.round(b[0] - 10.0F, b[1] - 12.0F, 7.0F, 24.0F, 2.5F));
            g.fill(Ui.round(b[0] + 3.0F, b[1] - 12.0F, 7.0F, 24.0F, 2.5F));
         } else {
            Icons.PLAY.draw(g, b[0], b[1], 28.0F, ink);
         }
      }
   }

   static void cover(Graphics2D g, BufferedImage p, float x, float y, float s) {
      Shape box = Ui.round(x, y, s, s, s * 0.16F);
      if (p != null) {
         Shape old = g.getClip();
         g.clip(box);
         float k = s / Math.min(p.getWidth(), p.getHeight());
         AffineTransform t = AffineTransform.getTranslateInstance(x + (s - p.getWidth() * k) * 0.5F, y + (s - p.getHeight() * k) * 0.5F);
         t.scale(k, k);
         g.drawImage(p, t, null);
         g.setClip(old);
         return;
      }

      g.setPaint(new java.awt.LinearGradientPaint(x, y, x + s, y + s, new float[]{0.0F, 0.6F, 1.0F}, new Color[]{new Color(255, 216, 107), new Color(242, 87, 124), new Color(107, 77, 224)}));
      g.fill(box);
      HomeSigns.draw(g, "note", x + s * 0.25F, y + s * 0.25F, s * 0.5F, Color.WHITE);
   }

   private static void notes(Graphics2D g, PhoneOS os, Color ink, int h, float bw, float bh) {
      String text = NotesApp.newest();
      String[] lines = text.isBlank() ? new String[]{"No notes yet"} : text.strip().lines().filter(l -> !l.isBlank()).limit(13L).toArray(String[]::new);
      Font f = os.fonts.thai(18.0F);
      if (h == 1) {
         dev.ossphone.note.Peek.line(g, os.fonts, os.fonts.thaiBold(21.0F), ink, soft(ink), lines[0], 24.0F, bh * 0.5F + 8.0F, bw - 48.0F);
         return;
      }

      dev.ossphone.note.Peek.line(g, os.fonts, os.fonts.thaiBold(21.0F), ink, soft(ink), lines[0], 20.0F, 40.0F, bw - 40.0F);
      int most = h == 4 ? 12 : 4;
      for (int i = 1; i < Math.min(lines.length, most + 1); i++) {
         float y = 56.0F + (i - 1) * 35.0F;
         g.setColor(Ui.alpha(ink, 48));
         g.fill(new Rectangle2D.Float(20.0F, y, bw - 40.0F, 1.0F));
         dev.ossphone.note.Peek.line(g, os.fonts, f, ink, soft(ink), lines[i], 20.0F, y + 25.0F, bw - 40.0F);
      }
   }

   private static void coords(Graphics2D g, PhoneOS os, Color ink, int w, int h, float bw, float bh) {
      Device.World at = Device.get().world();
      String[] names = {"X", "Y", "Z"};
      String[] v = {String.valueOf(at.x()), String.valueOf(at.y()), String.valueOf(at.z())};
      if (h == 1 || w == 4 && h == 2) {
         float size = h == 1 ? 25.0F : 42.0F;
         float base = h == 1 ? bh * 0.5F + 9.0F : 134.0F;
         float gap = size * 0.3F;
         float all = 0.0F;
         float[] ws = new float[3];
         Font nf;
         Font vf;
         do {
            nf = os.fonts.regular(size);
            vf = os.fonts.bold(size);
            all = 0.0F;
            for (int i = 0; i < 3; i++) {
               ws[i] = Ui.width(g, nf, names[i]) + gap + Ui.width(g, vf, v[i]);
               all += ws[i];
            }

            size--;
         } while (all > bw - 90.0F && size > 10.0F);

         float room = (bw - 52.0F - all) * 0.5F;
         float x = 26.0F;
         for (int i = 0; i < 3; i++) {
            Ui.text(g, nf, soft(ink), names[i], x, base);
            Ui.right(g, vf, ink, v[i], x + ws[i], base);
            x += ws[i] + room;
         }

         if (h == 2) {
            Font f = os.fonts.semibold(21.0F);
            Ui.center(g, f, soft(ink), Ui.fit(g, f, Lang.known(at.dimension()) + ", " + at.biome(), bw - 40.0F), bw * 0.5F, 68.0F);
         }

         return;
      }

      float size = h == 4 ? 62.0F : 32.0F;
      float left = h == 4 ? 60.0F : 22.0F;
      float top = h == 4 ? 104.0F : 42.0F;
      float step = h == 4 ? 92.0F : 42.0F;
      Font f = os.fonts.semibold(h == 4 ? 23.0F : 17.0F);
      Ui.text(g, f, soft(ink), Ui.fit(g, f, h == 4 ? Lang.known(at.dimension()) + ", " + at.biome() : Lang.known(at.dimension()), bw - left - 18.0F), left, top);
      for (int i = 0; i < 3; i++) {
         float y = top + (h == 4 ? 88.0F : 43.0F) + i * step;
         Ui.text(g, os.fonts.regular(size), soft(ink), names[i], left, y);
         Ui.text(g, fit(g, os.fonts::bold, size, v[i], bw - left - size * 1.1F - 12.0F), ink, v[i], left + size * 1.1F, y);
      }
   }

   // ------------------------------------------------------------ the player's text

   static Font font(PhoneOS os, String name, float size, String s) {
      Font f = switch (name) {
         case "Light" -> os.fonts.system().light(size);
         case "Heavy" -> os.fonts.system().bold(size);
         case "Serif" -> new Font(Font.SERIF, Font.BOLD, 12).deriveFont(size);
         case "Mono" -> new Font(Font.MONOSPACED, Font.BOLD, 12).deriveFont(size);
         case "Pixel" -> os.fonts.sample(true, size);
         default -> os.fonts.system().regular(size);
      };
      if (f == null) {
         f = os.fonts.system().bold(size);
      }

      if (name.equals("Pixel") && os.fonts.sample(true, size) != null) {
         // What it does not have is written in other letters one by one.
         return f;
      }

      return f.canDisplayUpTo(s) < 0 ? f : name.equals("Heavy") || name.equals("Serif") || name.equals("Mono") ? os.fonts.system().thaiBold(size) : os.fonts.system().thai(size);
   }

   /** Its lines, broken so that none is wider. */
   /** Its lines, broken so that none is wider. */
   static List<String> lines(Graphics2D g, Font f, String s, float most) {
      List<String> out = new ArrayList<>();
      for (String part : s.split("\\R", -1)) {
         if (Ui.width(g, f, part) <= most) {
            out.add(part);
            continue;
         }

         BreakIterator words = BreakIterator.getLineInstance(Locale.forLanguageTag("th"));
         words.setText(part);
         String line = "";
         int from = words.first();
         for (int to = words.next(); to != BreakIterator.DONE; from = to, to = words.next()) {
            String word = part.substring(from, to);
            if (!line.isEmpty() && Ui.width(g, f, (line + word).stripTrailing()) > most) {
               out.add(line.stripTrailing());
               line = "";
            }

            line += word;
            while (Ui.width(g, f, line.stripTrailing()) > most && line.codePointCount(0, line.length()) > 1) {
               int cut = line.length();
               while (cut > 1 && Ui.width(g, f, line.substring(0, cut)) > most) {
                  cut = line.offsetByCodePoints(cut, -1);
               }

               cut = Math.max(cut, line.offsetByCodePoints(0, 1));
               out.add(line.substring(0, cut));
               line = line.substring(cut);
            }
         }

         out.add(line.stripTrailing());
      }

      return out;
   }

   /** The box around the text: x, y, width, height. */
   static float[] box(Graphics2D g, PhoneOS os, HomeLayout.Words t, float bw) {
      Font f = font(os, t.font, t.size, t.s);
      float w = 20.0F;
      List<String> lines = lines(g, f, t.s, bw - 16.0F);
      for (String s : lines) {
         w = Math.max(w, Ui.width(g, f, s));
      }

      float h = lines.size() * t.size * 1.18F;
      return new float[]{t.x * bw - w * 0.5F, 0.0F, w, h};
   }

   private static void words(Graphics2D g, PhoneOS os, HomeLayout.Words t, float bw, float bh) {
      Font f = font(os, t.font, t.size, t.s);
      float[] b = box(g, os, t, bw);
      float y = t.y * bh - b[3] * 0.5F;
      Color c = new Color(t.color);
      for (String s : lines(g, f, t.s, bw - 16.0F)) {
         float x = t.align == 0 ? b[0] : t.align == 1 ? b[0] + (b[2] - Ui.width(g, f, s)) * 0.5F : b[0] + b[2] - Ui.width(g, f, s);
         Ui.text(g, f, c, s, x, y + t.size * 0.94F);
         y += t.size * 1.18F;
      }
   }
}
