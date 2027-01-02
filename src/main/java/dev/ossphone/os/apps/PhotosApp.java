package dev.ossphone.os.apps;

import dev.ossphone.os.Lang;
import dev.ossphone.air.AirItem;
import dev.ossphone.camera.ClipPlayer;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Menu;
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
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.imageio.ImageIO;

/** Photo library: the game's screenshots and videos, newest first. Click one to view it; drag sideways for the next. */
public final class PhotosApp implements PhoneApp {
   private static final float GAP = 3.0F;
   private static final Lang.Dates DATE = new Lang.Dates("d MMMM yyyy  HH:mm");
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
   /** What the library shows: everything, the favourites, or what was deleted. */
   private enum Album { LIBRARY, FAVOURITES, DELETED }

   private Album album = Album.LIBRARY;
   /** The library by single photos, by month or by year. */
   private static final int ALL = 0;
   private static final int MONTHS = 1;
   private static final int YEARS = 2;
   private int by = ALL;
   private Map<Path, Long> times = Map.of();
   /** Photos that are chosen; null while nothing is being chosen. */
   private java.util.Set<Path> chosen;
   private static final Lang.Dates MONTH = new Lang.Dates("MMMM yyyy");
   private static final Lang.Dates YEAR = new Lang.Dates("yyyy");
   private BufferedImage full;
   private Path fullPath;
   private volatile int loaded;
   private boolean dragging;
   private float pressX;
   private float pressY;
   private float startScroll;
   private float dragDx;
   /** How wide the library is, and how many photos lie side by side: more of them in the whole window. */
   private int w = PhoneOS.W;
   private int cols = 3;
   private float cell = (PhoneOS.W - GAP * 2.0F) / 3.0F;
   private float lw = PhoneOS.LW;
   private float lh = PhoneOS.LH;

   @Override
   public void opened(PhoneOS os) {
      this.note = null;
      this.chosen = null;
      this.reload();
   }

   private void reload() {
      List<Path> all = this.album == Album.DELETED ? PhotoRoll.deleted() : PhotoRoll.library();
      this.files = this.album == Album.FAVOURITES ? all.stream().filter(PhotoRoll::favourite).toList() : all;
      Map<Path, Long> at = new java.util.HashMap<>();
      this.files.forEach(p -> at.put(p, modified(p)));
      this.times = at;
      if (this.chosen != null) {
         this.chosen.retainAll(this.files);
      }
   }

   private void show(Album a) {
      this.album = a;
      this.by = ALL;
      this.chosen = null;
      this.scrollY = 0.0F;
      this.reload();
   }

   // ------------------------------------------------------------ what can be done with photos

   private static String many(int n) {
      return n == 1 ? "1 Photo" : n + " Photos";
   }

   private void delete(PhoneOS os, List<Path> which) {
      if (which.isEmpty()) {
         return;
      }

      ClipPlayer.get().stop();
      List<Path> away = PhotoRoll.delete(which);
      this.chosen = null;
      this.after();
      os.undo(away.isEmpty() ? "Could not delete" : Lang.f("{} deleted", Lang.t(many(away.size()))), away.isEmpty() ? null : () -> {
         PhotoRoll.putBack(away);
         this.after();
      });
   }

   private void putBack(PhoneOS os, List<Path> which) {
      List<Path> back = PhotoRoll.putBack(which);
      this.chosen = null;
      this.after();
      os.undo(Lang.f("{} put back", Lang.t(many(back.size()))), null);
   }

   /** Asks once more: this cannot be undone. */
   private void destroy(PhoneOS os, List<Path> which, float x, float y) {
      os.show(new Menu().red(Lang.f("Delete {} for Good", Lang.t(many(which.size()))), Icons.TRASH, () -> {
         ClipPlayer.get().stop();
         PhotoRoll.destroy(which);
         this.chosen = null;
         this.after();
      }).add("Keep", Icons.BACK, () -> {
      }), x, y);
   }

   /** The files changed: the next photo comes into view, or the library if there is none. */
   private void after() {
      this.reload();
      this.fullPath = null;
      if (this.viewing >= this.files.size()) {
         this.viewing = this.files.size() - 1;
      }

      this.hits.bump();
   }

