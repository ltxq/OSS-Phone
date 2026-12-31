package dev.ossphone.os;

import dev.ossphone.OssConfig;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * The red numbers on the icons: how much came in for an app that nobody has looked at yet. Messages counts for each chat,
 * and a chat is seen when it is read; everything else is when its app is opened. Any thread.
 */
public final class Badges {
   private static final Color RED = new Color(255, 59, 48);
   private static volatile int revision;

   private Badges() {
   }

   /** {@code with}: whose chat it is about, or null. */
   public static void add(String app, UUID with) {
      synchronized (Badges.class) {
         Map<String, Integer> all = all();
         all.merge(key(app, with), 1, Integer::sum);
         changed();
      }
   }

   /** The app is looked at. The chats of Messages stay as they are. */
   public static void seen(String app) {
      forget(app);
   }

   public static void seen(String app, UUID with) {
      forget(key(app, with));
   }

   private static void forget(String key) {
      synchronized (Badges.class) {
         if (all().remove(key) != null) {
            changed();
         }
      }
   }

   /** Only these chats are still there. */
   public static void keep(String app, Collection<UUID> with) {
      synchronized (Badges.class) {
         if (all().keySet().removeIf(k -> k.startsWith(app + "/") && with.stream().noneMatch(w -> key(app, w).equals(k)))) {
            changed();
         }
      }
   }

   public static int of(String app, UUID with) {
      synchronized (Badges.class) {
         return all().getOrDefault(key(app, with), 0);
      }
   }

   /** Everything about this app; 0 too if the numbers are turned off. */
   static int shown(String app) {
      if (!OssConfig.get().badgesShown()) {
         return 0;
      }

      synchronized (Badges.class) {
         int n = 0;
         for (Map.Entry<String, Integer> e : all().entrySet()) {
            if (e.getKey().equals(app) || e.getKey().startsWith(app + "/")) {
               n += e.getValue();
            }
         }

         return n;
      }
   }

   static int revision() {
      return revision * 2 + (OssConfig.get().badgesShown() ? 1 : 0);
   }

   private static String key(String app, UUID with) {
      return with == null ? app : app + "/" + with;
   }

   private static Map<String, Integer> all() {
      return OssConfig.get().badges();
   }

   private static void changed() {
      revision++;
      OssConfig.get().save();
   }

   /** At the top right corner of an icon that begins at x, y and is {@code size} wide. */
   static void draw(Graphics2D g, PhoneOS.Fonts fonts, int n, float x, float y, float size) {
      if (n <= 0) {
         return;
      }

      String s = n > 99 ? "99+" : String.valueOf(n);
      Font f = fonts.semibold(19.0F);
      float h = 30.0F;
      float w = Math.max(h, Ui.width(g, f, s) + 17.0F);
      // Longer numbers grow to the left, or they run into the next icon.
      float right = x + size + 9.0F;
      float top = y - 9.0F;
      g.setColor(new Color(0, 0, 0, 45));
      g.fill(Ui.round(right - w, top + 1.5F, w, h, h * 0.5F));
      g.setColor(RED);
      g.fill(Ui.round(right - w, top, w, h, h * 0.5F));
      Ui.center(g, f, Color.WHITE, s, right - w * 0.5F, top + 22.0F);
   }
}
