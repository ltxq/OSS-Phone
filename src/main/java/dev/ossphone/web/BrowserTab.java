package dev.ossphone.web;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * One tab of the Browser app. There is only one real page, so that ten tabs cost no more than one: a tab remembers
 * where it was, and opens that again when it is chosen.
 */
public final class BrowserTab {
   private static final int MOST = 60;

   private static final class Stop {
      String url;
      String title = "";
      /** The stay in this tab during which it was opened: only those the page itself can go back to. */
      int stay;
      boolean done;

      Stop(String url, int stay) {
         this.url = url;
         this.stay = stay;
      }
   }

   private final List<Stop> trail = new ArrayList<>();
   private int at = -1;
   private int moving;
   private volatile BufferedImage picture;

   BrowserTab(String url, String title) {
      if (!url.isEmpty()) {
         Stop s = new Stop(url, -1);
         s.title = title;
         this.trail.add(s);
         this.at = 0;
      }
   }

   public synchronized String url() {
      return this.at < 0 ? "" : this.trail.get(this.at).url;
   }

   public synchronized String title() {
      String t = this.at < 0 ? "New Tab" : this.trail.get(this.at).title;
      return t.isBlank() ? PhoneBrowser.hostOf(this.url()) : t;
   }

   /** How it looked when it was left, or null. */
   public BufferedImage picture() {
      return this.picture;
   }

   void picture(BufferedImage p) {
      this.picture = p;
   }

   synchronized boolean canBack() {
      return this.at > 0;
   }

   synchronized boolean canForward() {
      return this.at >= 0 && this.at < this.trail.size() - 1;
   }

   /** One stop back (-1) or forward (1). {@code page}: the real page can do that by itself. Returns the address to open, or null if the page goes there. */
   synchronized String move(int by, boolean page, int stay) {
      this.moving = by;
      Stop to = this.trail.get(this.at + by);
      if (page && to.stay == stay && this.trail.get(this.at).stay == stay) {
         return null;
      }

      to.done = false;
      return to.url;
   }

   /** What the page says now. True when a stop was reached for the first time: a visit. */
   synchronized boolean see(String url, String title, boolean loading, int stay) {
      Stop s = this.at < 0 ? null : this.trail.get(this.at);
      if (s == null || !s.url.equals(url)) {
         int found = -1;
         for (int i = this.at + this.moving; this.moving != 0 && i >= 0 && i < this.trail.size() && found < 0; i += this.moving) {
            found = this.trail.get(i).url.equals(url) ? i : -1;
         }

         if (found >= 0) {
            this.at = found;
         } else if (s != null && !s.done) {
            // Sent on to another address before it showed anything.
            s.url = url;
         } else {
            this.trail.subList(this.at + 1, this.trail.size()).clear();
            this.trail.add(new Stop(url, stay));
            if (this.trail.size() > MOST) {
               this.trail.remove(0);
            }

            this.at = this.trail.size() - 1;
         }

         this.moving = 0;
         s = this.trail.get(this.at);
      }

      s.stay = stay;
      if (loading) {
         return false;
      }

      s.title = title;
      boolean first = !s.done;
      s.done = true;
      return first;
   }
}
