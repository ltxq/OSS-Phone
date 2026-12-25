package dev.ossphone.os.apps;

import dev.ossphone.maps.Places;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import dev.ossphone.os.WeatherLook;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.util.List;

/** The weather in the game: where the player stands, and at the pins of Maps. */
public final class WeatherApp implements PhoneApp {
   private static final Color CARD = new Color(255, 255, 255, 34);
   private static final Color DIM = new Color(255, 255, 255, 150);

   private final Hits hits = new Hits();
   /** The pin that is shown, or null: where the player is. */
   private Places.Place place;
   private boolean listing;
   private float scrollY;

   private void list(Graphics2D g, PhoneOS os) {
      g.setColor(Color.BLACK);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      List<Places.Place> pins = Places.all();
      this.scrollY = Math.max(0.0F, Math.min(this.scrollY, 186.0F + (pins.size() + 1) * 132.0F - 1040.0F));
      float y = 186.0F - this.scrollY;
      this.card(g, os, y, "My Location", Device.get().world(), null);
      for (Places.Place p : pins) {
         y += 132.0F;
         if (y > 40.0F && y < PhoneOS.H) {
            this.card(g, os, y, p.name, Places.weather(p), p);
         }
      }

      if (pins.isEmpty()) {
         Ui.center(g, os.fonts.regular(18.0F), DIM, "Pins you put in Maps show here.", PhoneOS.W * 0.5F, y + 176.0F);
      }

      g.setColor(Color.BLACK);
      g.fillRect(0, 0, PhoneOS.W, 172);
      Ui.largeTitle(g, os, "Weather", 150.0F, Color.WHITE);
   }

   private void card(Graphics2D g, PhoneOS os, float y, String name, Device.World w, Places.Place p) {
      float cw = PhoneOS.W - Ui.MARGIN * 2.0F;
      java.awt.Font nf = os.fonts.thaiBold(26.0F);
      if (w == null) {
         g.setColor(new Color(44, 44, 46));
         g.fill(Ui.round(Ui.MARGIN, y, cw, 118.0F, 20.0F));
         Ui.text(g, nf, Color.WHITE, Ui.fit(g, nf, name, cw - 40.0F), Ui.MARGIN + 18.0F, y + 40.0F);
         Ui.text(g, os.fonts.regular(18.0F), DIM, "Go near it once to see its weather.", Ui.MARGIN + 18.0F, y + 98.0F);
         return;
      }

      g.setPaint(new GradientPaint(0.0F, y, WeatherLook.top(w), 0.0F, y + 118.0F, WeatherLook.bottom(w)));
      g.fill(Ui.round(Ui.MARGIN, y, cw, 118.0F, 20.0F));
      Ui.text(g, nf, Color.WHITE, Ui.fit(g, nf, name, cw - 150.0F), Ui.MARGIN + 18.0F, y + 40.0F);
      Ui.text(g, os.fonts.regular(17.0F), Color.WHITE, Ui.fit(g, os.fonts.regular(17.0F), w.biome() + (p != null && !w.dimension().equals(Device.get().world().dimension()) ? ", " + w.dimension() : ""), cw - 150.0F), Ui.MARGIN + 18.0F, y + 64.0F);
      Ui.text(g, os.fonts.semibold(18.0F), Color.WHITE, WeatherLook.label(w), Ui.MARGIN + 18.0F, y + 100.0F);
      Ui.right(g, os.fonts.light(62.0F), Color.WHITE, w.tempC() + "\u00b0", PhoneOS.W - Ui.MARGIN - 14.0F, y + 66.0F);
      WeatherLook.glyph(w).draw(g, PhoneOS.W - Ui.MARGIN - 34.0F, y + 94.0F, 28.0F, WeatherLook.glyphColor(w));
      this.hits.add(0.0F, y, PhoneOS.W, 126.0F, () -> {
         this.place = p;
         this.listing = false;
      });
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      return this.hits.press(x, y) && false;
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      this.scrollY -= (float)amount * 90.0F;
      this.hits.bump();
   }

   @Override
   public boolean back(PhoneOS os) {
      if (!this.listing && this.place == null) {
         return false;
      }

      this.listing = !this.listing;
      this.place = null;
      this.hits.bump();
      return true;
   }

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.hits.clear();
      if (this.place != null && !Places.all().contains(this.place)) {
         this.place = null;
      }

      if (this.listing) {
         this.list(g, os);
         return;
      }

      Device.World w = this.place == null ? null : Places.weather(this.place);
      if (w == null) {
         this.place = null;
         w = Device.get().world();
      }