   private void love(List<Path> which) {
      boolean on = !which.stream().allMatch(PhotoRoll::favourite);
      which.forEach(p -> PhotoRoll.favourite(p, on));
      this.chosen = null;
      if (this.album == Album.FAVOURITES) {
         this.after();
      }
   }

   private Menu photoMenu(PhoneOS os, Path p, float x, float y) {
      Menu m = new Menu().add(this.viewing < 0, "Select", Icons.CHECK, () -> this.chosen = new java.util.LinkedHashSet<>(List.of(p)));
      if (this.album == Album.DELETED) {
         m.add("Put Back", Icons.BACK, () -> this.putBack(os, List.of(p)));
         m.red("Delete for Good", Icons.TRASH, () -> this.destroy(os, List.of(p), x, y));
      } else {
         m.add(PhotoRoll.favourite(p) ? "Not a Favourite" : "Favourite", Icons.HEART, () -> this.love(List.of(p)));
         m.add(!PhotoRoll.video(p), "Share", Icons.SHARE, () -> AirApp.share(os, AirItem.photo(p)));
         m.red("Delete", Icons.TRASH, () -> this.delete(os, List.of(p)));
      }

      return m;
   }

   @Override
   public Menu menu(float x, float y, PhoneOS os) {
      if (this.crop != null || this.editor != null || this.chosen != null) {
         return null;
      }

      if (this.viewing >= 0) {
         return this.viewing < this.files.size() && (os.sideways() || y > 150.0F && y < 900.0F) ? this.photoMenu(os, this.files.get(this.viewing), x, y) : null;
      }

      int i = this.at(x, y);
      return i < 0 || this.hits.at(x, y) ? null : this.photoMenu(os, this.files.get(i), x, y);
   }

   /** Which photo of the grid is there, or -1. */
   private int at(float x, float y) {
      if (this.by != ALL || y < 160.0F || y > 1040.0F) {
         return -1;
      }

      int col = Math.min(this.cols - 1, (int)(x / (this.cell + GAP)));
      int row = (int)Math.floor((y - 170.0F + this.scrollY) / (this.cell + GAP));
      int index = row * this.cols + col;
      return row >= 0 && index < this.files.size() ? index : -1;
   }

   // ------------------------------------------------------------ months and years

   private record Group(String name, int from, int to) {
   }

   private List<Group> groups() {
      Lang.Dates f = this.by == YEARS ? YEAR : MONTH;
      List<Group> out = new java.util.ArrayList<>();
      for (int i = 0; i < this.files.size(); i++) {
         String name = f.format(Instant.ofEpochMilli(this.times.getOrDefault(this.files.get(i), 0L)).atZone(ZoneId.systemDefault()));
         if (out.isEmpty() || !out.get(out.size() - 1).name.equals(name)) {
            out.add(new Group(name, i, i + 1));
         } else {
            out.set(out.size() - 1, new Group(name, out.get(out.size() - 1).from, i + 1));
         }
      }

      return out;
   }

   private static final float CARD_H = 250.0F;

   private void groupCards(Graphics2D g, PhoneOS os) {
      List<Group> all = this.groups();
      float y = 178.0F - this.scrollY;
      for (Group one : all) {
         if (y + CARD_H > 120.0F && y < PhoneOS.H) {
            java.awt.Shape box = Ui.round(this.cardX(), y, this.cardW(), CARD_H - 14.0F, 20.0F);
            BufferedImage t = this.thumb(this.files.get(one.from));
            g.setColor(Ui.BLANK);
            g.fill(box);
            java.awt.Shape clip = g.getClip();
            g.clip(box);
            if (t != null) {
               float w = this.cardW();
               g.drawImage(t, (int)this.cardX(), (int)(y - (w - CARD_H) * 0.5F), (int)w + 1, (int)w + 1, null);
            }

            g.setPaint(new GradientPaint(0.0F, y, new Color(0, 0, 0, 120), 0.0F, y + 100.0F, new Color(0, 0, 0, 0)));
            g.fillRect(0, (int)y, this.w, 100);
            g.setClip(clip);
            Ui.text(g, os.fonts.bold(30.0F), Color.WHITE, one.name, this.cardX() + 20.0F, y + 44.0F);
            Ui.text(g, os.fonts.semibold(17.0F), new Color(255, 255, 255, 220), (one.to - one.from) + (one.to - one.from == 1 ? " Item" : " Items"), this.cardX() + 20.0F, y + 68.0F);
            float top = Math.max(y, 160.0F);
            float end = Math.min(y + CARD_H - 14.0F, 950.0F);
            if (end > top) {
               this.cards.add(new float[]{top, end, one.from});
            }
         }

         y += CARD_H;
      }
   }

