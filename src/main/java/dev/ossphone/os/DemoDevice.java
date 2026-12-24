package dev.ossphone.os;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.function.Consumer;

/** Made-up world for running the phone outside the game. */
final class DemoDevice implements Device {
   private BufferedImage view;

   @Override
   public Climate climate(int x, int y, int z) {
      return Math.abs(x) > 2000 ? null : x < 0 ? new Climate("Snowy Plains", 0.0F, true, true) : new Climate("Desert", 2.0F, false, false);
   }

   @Override
   public World world() {
      long ticks = System.currentTimeMillis() / 50L % 24000L;
      return new World("Clear", 21, "Plains", "Overworld", 4000L, 12L, 128, 70, -342, 30.0F, "Steve");
   }

   @Override
   public int[] map(int cx, int cz, int cols, int rows, int scale) {
      int[] out = new int[cols * rows];

      for (int r = 0; r < rows; r++) {
         for (int c = 0; c < cols; c++) {
            double x = (cx + (c - cols / 2) * scale) * 0.03;
            double z = (cz + (r - rows / 2) * scale) * 0.03;
            double h = Math.sin(x) * Math.cos(z * 1.3) + Math.sin(x * 0.4 + z * 0.7) * 0.8;
            int rgb = h < -0.6 ? 0x3F76E4 : (h < -0.45 ? 0xD8CF96 : (h > 1.1 ? 0x8C8C8C : (h > 0.6 ? 0x4E7A32 : 0x7FB238)));
            int shade = (int)(h * 20.0) % 2 == 0 ? 0 : 12;
            Color k = new Color(rgb);
            out[r * cols + c] = 0xFF000000 | Math.max(0, k.getRed() - shade) << 16 | Math.max(0, k.getGreen() - shade) << 8 | Math.max(0, k.getBlue() - shade);
         }
      }

      return out;
   }

   @Override
   public BufferedImage viewfinder() {
      if (this.view == null) {
         this.view = new BufferedImage(320, 180, BufferedImage.TYPE_INT_RGB);
         Graphics2D g = this.view.createGraphics();
         g.setPaint(new GradientPaint(0.0F, 0.0F, new Color(120, 167, 255), 0.0F, 100.0F, new Color(190, 215, 255)));
         g.fillRect(0, 0, 320, 110);
         g.setColor(new Color(95, 159, 53));
         g.fillRect(0, 100, 320, 80);
         g.setColor(new Color(121, 85, 58));
         g.fillRect(0, 130, 320, 50);
         g.dispose();
      }

      return this.view;
   }

   @Override
   public void takePhoto(Shot shot, Consumer<Path> done) {
      done.accept(null);
   }

   @Override
   public Path photoDir() {
      return Path.of(System.getProperty("ossphone.photos", "screenshots"));
   }

   @Override
   public Path dataDir() {
      return Path.of(System.getProperty("ossphone.data", "ossphone-data"));
   }

   @Override
   public void copy(String text) {
   }
}
