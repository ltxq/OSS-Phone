package dev.ossphone.os.apps;

import dev.ossphone.air.AirItem;
import dev.ossphone.camera.ClipPlayer;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.PhotoRoll;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.imageio.ImageIO;

/** Photo library: the game's screenshots and videos, newest first. Click one to view it; drag sideways for the next. */
public final class PhotosApp implements PhoneApp {
   private static final int COLS = 3;
   private static final float GAP = 3.0F;
   private static final float CELL = (PhoneOS.W - GAP * (COLS - 1)) / COLS;
   private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy  HH:mm", Locale.ENGLISH);
   private static final ExecutorService LOADER = Executors.newSingleThreadExecutor(r -> {
      Thread t = new Thread(r, "ossphone-photos");
      t.setDaemon(true);
      return t;
   });
   private final Hits hits = new Hits();
   private final Map<Path, BufferedImage> thumbs = new ConcurrentHashMap<>();
   private final Map<Path, Boolean> loading = new ConcurrentHashMap<>();
   private List<Path> files = List.of();
   private float scrollY;
   private int viewing = -1;
   private BufferedImage full;
   private Path fullPath;
   private volatile int loaded;
   private boolean dragging;
   private float pressX;
   private float pressY;
   private float startScroll;
   private float dragDx;

   @Override
   public void opened(PhoneOS os) {
      this.note = null;
      this.reload();
   }

   private void reload() {
      this.files = PhotoRoll.library();
   }

   private void bring() {
      this.note = null;
      PhotoRoll.bring(added -> {
         this.note = added.isEmpty() ? "Could not read that picture" : null;
         this.fresh = true;
         this.loaded++;
      });
   }

   private static long modified(Path p) {
      try {
         return Files.getLastModifiedTime(p).toMillis();
      } catch (IOException var2) {
         return 0L;
      }
   }

   private BufferedImage thumb(Path p) {
      BufferedImage img = this.thumbs.get(p);
      if (img == null && this.loading.putIfAbsent(p, Boolean.TRUE) == null) {
         LOADER.submit(() -> {
            BufferedImage t = CameraApp.thumbnail(p);
            if (t != null) {
               this.thumbs.put(p, t);
            }

            this.loaded++;
         });
      }

      return img;
   }

   private PhotoEditor editor;
   private float seeking = -1.0F;
   private final Map<Path, Double> lengths = new ConcurrentHashMap<>();

   private static String time(double secs) {
      int s = secs > 0.0 ? Math.max(1, (int)Math.round(secs)) : 0;
      return s / 60 + ":" + String.format("%02d", s % 60);
   }

   @Override
   public void closed() {
      ClipPlayer.get().stop();
      this.editor = null;
      this.crop = null;
   }

   private void edit(PhoneOS os) {
      BufferedImage img = this.full;
      if (img != null) {
         this.editor = new PhotoEditor(img, os.fonts, saved -> {
            this.edited = saved;
            this.over = true;
            this.loaded++;
         });
      }
   }

   private volatile Path edited;
   private volatile boolean over;

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.hits.clear();
      WallpaperCrop crop = this.crop;
      if (crop != null) {
         crop.render(g, os);
         return;
      }

      if (this.over) {
         this.over = false;
         this.editor = null;
         if (this.edited != null) {
            // The new one is shown at once.
            this.reload();
            this.viewing = Math.max(0, this.files.indexOf(this.edited));
            this.edited = null;
         }
      }

      if (this.editor != null) {
         this.editor.render(g, os, mx, my);
         return;
      }

      if (this.fresh && this.viewing < 0) {
         this.fresh = false;
         this.scrollY = 0.0F;
         this.reload();
      }

