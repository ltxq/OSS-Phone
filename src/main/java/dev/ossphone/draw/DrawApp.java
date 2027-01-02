package dev.ossphone.draw;

import dev.ossphone.comms.Comms;
import dev.ossphone.os.Aside;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Lang;
import dev.ossphone.os.Menu;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.PhotoRoll;
import dev.ossphone.os.Ui;
import dev.ossphone.os.apps.SendSheet;
import dev.ossphone.os.apps.WallpaperCrop;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/** Atelier: the gallery of one's drawings, and the table on which one of them is drawn. */
public final class DrawApp implements PhoneApp {
   private record Format(String name, int w, int h, boolean clear) {
   }

   private static final List<Format> FORMATS = List.of(new Format("Square", 1080, 1080, false), new Format("Portrait", 1080, 1440, false), new Format("Landscape", 1440, 1080, false), new Format("Phone Wallpaper", 1024, 2184, false),
      new Format("Wide", 1920, 1080, false), new Format("Large Square", 2048, 2048, false), new Format("Sticker", 512, 512, true), new Format("Player Skin", 64, 64, true), new Format("Pixels 16", 16, 16, true), new Format("Pixels 32", 32, 32, true),
      new Format("Pixels 64", 64, 64, true), new Format("Pixels 128", 128, 128, true));
   private static final float TOP = 168.0F;

   private final Hits hits = new Hits();
   private final ConcurrentLinkedQueue<Runnable> todo = new ConcurrentLinkedQueue<>();
   private final AtomicInteger came = new AtomicInteger();
   private Book book;
   private Kept kept;
   private List<Book.Entry> all;
   private Editor editor;
   private String opening;
   private boolean making;
   private float scroll;
   private float most;
   private float lastY;
   private float pressY;
   private boolean dragging;
   private int changes;
   private int w = 1080;
   private int h = 1080;
   private final SendSheet sheet = new SendSheet(null);
   private WallpaperCrop crop;

   // How a drawing was made, one picture after the other.
   private List<byte[]> film;
   private BufferedImage frame;
   private int frameAt = -1;
   private int frameAsked = -1;
   private long filmFrom;

   private void soon(Runnable r) {
      this.todo.add(r);
      this.came.incrementAndGet();
   }

   private Book book() {
      if (this.book == null) {
         this.book = new Book();
         this.kept = Kept.read(this.book.folder().resolve("settings.json"));
      }

      return this.book;
   }

   @Override
   public void opened(PhoneOS os) {
      Book b = this.book();
      if (this.all == null) {
         Aside.later(() -> {
            b.clean();
            List<Book.Entry> l = b.list();
            this.soon(() -> this.all = new ArrayList<>(l));
            return null;
         });
      }
   }

   private final Editor.Around around = new Editor.Around() {
      @Override
      public void leave() {
         DrawApp.this.leave();
      }

      @Override
      public void send(Path file) {
         PhoneOS os = DrawApp.this.editor == null ? null : DrawApp.this.editor.os;
         if (os != null) {
            os.setLandscape(false);
         }

         DrawApp.this.sheet.open(id -> Comms.get().sendPhoto(id, file, () -> DrawApp.this.soon(() -> {
            if (os != null) {
               os.undo("Could not send the picture", null);
            }
         })));
      }

      @Override
      public void wallpaper(BufferedImage img) {
         PhoneOS os = DrawApp.this.editor.os;
         os.setLandscape(false);
         Aside.later(() -> {
            BufferedImage plain = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = plain.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, plain.getWidth(), plain.getHeight());
            g.drawImage(img, 0, 0, null);
            g.dispose();
            WallpaperCrop c = new WallpaperCrop(plain, -1, said -> DrawApp.this.soon(() -> {
               DrawApp.this.crop = null;
               if (said != null) {
                  os.undo(said, null);
               }
            }));
            DrawApp.this.soon(() -> DrawApp.this.crop = c);
            return null;
         });
      }

      @Override
      public void play() {
         DrawApp.this.film = DrawApp.this.editor.film.all();
         DrawApp.this.frame = null;
         DrawApp.this.frameAt = -1;
         DrawApp.this.frameAsked = -1;
         DrawApp.this.filmFrom = System.nanoTime();
      }