   private final List<float[]> cards = new java.util.ArrayList<>();

   private void openCard(int from) {
      if (this.by == YEARS) {
         this.by = MONTHS;
         List<Group> all = this.groups();
         for (int i = 0; i < all.size(); i++) {
            if (all.get(i).from <= from && all.get(i).to > from) {
               this.scrollY = this.clampScroll(i * CARD_H);
            }
         }
      } else {
         this.by = ALL;
         this.scrollY = this.clampScroll(from / this.cols * (this.cell + GAP));
      }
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
   public void rest() {
      this.thumbs.clear();
      this.loading.clear();
      this.full = null;
      this.fitted = null;
      this.fittedOf = null;
      this.fullPath = null;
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
      this.measure(os);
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

   private void measure(PhoneOS os) {
      int was = this.cols;
      this.lw = os.lw();
      this.lh = os.lh();
      this.w = Math.round(os.w());
      this.cols = this.w <= PhoneOS.W ? 3 : Math.max(4, Math.round(this.w / 236.0F));
      this.cell = (this.w - GAP * (this.cols - 1)) / this.cols;
      if (was != this.cols && this.by == ALL) {
         // The same photos stay in view.
         this.scrollY = this.clampScroll(this.scrollY * was / this.cols);
      }
   }

   private float cardW() {
      return Math.min(900.0F, this.w - Ui.INSET * 2.0F);
   }

   private float cardX() {
      return (this.w - this.cardW()) * 0.5F;
   }

   private void library(Graphics2D g, PhoneOS os) {
      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, this.w, PhoneOS.H);
      this.cards.clear();
      if (this.by != ALL) {
         this.groupCards(g, os);
      }

      float top = 170.0F - this.scrollY;
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

      for (int i = 0; this.by == ALL && i < this.files.size(); i++) {
         float x = i % this.cols * (this.cell + GAP);
         float y = top + i / this.cols * (this.cell + GAP);
         if (y > PhoneOS.H || y + this.cell < 0.0F) {
            continue;
         }

         Path p = this.files.get(i);
         BufferedImage t = this.thumb(p);
         if (t != null) {
            dev.ossphone.camera.Scaler.square(g, t, (int)x, (int)y, (int)Math.ceil(this.cell));
         } else {
            g.setColor(Ui.BLANK);
            g.fillRect((int)x, (int)y, (int)Math.ceil(this.cell), (int)Math.ceil(this.cell));
         }

         if (PhotoRoll.video(p)) {
            double secs = this.lengths.computeIfAbsent(p, PhotoRoll::length);
            g.setPaint(new GradientPaint(0.0F, y + this.cell - 40.0F, new Color(0, 0, 0, 0), 0.0F, y + this.cell, new Color(0, 0, 0, 130)));
            g.fillRect((int)x, (int)(y + this.cell - 40.0F), (int)Math.ceil(this.cell), 41);
            play(g, x + 19.0F, y + this.cell - 18.0F, 8.0F);
            if (secs > 0.0) {
               Ui.right(g, os.fonts.semibold(16.0F), Color.WHITE, time(secs), x + this.cell - 10.0F, y + this.cell - 12.0F);
            }
         }

         if (PhotoRoll.favourite(p)) {
            Icons.HEART.draw(g, x + 21.0F, y + 22.0F, 21.0F, new Color(0, 0, 0, 90));
            Icons.HEART.draw(g, x + 20.0F, y + 20.0F, 19.0F, Color.WHITE);
         }

         if (this.chosen != null) {
            boolean on = this.chosen.contains(p);
            if (on) {
               g.setColor(new Color(255, 255, 255, 90));
               g.fillRect((int)x, (int)y, (int)Math.ceil(this.cell), (int)Math.ceil(this.cell));
            }

            java.awt.Shape dot = new java.awt.geom.Ellipse2D.Float(x + this.cell - 38.0F, y + 10.0F, 28.0F, 28.0F);
            g.setColor(on ? Ui.BLUE : new Color(0, 0, 0, 60));
            g.fill(dot);
            g.setColor(Color.WHITE);
            g.setStroke(new java.awt.BasicStroke(2.2F));
            g.draw(dot);
            if (on) {
               Icons.CHECK.draw(g, x + this.cell - 24.0F, y + 24.0F, 18.0F, Color.WHITE);
            }
         }
      }

      // Title over a soft white fade.
      g.setPaint(new GradientPaint(0.0F, 120.0F, Ui.PAGE, 0.0F, 175.0F, Ui.alpha(Ui.PAGE, 0)));
      g.fillRect(0, 0, this.w, 175);
      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, this.w, 120);
      String title = this.chosen != null ? (this.chosen.isEmpty() ? "Select" : this.chosen.size() + " Selected")
         : this.album == Album.LIBRARY ? "Library" : this.album == Album.FAVOURITES ? "Favourites" : "Recently Deleted";
      Ui.text(g, os.fonts.bold(this.album == Album.DELETED && this.chosen == null ? 32.0F : 40.0F), Ui.LABEL, title, this.album != Album.LIBRARY && this.chosen == null ? 46.0F : Ui.MARGIN, 128.0F);
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, this.note != null ? this.note : this.files.size() + " Items", Ui.MARGIN, 154.0F);
      if (this.album != Album.LIBRARY && this.chosen == null) {
         Icons.CHEVRON_LEFT.draw(g, 26.0F, 114.0F, 28.0F, Ui.BLUE);
         this.hits.add(0.0F, 72.0F, 330.0F, 84.0F, () -> this.show(Album.LIBRARY));
      }