      if (this.viewing >= 0 && this.viewing < this.files.size()) {
         this.viewer(g, os);
      } else {
         this.viewing = -1;
         this.library(g, os);
      }
   }

   private void library(Graphics2D g, PhoneOS os) {
      g.setColor(Color.WHITE);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      float top = 170.0F - this.scrollY;
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

      for (int i = 0; i < this.files.size(); i++) {
         float x = i % COLS * (CELL + GAP);
         float y = top + i / COLS * (CELL + GAP);
         if (y > PhoneOS.H || y + CELL < 0.0F) {
            continue;
         }

         Path p = this.files.get(i);
         BufferedImage t = this.thumb(p);
         if (t != null) {
            g.drawImage(t, (int)x, (int)y, (int)Math.ceil(CELL), (int)Math.ceil(CELL), null);
         } else {
            g.setColor(new Color(232, 232, 236));
            g.fillRect((int)x, (int)y, (int)Math.ceil(CELL), (int)Math.ceil(CELL));
         }

         if (PhotoRoll.video(p)) {
            double secs = this.lengths.computeIfAbsent(p, PhotoRoll::length);
            g.setPaint(new GradientPaint(0.0F, y + CELL - 40.0F, new Color(0, 0, 0, 0), 0.0F, y + CELL, new Color(0, 0, 0, 130)));
            g.fillRect((int)x, (int)(y + CELL - 40.0F), (int)Math.ceil(CELL), 41);
            play(g, x + 19.0F, y + CELL - 18.0F, 8.0F);
            if (secs > 0.0) {
               Ui.right(g, os.fonts.semibold(16.0F), Color.WHITE, time(secs), x + CELL - 10.0F, y + CELL - 12.0F);
            }
         }
      }

      // Title over a soft white fade.
      g.setPaint(new GradientPaint(0.0F, 120.0F, new Color(255, 255, 255, 250), 0.0F, 175.0F, new Color(255, 255, 255, 0)));
      g.fillRect(0, 0, PhoneOS.W, 175);
      g.setColor(new Color(255, 255, 255, 250));
      g.fillRect(0, 0, PhoneOS.W, 120);
      Ui.text(g, os.fonts.bold(40.0F), Ui.LABEL, "Library", Ui.MARGIN, 128.0F);
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, this.note != null ? this.note : this.files.size() + " Items", Ui.MARGIN, 154.0F);
      Icons.PLUS.draw(g, PhoneOS.W - 42.0F, 114.0F, 28.0F, Ui.BLUE);
      this.hits.add(PhoneOS.W - 84.0F, 72.0F, 84.0F, 84.0F, this::bring);
      if (this.files.isEmpty()) {
         Ui.center(g, os.fonts.semibold(26.0F), Ui.LABEL, "No Photos", PhoneOS.W * 0.5F, 480.0F);
         Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "Photos from Camera and screenshots (F2)", PhoneOS.W * 0.5F, 514.0F);
         Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "show up here. Click + to add from your computer.", PhoneOS.W * 0.5F, 538.0F);
      }

      // Years / Months / All.
      float w = 300.0F;
      float x = (PhoneOS.W - w) * 0.5F;
      g.setColor(new Color(40, 40, 44, 200));
      g.fill(Ui.round(x, 960.0F, w, 50.0F, 25.0F));
      g.setColor(new Color(110, 110, 116, 220));
      g.fill(Ui.round(x + w - 104.0F, 964.0F, 100.0F, 42.0F, 21.0F));
      Ui.center(g, os.fonts.semibold(17.0F), Color.WHITE, "Years", x + 50.0F, 991.0F);
      Ui.center(g, os.fonts.semibold(17.0F), Color.WHITE, "Months", x + 150.0F, 991.0F);
      Ui.center(g, os.fonts.semibold(17.0F), Color.WHITE, "All", x + w - 54.0F, 991.0F);
   }

   @Override
   public boolean landscape() {
      // Only a photo turns sideways; the library stays upright.
      return this.viewing >= 0 && this.editor == null && this.crop == null;
   }

   private static void play(Graphics2D g, float cx, float cy, float r) {
      java.awt.geom.Path2D.Float p = new java.awt.geom.Path2D.Float();
      p.moveTo(cx - r * 0.7F, cy - r);
      p.lineTo(cx + r, cy);
      p.lineTo(cx - r * 0.7F, cy + r);
      p.closePath();
      g.setColor(Color.WHITE);
      g.fill(p);
   }

   private static final float BAR_X = 78.0F;
   private static final float BAR_Y = 930.0F;

   private float barX(boolean land) {
      return land ? 150.0F : BAR_X;
   }

   private float barEnd(boolean land) {
      return land ? PhoneOS.LW - 110.0F : PhoneOS.W - BAR_X;
   }

   private float barY(boolean land) {
      return land ? PhoneOS.LH - 40.0F : BAR_Y;
   }

   /** Play, pause and the place in a video, over its picture. */
   private void videoControls(Graphics2D g, PhoneOS os, Path p, boolean land) {
      ClipPlayer c = ClipPlayer.get();
      boolean on = c.plays(p);
      float cx = land ? PhoneOS.LW * 0.5F : PhoneOS.W * 0.5F;
      float cy = land ? PhoneOS.LH * 0.5F : 546.0F;
      if (!on || c.paused()) {
         g.setColor(new Color(0, 0, 0, 120));
         g.fill(new java.awt.geom.Ellipse2D.Float(cx - 44.0F, cy - 44.0F, 88.0F, 88.0F));
         play(g, cx + 3.0F, cy, 20.0F);
      } else if (c.picture() == null) {
         Ui.center(g, os.fonts.semibold(18.0F), Color.WHITE, "Loading\u2026", cx, cy);
      }

      if (c.problem() != null && !on) {
         Ui.center(g, os.fonts.semibold(17.0F), Color.WHITE, c.problem(), cx, cy + 84.0F);
      }

      double all = on && c.length() > 0.0 ? c.length() : this.lengths.computeIfAbsent(p, PhotoRoll::length);
      double at = this.seeking >= 0.0F ? this.seeking * all : on ? c.at() : 0.0;
      float x = this.barX(land);
      float end = this.barEnd(land);
      float y = this.barY(land);
      float part = all <= 0.0 ? 0.0F : (float)Math.max(0.0, Math.min(1.0, at / all));
      g.setColor(new Color(255, 255, 255, 80));
      g.fill(Ui.round(x, y - 3.0F, end - x, 6.0F, 3.0F));
      g.setColor(Color.WHITE);
      g.fill(Ui.round(x, y - 3.0F, (end - x) * part, 6.0F, 3.0F));
      g.fill(new java.awt.geom.Ellipse2D.Float(x + (end - x) * part - 9.0F, y - 9.0F, 18.0F, 18.0F));
      Ui.right(g, os.fonts.regular(15.0F), Color.WHITE, time(at), x - 16.0F, y + 5.0F);
      Ui.text(g, os.fonts.regular(15.0F), Color.WHITE, time(all), end + 16.0F, y + 5.0F);
   }

   private void toggle(Path p) {
      ClipPlayer c = ClipPlayer.get();
      if (c.plays(p)) {
         c.pause(!c.paused());
      } else {
         c.play(p);
      }
   }

   private void viewer(Graphics2D g, PhoneOS os) {
      boolean land = os.landscapeLayout();
      this.sideways = land;
      g.setColor(Color.BLACK);
      g.fillRect(0, 0, (int)PhoneOS.LW + 1, (int)PhoneOS.H);
      Path p = this.files.get(this.viewing);
      if (!p.equals(this.fullPath)) {
         this.fullPath = p;
         this.full = null;
         if (!ClipPlayer.get().plays(p)) {
            ClipPlayer.get().stop();
         }

         this.wallpaperNote = null;
         LOADER.submit(() -> {
            try {
               BufferedImage img = PhotoRoll.video(p) ? PhotoRoll.firstPicture(p) : ImageIO.read(p.toFile());
               if (p.equals(this.fullPath)) {
                  this.full = img;
               }
            } catch (IOException var3) {
            }

            this.loaded++;
         });
      }

      BufferedImage img = this.full != null ? this.full : this.thumbs.get(p);
      boolean video = PhotoRoll.video(p);
      if (video && ClipPlayer.get().plays(p) && ClipPlayer.get().picture() != null) {
         img = ClipPlayer.get().picture();
      }

      if (img != null && land) {
         float scale = Math.min(PhoneOS.LW / img.getWidth(), PhoneOS.LH / img.getHeight());
         float w = img.getWidth() * scale;
         float h = img.getHeight() * scale;
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         g.drawImage(img, (int)((PhoneOS.LW - w) * 0.5F + this.dragDx), (int)((PhoneOS.LH - h) * 0.5F), (int)w, (int)h, null);
      }

      if (land) {
         // Sideways the photo gets the whole screen; only a way back stays on top of it.
         g.setColor(new Color(0, 0, 0, 90));
         g.fill(new java.awt.geom.Ellipse2D.Float(20.0F, 20.0F, 52.0F, 52.0F));
         Icons.CHEVRON_LEFT.draw(g, 46.0F, 46.0F, 26.0F, Color.WHITE);
         this.hits.add(10.0F, 10.0F, 80.0F, 80.0F, this::leave);
         if (video) {
            this.videoControls(g, os, p, true);
         }

         return;
      }

      if (img != null) {
         float scale = Math.min((float)PhoneOS.W / img.getWidth(), 760.0F / img.getHeight());
         float w = img.getWidth() * scale;
         float h = img.getHeight() * scale;
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         g.drawImage(img, (int)((PhoneOS.W - w) * 0.5F + this.dragDx), (int)(546.0F - h * 0.5F), (int)w, (int)h, null);
      }

      String when = DATE.format(Instant.ofEpochMilli(modified(p)).atZone(ZoneId.systemDefault()));
      Icons.CHEVRON_LEFT.draw(g, 34.0F, 100.0F, 28.0F, Color.WHITE);
      Ui.center(g, os.fonts.semibold(19.0F), Color.WHITE, when, PhoneOS.W * 0.5F, 100.0F);
      Ui.center(g, os.fonts.regular(15.0F), Ui.DARK_SECONDARY, (this.viewing + 1) + " of " + this.files.size(), PhoneOS.W * 0.5F, 124.0F);
      this.hits.add(0.0F, 66.0F, 110.0F, 70.0F, this::leave);
      if (video) {
         this.videoControls(g, os, p, false);
         Ui.center(g, os.fonts.regular(14.0F), Ui.DARK_SECONDARY, "In the screenshots folder: " + p.getFileName(), PhoneOS.W * 0.5F, 990.0F);
         return;
      }

      Icons.SHARE.draw(g, PhoneOS.W - 38.0F, 98.0F, 30.0F, Color.WHITE);
      this.hits.add(PhoneOS.W - 80.0F, 66.0F, 80.0F, 70.0F, () -> AirApp.share(os, AirItem.photo(p)));
      // Use as Wallpaper.
      float bw = 230.0F;
      float bx = (PhoneOS.W - bw) * 0.5F;
      g.setColor(new Color(255, 255, 255, 40));
      g.fill(Ui.round(bx, 960.0F, bw, 48.0F, 24.0F));
      Ui.center(g, os.fonts.semibold(18.0F), Color.WHITE, this.wallpaperNote != null ? this.wallpaperNote : "Use as Wallpaper", PhoneOS.W * 0.5F, 991.0F);
      g.setColor(new Color(255, 255, 255, 40));
      g.fill(Ui.round(24.0F, 960.0F, 104.0F, 48.0F, 24.0F));
      Ui.center(g, os.fonts.semibold(18.0F), Color.WHITE, "Edit", 76.0F, 991.0F);
      this.hits.add(24.0F, 960.0F, 104.0F, 48.0F, () -> this.edit(os));
      this.hits.add(bx, 960.0F, bw, 48.0F, () -> this.crop(p));
   }

   /** Opens the picture as it will fill the screen, to move and scale it. */
   private void crop(Path p) {
      if (this.wallpaperNote != null && this.wallpaperNote.equals("Opening\u2026")) {
         return;
      }

      BufferedImage pic = p.equals(this.fullPath) ? this.full : null;
      this.wallpaperNote = "Opening\u2026";
      Thread.ofVirtual().start(() -> {
         try {
            WallpaperCrop c = new WallpaperCrop(pic != null ? pic : ImageIO.read(p.toFile()), -1, what -> {
               this.wallpaperNote = what;
               this.crop = null;
               this.loaded++;
            });
            this.wallpaperNote = null;
            if (this.viewing >= 0 && p.equals(this.fullPath)) {
               this.crop = c;
            }
         } catch (Exception | OutOfMemoryError e) {
            this.wallpaperNote = "Could not open";
         }

         this.loaded++;
      });
   }

   private void leave() {
      this.viewing = -1;
      ClipPlayer.get().stop();
   }

   private boolean onBar(float x, float y) {
      return this.viewing >= 0 && this.viewing < this.files.size() && PhotoRoll.video(this.files.get(this.viewing)) && Math.abs(y - this.barY(this.sideways)) < 26.0F
         && x > this.barX(this.sideways) - 14.0F && x < this.barEnd(this.sideways) + 14.0F && ClipPlayer.get().plays(this.files.get(this.viewing));
   }

   private float partOf(float x) {
      return Math.max(0.0F, Math.min(1.0F, (x - this.barX(this.sideways)) / (this.barEnd(this.sideways) - this.barX(this.sideways))));
   }

   private boolean sideways;
   private volatile WallpaperCrop crop;
   private volatile String wallpaperNote;
   private volatile String note;
   private volatile boolean fresh;

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      WallpaperCrop crop = this.crop;
      if (crop != null) {
         return crop.press(x, y);
      } else if (this.editor != null) {
         return this.editor.press(x, y);
      } else if (this.hits.press(x, y)) {
         return false;
      } else {
         this.dragging = true;
         this.pressX = x;
         this.pressY = y;
         this.startScroll = this.scrollY;
         this.dragDx = 0.0F;
         this.seeking = this.onBar(x, y) ? this.partOf(x) : -1.0F;
         return true;
      }
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      WallpaperCrop crop = this.crop;
      if (crop != null) {
         crop.drag(x, y);
      } else if (this.editor != null) {
         this.editor.drag(x, y);
      } else if (this.dragging) {
         if (this.seeking >= 0.0F) {
            this.seeking = this.partOf(x);
         } else if (this.viewing >= 0) {
            this.dragDx = x - this.pressX;
         } else {
            this.scrollY = this.clampScroll(this.startScroll - (y - this.pressY));
         }

         this.hits.bump();
      }
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      WallpaperCrop crop = this.crop;
      if (crop != null) {
         crop.release();
         return;
      } else if (this.editor != null) {
         this.editor.release();
         return;
      }

      boolean tap = Math.abs(x - this.pressX) < 8.0F && Math.abs(y - this.pressY) < 8.0F;
      this.dragging = false;
      if (this.seeking >= 0.0F) {
         ClipPlayer.get().seek(this.seeking * ClipPlayer.get().length());
         this.seeking = -1.0F;
      } else if (this.viewing >= 0) {
         if (tap && this.viewing < this.files.size() && PhotoRoll.video(this.files.get(this.viewing)) && (this.sideways || y > 140.0F && y < 900.0F)) {
            this.toggle(this.files.get(this.viewing));
         } else if (this.dragDx < -80.0F) {
            this.viewing = Math.min(this.files.size() - 1, this.viewing + 1);
         } else if (this.dragDx > 80.0F) {
            this.viewing = Math.max(0, this.viewing - 1);
         }

         this.dragDx = 0.0F;
      } else if (tap && y > 120.0F && y < 950.0F) {
         int col = Math.min(COLS - 1, (int)(x / (CELL + GAP)));
         int row = (int)((y - 170.0F + this.scrollY) / (CELL + GAP));
         int index = row * COLS + col;
         if (row >= 0 && index < this.files.size()) {
            this.viewing = index;
         }
      }

      this.hits.bump();
   }

   private float clampScroll(float s) {
      int rows = (this.files.size() + COLS - 1) / COLS;
      float max = Math.max(0.0F, 170.0F + rows * (CELL + GAP) - 940.0F);
      return Math.max(0.0F, Math.min(max, s));
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      WallpaperCrop crop = this.crop;
      if (crop != null) {
         crop.scroll(x, y, amount);
      } else if (this.editor != null) {
         this.editor.scroll(x, y, amount);
      } else if (this.viewing >= 0) {
         this.viewing = Math.max(0, Math.min(this.files.size() - 1, this.viewing + (amount > 0.0 ? -1 : 1)));
      } else {
         this.scrollY = this.clampScroll(this.scrollY - (float)amount * 90.0F);
      }

      this.hits.bump();
   }

   @Override
   public boolean back(PhoneOS os) {
      if (this.crop != null) {
         this.crop = null;
         this.hits.bump();
         return true;
      } else if (this.editor != null) {
         this.editor = null;
         this.hits.bump();
         return true;
      } else if (this.viewing >= 0) {
         this.leave();
         this.hits.bump();
         return true;
      } else {
         return false;
      }
   }

   @Override
   public int stateHash() {
      WallpaperCrop crop = this.crop;
      return (crop == null ? 0 : crop.revision() * 509 + 1) + ((this.hits.revision() * 31 + this.loaded) * 31 + this.files.size() + this.viewing) * 31 + java.util.Objects.hashCode(this.wallpaperNote) + ClipPlayer.get().revision() * 8191 + (this.editor == null ? 0 : this.editor.revision() * 127 + 1);
   }

   @Override
   public boolean darkStatusBar() {
      return this.viewing >= 0;
   }
}
