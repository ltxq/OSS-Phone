package dev.ossphone.os.apps;

import dev.ossphone.air.AirItem;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import javax.imageio.ImageIO;

/** Photo library: the game's screenshots, newest first. Click one to view it; drag sideways for the next. */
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
      this.reload();
   }

   private void reload() {
      Path dir = Device.get().photoDir();
      List<Path> found = new ArrayList<>();

      try (Stream<Path> s = Files.list(dir)) {
         s.filter(p -> {
            String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
            return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg");
         }).forEach(found::add);
      } catch (IOException | RuntimeException var5) {
      }

      found.sort((a, b) -> Long.compare(modified(b), modified(a)));
      this.files = found;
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

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.hits.clear();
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
      }

      // Title over a soft white fade.
      g.setPaint(new GradientPaint(0.0F, 120.0F, new Color(255, 255, 255, 250), 0.0F, 175.0F, new Color(255, 255, 255, 0)));
      g.fillRect(0, 0, PhoneOS.W, 175);
      g.setColor(new Color(255, 255, 255, 250));
      g.fillRect(0, 0, PhoneOS.W, 120);
      Ui.text(g, os.fonts.bold(40.0F), Ui.LABEL, "Library", Ui.MARGIN, 128.0F);
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, this.files.size() + " Items", Ui.MARGIN, 154.0F);
      if (this.files.isEmpty()) {
         Ui.center(g, os.fonts.semibold(26.0F), Ui.LABEL, "No Photos", PhoneOS.W * 0.5F, 480.0F);
         Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "Photos from Camera and screenshots (F2)", PhoneOS.W * 0.5F, 514.0F);
         Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "show up here.", PhoneOS.W * 0.5F, 538.0F);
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
      return this.viewing >= 0;
   }

   private void viewer(Graphics2D g, PhoneOS os) {
      boolean land = os.landscapeLayout();
      g.setColor(Color.BLACK);
      g.fillRect(0, 0, (int)PhoneOS.LW + 1, (int)PhoneOS.H);
      Path p = this.files.get(this.viewing);
      if (!p.equals(this.fullPath)) {
         this.fullPath = p;
         this.full = null;
         this.wallpaperNote = null;
         LOADER.submit(() -> {
            try {
               BufferedImage img = ImageIO.read(p.toFile());
               if (p.equals(this.fullPath)) {
                  this.full = img;
               }
            } catch (IOException var3) {
            }

            this.loaded++;
         });
      }

      BufferedImage img = this.full != null ? this.full : this.thumbs.get(p);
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
         this.hits.add(10.0F, 10.0F, 80.0F, 80.0F, () -> this.viewing = -1);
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
      this.hits.add(0.0F, 66.0F, 110.0F, 70.0F, () -> this.viewing = -1);
      Icons.SHARE.draw(g, PhoneOS.W - 38.0F, 98.0F, 30.0F, Color.WHITE);
      this.hits.add(PhoneOS.W - 80.0F, 66.0F, 80.0F, 70.0F, () -> AirApp.share(os, AirItem.photo(p)));
      // Use as Wallpaper.
      float bw = 230.0F;
      float bx = (PhoneOS.W - bw) * 0.5F;
      g.setColor(new Color(255, 255, 255, 40));
      g.fill(Ui.round(bx, 960.0F, bw, 48.0F, 24.0F));
      Ui.center(g, os.fonts.semibold(18.0F), Color.WHITE, this.wallpaperNote != null ? this.wallpaperNote : "Use as Wallpaper", PhoneOS.W * 0.5F, 991.0F);
      this.hits.add(bx, 960.0F, bw, 48.0F, () -> {
         BufferedImage pic = this.full;
         Path file = p;
         this.wallpaperNote = "Setting...";
         Thread.ofVirtual().start(() -> {
            try {
               BufferedImage chosen = pic != null ? pic : ImageIO.read(file.toFile());
               dev.ossphone.OssConfig.get().setCustomWallpaper(chosen);
               this.wallpaperNote = "Wallpaper Set";
            } catch (Exception var4) {
               this.wallpaperNote = "Could not set";
            }

            this.loaded++;
         });
      });
   }

   private volatile String wallpaperNote;

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      if (this.hits.press(x, y)) {
         return false;
      } else {
         this.dragging = true;
         this.pressX = x;
         this.pressY = y;
         this.startScroll = this.scrollY;
         this.dragDx = 0.0F;
         return true;
      }
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      if (this.dragging) {
         if (this.viewing >= 0) {
            this.dragDx = x - this.pressX;
         } else {
            this.scrollY = this.clampScroll(this.startScroll - (y - this.pressY));
         }

         this.hits.bump();
      }
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      boolean tap = Math.abs(x - this.pressX) < 8.0F && Math.abs(y - this.pressY) < 8.0F;
      this.dragging = false;
      if (this.viewing >= 0) {
         if (this.dragDx < -80.0F) {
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
      if (this.viewing >= 0) {
         this.viewing = Math.max(0, Math.min(this.files.size() - 1, this.viewing + (amount > 0.0 ? -1 : 1)));
      } else {
         this.scrollY = this.clampScroll(this.scrollY - (float)amount * 90.0F);
      }

      this.hits.bump();
   }

   @Override
   public boolean back(PhoneOS os) {
      if (this.viewing >= 0) {
         this.viewing = -1;
         this.hits.bump();
         return true;
      } else {
         return false;
      }
   }

   @Override
   public int stateHash() {
      return ((this.hits.revision() * 31 + this.loaded) * 31 + this.files.size() + this.viewing) * 31 + java.util.Objects.hashCode(this.wallpaperNote);
   }

   @Override
   public boolean darkStatusBar() {
      return this.viewing >= 0;
   }
}