      @Override
      public void soon(Runnable what) {
         DrawApp.this.soon(what);
      }
   };

   private void leave() {
      if (this.editor != null) {
         this.editor.finish();
         Book.Entry e = this.editor.entry;
         this.editor.os.setLandscape(false);
         this.editor = null;
         // The newest first.
         this.all.remove(e);
         this.all.add(0, e);
         this.scroll = 0.0F;
      }

      this.film = null;
      this.crop = null;
      this.sheet.close();
      this.hits.bump();
   }

   private void open(PhoneOS os, Book.Entry e) {
      if (this.opening != null) {
         return;
      }

      this.opening = e.id;
      Aside.later(() -> {
         Sheet s;
         Book.Film f;
         try {
            s = this.book.load(e.id);
            f = this.book.film(e.id);
         } catch (java.io.IOException | RuntimeException | OutOfMemoryError x) {
            Book.LOGGER.warn("OSS Phone: could not open a drawing", x);
            this.soon(() -> {
               this.opening = null;
               os.undo("Could not open this drawing", null);
            });
            return null;
         }

         this.soon(() -> {
            this.opening = null;
            this.editor = new Editor(os, this.book, this.kept, e, s, f, this.around);
         });
         return null;
      });
   }

   private void make(PhoneOS os, int w, int h, boolean clear, BufferedImage photo) {
      if (!Panels.fits(w, h)) {
         os.undo("Too large for the phone", null);
         return;
      }

      try {
         Sheet s = new Sheet(w, h, clear ? 0 : 0xFFFFFFFF);
         s.layers.add(new Layer(w, h, "1"));
         if (photo != null) {
            Graphics2D g = s.now().image().createGraphics();
            g.drawImage(photo, 0, 0, w, h, null);
            g.dispose();
            s.layers.add(new Layer(w, h, "2"));
            s.at = 1;
         }

         s.redraw();
         Book.Entry e = new Book.Entry(this.book.id(), Lang.f("Drawing {}", this.all.size() + 1), w, h);
         this.all.add(0, e);
         this.editor = new Editor(os, this.book, this.kept, e, s, new Book.Film(), this.around);
         this.making = false;
         this.scroll = 0.0F;
         if (clear && w <= 128 && !this.kept.brush.startsWith("Pixel")) {
            // For small pictures a pen of one pixel is what is meant.
            this.editor.use(Brush.of("Pixel"));
         }
      } catch (OutOfMemoryError e) {
         os.undo("Too large for the phone", null);
      }
   }

   // ------------------------------------------------------------ in the whole window

   private boolean overWas;
   private int cameWas;

   @Override
   public boolean full() {
      // What is not made for so much room is shown on the phone.
      return this.editor != null && this.editor.full && this.crop == null && !this.sheet.open();
   }

   @Override
   public float fullScale(int w, int h) {
      return Studio.scale(this.kept.ui, h);
   }

   @Override
   public void renderFull(Graphics2D g, float w, float h, float mx, float my, PhoneOS os) {
      this.soonIsNow();
      if (this.editor == null) {
         return;
      }

      this.editor.renderFull(g, w, h, (float)g.getTransform().getScaleY());
      if (this.film != null) {
         this.film(g, true, Math.round(w), Math.round(h));
      }
   }

   @Override
   public java.awt.geom.Rectangle2D fullPart() {
      boolean over = this.over() || this.came.get() != this.cameWas;
      this.cameWas = this.came.get();
      boolean was = this.overWas;
      this.overWas = over;
      return over || was || this.editor == null ? null : this.editor.part();
   }

   @Override
   public void near(boolean on, PhoneOS os) {
      this.changes++;
      if (this.editor != null) {
         this.editor.near(on);
      }
   }

   @Override
   public void wheel(float x, float y, int step, PhoneOS os) {
      if (this.editor != null && !this.over()) {
         this.editor.wheel(x, y, step);
      }
   }

   private void soonIsNow() {
      for (Runnable r = this.todo.poll(); r != null; r = this.todo.poll()) {
         r.run();
      }
   }

   // ------------------------------------------------------------ the gallery

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.soonIsNow();

      if (this.editor != null) {
         this.editor.render(g, mx, my);
         if (this.film != null) {
            this.film(g, os);
         } else if (this.crop != null && !os.landscapeLayout()) {
            this.crop.render(g, os);
         } else if (this.sheet.open() && !os.landscapeLayout()) {
            this.sheet.render(g, os);
         }

         return;
      }

      this.hits.clear();
      g.setColor(Ui.GROUPED_BG);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      if (this.making) {
         this.formats(g, os);
      } else {
         this.gallery(g, os);
      }
   }

   private void gallery(Graphics2D g, PhoneOS os) {
      Shape clip = g.getClip();
      g.clip(new Rectangle2D.Float(0, TOP - 10, PhoneOS.W, PhoneOS.H));
      float cw = (PhoneOS.W - Ui.MARGIN * 2.0F - 14.0F) / 2.0F;
      float ch = cw + 58.0F;
      int n = this.all == null ? 0 : this.all.size();
      for (int i = 0; i < n; i++) {
         Book.Entry e = this.all.get(i);
         float x = Ui.MARGIN + i % 2 * (cw + 14.0F);
         float y = TOP + i / 2 * (ch + 14.0F) - this.scroll;
         if (y > PhoneOS.H || y + ch < TOP - 10) {
            continue;
         }

         g.setColor(Ui.CARD);
         g.fill(Ui.round(x, y, cw, ch, 18));
         if (e.small == null && !e.looked) {
            e.looked = true;
            Aside.later(() -> {
               BufferedImage img = this.book.small(e.id);
               this.soon(() -> e.small = e.small == null ? img : e.small);
               return null;
            });
         }

         if (e.small != null) {
            float k = Math.min((cw - 20.0F) / e.small.getWidth(), (cw - 20.0F) / e.small.getHeight());
            int iw = Math.max(1, Math.round(e.small.getWidth() * k));
            int ih = Math.max(1, Math.round(e.small.getHeight() * k));
            int ix = Math.round(x + (cw - iw) * 0.5F);
            int iy = Math.round(y + (cw - ih) * 0.5F);
            g.setColor(new Color(0, 0, 0, 24));
            g.fillRect(ix - 2, iy - 1, iw + 4, ih + 5);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, k > 2.0F ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(e.small, ix, iy, iw, ih, null);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         }

         Font f = os.fonts.semibold(18.0F);
         Ui.text(g, f, Ui.LABEL, Ui.fit(g, f, e.name, cw - 28), x + 14, y + cw + 20);
         Ui.text(g, os.fonts.regular(14.5F), Ui.SECONDARY, e.id.equals(this.opening) ? "Opening…" : e.w + " × " + e.h, x + 14, y + cw + 42);
         float from = Math.max(y, TOP - 10);
         this.hits.add(x, from, cw, y + ch - from, () -> this.open(os, e));
         this.hits.hold(x, from, cw, y + ch - from, () -> this.menuOf(os, e));
      }

      this.most = Math.max(0.0F, (n + 1) / 2 * (ch + 14.0F) + TOP - 1020.0F);
      this.scroll = Math.max(0.0F, Math.min(this.most, this.scroll));
      g.setClip(clip);
      if (this.all != null && n == 0) {
         Marks.BRUSH.draw(g, PhoneOS.W * 0.5F, 420, 92.0F, Editor.ACCENT);
         Ui.center(g, os.fonts.bold(27.0F), Ui.LABEL, "Nothing drawn yet", PhoneOS.W * 0.5F, 520);
         Ui.center(g, os.fonts.regular(19.0F), Ui.SECONDARY, "Press the plus to begin", PhoneOS.W * 0.5F, 554);
      }

      Ui.largeTitle(g, os, "Atelier", 138.0F, Ui.LABEL);
      int gone = this.book.deletedKnown;
      if (gone > 0) {
         Icons.MORE.draw(g, PhoneOS.W - 100, 124, 28.0F, Editor.ACCENT);
         this.hits.add(PhoneOS.W - 126, 96, 52, 54, () -> os.show(new Menu().add("Put Deleted Ones Back", Marks.UNDO, () -> Aside.later(() -> {
            this.book.putAllBack();
            List<Book.Entry> l = this.book.list();
            this.soon(() -> this.all = new ArrayList<>(l));
            return null;
         })), PhoneOS.W - 100, 140));
      }

      g.setColor(Editor.ACCENT);
      g.fill(new Ellipse2D.Float(PhoneOS.W - 66, 100, 46, 46));
      Icons.PLUS.draw(g, PhoneOS.W - 43, 123, 24.0F, Color.WHITE);
      this.hits.add(PhoneOS.W - 74, 92, 74, 62, () -> {
         if (this.all != null && this.opening == null) {
            this.making = true;
            this.scroll = 0.0F;
         }
      });
   }

   private Menu menuOf(PhoneOS os, Book.Entry e) {
      return new Menu().add("Open", Marks.BRUSH, () -> this.open(os, e)).add("Rename", Icons.COMPOSE, () -> os.ask("Drawing", "Name", e.name, s -> {
         if (!s.isBlank()) {
            e.name = s.strip();
            this.hits.bump();
            Aside.later(() -> {
               this.book.rename(e.id, e.name);
               return null;
            });
         }
      })).add("Duplicate", Icons.COPY, () -> {
         String name = Lang.f("{} copy", e.name);
         Aside.later(() -> {
            String id = this.book.duplicate(e, name);
            if (id != null) {
               this.soon(() -> this.all.add(0, new Book.Entry(id, name, e.w, e.h)));
            }

            return null;
         });
      }).red("Delete", Icons.TRASH, () -> {
         int at = this.all.indexOf(e);
         this.all.remove(e);
         this.hits.bump();
         // After what may still be written of it.
         Aside.later(() -> this.book.delete(e.id));
         os.undo("Drawing deleted", () -> {
            this.all.add(Math.max(0, Math.min(at, this.all.size())), e);
            Aside.later(() -> {
               this.book.putBack(e.id);
               return null;
            });
         });
      });
   }

   private void formats(Graphics2D g, PhoneOS os) {
      Ui.back(g, os, "Atelier", Editor.ACCENT);
      this.hits.add(0, 66, 220, 58, () -> this.making = false);
      Ui.largeTitle(g, os, "New Drawing", 172.0F, Ui.LABEL);
      float cw = (PhoneOS.W - 42.0F - 20.0F) / 3.0F;
      for (int i = 0; i < FORMATS.size(); i++) {
         Format f = FORMATS.get(i);
         float x = 21.0F + i % 3 * (cw + 10);
         float y = 200.0F + i / 3 * 158.0F;
         g.setColor(Ui.CARD);
         g.fill(Ui.round(x, y, cw, 148, 16));
         float k = 66.0F / Math.max(f.w, f.h);
         float pw = f.w * k;
         float ph = f.h * k;
         g.setColor(f.clear ? Ui.alpha(Editor.ACCENT, 60) : Ui.BUTTON);
         g.fill(Ui.round(x + (cw - pw) * 0.5F, y + 48 - ph * 0.5F, pw, ph, 6));
         if (f.clear) {
            (f.w < 200 ? Icons.GRID : Marks.STICKER).draw(g, x + cw * 0.5F, y + 48, 30.0F, Editor.ACCENT);
         }

         Font font = os.fonts.semibold(16.0F);
         String t = Lang.t(f.name);
         Ui.center(g, Ui.smaller(g, font, t, cw - 12), Ui.LABEL, t, x + cw * 0.5F, y + 108);
         Ui.center(g, os.fonts.regular(14.0F), Ui.SECONDARY, f.w + " × " + f.h, x + cw * 0.5F, y + 130);
         this.hits.add(x, y, cw, 148, () -> this.make(os, f.w, f.h, f.clear, null));
      }

      float y = 200.0F + 4 * 158.0F + 8.0F;
      Ui.card(g, y, 118.0F, Ui.CARD);
      Ui.row(g, os, y, Editor.ACCENT, Icons.COMPOSE, "My Own Size", this.w + " × " + this.h, true, true, false);
      this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2, 58, () -> Panels.number(os, "Width", this.w, a -> {
         this.w = a;
         Panels.number(os, "Height", this.h, b -> {
            this.h = b;
            this.make(os, a, b, false, null);
         });
      }));
      Ui.row(g, os, y + 58, Editor.ACCENT, Icons.PHOTO, "Draw on a Photo", null, true, false, false);
      this.hits.add(Ui.INSET, y + 58, PhoneOS.W - Ui.INSET * 2, 58, () -> this.onPhoto(os));
      if (this.picking) {
         this.pick(g, os);
      }
   }

   private boolean picking;
   private List<Path> photos = List.of();
   private final java.util.Map<Path, BufferedImage> small = new java.util.HashMap<>();
   private final java.util.Set<Path> asked = new java.util.HashSet<>();

   private void onPhoto(PhoneOS os) {
      this.photos = PhotoRoll.all();
      if (this.photos.isEmpty()) {
         os.undo("No photos yet", null);
      } else {
         this.picking = true;
         this.scroll = 0.0F;
      }
   }

   private void pick(Graphics2D g, PhoneOS os) {
      this.hits.clear();
      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      float c = (PhoneOS.W - 8.0F) / 3.0F;
      Shape clip = g.getClip();
      g.clip(new Rectangle2D.Float(0, 128, PhoneOS.W, PhoneOS.H));
      for (int i = 0; i < this.photos.size(); i++) {
         Path p = this.photos.get(i);
         float x = i % 3 * (c + 4);
         float y = 132 + i / 3 * (c + 4) - this.scroll;
         if (y > PhoneOS.H || y + c < 128) {
            continue;
         }

         BufferedImage img = this.small.get(p);
         if (img == null) {
            g.setColor(Ui.BLANK);
            g.fill(new Rectangle2D.Float(x, y, c, c));
            if (this.asked.add(p)) {
               Aside.later(() -> {
                  BufferedImage big = Panels.read(p, 500);
                  this.soon(() -> this.small.put(p, big == null ? new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB) : big));
                  return null;
               });
            }
         } else {
            int side = Math.min(img.getWidth(), img.getHeight());
            int ox = (img.getWidth() - side) / 2;
            int oy = (img.getHeight() - side) / 2;
            g.drawImage(img, Math.round(x), Math.round(y), Math.round(x + c), Math.round(y + c), ox, oy, ox + side, oy + side, null);
         }

         float from = Math.max(128, y);
         this.hits.add(x, from, c, y + c - from, () -> Aside.later(() -> {
            BufferedImage big = Panels.read(p, 2000);
            this.soon(() -> {
               this.picking = false;
               if (big == null) {
                  os.undo("Could not open this picture", null);
               } else {
                  this.make(os, Math.max(8, big.getWidth()), Math.max(8, big.getHeight()), false, big);
               }
            });
            return null;
         }));
      }

      this.most = Math.max(0.0F, (this.photos.size() + 2) / 3 * (c + 4) - 900.0F);
      this.scroll = Math.max(0.0F, Math.min(this.most, this.scroll));
      g.setClip(clip);
      Ui.back(g, os, "Back", Editor.ACCENT);
      this.hits.add(0, 66, 220, 58, () -> this.picking = false);
   }

   // ------------------------------------------------------------ how it was made

   private static final double WHOLE = 12.0;

   private double each() {
      return Math.min(0.16, WHOLE / Math.max(1, this.film.size()));
   }

   private int filmAt() {
      return this.film == null || this.film.isEmpty() ? 0 : (int)Math.min(this.film.size() - 1, (System.nanoTime() - this.filmFrom) / 1.0E9 / this.each());
   }

   private void film(Graphics2D g, PhoneOS os) {
      boolean wide = os.landscapeLayout();
      this.film(g, wide, wide ? (int)PhoneOS.LW : PhoneOS.W, wide ? (int)PhoneOS.LH : PhoneOS.H);
   }

   private void film(Graphics2D g, boolean wide, int w, int h) {
      g.setColor(new Color(18, 18, 22));
      g.fillRect(0, 0, w, h);
      int at = this.filmAt();
      if (!this.film.isEmpty() && at != this.frameAsked && this.frameAsked == this.frameAt) {
         this.frameAsked = at;
         byte[] data = this.film.get(at);
         Aside.later(() -> {
            BufferedImage img = Book.picture(data);
            this.soon(() -> {
               this.frame = img == null ? this.frame : img;
               this.frameAt = this.frameAsked;
            });
            return null;
         });
      }

      if (this.frame != null) {
         float k = Math.min((w - 20.0F) / this.frame.getWidth(), (h - (wide ? 70.0F : 300.0F)) / this.frame.getHeight());
         int iw = Math.round(this.frame.getWidth() * k);
         int ih = Math.round(this.frame.getHeight() * k);
         g.drawImage(this.frame, (w - iw) / 2, (h - ih) / 2, iw, ih, null);
      }

      float part = this.film.size() < 2 ? 1.0F : (float)at / (this.film.size() - 1);
      g.setColor(new Color(255, 255, 255, 60));
      g.fill(Ui.round(40, h - 60, w - 80, 6, 3));
      g.setColor(Editor.ACCENT);
      g.fill(Ui.round(40, h - 60, (w - 80) * part, 6, 3));
   }

   // ------------------------------------------------------------ input

   private boolean over() {
      return this.film != null || this.crop != null || this.sheet.open();
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      this.changes++;
      if (this.editor != null) {
         if (this.film != null) {
            this.film = null;
            return false;
         } else if (this.crop != null) {
            return this.crop.press(x, y);
         } else if (this.sheet.open()) {
            this.sheet.hits.press(x, y);
            return false;
         }

         return this.editor.press(x, y);
      }

      this.pressY = y;
      this.lastY = y;
      this.dragging = false;
      return true;
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      this.changes++;
      if (this.editor != null) {
         if (this.crop != null) {
            this.crop.drag(x, y);
         } else if (!this.over()) {
            this.editor.drag(x, y);
         }

         return;
      }

      this.dragging |= Math.abs(y - this.pressY) > 9.0F;
      if (this.dragging) {
         this.scroll = Math.max(0.0F, Math.min(this.most, this.scroll - (y - this.lastY)));
      }

      this.lastY = y;
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      this.changes++;
      if (this.editor != null) {
         if (this.crop != null) {
            this.crop.release();
         } else if (!this.over()) {
            this.editor.release(x, y);
         }
      } else if (!this.dragging) {
         this.hits.press(x, y);
      }
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      this.changes++;
      if (this.editor == null) {
         this.scroll = Math.max(0.0F, Math.min(this.most, this.scroll - (float)amount * 80.0F));
      } else if (this.crop != null) {
         this.crop.scroll(x, y, amount);
      } else if (this.sheet.open()) {
         this.sheet.scroll(amount);
      } else if (this.film == null) {
         this.editor.scroll(x, y, amount);
      }
   }

   @Override
   public Menu menu(float x, float y, PhoneOS os) {
      return this.editor != null || this.making ? null : this.hits.menu(x, y);
   }

   @Override
   public boolean secondaryClick(PhoneOS os) {
      this.changes++;
      return this.editor != null && !this.over() && this.editor.secondaryClick();
   }

   @Override
   public int hover(float mx, float my) {
      return this.editor == null || this.over() ? 0 : this.editor.hover(mx, my);
   }

   @Override
   public boolean back(PhoneOS os) {
      this.changes++;
      if (this.editor != null) {
         if (this.film != null) {
            this.film = null;
         } else if (this.crop != null) {
            this.crop = null;
         } else if (this.sheet.open()) {
            this.sheet.close();
         } else if (!this.editor.back()) {
            this.leave();
         }

         return true;
      } else if (this.picking) {
         this.picking = false;
         return true;
      } else if (this.making) {
         this.making = false;
         return true;
      }

      return false;
   }

   @Override
   public int[] keys() {
      return this.editor == null || this.over() ? null : this.editor.keys();
   }

   @Override
   public void held(int key, boolean down, PhoneOS os) {
      if (this.editor != null && (!down || !this.over())) {
         this.editor.held(key, down);
      }
   }

   @Override
   public boolean landscape() {
      return this.editor != null;
   }

   @Override
   public void hidden() {
      if (this.editor != null) {
         this.editor.finish();
         this.editor.sheet.calm();
      }
   }

   @Override
   public boolean quit(PhoneOS os) {
      if (this.editor != null) {
         // Saves it.
         this.leave();
      }

      return true;
   }

   @Override
   public void rest() {
      this.small.clear();
      this.asked.clear();
      Samples.forget();
      if (this.editor != null && !this.over()) {
         // Nobody has looked at it for minutes: it is on the disk.
         this.leave();
      }
   }

   @Override
   public int stateHash() {
      int f = this.film == null ? 0 : this.filmAt() * 7 + this.frameAt + 3;
      return ((((this.changes * 31 + this.came.get()) * 31 + this.hits.revision()) * 31 + (this.editor == null ? 0 : this.editor.stateHash())) * 31 + f) * 31 + (this.crop == null ? 0 : this.crop.revision() + 1) + this.sheet.hits.revision() * 17;
   }
}