      g.setPaint(new GradientPaint(0.0F, 0.0F, WeatherLook.top(w), 0.0F, PhoneOS.H, WeatherLook.bottom(w)));
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      float cx = PhoneOS.W * 0.5F;
      Ui.center(g, os.fonts.semibold(16.0F), Color.WHITE, this.place == null ? "MY LOCATION" : w.biome().toUpperCase(java.util.Locale.ROOT), cx, 112.0F);
      java.awt.Font bf = os.fonts.thai(36.0F);
      Ui.center(g, bf, Color.WHITE, Ui.fit(g, bf, this.place == null ? w.biome() : this.place.name, PhoneOS.W - 60.0F), cx, 156.0F);
      Ui.center(g, os.fonts.light(120.0F), Color.WHITE, w.tempC() + "°", cx + 18.0F, 276.0F);
      Ui.center(g, os.fonts.semibold(22.0F), DIM, WeatherLook.label(w), cx, 310.0F);
      Ui.center(g, os.fonts.semibold(22.0F), Color.WHITE, "H:" + (w.tempC() + 4) + "°  L:" + (w.tempC() - 6) + "°", cx, 340.0F);
      // Hourly forecast, in game hours.
      float y = 380.0F;
      g.setColor(CARD);
      g.fill(Ui.round(Ui.MARGIN, y, PhoneOS.W - Ui.MARGIN * 2.0F, 196.0F, 18.0F));
      Ui.text(g, os.fonts.regular(16.0F), DIM, this.summary(w), Ui.MARGIN + 18.0F, y + 34.0F);
      g.setColor(new Color(255, 255, 255, 50));
      g.fillRect((int)Ui.MARGIN + 18, (int)y + 50, (int)(PhoneOS.W - Ui.MARGIN * 2.0F - 36.0F), 1);
      float colW = (PhoneOS.W - Ui.MARGIN * 2.0F - 20.0F) / 6.0F;

      for (int i = 0; i < 6; i++) {
         Device.World at = in(w, i);
         float x = Ui.MARGIN + 10.0F + colW * (i + 0.5F);
         String hour = i == 0 ? "Now" : at.clock().substring(0, 2);
         Ui.center(g, os.fonts.semibold(18.0F), Color.WHITE, hour, x, y + 86.0F);
         WeatherLook.glyph(at).draw(g, x, y + 120.0F, 30.0F, WeatherLook.glyphColor(at));
         Ui.center(g, os.fonts.semibold(20.0F), Color.WHITE, at.tempC() + "°", x, y + 172.0F);
      }

      // Tiles.
      y += 214.0F;
      float tw = (PhoneOS.W - Ui.MARGIN * 2.0F - 16.0F) * 0.5F;
      this.tile(g, os, Ui.MARGIN, y, tw, "IN-GAME TIME", w.clock(), w.night() ? "Night" : "Day");
      this.tile(g, os, Ui.MARGIN + tw + 16.0F, y, tw, "DAY", String.valueOf(w.day()), w.dimension());
      y += 176.0F;
      this.tile(g, os, Ui.MARGIN, y, tw, "POSITION", w.x() + ", " + w.z(), "Height " + w.y());
      this.tile(g, os, Ui.MARGIN + tw + 16.0F, y, tw, "FEELS LIKE", (w.tempC() - (w.condition().equals("Clear") ? 0 : 3)) + "°", w.condition().equals("Clear") ? "Similar to the actual temperature." : "Wet weather makes it feel colder.");
      Icons.LIST.draw(g, PhoneOS.W - 44.0F, 1012.0F, 24.0F, Color.WHITE);
      this.hits.add(PhoneOS.W - 90.0F, 976.0F, 90.0F, 64.0F, () -> {
         this.listing = true;
         this.scrollY = 0.0F;
      });
   }

   private String summary(Device.World w) {
      return switch (w.condition()) {
         case "Thunder" -> "Thunderstorms now. Stay under a roof.";
         case "Rain" -> "Rain now. It will clear up later.";
         case "Snow" -> "Snow falling. Bring warm clothes.";
         default -> w.night() ? "Clear night. Watch out for mobs." : "Sunny for the rest of the day.";
      };
   }

   /** The weather in so many hours of the game. */
   public static Device.World in(Device.World w, int hours) {
      long ticks = (w.dayTicks() + hours * 1000L) % 24000L;
      return new Device.World(w.condition(), hours == 0 ? w.tempC() : temp(w, ticks), w.biome(), w.dimension(), ticks, w.day(), w.x(), w.y(), w.z(), w.yaw(), w.player());
   }

   private static int temp(Device.World w, long ticks) {
      double base = w.tempC() - (w.night() ? -3.0 : 2.0);
      return (int)Math.round(base + 4.0 * Math.sin((ticks - 1000L) / 24000.0 * Math.PI * 2.0));
   }

   private void tile(Graphics2D g, PhoneOS os, float x, float y, float w, String title, String value, String note) {
      g.setColor(CARD);
      g.fill(Ui.round(x, y, w, 160.0F, 18.0F));
      Ui.text(g, os.fonts.semibold(15.0F), DIM, title, x + 16.0F, y + 32.0F);
      Ui.text(g, os.fonts.regular(36.0F), Color.WHITE, Ui.fit(g, os.fonts.regular(36.0F), value, w - 32.0F), x + 16.0F, y + 82.0F);
      String[] words = note.split(" ");
      StringBuilder line = new StringBuilder();
      float ly = y + 116.0F;

      for (String word : words) {
         String next = line.isEmpty() ? word : line + " " + word;
         if (Ui.width(g, os.fonts.regular(16.0F), next) > w - 32.0F && !line.isEmpty()) {
            Ui.text(g, os.fonts.regular(16.0F), Color.WHITE, line.toString(), x + 16.0F, ly);
            ly += 21.0F;
            line = new StringBuilder(word);
         } else {
            line = new StringBuilder(next);
         }
      }

      Ui.text(g, os.fonts.regular(16.0F), Color.WHITE, line.toString(), x + 16.0F, ly);
   }

   @Override
   public int stateHash() {
      return (Device.get().world().hashCode() * 31 + Device.get().storm()) * 31 + this.hits.revision();
   }

   @Override
   public boolean darkStatusBar() {
      return true;
   }
}
