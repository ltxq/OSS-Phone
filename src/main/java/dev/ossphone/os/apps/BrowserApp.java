package dev.ossphone.os.apps;

import dev.ossphone.os.Lang;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Keys;
import dev.ossphone.os.Menu;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import dev.ossphone.web.BrowserTab;
import dev.ossphone.web.Downloads;
import dev.ossphone.web.PagePictures;
import dev.ossphone.web.PageTouch;
import dev.ossphone.web.PhoneBrowser;
import dev.ossphone.web.PhonePage;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Arc2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.List;

/** Web pages: an address and search field, tabs, history, bookmarks, and a start page. Pages run out of sight (PhonePage). */
public final class BrowserApp implements PhoneApp {
   private static final Color BAR = Ui.SHEET;
   private static final Color FAINT = Ui.TERTIARY;
   private static final float BAR_Y = 72.0F;
   /** Where the page starts and ends upright. */
   private static final int PAGE_Y = 128;
   private static final int PAGE_END = 964;
   private static final int CSS_W = 360;
   private static final double SCALE = 512.0 / CSS_W;
   private static final int CSS_H = (int)Math.round((PAGE_END - PAGE_Y) / SCALE);
   /** Sideways: a low bar on top, or only the page when something on it fills the screen. */
   private static final int WIDE_BAR = 52;
   private static final int WIDE_W = 768;
   private static final double WIDE_SCALE = 1092.0 / WIDE_W;
   private static final float SHEET_ROW = 62.0F;
   private static final float SHEET_H = 620.0F;
   private static final float TILE = 84.0F;
   private static final PhoneBrowser.Bookmark[] SITES = {
      new PhoneBrowser.Bookmark("Minecraft Wiki", "https://minecraft.wiki/"),
      new PhoneBrowser.Bookmark("Google", "https://www.google.com/"),
      new PhoneBrowser.Bookmark("Wikipedia", "https://www.wikipedia.org/"),
      new PhoneBrowser.Bookmark("Modrinth", "https://modrinth.com/")
   };
   private static final Color[] TILES = {
      new Color(86, 145, 62), new Color(66, 133, 244), new Color(90, 94, 104), new Color(27, 163, 87),
      new Color(255, 149, 0), new Color(175, 82, 222), new Color(255, 69, 88), new Color(48, 176, 199)
   };

   private final dev.ossphone.rush.Enlarger enlarger = new dev.ossphone.rush.Enlarger();
   private final Hits hits = new Hits();
   private final PageTouch touch = new PageTouch();
   /** The start page is up instead of a web page. */
   private boolean home = true;

   private enum Over { NONE, TABS, HISTORY }

