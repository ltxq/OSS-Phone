package dev.pocketphone.os.apps;

import dev.pocketphone.os.Device;
import dev.pocketphone.os.Icons;
import dev.pocketphone.os.PhoneApp;
import dev.pocketphone.os.PhoneOS;
import dev.pocketphone.os.Ui;
import dev.pocketphone.os.WeatherLook;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;

/** The weather where the player stands, in the game. */
public final class WeatherApp implements PhoneApp {
   private static final Color CARD = new Color(255, 255, 255, 34);
   private static final Color DIM = new Color(255, 255, 255, 150);

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      Device.World w = Device.get().world();
      g.setPaint(new GradientPaint(0.0F, 0.0F, WeatherLook.top(w), 0.0F, PhoneOS.H, WeatherLook.bottom(w)));
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      float cx = PhoneOS.W * 0.5F;
      Ui.center(g, os.fonts.semibold(16.0F), Color.WHITE, "MY LOCATION", cx, 112.0F);
      Ui.center(g, os.fonts.regular(36.0F), Color.WHITE, w.biome(), cx, 156.0F);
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
         long ticks = (w.dayTicks() + i * 1000L) % 24000L;
         Device.World at = new Device.World(w.condition(), temp(w, ticks), w.biome(), w.dimension(), ticks, w.day(), w.x(), w.y(), w.z(), w.yaw(), w.player());
         float x = Ui.MARGIN + 10.0F + colW * (i + 0.5F);
         String hour = i == 0 ? "Now" : String.format("%02d", (ticks + 6000L) % 24000L / 1000L);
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
      g.setColor(Color.WHITE);
      g.fill(new java.awt.geom.Ellipse2D.Float(PhoneOS.W * 0.5F - 4.0F, 1008.0F, 8.0F, 8.0F));
   }

   private String summary(Device.World w) {
      return switch (w.condition()) {
         case "Thunder" -> "Thunderstorms now. Stay under a roof.";
         case "Rain" -> "Rain now. It will clear up later.";
         case "Snow" -> "Snow falling. Bring warm clothes.";
         default -> w.night() ? "Clear night. Watch out for mobs." : "Sunny for the rest of the day.";
      };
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
      return Device.get().world().hashCode();
   }

   @Override
   public boolean darkStatusBar() {
      return true;
   }
}