      if (this.chosen != null) {
         Ui.right(g, os.fonts.semibold(21.0F), Ui.BLUE, "Done", this.w - Ui.MARGIN, 124.0F);
         this.hits.add(this.w - 100.0F, 72.0F, 100.0F, 84.0F, () -> this.chosen = null);
         boolean every = this.chosen.size() == this.files.size();
         Ui.right(g, os.fonts.regular(21.0F), Ui.BLUE, every ? "None" : "All", this.w - 102.0F, 124.0F);
         this.hits.add(this.w - 170.0F, 72.0F, 70.0F, 84.0F, () -> this.chosen = new java.util.LinkedHashSet<>(every ? List.of() : this.files));
      } else {
         Icons.MORE.draw(g, this.w - 42.0F, 114.0F, 30.0F, Ui.BLUE);
         this.hits.add(this.w - 74.0F, 72.0F, 74.0F, 84.0F, () -> os.show(new Menu()
            .add(!this.files.isEmpty(), "Select", Icons.CHECK, () -> {
               this.chosen = new java.util.LinkedHashSet<>();
               this.by = ALL;
            })
            .add(this.album != Album.LIBRARY, "Library", Icons.PHOTO, () -> this.show(Album.LIBRARY))
            .add(this.album != Album.FAVOURITES, "Favourites", Icons.HEART, () -> this.show(Album.FAVOURITES))
            .add(this.album != Album.DELETED, "Recently Deleted", Icons.TRASH, () -> this.show(Album.DELETED)), this.w - 30.0F, 130.0F));
         os.corners(g, this.hits, this.w - 160.0F, 114.0F, Ui.BLUE);
         if (this.album == Album.LIBRARY) {
            Icons.PLUS.draw(g, this.w - 100.0F, 114.0F, 28.0F, Ui.BLUE);
            this.hits.add(this.w - 132.0F, 72.0F, 58.0F, 84.0F, this::bring);
         }
      }