   /** What lies over the page. */
   private Over over = Over.NONE;
   private float overScroll;
   private boolean editing;
   private boolean typing;
   /** The address in the field is still the page's own: typing replaces it. */
   private boolean fresh;
   private String query = "";
   private boolean land;
   private boolean big;
   private float lw = PhoneOS.LW;
   private float lh = PhoneOS.LH;
   private PhoneOS turned;
   private boolean onPage;
   private float sheetScroll;
   private float sheetY;
   private boolean onSheet;
   private boolean sheetMoved;
   /** So long a finger stays on something of the page to hold it. */
   private static final long HOLD_NANOS = 420_000_000L;
   /** A question that just appeared must not be answered by a tap that was meant for the page. */
   private static final long UNREAD_NANOS = 600_000_000L;
   private long pressedAt;
   private float heldX;
   private float heldY;
   /** The page was asked what is under this press. */
   private boolean asked;
   private float menuX;
   private float menuY;
   private Downloads.Item question;
   private long questionAt;

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.draw(g, os);
      this.held(os);
      this.question(g, os);
   }

   @Override
   public void background(PhoneOS os) {
      // Also with another app open: a download goes on.
      PhoneBrowser.News news = PhoneBrowser.get().takeNews();
      if (news != null) {
         dev.ossphone.os.Badges.add("browser", null);
         os.notify("browser", news.about().isEmpty() ? "Browser" : news.about(), news.text());
      }
   }

   private void draw(Graphics2D g, PhoneOS os) {
      PhoneBrowser browser = PhoneBrowser.get();
      this.land = os.landscapeLayout();
      this.big = this.land && os.big();
      this.lw = os.lw();
      this.lh = os.lh();
      this.hits.clear();
      int w = (int)(this.land ? this.lw : PhoneOS.W);
      int h = (int)(this.land ? this.lh : PhoneOS.H);
      g.setColor(this.home ? Ui.GROUPED_BG : BAR);
      g.fillRect(0, 0, w + 1, h + 1);
      if (this.over != Over.NONE) {
         if (this.over == Over.TABS) {
            this.tabs(g, os, browser);
         } else {
            this.history(g, os, browser);
         }

         os.drawStatusBar(g, false);
         return;
      }

      if (this.home) {
         this.start(g, os, browser);
         this.bar(g, os, null);
         os.drawStatusBar(g, false);
         return;
      }

      boolean full = this.land && browser.page() != null && browser.page().full();
      PhonePage page = !os.inFront(this) ? browser.page() : this.land ? browser.shown((int)Math.round(w / this.scale()), (int)Math.round((full ? h : h - WIDE_BAR) / this.scale()), this.fine(os)) : browser.shown(CSS_W, CSS_H, SCALE);
      if (page == null) {
         // The one before is still closing.
         this.hits.clear();
         g.setColor(Color.WHITE);
         g.fillRect(0, 0, (int)Math.max(this.lw, PhoneOS.LW), (int)Math.max(this.lh, PhoneOS.LW));
         return;
      }

      if (page.takeFullChanged()) {
         if (page.full() && !this.land) {
            this.ownFull = true;
            os.setBig(true);
         } else if (!page.full() && this.ownFull) {
            this.ownFull = false;
            os.setBig(false);
         }
      }

      this.touch.step(page, this.scale());
      int top = this.pageTop(page);
      int bottom = this.land ? h : PAGE_END;
      this.page(g, os, page, top, w, bottom);
      if (this.land) {
         if (!full) {
            this.wideBar(g, os, page);
         }
      } else {
         this.bar(g, os, page);
         this.tools(g, os, browser, page);
         os.drawStatusBar(g, false);
      }

      if (!full) {
         this.coming(g, os, browser.downloads(), w, bottom);
      }

      if (page.choice() != null) {
         this.sheet(g, os, page, w, h);
      }
   }

   // ------------------------------------------------------------------ the page

   private double scale() {
      return this.big ? 1.0 : this.land ? WIDE_SCALE : SCALE;
   }

   /** Pixels of the page's picture for one of its own: in the window as many as are seen, up to what still runs well. */
   private double fine(PhoneOS os) {
      return this.big ? Math.max(1.0, Math.min(1.5, os.fullK())) : WIDE_SCALE;
   }

   /** The window was filled because something on the page wanted to be that large. */
   private boolean ownFull;

   private int pageTop(PhonePage page) {
      return !this.land ? PAGE_Y : page.full() ? 0 : WIDE_BAR;
   }

   private void page(Graphics2D g, PhoneOS os, PhonePage page, int top, int w, int bottom) {
      BufferedImage frame = page.frame();
      g.setColor(Ui.PAGE);
      g.fillRect(0, top, w, bottom - top);
      float cx = w * 0.5F;
      float cy = (top + bottom) * 0.5F;
      if (page.failed() != null) {
         Ui.center(g, os.fonts.bold(24.0F), Ui.LABEL, "Can't open this page", cx, cy - 50.0F);
         Font small = os.fonts.thai(18.0F);
         String why = page.failed().isEmpty() ? "Check the address and the connection." : page.failed();
         Ui.center(g, small, Ui.SECONDARY, Ui.fit(g, small, why, w - 60.0F), cx, cy - 16.0F);
         this.button(g, os, cx, cy + 14.0F, "Try again", page::reload);
         return;
      }

      // Right after turning, the newest picture still has the old shape.
      boolean fits = frame != null && Math.abs(frame.getWidth() - (this.big ? w * this.fine(os) : w)) < 4;
      if (fits) {
         Shape clip = g.getClip();
         g.clipRect(0, top, w, bottom - top);
         this.enlarger.draw(g, frame, 0, top, w, Math.round(frame.getHeight() * (float)w / frame.getWidth()));

         g.setClip(clip);
      } else if (page.status() == PhonePage.Status.READY || page.status() == PhonePage.Status.STARTING) {
         spinner(g, cx, cy);
      } else {
         this.status(g, os, page, cx, cy);
      }
   }

   private void status(Graphics2D g, PhoneOS os, PhonePage page, float cx, float cy) {
      String headline = "Couldn't start the browser";
      String detail = page.statusDetail();
      String button = "Try again";
      if (page.status() == PhonePage.Status.NO_BROWSER) {
         headline = "No browser found";
         detail = "Web pages need Edge or Chrome on this computer.";
         button = "Download Chrome";
      } else if (page.status() == PhonePage.Status.INSTALLING) {
         headline = "Downloading Chrome";
         detail = Math.round(page.installProgress() * 100.0F) + "%";
         button = null;
      }

      Ui.center(g, os.fonts.bold(24.0F), Ui.LABEL, headline, cx, cy - 50.0F);
      Font small = os.fonts.regular(18.0F);
      Ui.center(g, small, Ui.SECONDARY, Ui.fit(g, small, detail, 440.0F), cx, cy - 16.0F);
      if (button != null) {
         this.button(g, os, cx, cy + 14.0F, button, page::statusButton);
      }
   }

   private void button(Graphics2D g, PhoneOS os, float cx, float y, String label, Runnable action) {
      g.setColor(Ui.BLUE);
      g.fill(Ui.round(cx - 110.0F, y, 220.0F, 52.0F, 26.0F));
      Ui.center(g, os.fonts.semibold(20.0F), Color.WHITE, label, cx, y + 33.0F);
      this.hits.add(cx - 110.0F, y, 220.0F, 52.0F, action);
   }

   private static void spinner(Graphics2D g, float cx, float cy) {
      float a = System.nanoTime() / 1_000_000L % 1000L * 0.36F;
      g.setStroke(new BasicStroke(5.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.setColor(new Color(0, 0, 0, 110));
      g.draw(new Arc2D.Float(cx - 20.0F, cy - 20.0F, 40.0F, 40.0F, -a, 260.0F, Arc2D.OPEN));
   }

   // ------------------------------------------------------------------ pictures, links and files

   private void ask(PhonePage page, float x, float y) {
      this.asked = true;
      this.heldX = x;
      this.heldY = y;
      PhoneBrowser.get().pictures().ask(page, x / this.scale(), (y - this.pageTop(page)) / this.scale());
   }

   /** Holding something on the page opens a menu, once the page has said what it is. */
   private void held(PhoneOS os) {
      PagePictures pictures = PhoneBrowser.get().pictures();
      PhonePage page = this.current();
      if (page == null) {
         pictures.forget();
         return;
      }

      if (this.onPage && !this.touch.resting() && this.asked) {
         pictures.forget();
      } else if (this.onPage && !this.asked && this.touch.resting() && System.nanoTime() - this.pressedAt > HOLD_NANOS) {
         this.ask(page, this.heldX, this.heldY);
      }

      PagePictures.Held h = pictures.take();
      if (h == null || h.picture().isEmpty() && h.link().isEmpty()) {
         return;
      }

      // Not a tap any more.
      this.onPage = false;
      this.touch.cancel();
      Menu m = new Menu();
      m.add(!h.picture().isEmpty(), "Save Picture", Icons.PHOTO, () -> {
         os.undo("Saving the picture…", null);
         pictures.save(page, h.picture());
      });
      m.add(h.picture().startsWith("http"), "Copy Picture Link", Icons.COPY, () -> copy(os, h.picture()));
      m.add(!h.link().isEmpty(), "Open in New Tab", Icons.PLUS, () -> {
         PhoneBrowser.get().newTab();
         this.open(h.link());
      });
      m.add(!h.link().isEmpty(), "Copy Link", Icons.COPY, () -> copy(os, h.link()));
      os.show(m, this.heldX, this.heldY);
   }

   private static String size(long bytes) {
      return bytes < 1L << 20 ? Math.max(1L, bytes / 1024L) + " KB"
         : bytes < 1L << 30 ? String.format(java.util.Locale.ENGLISH, "%.1f MB", bytes / 1048576.0)
         : String.format(java.util.Locale.ENGLISH, "%.2f GB", bytes / 1073741824.0);
   }

   /** The end of a file's name says what it is, so that always stays. */
   private static String fitName(Graphics2D g, Font f, String name, float room) {
      if (Ui.width(g, f, name) <= room) {
         return name;
      }

      int dot = name.lastIndexOf('.');
      String end = name.substring(Math.max(dot < 0 ? name.length() : dot, name.length() - 24));
      String s = name.substring(0, name.length() - end.length());
      while (!s.isEmpty() && Ui.width(g, f, s + "…" + end) > room) {
         s = s.substring(0, s.offsetByCodePoints(s.length(), -1));
      }

      return s + "…" + end;
   }

   /** May a site give this file? Over everything else of the app, until it is answered. */
   private void question(Graphics2D g, PhoneOS os) {
      Downloads all = PhoneBrowser.get().downloads();
      Downloads.Item item = all.question();
      if (item != this.question) {
         this.question = item;
         this.questionAt = System.nanoTime();
      }

      if (item == null) {
         return;
      }

      if (this.onPage) {
         this.onPage = false;
         this.touch.cancel();
      }

      this.hits.clear();
      float areaW = this.land ? this.lw : PhoneOS.W;
      float areaH = this.land ? this.lh : PhoneOS.H;
      float w = 440.0F;
      float h = item.care() ? 264.0F : 226.0F;
      float x = (areaW - w) * 0.5F;
      float y = (areaH - h) * 0.5F;
      float cx = areaW * 0.5F;
      g.setColor(new Color(0, 0, 0, 110));
      g.fillRect(0, 0, (int)areaW + 1, (int)areaH + 1);
      g.setColor(Ui.SHEET);
      g.fill(Ui.round(x, y, w, h, 24.0F));
      Font title = os.fonts.semibold(22.0F);
      Ui.center(g, title, Ui.LABEL, Ui.fit(g, title, "Download this file?", w - 40.0F), cx, y + 44.0F);
      Font name = os.fonts.thaiBold(19.0F);
      Lang.written(() -> Ui.center(g, name, Ui.LABEL, fitName(g, name, item.name(), w - 44.0F), cx, y + 82.0F));
      Font small = os.fonts.thai(17.0F);
      String from = (item.size() > 0L ? size(item.size()) + "  ·  " : "") + item.host();
      Lang.written(() -> Ui.center(g, small, Ui.SECONDARY, Ui.fit(g, small, from, w - 44.0F), cx, y + 110.0F));
      Ui.center(g, small, Ui.SECONDARY, Ui.fit(g, small, "It goes into this computer's downloads.", w - 44.0F), cx, y + 137.0F);
      if (item.care()) {
         Ui.center(g, small, Ui.RED, Ui.fit(g, small, "It can run programs. Only from sites you trust.", w - 36.0F), cx, y + 172.0F);
      }

      float by = y + h - 60.0F;
      g.setColor(Ui.SEPARATOR);
      g.fillRect((int)x, (int)by, (int)w, 1);
      g.fillRect((int)cx, (int)by, 1, 60);
      boolean ready = System.nanoTime() - this.questionAt > UNREAD_NANOS;
      Ui.center(g, os.fonts.regular(21.0F), Ui.BLUE, "Cancel", x + w * 0.25F, y + h - 22.0F);
      Ui.center(g, os.fonts.semibold(21.0F), ready ? Ui.BLUE : Ui.TERTIARY, "Download", x + w * 0.75F, y + h - 22.0F);
      this.hits.add(x, by, w * 0.5F, 60.0F, () -> all.answer(item, false));
      this.hits.add(cx, by, w * 0.5F, 60.0F, () -> {
         if (System.nanoTime() - this.questionAt > UNREAD_NANOS) {
            all.answer(item, true);
         }
      });
   }

   /** What is being downloaded, at the lower end of the page. */
   private void coming(Graphics2D g, PhoneOS os, Downloads all, int areaW, int bottom) {
      List<Downloads.Item> running = all.running();
      if (running.isEmpty()) {
         return;
      }

      Downloads.Item item = running.get(0);
      float w = 480.0F;
      float x = (areaW - w) * 0.5F;
      float y = bottom - 74.0F;
      g.setColor(new Color(0, 0, 0, 40));
      g.fill(Ui.round(x, y + 3.0F, w, 62.0F, 18.0F));
      g.setColor(Ui.SHEET);
      g.fill(Ui.round(x, y, w, 62.0F, 18.0F));
      this.hits.add(x, y, w, 62.0F, () -> {
      });
      Icons.ARROW_DOWN.draw(g, x + 28.0F, y + 27.0F, 22.0F, Ui.BLUE);
      Font small = os.fonts.regular(16.0F);
      boolean known = item.size() > 0L;
      String how = (known ? Math.min(100L, item.got() * 100L / item.size()) + "%" : size(item.got())) + (running.size() > 1 ? "  +" + (running.size() - 1) : "");
      Ui.right(g, small, Ui.SECONDARY, how, x + w - 58.0F, y + 33.0F);
      Font f = os.fonts.thai(18.0F);
      float room = w - 58.0F - 52.0F - Ui.width(g, small, how) - 14.0F;
      Lang.written(() -> Ui.text(g, f, Ui.LABEL, fitName(g, f, item.name(), room), x + 52.0F, y + 33.0F));
      g.setColor(Ui.FILL);
      g.fill(Ui.round(x + 52.0F, y + 46.0F, w - 110.0F, 5.0F, 2.5F));
      if (known) {
         g.setColor(Ui.BLUE);
         g.fill(Ui.round(x + 52.0F, y + 46.0F, Math.max(5.0F, (w - 110.0F) * Math.min(1.0F, (float)item.got() / item.size())), 5.0F, 2.5F));
      }

      cross(g, x + w - 28.0F, y + 31.0F, 7.0F, Ui.SECONDARY);
      this.hits.add(x + w - 54.0F, y, 54.0F, 62.0F, () -> {
         all.cancel(item);
         os.undo("Download cancelled", null);
      });
   }

   // ------------------------------------------------------------------ bars

   private void bar(Graphics2D g, PhoneOS os, PhonePage page) {
      if (page != null) {
         g.setColor(BAR);
         g.fillRect(0, 0, PhoneOS.W, PAGE_Y);
      }

      this.field(g, os, page, 14.0F, BAR_Y, PhoneOS.W - 28.0F, 46.0F);
      if (page != null) {
         this.line(g, page, PAGE_Y - 1, PhoneOS.W);
      }
   }

   private void wideBar(Graphics2D g, PhoneOS os, PhonePage page) {
      g.setColor(BAR);
      g.fillRect(0, 0, (int)this.lw + 1, WIDE_BAR);
      Icons.CHEVRON_LEFT.draw(g, 34.0F, 26.0F, 26.0F, PhoneBrowser.get().canBack() ? Ui.BLUE : FAINT);
      this.hits.add(0.0F, 0.0F, 66.0F, WIDE_BAR, () -> this.pageBack(page));
      float from = 70.0F;
      if (this.big) {
         Icons.CHEVRON_RIGHT.draw(g, 82.0F, 26.0F, 26.0F, PhoneBrowser.get().canForward() ? Ui.BLUE : FAINT);
         this.hits.add(66.0F, 0.0F, 40.0F, WIDE_BAR, () -> PhoneBrowser.get().move(1));
         from = 112.0F;
      }

      os.corners(g, this.hits, this.lw - 32.0F, 26.0F, Ui.BLUE);
      float end = this.lw - 66.0F;
      if (!this.big) {
         Font f = os.fonts.semibold(18.0F);
         Ui.center(g, f, Ui.BLUE, "Upright", this.lw - 100.0F, 32.0F);
         this.hits.add(this.lw - 142.0F, 0.0F, 82.0F, WIDE_BAR, () -> this.turn(os, false));
         end = this.lw - 150.0F;
      }

      this.field(g, os, page, from, 5.0F, end - from, 42.0F);
      this.line(g, page, WIDE_BAR - 1, (int)this.lw);
   }

   /** The line under the bar, blue as far as the page is loaded. */
   private void line(Graphics2D g, PhonePage page, int y, int w) {
      g.setColor(Ui.SEPARATOR);
      g.fillRect(0, y, w, 1);
      if (page.loading() && page.failed() == null) {
         g.setColor(Ui.BLUE);
         g.fillRect(0, y - 2, (int)(w * Math.max(0.08, page.progress())), 3);
      }
   }

   private void field(Graphics2D g, PhoneOS os, PhonePage page, float x, float y, float w, float h) {
      g.setColor(new Color(118, 118, 128, this.typing ? 50 : 34));
      g.fill(Ui.round(x, y, w, h, 14.0F));
      this.hits.add(x, y, w, h, () -> this.startTyping(page));
      if (page != null && !this.typing) {
         this.hits.hold(x, y, w, h, () -> new Menu().add("Copy Link", Icons.COPY, () -> copy(os, page.url())).add("Reload", Icons.BACK, page::reload));
      }

      Font font = os.fonts.thai(20.0F);
      float base = y + h * 0.5F + 7.0F;
      if (this.typing) {
         Icons.MAGNIFIER.draw(g, x + 24.0F, y + h * 0.5F, 18.0F, Ui.SECONDARY);
         float tx = x + 44.0F;
         float room = w - 92.0F;
         if (this.query.isEmpty()) {
            Ui.text(g, font, Ui.SECONDARY, "Search or type an address", tx, base);
         }

         // The end of the text stays in view.
         String shown = this.query;
         while (!shown.isEmpty() && Ui.width(g, font, shown) > room) {
            shown = shown.substring(shown.offsetByCodePoints(0, 1));
         }

         float tw = Ui.width(g, font, shown);
         if (this.fresh && !shown.isEmpty()) {
            g.setColor(new Color(0, 122, 255, 60));
            g.fillRect((int)tx - 2, (int)(y + 9.0F), (int)tw + 4, (int)(h - 18.0F));
         }

         Ui.text(g, font, Ui.LABEL, shown, tx, base);
         if (System.currentTimeMillis() / 530L % 2L == 0L) {
            g.setColor(Ui.BLUE);
            g.fillRect((int)(tx + tw) + 2, (int)(y + 11.0F), 2, (int)(h - 22.0F));
         }

         if (!this.query.isEmpty()) {
            cross(g, x + w - 24.0F, y + h * 0.5F, 6.0F, Ui.SECONDARY);
            this.hits.add(x + w - 48.0F, y, 48.0F, h, () -> this.query = "");
         }
      } else if (page == null) {
         Icons.MAGNIFIER.draw(g, x + 24.0F, y + h * 0.5F, 18.0F, Ui.SECONDARY);
         Ui.text(g, font, Ui.SECONDARY, "Search or type an address", x + 44.0F, base);
      } else {
         String host = Ui.fit(g, font, PhoneBrowser.hostOf(page.url()), w - 140.0F);
         float tw = Ui.width(g, font, host);
         float tx = x + (w - tw) * 0.5F;
         Ui.text(g, font, Ui.LABEL, host, tx, base);
         if (page.url().startsWith("https:")) {
            lock(g, tx - 15.0F, y + h * 0.5F, Ui.SECONDARY);
         }

         reload(g, x + w - 26.0F, y + h * 0.5F, 9.0F, Ui.SECONDARY);
         this.hits.add(x + w - 54.0F, y, 54.0F, h, page::reload);
      }
   }

   private void startTyping(PhonePage page) {
      if (!this.typing) {
         if (page != null && page.typing()) {
            page.leaveField();
         }

         this.typing = true;
         this.query = page == null ? "" : page.url();
         this.fresh = !this.query.isEmpty();
      }
   }

   private static void lock(Graphics2D g, float cx, float cy, Color c) {
      g.setColor(c);
      g.fill(Ui.round(cx - 6.0F, cy - 1.0F, 12.0F, 9.0F, 2.5F));
      g.setStroke(new BasicStroke(1.8F));
      g.draw(new Arc2D.Float(cx - 3.8F, cy - 7.5F, 7.6F, 12.0F, 0.0F, 180.0F, Arc2D.OPEN));
   }

   private static void reload(Graphics2D g, float cx, float cy, float r, Color c) {
      g.setColor(c);
      g.setStroke(new BasicStroke(2.4F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new Arc2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F, 40.0F, 290.0F, Arc2D.OPEN));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx + r * 1.15F, cy - r * 1.25F);
      p.lineTo(cx + r * 0.9F, cy - r * 0.45F);
      p.lineTo(cx + r * 0.1F, cy - r * 0.62F);
      g.draw(p);
   }

   private static void cross(Graphics2D g, float cx, float cy, float r, Color c) {
      g.setStroke(new BasicStroke(2.5F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.setColor(c);
      g.draw(new Line2D.Float(cx - r, cy - r, cx + r, cy + r));
      g.draw(new Line2D.Float(cx - r, cy + r, cx + r, cy - r));
   }

   /** Back, forward, bookmark, turn, and the start page. */
   private void tools(Graphics2D g, PhoneOS os, PhoneBrowser browser, PhonePage page) {
      g.setColor(BAR);
      g.fillRect(0, PAGE_END, PhoneOS.W, PhoneOS.H - PAGE_END);
      g.setColor(Ui.SEPARATOR);
      g.fillRect(0, PAGE_END, PhoneOS.W, 1);
      float cy = PAGE_END + 36.0F;
      float step = PhoneOS.W / 7.0F;
      Icons.CHEVRON_LEFT.draw(g, step * 0.5F, cy, 30.0F, Ui.BLUE);
      this.tool(0, () -> this.pageBack(page));
      Icons.CHEVRON_RIGHT.draw(g, step * 1.5F, cy, 30.0F, browser.canForward() ? Ui.BLUE : FAINT);
      this.tool(1, () -> browser.move(1));
      boolean kept = browser.bookmarked(page.url());
      star(g, step * 2.5F, cy, 15.0F, Ui.BLUE, kept);
      this.tool(2, () -> browser.toggleBookmark(page.title(), page.url()));
      // Two corners: turn sideways.
      g.setColor(Ui.BLUE);
      g.setStroke(new BasicStroke(3.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(Ui.round(step * 3.5F - 15.0F, cy - 9.0F, 30.0F, 18.0F, 4.0F));
      this.tool(3, () -> this.turn(os, true));
      float tx = step * 4.5F;
      g.draw(Ui.round(tx - 13.0F, cy - 13.0F, 26.0F, 26.0F, 6.0F));
      Ui.center(g, os.fonts.bold(15.0F), Ui.BLUE, String.valueOf(browser.tabs().size()), tx, cy + 5.5F);
      this.tool(4, () -> this.showTabs(browser));
      os.corners(g, this.hits, step * 5.5F, cy, Ui.BLUE);
      Icons.GRID.draw(g, step * 6.5F, cy, 28.0F, Ui.BLUE);
      this.tool(6, () -> {
         this.home = true;
         this.editing = false;
         this.touch.stop();
      });
   }

   private void tool(int i, Runnable action) {
      this.hits.add(PhoneOS.W / 7.0F * i, PAGE_END, PhoneOS.W / 7.0F, PhoneOS.HOME_BAR_ZONE - PAGE_END, action);
   }

   private static void star(Graphics2D g, float cx, float cy, float r, Color c, boolean filled) {
      Path2D.Float p = new Path2D.Float();
      for (int i = 0; i < 10; i++) {
         double a = Math.PI * i / 5.0 - Math.PI / 2.0;
         double k = i % 2 == 0 ? r : r * 0.45;
         if (i == 0) {
            p.moveTo(cx + Math.cos(a) * k, cy + Math.sin(a) * k);
         } else {
            p.lineTo(cx + Math.cos(a) * k, cy + Math.sin(a) * k);
         }
      }

      p.closePath();
      g.setColor(c);
      g.setStroke(new BasicStroke(2.6F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      if (filled) {
         g.fill(p);
      }

      g.draw(p);
   }

   private void pageBack(PhonePage page) {
      this.touch.stop();
      if (PhoneBrowser.get().canBack()) {
         PhoneBrowser.get().move(-1);
      } else {
         this.home = true;
      }
   }

   private static void copy(PhoneOS os, String url) {
      Device.get().copy(url);
      os.undo("Link copied", null);
   }

   // ------------------------------------------------------------------ tabs and history

   private void showTabs(PhoneBrowser browser) {
      browser.portrait();
      this.show(Over.TABS);
   }

   private void show(Over what) {
      this.over = what;
      this.overScroll = 0.0F;
      this.typing = false;
      this.touch.stop();
      this.hits.bump();
   }

   private void tabs(Graphics2D g, PhoneOS os, PhoneBrowser browser) {
      List<BrowserTab> all = browser.tabs();
      g.setColor(Ui.GROUPED_BG);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      float cw = (PhoneOS.W - Ui.MARGIN * 3.0F) * 0.5F;
      float ch = 244.0F;
      this.overScroll = Math.max(0.0F, Math.min(this.overScroll, 84.0F + (all.size() + 1) / 2 * (ch + 16.0F) - PAGE_END + 16.0F));
      Font f = os.fonts.thaiBold(16.0F);
      for (int i = 0; i < all.size(); i++) {
         BrowserTab t = all.get(i);
         float x = Ui.MARGIN + i % 2 * (cw + Ui.MARGIN);
         float y = 84.0F + i / 2 * (ch + 16.0F) - this.overScroll;
         if (y > PAGE_END || y + ch < 0.0F) {
            continue;
         }

         Shape card = Ui.round(x, y, cw, ch, 18.0F);
         g.setColor(Ui.CARD);
         g.fill(card);
         Shape clip = g.getClip();
         g.clip(card);
         if (t.picture() != null) {
            g.drawImage(t.picture(), (int)x, (int)y + 44, (int)Math.ceil(cw) + 1, (int)ch - 44, null);
         } else if (!t.url().isEmpty()) {
            Ui.center(g, os.fonts.bold(56.0F), Ui.TERTIARY, PhoneBrowser.hostOf(t.url()).substring(0, 1).toUpperCase(), x + cw * 0.5F, y + 160.0F);
         } else {
            Icons.GRID.draw(g, x + cw * 0.5F, y + 142.0F, 48.0F, Ui.TERTIARY);
         }

         g.setClip(clip);
         Ui.text(g, f, Ui.LABEL, Ui.fit(g, f, t.title(), cw - 62.0F), x + 14.0F, y + 28.0F);
         if (t == browser.tab()) {
            g.setColor(Ui.BLUE);
            g.setStroke(new BasicStroke(3.5F));
            g.draw(card);
         }

         this.hits.add(x, y, cw, ch, () -> {
            browser.choose(t);
            this.home = t.url().isEmpty();
            this.over = Over.NONE;
         });
         this.hits.hold(x, y, cw, ch, () -> new Menu().add(!t.url().isEmpty(), "Copy Link", Icons.COPY, () -> copy(os, t.url())).red("Close Tab", Icons.TRASH, () -> this.closeTab(os, browser, t)));
         cross(g, x + cw - 22.0F, y + 22.0F, 6.0F, Ui.SECONDARY);
         this.hits.add(x + cw - 46.0F, y, 46.0F, 46.0F, () -> this.closeTab(os, browser, t));
      }

      g.setColor(Ui.GROUPED_BG);
      g.fillRect(0, 0, PhoneOS.W, 68);
      g.setColor(BAR);
      g.fillRect(0, PAGE_END, PhoneOS.W, PhoneOS.H - PAGE_END);
      g.setColor(Ui.SEPARATOR);
      g.fillRect(0, PAGE_END, PhoneOS.W, 1);
      float cy = PAGE_END + 36.0F;
      this.hits.add(0.0F, PAGE_END, PhoneOS.W, PhoneOS.HOME_BAR_ZONE - PAGE_END, () -> {
      });
      Ui.text(g, os.fonts.regular(20.0F), Ui.BLUE, "History", Ui.MARGIN, cy + 7.0F);
      this.hits.add(0.0F, PAGE_END, 120.0F, PhoneOS.HOME_BAR_ZONE - PAGE_END, () -> this.show(Over.HISTORY));
      if (all.size() < PhoneBrowser.MOST_TABS) {
         Icons.PLUS.draw(g, PhoneOS.W * 0.5F, cy, 30.0F, Ui.BLUE);
         this.hits.add(PhoneOS.W * 0.5F - 50.0F, PAGE_END, 100.0F, PhoneOS.HOME_BAR_ZONE - PAGE_END, () -> {
            browser.newTab();
            this.home = true;
            this.over = Over.NONE;
         });
      }

      Ui.right(g, os.fonts.semibold(20.0F), Ui.BLUE, "Done", PhoneOS.W - Ui.MARGIN, cy + 7.0F);
      this.hits.add(PhoneOS.W - 120.0F, PAGE_END, 120.0F, PhoneOS.HOME_BAR_ZONE - PAGE_END, () -> this.over = Over.NONE);
   }

   private void closeTab(PhoneOS os, PhoneBrowser browser, BrowserTab t) {
      boolean empty = t.url().isEmpty();
      Runnable back = browser.closeTab(t);
      this.home |= browser.url().isEmpty();
      if (!empty && back != null) {
         os.undo("Tab closed", () -> {
            back.run();
            this.hits.bump();
         });
      }
   }

   private void history(Graphics2D g, PhoneOS os, PhoneBrowser browser) {
      List<PhoneBrowser.Visit> all = browser.history();
      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      java.time.LocalDate today = java.time.LocalDate.now();
      java.time.ZoneId zone = java.time.ZoneId.systemDefault();
      java.time.format.DateTimeFormatter hm = java.time.format.DateTimeFormatter.ofPattern("HH:mm");
      Font tf = os.fonts.thai(20.0F);
      Font small = os.fonts.regular(16.0F);
      float y = 176.0F - this.overScroll;
      java.time.LocalDate day = null;
      for (PhoneBrowser.Visit v : all) {
         java.time.ZonedDateTime at = java.time.Instant.ofEpochMilli(v.at()).atZone(zone);
         if (!at.toLocalDate().equals(day)) {
            day = at.toLocalDate();
            if (y > 80.0F && y < PhoneOS.H) {
               String name = day.equals(today) ? "Today" : day.equals(today.minusDays(1)) ? "Yesterday" : day.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", java.util.Locale.ENGLISH));
               Ui.text(g, os.fonts.bold(20.0F), Ui.LABEL, name, Ui.MARGIN, y + 34.0F);
            }

            y += 48.0F;
         }

         if (y > 80.0F && y < PhoneOS.H) {
            Ui.text(g, tf, Ui.LABEL, Ui.fit(g, tf, v.title(), PhoneOS.W - 110.0F), Ui.MARGIN, y + 28.0F);
            Ui.text(g, small, Ui.SECONDARY, Ui.fit(g, small, PhoneBrowser.hostOf(v.url()), PhoneOS.W - 110.0F), Ui.MARGIN, y + 52.0F);
            Ui.right(g, small, Ui.SECONDARY, at.format(hm), PhoneOS.W - Ui.MARGIN, y + 28.0F);
            g.setColor(Ui.SEPARATOR);
            g.fillRect((int)Ui.MARGIN, (int)y + 65, PhoneOS.W, 1);
            this.hits.add(0.0F, y, PhoneOS.W, 66.0F, () -> {
               this.over = Over.NONE;
               this.open(v.url());
            });
            this.hits.hold(0.0F, y, PhoneOS.W, 66.0F, () -> new Menu().add("Open in New Tab", Icons.PLUS, () -> {
               browser.newTab();
               this.over = Over.NONE;
               this.open(v.url());
            }).add("Copy Link", Icons.COPY, () -> copy(os, v.url())).red("Delete", Icons.TRASH, () -> os.undo("Deleted from the history", browser.forget(v))));
         }

         y += 66.0F;
      }

      float over = y + this.overScroll - 1030.0F;
      this.overScroll = Math.max(0.0F, Math.min(this.overScroll, over));
      if (all.isEmpty()) {
         Ui.center(g, os.fonts.semibold(23.0F), Ui.LABEL, "No History", PhoneOS.W * 0.5F, 480.0F);
      }

      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, PhoneOS.W, 172);
      this.hits.add(0.0F, 0.0F, PhoneOS.W, 172.0F, () -> {
      });
      Ui.largeTitle(g, os, "History", 158.0F, Ui.LABEL);
      Ui.right(g, os.fonts.semibold(21.0F), Ui.BLUE, "Done", PhoneOS.W - Ui.MARGIN, 104.0F);
      this.hits.add(PhoneOS.W - 110.0F, 68.0F, 110.0F, 54.0F, () -> this.over = Over.NONE);
      if (!all.isEmpty()) {
         Ui.text(g, os.fonts.regular(21.0F), Ui.RED, Lang.of("Clear", "Clear (list)"), Ui.MARGIN, 104.0F);
         this.hits.add(0.0F, 68.0F, 110.0F, 54.0F, () -> os.undo("History cleared", browser.forgetAll()));
      }
   }

   @Override
   public Menu menu(float x, float y, PhoneOS os) {
      this.menuX = x;
      this.menuY = y;
      return this.hits.menu(x, y);
   }

   /** A right click on the page: its menu comes when the page has answered. */
   @Override
   public boolean secondaryClick(PhoneOS os) {
      PhonePage page = this.current();
      if (this.question != null || page == null || page.choice() != null || page.failed() != null || this.hits.at(this.menuX, this.menuY)
         || this.menuY < this.pageTop(page) || !this.land && this.menuY >= PAGE_END) {
         return false;
      }

      this.ask(page, this.menuX, this.menuY);
      return true;
   }

   // ------------------------------------------------------------------ the start page

   private void start(Graphics2D g, PhoneOS os, PhoneBrowser browser) {
      Ui.text(g, os.fonts.bold(24.0F), Ui.LABEL, "Sites", Ui.MARGIN, 172.0F);
      float y = this.tiles(g, os, List.of(SITES), 192.0F, 0, false);
      List<PhoneBrowser.Bookmark> marks = browser.bookmarks();
      y += 34.0F;
      Ui.text(g, os.fonts.bold(24.0F), Ui.LABEL, "Bookmarks", Ui.MARGIN, y);
      if (marks.isEmpty()) {
         Ui.text(g, os.fonts.regular(18.0F), Ui.SECONDARY, "Tap the star under a page to keep it here.", Ui.MARGIN, y + 36.0F);
         y += 60.0F;
      } else {
         Ui.right(g, os.fonts.regular(20.0F), Ui.BLUE, this.editing ? "Done" : "Edit", PhoneOS.W - Ui.MARGIN, y);
         this.hits.add(PhoneOS.W - 100.0F, y - 30.0F, 100.0F, 44.0F, () -> this.editing = !this.editing);
         // What fits; the oldest stay in the list.
         List<PhoneBrowser.Bookmark> shown = marks.size() > 12 ? marks.subList(marks.size() - 12, marks.size()) : marks;
         y = this.tiles(g, os, shown, y + 20.0F, 4, this.editing);
      }

      if (browser.visited()) {
         this.row(g, os, 890.0F, Lang.f("Back to {}", PhoneBrowser.hostOf(browser.url())), Ui.BLUE, () -> this.home = false);
      }

      int n = browser.tabs().size();
      this.half(g, os, 0, n + (n == 1 ? " tab" : " tabs"), () -> this.showTabs(browser));
      this.half(g, os, 1, "History", () -> this.show(Over.HISTORY));
      this.row(g, os, 962.0F, browser.clearing() ? "Removing…" : "Remove website data", Ui.PINK, browser::clear);
   }

   /** One of two buttons side by side. */
   private void half(Graphics2D g, PhoneOS os, int i, String label, Runnable action) {
      float w = (PhoneOS.W - Ui.INSET * 2.0F - 12.0F) * 0.5F;
      float x = Ui.INSET + i * (w + 12.0F);
      g.setColor(Ui.CARD);
      g.fill(Ui.round(x, 818.0F, w, 60.0F, 14.0F));
      Ui.center(g, os.fonts.regular(20.0F), Ui.BLUE, label, x + w * 0.5F, 855.0F);
      this.hits.add(x, 818.0F, w, 60.0F, action);
   }

   private void row(Graphics2D g, PhoneOS os, float y, String label, Color c, Runnable action) {
      Ui.card(g, y, 60.0F, Ui.CARD);
      Font f = os.fonts.regular(20.0F);
      Ui.center(g, f, c, Ui.fit(g, f, label, 420.0F), PhoneOS.W * 0.5F, y + 37.0F);
      this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, 60.0F, action);
   }

   /** Rows of four tiles with a letter; returns where they end. */
   private float tiles(Graphics2D g, PhoneOS os, List<PhoneBrowser.Bookmark> sites, float top, int color, boolean remove) {
      float gap = (PhoneOS.W - Ui.MARGIN * 2.0F - TILE * 4.0F) / 3.0F;
      for (int i = 0; i < sites.size(); i++) {
         PhoneBrowser.Bookmark b = sites.get(i);
         float x = Ui.MARGIN + i % 4 * (TILE + gap);
         float y = top + i / 4 * 122.0F;
         g.setColor(TILES[(color + (color == 0 ? i : Math.floorMod(b.url().hashCode(), 4))) % TILES.length]);
         g.fill(Icons.squircle(x, y, TILE));
         String host = PhoneBrowser.hostOf(b.url());
         String letter = (color == 0 ? b.title() : host).substring(0, 1).toUpperCase();
         Ui.center(g, os.fonts.bold(38.0F), Color.WHITE, letter, x + TILE * 0.5F, y + TILE * 0.5F + 14.0F);
         Font f = os.fonts.thai(14.0F);
         Ui.center(g, f, Ui.LABEL, Ui.fit(g, f, b.title(), TILE + gap - 4.0F), x + TILE * 0.5F, y + TILE + 20.0F);
         if (remove) {
            g.setColor(Ui.GRAY);
            g.fill(new java.awt.geom.Ellipse2D.Float(x + TILE - 18.0F, y - 8.0F, 26.0F, 26.0F));
            cross(g, x + TILE - 5.0F, y + 5.0F, 5.0F, Color.WHITE);
         }

         this.hits.add(x, y - 8.0F, TILE + 8.0F, 116.0F, () -> {
            if (remove) {
               PhoneBrowser.get().toggleBookmark(b.title(), b.url());
            } else {
               this.open(b.url());
            }
         });
      }

      return top + (sites.size() + 3) / 4 * 122.0F;
   }

   private void open(String text) {
      if (PhoneBrowser.addressOf(text) != null) {
         PhoneBrowser.get().go(text);
         this.home = false;
         this.touch.stop();
      }
   }

   // ------------------------------------------------------------------ a list of the page

   private void sheet(Graphics2D g, PhoneOS os, PhonePage page, int w, int h) {
      PhonePage.Choice choice = page.choice();
      this.hits.clear();
      float sh = Math.min(this.land ? 440.0F : SHEET_H, choice.options().size() * SHEET_ROW + 40.0F);
      this.sheetY = h - sh;
      float max = Math.max(0.0F, choice.options().size() * SHEET_ROW + 40.0F - sh);
      this.sheetScroll = Math.max(0.0F, Math.min(max, this.sheetScroll));
      g.setColor(new Color(0, 0, 0, 90));
      g.fillRect(0, 0, w + 1, h + 1);
      g.setColor(Ui.SHEET);
      g.fill(Ui.round(0.0F, this.sheetY, w + 1, sh + 40.0F, 24.0F));
      Shape clip = g.getClip();
      g.clipRect(0, (int)this.sheetY + 12, w + 1, h);
      Font f = os.fonts.thai(21.0F);
      for (int i = 0; i < choice.options().size(); i++) {
         float y = this.sheetY + 12.0F + i * SHEET_ROW - this.sheetScroll;
         if (y < h && y + SHEET_ROW > this.sheetY) {
            boolean off = choice.off().get(i);
            Ui.text(g, f, off ? Ui.TERTIARY : i == choice.selected() ? Ui.BLUE : Ui.LABEL, Ui.fit(g, f, choice.options().get(i), w - 70.0F), 30.0F, y + 38.0F);
            g.setColor(Ui.SEPARATOR);
            g.fillRect(30, (int)(y + SHEET_ROW - 1.0F), w - 60, 1);
         }
      }

      g.setClip(clip);
   }

   private void releaseSheet(PhonePage page, float y) {
      PhonePage.Choice choice = page.choice();
      if (choice == null || this.sheetMoved) {
         return;
      }

      int i = y < this.sheetY ? -1 : (int)((y - this.sheetY - 12.0F + this.sheetScroll) / SHEET_ROW);
      if (i >= choice.options().size() || i >= 0 && choice.off().get(i)) {
         return;
      }

      page.choose(i);
      this.sheetScroll = 0.0F;
      this.hits.bump();
   }

   // ------------------------------------------------------------------ input

   private void turn(PhoneOS os, boolean sideways) {
      this.turned = sideways ? os : null;
      this.touch.stop();
      os.setLandscape(sideways);
      PhonePage page = PhoneBrowser.get().page();
      if (!sideways && page != null && page.full()) {
         page.leaveFull();
      }
   }

   private PhonePage current() {
      return this.home || this.over != Over.NONE ? null : PhoneBrowser.get().page();
   }

   private float lastY;

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      PhonePage page = this.current();
      this.lastY = y;
      this.onPage = false;
      PhoneBrowser.get().pictures().forget();
      if (this.question != null) {
         this.hits.press(x, y);
         return false;
      }

      this.onSheet = page != null && page.choice() != null;
      this.sheetMoved = false;
      if (this.onSheet) {
         return true;
      }

      boolean wasTyping = this.typing;
      if (this.hits.press(x, y)) {
         return false;
      }

      if (wasTyping) {
         // A tap beside the field only ends typing.
         this.typing = false;
         this.hits.bump();
         return false;
      }

      if (page != null && page.failed() == null && y >= this.pageTop(page) && (this.land || y < PAGE_END)) {
         this.onPage = true;
         this.asked = false;
         this.pressedAt = System.nanoTime();
         this.heldX = x;
         this.heldY = y;
         this.touch.press(x, y - this.pageTop(page));
      }

      return true;
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      PhonePage page = this.current();
      if (page == null) {
         return;
      }

      if (this.onSheet) {
         this.sheetMoved |= Math.abs(y - this.lastY) > 6.0F;
         if (this.sheetMoved) {
            this.sheetScroll += this.lastY - y;
            this.lastY = y;
            this.hits.bump();
         }
      } else if (this.onPage) {
         this.touch.drag(page, x, y - this.pageTop(page), this.scale());
      }
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      PhonePage page = this.current();
      if (page == null) {
         return;
      }

      if (this.onSheet) {
         this.releaseSheet(page, y);
      } else if (this.onPage) {
         this.onPage = false;
         PhoneBrowser.get().pictures().forget();
         this.touch.release(page, this.scale());
      }
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      if (this.question != null) {
         return;
      }

      if (this.over != Over.NONE) {
         this.overScroll -= (float)(amount * 90.0);
         this.hits.bump();
         return;
      }

      PhonePage page = this.current();
      if (page == null) {
         return;
      }

      if (page.choice() != null) {
         this.sheetScroll -= (float)(amount * 60.0);
         this.hits.bump();
      } else if (y >= this.pageTop(page)) {
         this.touch.stop();
         page.wheel(x / this.scale(), (y - this.pageTop(page)) / this.scale(), 0.0, -amount * 110.0);
      }
   }

   @Override
   public boolean back(PhoneOS os) {
      this.hits.bump();
      PhonePage page = this.current();
      if (this.question != null) {
         PhoneBrowser.get().downloads().answer(this.question, false);
      } else if (this.over != Over.NONE) {
         this.over = Over.NONE;
      } else if (this.typing) {
         this.typing = false;
      } else if (this.editing) {
         this.editing = false;
      } else if (page == null) {
         return false;
      } else if (page.choice() != null) {
         page.choose(-1);
      } else if (page.typing()) {
         page.leaveField();
      } else if (page.full() && os.sideways()) {
         page.leaveFull();
         if (this.ownFull) {
            this.ownFull = false;
            os.setBig(false);
         }
      } else if (os.big()) {
         os.setBig(false);
      } else if (os.landscapeActive()) {
         this.turn(os, false);
      } else {
         this.pageBack(page);
      }

      return true;
   }

   @Override
   public boolean typed(String text, PhoneOS os) {
      PhonePage page = this.current();
      if (this.typing) {
         if (this.fresh) {
            this.query = "";
            this.fresh = false;
         }

         if (this.query.length() + text.length() <= 2000) {
            this.query += text;
         }

         this.hits.bump();
         return true;
      } else if (page != null && page.typing()) {
         page.type(text);
         return true;
      }

      return false;
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      PhonePage page = this.current();
      if (this.typing) {
         if (Keys.enter(key)) {
            this.typing = false;
            this.fresh = false;
            this.open(this.query);
         } else if (key == Keys.BACKSPACE && !this.query.isEmpty()) {
            this.query = this.fresh ? "" : this.query.substring(0, this.query.offsetByCodePoints(this.query.length(), -1));
            this.fresh = false;
         }

         if (key == Keys.COPY) {
            Device.get().copy(this.query);
         }

         this.hits.bump();
         return true;
      } else if (page != null && page.typing()) {
         String name = Keys.name(key);
         if (name != null) {
            page.key(name);
         }

         return true;
      }

      return false;
   }

   @Override
   public boolean wantsText() {
      PhonePage page = this.current();
      return this.typing || page != null && page.typing();
   }

   @Override
   public void hidden() {
      PhoneBrowser.get().hidden();
   }

   @Override
   public boolean quit(PhoneOS os) {
      PhoneBrowser.get().quit();
      return true;
   }

   @Override
   public void closed() {
      this.typing = false;
      this.touch.stop();
      if (this.turned != null) {
         this.turned.setLandscape(false);
         this.turned = null;
      }
   }

   @Override
   public boolean canFull() {
      return this.landscape();
   }

   @Override
   public boolean landscape() {
      return !this.home && this.over == Over.NONE;
   }

   @Override
   public int stateHash() {
      PhonePage page = this.current();
      int h = this.hits.revision() * 31 + this.query.hashCode() + (this.home ? 1 : 0) + this.over.ordinal() * 3 + PhoneBrowser.get().bookmarks().size() * 7
         + (PhoneBrowser.get().clearing() ? 13 : 0) + PhoneBrowser.get().downloads().revision() * 1009;
      if (page != null) {
         h = h * 31 + page.revision();
      }

      // The caret, the spinner and a gliding page move on their own.
      boolean holding = this.onPage && !this.asked && this.touch.resting() || PhoneBrowser.get().pictures().asking();
      boolean unread = this.question != null && System.nanoTime() - this.questionAt < UNREAD_NANOS + 100_000_000L;
      boolean moving = holding || unread || this.typing || this.touch.gliding() || !this.home && this.over == Over.NONE && (page == null || page.frame() == null);
      return moving ? h * 31 + (int)(System.nanoTime() / 16_000_000L) : h;
   }

   @Override
   public boolean drawsOwnStatusBar() {
      return true;
   }
}
