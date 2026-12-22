package dev.ossphone.os.icons;

import dev.ossphone.OssConfig;
import dev.ossphone.os.Icons;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/** The app icons, in three sets to choose from in Settings. Each is drawn once for each size and then kept. */
public final class AppIcons {
   /** A set of icons. */
   public enum Pack {
      GLASS("Glass", "Bright, with depth"), CRAFT("Craft", "Items from Minecraft"), NEON("Neon", "Glowing lines on black");

      public final String label;
      public final String about;

      Pack(String label, String about) {
         this.label = label;
         this.about = about;
      }
   }

   private record Key(Pack pack, String id, int px) {
   }

   private static final int KEPT = 220;
   private static final Map<Key, BufferedImage> DONE = new LinkedHashMap<>(64, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<Key, BufferedImage> eldest) {
         return this.size() > KEPT;
      }
   };
   private static int day = -1;
   private static int craft;

   private AppIcons() {
   }

   public static Pack pack() {
      try {
         return Pack.values()[OssConfig.get().iconPack()];
      } catch (RuntimeException | LinkageError e) {
         return Pack.GLASS;
      }
   }

   /** Changes when the icons look different: another set, another day, or another resource pack. */
   public static synchronized int revision() {
      Pack pack = pack();
      refresh(pack);
      return (pack.ordinal() * 31 + day) * 31 + (pack == Pack.CRAFT ? craft : 0);
   }

   /** The same for all sets at once. */
   public static synchronized int looks() {
      refresh(Pack.CRAFT);
      return revision() * 31 + craft;
   }

   private static void refresh(Pack pack) {
      int today = LocalDate.now().getDayOfYear();
      if (today != day) {
         day = today;
         DONE.clear();
      }

      if (pack == Pack.CRAFT) {
         int now = CraftIcons.revision();
         if (now != craft) {
            craft = now;
            DONE.keySet().removeIf(k -> k.pack == Pack.CRAFT);
         }
      }
   }

   public static void draw(Graphics2D g, String id, float x, float y, float size) {
      draw(g, pack(), id, x, y, size);
   }

   public static void draw(Graphics2D g, Pack pack, String id, float x, float y, float size) {
      AffineTransform t = g.getTransform();
      double k = Math.hypot(t.getScaleX(), t.getShearY());
      int px = Math.max(1, (int)Math.round(size * k));
      boolean straight = t.getShearX() == 0.0 && t.getShearY() == 0.0 && t.getScaleX() > 0.0 && t.getScaleY() > 0.0;
      if (straight) {
         // Dot for dot, so that it stays sharp.
         BufferedImage image = image(pack, id, px);
         g.setTransform(new AffineTransform());
         g.drawImage(image, (int)Math.round(t.getTranslateX() + x * k), (int)Math.round(t.getTranslateY() + y * k), null);
         g.setTransform(t);
      } else {
         stretch(g, pack, id, x, y, size);
      }
   }

   /** For an icon that changes size all the time: one picture, made bigger or smaller. */
   public static void stretch(Graphics2D g, String id, float x, float y, float size) {
      stretch(g, pack(), id, x, y, size);
   }

   private static void stretch(Graphics2D g, Pack pack, String id, float x, float y, float size) {
      AffineTransform t = g.getTransform();
      double px = size * Math.hypot(t.getScaleX(), t.getShearY());
      BufferedImage image = image(pack, id, px <= 128.0 ? 128 : px <= 256.0 ? 256 : 512);
      Object was = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      double k = size / (double)image.getWidth();
      g.drawImage(image, new AffineTransform(k, 0.0, 0.0, k, x, y), null);
      if (was != null) {
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, was);
      }
   }

   /** The outline of an icon, for darkening it under the finger. */
   public static Shape shape(float x, float y, float size) {
      return pack() == Pack.CRAFT ? CraftIcons.shape(x, y, size) : Icons.squircle(x, y, size);
   }

   static synchronized BufferedImage image(Pack pack, String id, int px) {
      refresh(pack);
      Key key = new Key(pack, id, px);
      BufferedImage image = DONE.get(key);
      if (image == null) {
         image = pack == Pack.CRAFT ? CraftIcons.make(id, px) : null;
         if (image == null) {
            image = tile(pack == Pack.NEON ? Pack.NEON : Pack.GLASS, id, px);
         }

         DONE.put(key, image);
      }

      return image;
   }

   private static BufferedImage tile(Pack pack, String id, int px) {
      BufferedImage full = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = graphics(full);
      if (pack == Pack.NEON) {
         new NeonIcons(g, full).draw(id);
      } else {
         new GlassIcons(g, full).draw(id);
      }

      g.dispose();
      // Cut out with soft edges (a clip would leave steps).
      BufferedImage out = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB);
      g = graphics(out);
      g.setColor(Color.WHITE);
      g.fill(Icons.squircle(0.0F, 0.0F, 100.0F));
      g.setTransform(new AffineTransform());
      g.setComposite(AlphaComposite.SrcIn);
      g.drawImage(full, 0, 0, null);
      g.dispose();
      return out;
   }

   /** 100 wide and high, whatever the size of the picture. */
   static Graphics2D graphics(BufferedImage image) {
      Graphics2D g = image.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
      g.scale(image.getWidth() / 100.0, image.getHeight() / 100.0);
      return g;
   }
}