      if (this.files.isEmpty()) {
         boolean library = this.album == Album.LIBRARY;
         Ui.center(g, os.fonts.semibold(26.0F), Ui.LABEL, library ? "No Photos" : this.album == Album.DELETED ? "Nothing Deleted" : "No Favourites", this.w * 0.5F, 480.0F);
         Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, library ? "Photos from Camera and screenshots (F2)" : this.album == Album.DELETED ? "Deleted photos stay here until you" : "Hold a photo to make it one.", this.w * 0.5F, 514.0F);
         if (this.album != Album.FAVOURITES) {
            Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, library ? "show up here. Click + to add from your computer." : "delete them for good.", this.w * 0.5F, 538.0F);
         }
      }

      if (this.chosen != null) {
         this.chosenBar(g, os);
      } else if (this.album == Album.LIBRARY) {
         // Years / Months / All.
         float w = 300.0F;
         float x = (this.w - w) * 0.5F;
         g.setColor(new Color(40, 40, 44, 200));
         g.fill(Ui.round(x, 960.0F, w, 50.0F, 25.0F));
         String[] names = {"Years", "Months", "All"};
         int[] which = {YEARS, MONTHS, ALL};
         for (int i = 0; i < 3; i++) {
            int to = which[i];
            float cx = x + 50.0F + i * 100.0F;
            if (this.by == to) {
               g.setColor(new Color(110, 110, 116, 220));
               g.fill(Ui.round(cx - 46.0F, 964.0F, 92.0F, 42.0F, 21.0F));
            }

            Ui.center(g, os.fonts.semibold(17.0F), Color.WHITE, names[i], cx, 991.0F);
            this.hits.add(cx - 50.0F, 954.0F, 100.0F, 62.0F, () -> {
               this.by = to;
               this.scrollY = 0.0F;
            });
         }
      }
   }

   /** What can be done with the chosen photos. */
   private void chosenBar(Graphics2D g, PhoneOS os) {
      boolean gone = this.album == Album.DELETED;
      List<Path> which = List.copyOf(this.chosen);
      g.setColor(Ui.BAR);
      g.fillRect(0, 962, this.w, PhoneOS.H - 962);
      g.setColor(Ui.SEPARATOR);
      g.fillRect(0, 962, this.w, 1);
      Color left = which.isEmpty() ? Ui.TERTIARY : Ui.BLUE;
      (gone ? Icons.BACK : Icons.HEART).draw(g, 60.0F, 1000.0F, 28.0F, left);
      Ui.text(g, os.fonts.regular(19.0F), left, gone ? "Put Back" : "Favourite", 86.0F, 1007.0F);
      Color right = which.isEmpty() ? Ui.TERTIARY : Ui.RED;
      Icons.TRASH.draw(g, this.w - 54.0F, 1000.0F, 28.0F, right);
      Ui.right(g, os.fonts.regular(19.0F), right, gone ? "Delete for Good" : "Delete", this.w - 82.0F, 1007.0F);
      if (!which.isEmpty()) {
         this.hits.add(0.0F, 962.0F, 220.0F, 78.0F, gone ? () -> this.putBack(os, which) : () -> this.love(which));
         this.hits.add(this.w - 230.0F, 962.0F, 230.0F, 78.0F, gone ? () -> this.destroy(os, which, this.w - 40.0F, 860.0F) : () -> this.delete(os, which));
      }

      this.hits.add(0.0F, 955.0F, this.w, 8.0F, () -> {
      });
   }

   @Override
   public boolean canFull() {
      return this.editor == null && this.crop == null;
   }

   /** As high as on the phone, so that everything is as small as on a desk. */
   @Override
   public float fullScale(int w, int h) {
      return h / (float)PhoneOS.H;
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      if (this.viewing < 0 || this.editor != null || this.crop != null || key != dev.ossphone.os.Keys.LEFT && key != dev.ossphone.os.Keys.RIGHT) {
         return false;
      }

      this.viewing = Math.max(0, Math.min(this.files.size() - 1, this.viewing + (key == dev.ossphone.os.Keys.LEFT ? -1 : 1)));
      this.hits.bump();
      return true;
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
      return land ? this.lw - 110.0F : PhoneOS.W - BAR_X;
   }

   private float barY(boolean land) {
      return land ? this.lh - 40.0F : BAR_Y;
   }

   /** Play, pause and the place in a video, over its picture. */
   private void videoControls(Graphics2D g, PhoneOS os, Path p, boolean land) {
      ClipPlayer c = ClipPlayer.get();
      boolean on = c.plays(p);
      float cx = land ? this.lw * 0.5F : PhoneOS.W * 0.5F;
      float cy = land ? this.lh * 0.5F : 546.0F;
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
      g.fillRect(0, 0, (int)Math.max(this.lw, PhoneOS.LW) + 1, (int)Math.max(this.lh, PhoneOS.H) + 1);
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
                  this.full = dev.ossphone.camera.Scaler.plain(img);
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
         float scale = Math.min(this.lw / img.getWidth(), this.lh / img.getHeight());
         float w = img.getWidth() * scale;
         float h = img.getHeight() * scale;
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         int x = (int)((this.lw - w) * 0.5F + this.dragDx);
         int y = (int)((this.lh - h) * 0.5F);
         if (video) {
            show(g, img, x, y, (int)w, (int)h);
         } else {
            this.still(g, img, x, y, (int)w, (int)h);
         }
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

         os.corners(g, this.hits, this.lw - 46.0F, 46.0F, Color.WHITE);
         if (os.big() && this.album != Album.DELETED) {
            this.hits.add(this.lw - 196.0F, 20.0F, 56.0F, 56.0F, () -> this.love(List.of(p)));
            Icons.HEART.draw(g, this.lw - 168.0F, 46.0F, 26.0F, PhotoRoll.favourite(p) ? Ui.PINK : Color.WHITE);
            this.hits.add(this.lw - 136.0F, 20.0F, 56.0F, 56.0F, () -> this.delete(os, List.of(p)));
            Icons.TRASH.draw(g, this.lw - 108.0F, 46.0F, 26.0F, Color.WHITE);
         }

         return;
      }

      if (img != null) {
         float scale = Math.min((float)PhoneOS.W / img.getWidth(), 760.0F / img.getHeight());
         float w = img.getWidth() * scale;
         float h = img.getHeight() * scale;
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         show(g, img, (int)((PhoneOS.W - w) * 0.5F + this.dragDx), (int)(546.0F - h * 0.5F), (int)w, (int)h);
      }

      String when = DATE.format(Instant.ofEpochMilli(modified(p)).atZone(ZoneId.systemDefault()));
      Icons.CHEVRON_LEFT.draw(g, 34.0F, 100.0F, 28.0F, Color.WHITE);
      Ui.center(g, os.fonts.semibold(19.0F), Color.WHITE, when, PhoneOS.W * 0.5F, 100.0F);
      Ui.center(g, os.fonts.regular(15.0F), Ui.DARK_SECONDARY, (this.viewing + 1) + " of " + this.files.size(), PhoneOS.W * 0.5F, 124.0F);
      this.hits.add(0.0F, 66.0F, 110.0F, 70.0F, this::leave);
      os.corners(g, this.hits, PhoneOS.W - 106.0F, 98.0F, Color.WHITE);
      if (video) {
         this.videoControls(g, os, p, false);
         Ui.center(g, os.fonts.regular(14.0F), Ui.DARK_SECONDARY, this.album == Album.DELETED ? p.getFileName().toString() : Lang.f("In the screenshots folder: {}", p.getFileName()), PhoneOS.W * 0.5F, 1026.0F);
      }

      if (this.album == Album.DELETED) {
         this.pill(g, os, 24.0F, 190.0F, "Put Back", () -> this.putBack(os, List.of(p)));
         this.pill(g, os, PhoneOS.W - 234.0F, 210.0F, "Delete for Good", () -> this.destroy(os, List.of(p), PhoneOS.W - 40.0F, 800.0F));
         return;
      }

      boolean love = PhotoRoll.favourite(p);
      this.round(g, 412.0F, Icons.HEART, love ? Ui.PINK : Color.WHITE, () -> this.love(List.of(p)));
      this.round(g, 468.0F, Icons.TRASH, Color.WHITE, () -> this.delete(os, List.of(p)));
      if (video) {
         return;
      }

      Icons.SHARE.draw(g, PhoneOS.W - 38.0F, 98.0F, 30.0F, Color.WHITE);
      this.hits.add(PhoneOS.W - 80.0F, 66.0F, 80.0F, 70.0F, () -> AirApp.share(os, AirItem.photo(p)));
      // Use as Wallpaper.
      this.pill(g, os, 24.0F, 96.0F, "Edit", () -> this.edit(os));
      this.pill(g, os, 130.0F, 240.0F, this.wallpaperNote != null ? this.wallpaperNote : "Use as Wallpaper", () -> this.crop(p));
   }

   private void pill(Graphics2D g, PhoneOS os, float x, float w, String label, Runnable run) {
      g.setColor(new Color(255, 255, 255, 40));
      g.fill(Ui.round(x, 960.0F, w, 48.0F, 24.0F));
      Ui.center(g, os.fonts.semibold(18.0F), Color.WHITE, label, x + w * 0.5F, 991.0F);
      this.hits.add(x, 960.0F, w, 48.0F, run);
   }

   private void round(Graphics2D g, float cx, Icons.Glyph glyph, Color c, Runnable run) {
      g.setColor(new Color(255, 255, 255, 40));
      g.fill(new java.awt.geom.Ellipse2D.Float(cx - 24.0F, 960.0F, 48.0F, 48.0F));
      glyph.draw(g, cx, 984.0F, 24.0F, c);
      this.hits.add(cx - 28.0F, 956.0F, 56.0F, 56.0F, run);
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
         if (this.by != ALL) {
            this.cards.stream().filter(c -> y >= c[0] && y <= c[1]).findFirst().ifPresent(c -> this.openCard((int)c[2]));
         } else if (this.at(x, y) >= 0) {
            int i = this.at(x, y);
            if (this.chosen == null) {
               this.viewing = i;
            } else if (!this.chosen.remove(this.files.get(i))) {
               this.chosen.add(this.files.get(i));
            }
         }
      }

      this.hits.bump();
   }

   private float clampScroll(float s) {
      int rows = (this.files.size() + this.cols - 1) / this.cols;
      float max = Math.max(0.0F, this.by == ALL ? 170.0F + rows * (this.cell + GAP) - 940.0F : 178.0F + this.groups().size() * CARD_H - 940.0F);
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
      } else if (this.chosen != null) {
         this.chosen = null;
         this.hits.bump();
         return true;
      } else if (this.album != Album.LIBRARY) {
         this.show(Album.LIBRARY);
         this.hits.bump();
         return true;
      } else {
         return false;
      }
   }

   @Override
   public int hover(float mx, float my) {
      PhotoEditor e = this.editor;
      return e == null ? 0 : e.hover(mx, my);
   }

   /** The photo {@link #fitted} was made from, and that photo in the size it is shown in. */
   private BufferedImage fittedOf;
   private BufferedImage fitted;

   /** A photo that stays the same while it is pulled to the side: its size is worked out once. */
   private void still(Graphics2D g, BufferedImage img, int x, int y, int w, int h) {
      java.awt.geom.AffineTransform t = g.getTransform();
      int dw = (int)Math.round(w * t.getScaleX());
      int dh = (int)Math.round(h * t.getScaleY());
      if (t.getShearX() != 0.0 || t.getShearY() != 0.0 || dw < 1 || dh < 1 || dw > 4096 || dh > 4096 || img.getType() != BufferedImage.TYPE_INT_RGB) {
         show(g, img, x, y, w, h);
         return;
      }

      if (this.fittedOf != img || this.fitted.getWidth() != dw || this.fitted.getHeight() != dh) {
         this.fitted = new BufferedImage(dw, dh, BufferedImage.TYPE_INT_RGB);
         Graphics2D q = this.fitted.createGraphics();
         show(q, img, 0, 0, dw, dh);
         q.dispose();
         this.fittedOf = img;
      }

      g.setTransform(java.awt.geom.AffineTransform.getTranslateInstance(Math.round(x * t.getScaleX() + t.getTranslateX()), Math.round(y * t.getScaleY() + t.getTranslateY())));
      g.drawImage(this.fitted, 0, 0, null);
      g.setTransform(t);
   }

   private static void show(Graphics2D g, BufferedImage img, int x, int y, int w, int h) {
      dev.ossphone.camera.Scaler.draw(g, img, x, y, x + w, y + h, 0, 0, img.getWidth(), img.getHeight());
   }

   @Override
   public boolean moving() {
      return ClipPlayer.get().runs();
   }

   @Override
   public int stateHash() {
      WallpaperCrop crop = this.crop;
      return (crop == null ? 0 : crop.revision() * 509 + 1) + ((this.hits.revision() * 31 + this.loaded) * 31 + this.files.size() + this.viewing) * 31 + (this.chosen == null ? 0 : this.chosen.size() + 71) + this.by * 7 + this.album.ordinal() * 13 + java.util.Objects.hashCode(this.wallpaperNote) + ClipPlayer.get().revision() * 8191 + (this.editor == null ? 0 : this.editor.revision() * 127 + 1);
   }

   @Override
   public boolean darkStatusBar() {
      return this.viewing >= 0;
   }
}
