package dev.ossphone.os.icons;

import dev.ossphone.OssConfig;
import dev.ossphone.os.Icons;
import dev.ossphone.os.PhoneOS;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.time.LocalDate;
import java.util.Iterator;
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

   /** A finished icon; {@code look}: what it was made from (the day, the game's pictures). */
   private record Done(BufferedImage image, int look) {
   }

   private static final int KEPT = 220;
   /** The size that is made ahead, and from which any other can be shown until it is ready itself. */
   private static final int BASE = 128;
   private static final Map<Key, Done> DONE = new LinkedHashMap<>(64, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<Key, Done> eldest) {
         return this.size() > KEPT;
      }
   };
   /**
    * Icons are made on a thread of their own. A set takes a good part of a second the first time, and the phone's
    * screen (and the game, when it hands the phone a click) would stand still that long.
    */
   private static final Map<Key, Integer> WANTED = new LinkedHashMap<>();
   private static Thread maker;
   private static volatile int made;
   private static long told;
   private static boolean ahead;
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
      return ((pack.ordinal() * 31 + day) * 31 + (pack == Pack.CRAFT ? craft : 0)) * 31 + made + dev.ossphone.os.Lang.changes() * 7919;
   }

   /** The same for all sets at once. */
   public static synchronized int looks() {
      refresh(Pack.CRAFT);
      return revision() * 31 + craft;
   }

   private static void refresh(Pack pack) {
      day = LocalDate.now().getDayOfYear();
      if (pack == Pack.CRAFT) {
         craft = CraftIcons.revision();
      }
   }

   private static int look(Pack pack) {
      return (pack == Pack.CRAFT ? day * 31 + craft : day) * 31 + dev.ossphone.os.Lang.changes();
   }

   /** Changes when icons that were being made are ready to be shown. */
   public static int made() {
      return made;
   }

   /** At the start of the game, from any thread: reads the fonts, which takes a second or two, before they are needed. */
   public static void warm() {
      Thread t = new Thread(() -> {
         try {
            PhoneOS.Fonts f = PhoneOS.FONTS;
            Graphics2D g = graphics(new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB));
            for (Font font : new Font[]{f.regular(20.0F), f.semibold(20.0F), f.bold(20.0F), f.light(58.0F), f.thai(20.0F), f.thaiBold(20.0F)}) {
               g.setFont(font);
               g.drawString("Aa0 \u0e2a\u0e27\u0e31", 0.0F, 6.0F);
            }

            g.dispose();
         } catch (RuntimeException | LinkageError e) {
            // Then they are read when the phone needs them.
         }
      }, "OSS Phone fonts");
      t.setDaemon(true);
      t.setPriority(Thread.MIN_PRIORITY + 1);
      t.start();
   }

   /** While playing, now and then: makes the chosen set before the phone is taken out for the first time. True once. */
   public static synchronized boolean ahead() {
      if (!ahead) {
         Pack pack = pack();
         refresh(pack);
         if (pack != Pack.CRAFT || CraftIcons.complete()) {
            ahead = true;
            prepare(pack);
            return true;
         }
      }

      return false;
   }

   /** Makes a whole set, in one size that can stand in for all others. */
   public static synchronized void prepare(Pack pack) {
      refresh(pack);
      for (String id : CraftIcons.ids()) {
         want(new Key(pack, id, BASE));
      }
   }

   private static void want(Key key) {
      Done done = DONE.get(key);
      if (done != null && done.look == look(key.pack)) {
         return;
      }

      WANTED.put(key, look(key.pack));
      if (maker == null) {
         maker = new Thread(AppIcons::makeAll, "OSS Phone icons");
         maker.setDaemon(true);
         maker.setPriority(Thread.NORM_PRIORITY - 2);
         maker.start();
      }
   }

   private static void makeAll() {
      while (true) {
         Key key;
         int look;
         synchronized (AppIcons.class) {
            Iterator<Map.Entry<Key, Integer>> it = WANTED.entrySet().iterator();
            if (!it.hasNext()) {
               maker = null;
               return;
            }

            Map.Entry<Key, Integer> next = it.next();
            key = next.getKey();
            look = next.getValue();
         }

         BufferedImage image;
         try {
            image = make(key);
         } catch (RuntimeException | LinkageError e) {
            image = plain(key.px);
         }

         synchronized (AppIcons.class) {
            DONE.put(key, new Done(image, look));
            WANTED.remove(key, look);
            // Not after every single one: each time the whole screen is drawn again.
            long now = System.nanoTime();
            if (WANTED.isEmpty() || now - told > 120_000_000L) {
               told = now;
               made++;
            }
         }
      }
   }

   private static BufferedImage make(Key key) {
      BufferedImage image = key.pack == Pack.CRAFT ? CraftIcons.make(key.id, key.px) : null;
      return image != null ? image : tile(key.pack == Pack.NEON ? Pack.NEON : Pack.GLASS, key.id, key.px);
   }

   /** What there is until the right one is ready: the same in another size, or else from another set. */
   private static BufferedImage instead(Pack pack, String id, int px) {
      BufferedImage best = null;
      int least = Integer.MAX_VALUE;
      for (Map.Entry<Key, Done> e : DONE.entrySet()) {
         Key k = e.getKey();
         if (k.id.equals(id)) {
            // Bigger is better than smaller, and the right set better than any size.
            int off = (k.pack == pack ? 0 : 100_000) + (k.px >= px ? k.px - px : 10_000 + px - k.px);
            if (off < least) {
               least = off;
               best = e.getValue().image;
            }
         }
      }

      return best;
   }

   private static BufferedImage plain(int px) {
      BufferedImage image = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = graphics(image);
      g.setColor(new Color(150, 156, 170, 120));
      g.fill(Icons.squircle(0.0F, 0.0F, 100.0F));
      g.dispose();
      return image;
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
         int left = (int)Math.round(t.getTranslateX() + x * k);
         int top = (int)Math.round(t.getTranslateY() + y * k);
         if (image.getWidth() == px) {
            g.drawImage(image, left, top, null);
         } else {
            Object was = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(image, left, top, px, px, null);
            if (was != null) {
               g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, was);
            }
         }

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

   /** The icon, or for the moment something close to it, which may have another size. Never waits. */
   static synchronized BufferedImage image(Pack pack, String id, int px) {
      refresh(pack);
      Key key = new Key(pack, id, px);
      Done done = DONE.get(key);
      if (done == null || done.look != look(pack)) {
         want(key);
      }

      BufferedImage image = done != null ? done.image : instead(pack, id, px);
      return image != null ? image : plain(px);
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
