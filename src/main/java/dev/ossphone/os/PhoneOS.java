package dev.ossphone.os;

import dev.ossphone.OssConfig;
import dev.ossphone.os.icons.AppIcons;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The phone's software: status bar, Dynamic Island, home screen with a widget, app icons, search pill and
 * dock, opening and closing apps with a zoom animation, and the home bar (swipe up or click it to go home).
 * Everything is drawn in 512 x 1092 logical pixels.
 */
public final class PhoneOS {
   private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("ossphone");
   public static final int W = 512;
   public static final int H = 1092;
   public static final float HOME_BAR_ZONE = 1040.0F;
   /** The screen turned sideways: apps that support it draw in LW x LH. */
   public static final float LW = 1092.0F;
   public static final float LH = 512.0F;
   private boolean landscapeWanted;
   private boolean renderingLandscape;
   private boolean pressLandscape;
   private final Spring rotSpring = new Spring(0.42F, 0.86F, 0.002F);
   public static final Fonts FONTS = new Fonts();
   static final float ICON = 84.0F;
   static final float[] COL_X = new float[]{30.0F, 152.7F, 275.3F, 398.0F};
   static final float TOP = 92.0F;
   static final float ROW_PITCH = 124.0F;
   private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("H:mm", Locale.ENGLISH);

   public final Fonts fonts = FONTS;
   private final List<AppEntry> all = new ArrayList<>();
   private final HomeGrid grid = new HomeGrid(this, false);
   private final HomeGrid lockGrid = new HomeGrid(this, true);
   /** The wallpaper of a screen, sharp and blurred. */
   private static final class Wall {
      BufferedImage image;
      BufferedImage blur;
      long key = Long.MIN_VALUE;
   }

   private final Wall home = new Wall();
   private final Wall lock = new Wall();
   private AppEntry open;
   private AppEntry closing;
   /** App window: 0 = the icon on the home screen, 1 = full screen. */
   private final Spring appSpring = new Spring(0.36F, 0.86F, 0.001F);
   /** While the home bar is dragged the window shrinks (k) and follows the finger (dy); both ease back. */
   private float dragK = 1.0F;
   private float dragDy = 0.0F;
   private long lastFrameNanos;
   private float dt;
   // Cached layers: redrawn only when their content changes, then moved and scaled cheaply.
   private BufferedImage homeLayer;
   private int homeLayerHash;
   private BufferedImage appLayer;
   private AppEntry appLayerEntry;
   private int appLayerHash;
   private BufferedImage lockLayer;
   private int lockLayerHash;
   private double layerScale;
   // Home bar gesture: a pause while dragged up asks for the app switcher (like iOS).
   private float barLastY;
   private long barStillSince;
   private float barVelocity;
   private long barLastNanos;
   private float originX;
   private float originY;
   private float originSize = ICON;
   // Home bar swipe.
   private boolean barDrag;
   private float barStartY;
   private float barOffset;
   private boolean appPressed;
   private final Welcome welcome = new Welcome();
   private final CallScreen callScreen = new CallScreen();
   /** A press that started on the call page (its drag and release go nowhere else). */
   private boolean callPressed;

   public PhoneOS() {
      this.lockSpring.snap(-H);
      for (Apps.Info a : Apps.ALL) {
         this.all.add(new AppEntry(a.id(), a.name(), a.maker(), a.optional()));
      }

      this.refreshApps();
   }

   /** How many apps there are on the phone. */
   public int appCount() {
      return (int)this.all.stream().filter(e -> !e.optional || installedSafe(e.id)).count();
   }

   /** Rebuilds the home screen after an app was installed or removed. */
   public synchronized void refreshApps() {
      this.grid.set(this.all.stream().filter(e -> !e.optional || installedSafe(e.id)).toList());
      if (!this.arranged) {
         this.arranged = true;
         this.lockGrid.set(List.of());
         java.util.Set<String> used = new java.util.HashSet<>();
         this.grid.pictures(used);
         this.lockGrid.pictures(used);
         HomePictures.forget(used);
      }
   }

   /** The apps that are installed, for the lock screen's buttons. */
   List<String> appIds() {
      return List.copyOf(this.grid.apps().keySet());
   }

   String appName(String id) {
      AppEntry e = this.grid.apps().get(id);
      return e == null ? "" : e.name();
   }

   void icon(Graphics2D g, String id, float x, float y, float size) {
      this.grid.icon(g, id, x, y, size);
   }

   private static boolean installedSafe(String id) {
      try {
         return OssConfig.get().installed(id);
      } catch (RuntimeException | LinkageError var2) {
         return !Apps.optional(id);
      }
   }

   /** Apps the App Store offers: id, name, icon, installed. */
   public List<AppEntry> optionalApps() {
      return this.all.stream().filter(e -> e.optional).toList();
   }

   public boolean installed(String id) {
      return installedSafe(id);
   }

   public synchronized void setInstalled(String id, boolean on) {
      try {
         OssConfig.get().setInstalled(id, on);
      } catch (RuntimeException | LinkageError var4) {
      }

      this.refreshApps();
   }

   /** Opens an app by id (from another app). */
   /** That app is what is on the screen. */
   public synchronized boolean showing(String id) {
      return !this.locked && !this.switcher && this.open != null && this.open.id.equals(id);
   }

   public synchronized void openApp(String id) {
      for (AppEntry e : this.all) {
         if (e.id.equals(id)) {
            if (this.open != null) {
               this.open.app().closed();
            this.open.app().hidden();
            }

            this.launch(e, W * 0.5F - ICON * 0.5F, H * 0.5F - ICON * 0.5F, ICON);
            return;
         }
      }
   }

   // ------------------------------------------------------------------ drawing

   public synchronized void render(Graphics2D g, float mx, float my) {
      Smooth.letters(this.fonts.revision() * 31 + Emoji.made());
      this.pointer = mx > -500.0F;
      this.pointerX = mx;
      this.pointerY = my;
      Ui.dark(Ui.wantsDark());
      this.callScreen.update();
      if (this.callScreen.covering() != this.covered) {
         this.covered = !this.covered;
         if (this.covered && this.open != null) {
            this.open.app().hidden();
         }
      }

      if (this.callScreen.covering()) {
         g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
         g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
         g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
         this.lastFrameNanos = System.nanoTime();
         this.callScreen.render(g, this);
         this.drawStatusBar(g, true);
         this.drawHomeBar(g, false);
         this.drawBanner(g);
         this.darken(g);
         return;
      }

      if (this.welcomes() && this.welcome.gone() <= 0.0F) {
         this.welcome(g);
         this.drawBanner(g);
         this.darken(g);
         return;
      }

      this.renderBase(g, mx, my);
      if (this.welcomes()) {
         this.welcome(g);
      }

      this.darken(g);
      if (this.callScreen.pill()) {
         AffineTransform at = g.getTransform();
         this.callScreen.renderPill(g, this);
         g.setTransform(at);
      }
   }

   /** The first pages are in front. What is open or locked stays as it is under them. */
   private boolean welcomes() {
      return this.welcome.on();
   }

   private void welcome(Graphics2D g) {
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      if (this.locked) {
         // A new phone opens to its home screen.
         this.locked = false;
         this.lockSpring.snap(-H);
      }

      this.lastFrameNanos = System.nanoTime();
      this.welcome.draw(g, this);
      if (this.welcome.gone() <= 0.0F) {
         this.drawStatusBar(g, Ui.dark());
      }
   }

   private void renderBase(Graphics2D g, float mx, float my) {
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      long now = System.nanoTime();
      this.dt = this.lastFrameNanos == 0L ? 0.0F : Math.min(0.05F, (now - this.lastFrameNanos) / 1.0E9F);
      this.lastFrameNanos = now;
      this.stepAnimations(this.dt);
      double scale = Math.abs(g.getTransform().getScaleX());
      boolean lockVisible = this.locked || this.lockSpring.x > -H + 1.0F;
      if (this.locked && !this.lockDragging && this.lockSpring.x == 0.0F) {
         this.drawLock(g, 0.0F);
         if (!this.lockGrid.takesTop()) {
            this.drawStatusBar(g, true);
         }

         this.drawOver(g, W, H, mx, my);
         this.drawBanner(g);
         return;
      }

      if (this.switcher) {
         this.drawSwitcher(g, scale);
         this.drawStatusBar(g, true);
         this.drawHomeBar(g, false);
      } else {
         AppEntry shown = this.open != null ? this.open : this.closing;
         float t = this.appSpring.x;
         boolean dragging = this.dragK < 0.999F || Math.abs(this.dragDy) > 0.5F;
         boolean fullApp = this.open != null && t >= 0.999F && !dragging;
         if (!fullApp) {
            if (shown == null && !lockVisible) {
               this.hiddenIcon = null;
               this.drawHome(g, mx, my);
            } else {
               this.hiddenIcon = shown;
               // Behind an opening app the home screen dims (a straight pixel copy: cheap every frame).
               this.drawLayer(g, this.homeLayer(scale), 0.0F, 0.0F, W, H, null);
               if (shown != null && t > 0.0F) {
                  this.dim(g, t);
               }
            }
         }

         if (shown != null) {
            if (fullApp && this.landscapeActive()) {
               this.renderLandscape(g, shown, mx, my);
               return;
            } else if (fullApp) {
               this.app(shown, g, mx, my);
            } else {
               this.drawAppWindow(g, shown, t, scale);
            }
         }

         boolean darkApp = shown != null && (Ui.dark() || shown.app().darkStatusBar()) && t > 0.5F;
         if (shown == null ? !this.grid.takesTop() : !shown.app().drawsOwnStatusBar() || !fullApp) {
            this.drawStatusBar(g, shown == null || darkApp || t < 0.5F);
         }

         this.drawHomeBar(g, shown != null && !darkApp && t > 0.5F);
      }

      this.behind(now);

      if (lockVisible) {
         float y = this.lockDragging ? this.lockDrag : this.lockSpring.x;
         this.drawLayer(g, this.lockLayer(scale), 0.0F, y, W, H, null);
         this.drawStatusBar(g, true);
      }

      this.drawOver(g, W, H, mx, my);
      this.drawBanner(g);
   }

   /** What the apps do whether they are open or not. */
   private void behind(long now) {
      for (AppEntry e : this.all) {
         if (now >= e.restsUntil) {
            try {
               e.app().background(this);
            } catch (RuntimeException | LinkageError | StackOverflowError ex) {
               failed(e, ex);
            }
         }
      }

      Reminders.phoneTick((app, title, body, loud) -> this.notify(app, title, body));
   }

   // ------------------------------------------------------------------ an app that fills the window

   private float fullW = 1600.0F;
   private float fullH = 900.0F;
   private volatile boolean fills;
   private boolean fullPressed;
   private boolean fullOver;
   /** The player wants the app in the whole window, if it can be there. */
   private boolean big;
   /** Pixels of the window for one of the app's. */
   private float fullK = 1.0F;
   /** The window is being painted, not the phone. */
   private boolean filling;

   /** The open app fills the window of the game, and nothing lies over it. */
   public synchronized boolean full() {
      return !this.asleep && !this.welcomes() && !this.control.open() && !this.callScreen.covering() && !this.quick.writing() && !this.locked && !this.switcher && this.open != null && this.closing == null && System.nanoTime() >= this.open.restsUntil && (this.open.app().full() || this.bigNow());
   }

   private boolean bigNow() {
      return this.big && this.open != null && this.open.app().canFull();
   }

   /** Puts the open app into the whole window, or back onto the phone. */
   public synchronized void setBig(boolean on) {
      this.big = on;
   }

   /** An app is in the whole window because the player put it there. */
   public synchronized boolean big() {
      return this.bigNow() && this.full();
   }

   /** The key for it. */
   public synchronized void toggleBig() {
      if (this.bigNow()) {
         this.big = false;
      } else if (this.open != null && this.open.app().canFull()) {
         this.big = true;
      } else if (this.open == null || !this.open.app().full()) {
         this.notify("settings", "Full Screen", "MeTube videos, Browser, Photos, Cue Sports, Maps, Notes and NiaMania can fill the window");
      }
   }

   /** The four corners: into the whole window and back. */
   public void corners(Graphics2D g, Hits hits, float cx, float cy, Color c) {
      Ui.corners(g, cx, cy, 11.0F, c, this.big());
      hits.add(cx - 26.0F, cy - 26.0F, 52.0F, 52.0F, () -> this.setBig(!this.big()));
   }

   /** How wide and high an app is sideways: on the phone, or in the window. */
   public synchronized float lw() {
      return this.full() ? this.fullW : LW;
   }

   public synchronized float lh() {
      return this.full() ? this.fullH : LH;
   }

   /** The same for an app that is upright on the phone. */
   public synchronized float w() {
      return this.full() ? this.fullW : W;
   }

   public synchronized float h() {
      return this.full() ? this.fullH : H;
   }

   /** Pixels of the window for one of the app's. */
   public float fullK() {
      return this.fullK;
   }

   /** The app is laid out sideways right now, on the phone or in the window. */
   public synchronized boolean sideways() {
      return this.big() || this.landscapeActive();
   }

   /** Very large windows: with fewer pixels than they have. Only what moves needs that. */
   public synchronized float fullFine(int h) {
      return this.bigNow() ? Math.min(1.0F, 1440.0F / h) : 1.0F;
   }

   /** The same without waiting, as it was a moment ago. */
   public boolean fills() {
      return this.fills;
   }

   public synchronized float fullScale(int w, int h) {
      this.fullK = this.open == null ? 1.0F : Math.max(0.1F, this.open.app().fullScale(w, h));
      this.fullW = w / this.fullK;
      this.fullH = h / this.fullK;
      return this.fullK;
   }

   public synchronized void renderFull(Graphics2D g, float w, float h, float mx, float my) {
      long now = System.nanoTime();
      this.dt = this.lastFrameNanos == 0L ? 0.0F : Math.min(0.05F, (now - this.lastFrameNanos) / 1.0E9F);
      this.lastFrameNanos = now;
      this.stepAnimations(this.dt);
      this.fullW = w;
      this.fullH = h;
      if (this.full()) {
         AppEntry e = this.open;
         AffineTransform at = g.getTransform();
         Shape clip = g.getClip();
         boolean large = this.bigNow();
         this.renderingLandscape = large;
         this.filling = true;
         try {
            if (WRITTEN.contains(e.id)) {
               Lang.written(() -> e.app().renderFull(g, w, h, mx, my, this));
            } else {
               e.app().renderFull(g, w, h, mx, my, this);
            }
         } catch (RuntimeException | LinkageError | StackOverflowError ex) {
            failed(e, ex);
            g.setTransform(at);
            g.setClip(clip);
            // The phone says what is wrong.
            this.big = false;
         } finally {
            this.renderingLandscape = false;
            this.filling = false;
         }

         this.drawOver(g, w, h, mx, my);
         if (large && !this.hushed) {
            Lang.written(() -> this.banner(g, w));
         }
      }

      this.behind(now);
   }

   /** See {@link PhoneApp#fullPart}. */
   public synchronized java.awt.geom.Rectangle2D fullPart() {
      boolean over = this.menu != null || this.undoShows() || this.asking();
      boolean was = this.fullOver;
      this.fullOver = over;
      return over || was || this.open == null ? null : this.open.app().fullPart();
   }

   /** Where the mouse is in the window; like {@link #point}. */
   public synchronized int pointFull(float mx, float my) {
      this.pointer = mx > -500.0F;
      this.pointerX = mx;
      this.pointerY = my;
      return (this.menu == null ? 0 : this.menu.hover(mx, my) * 1000003) + (this.open == null ? 0 : this.open.app().hover(mx, my));
   }

   public synchronized void pressFull(float x, float y) {
      this.takeMotion();
      this.fullPressed = false;
      this.heldMenu = null;
      if (this.full() && !this.pressOver(x, y, this.fullW, this.fullH)) {
         this.fullPressed = this.open.app().press(x, y, this);
      }
   }

   public synchronized void dragFull(float x, float y) {
      if (this.fullPressed && this.open != null) {
         this.open.app().drag(x, y, this);
      }
   }

   public synchronized void releaseFull(float x, float y) {
      if (this.fullPressed && this.open != null) {
         this.fullPressed = false;
         this.open.app().release(x, y, this);
      }
   }

   public synchronized void scrollFull(float x, float y, double amount) {
      if (this.full()) {
         this.open.app().scroll(x, y, amount, this);
      }
   }

   /** The wheel is pressed like a button, in the window or on the phone. */
   public synchronized void wheel(float x, float y, int step) {
      if (this.reached()) {
         boolean wide = !this.full() && this.landscapeActive();
         this.open.app().wheel(wide ? H - y : x, wide ? x : y, step, this);
      }
   }

   private boolean near;

   /** Each frame: the phone is held close to the eyes. */
   public synchronized void near(boolean on) {
      on &= this.landscapeActive();
      if (on != this.near) {
         this.near = on;
         if (this.open != null) {
            this.open.app().near(on, this);
         }
      }
   }

   private void renderLandscape(Graphics2D g, AppEntry shown, float mx, float my) {
      AffineTransform at = g.getTransform();
      // Turned a quarter to the right: the phone's top is on the right (the hand holds its bottom end), landscape
      // x runs up the portrait screen (portrait x = v, y = H - u).
      g.translate(0.0, H);
      g.rotate(-Math.PI / 2.0);
      this.renderingLandscape = true;

      try {
         this.app(shown, g, H - my, mx);
      } finally {
         this.renderingLandscape = false;
      }

      // The banner turns with the screen so it reads the right way up.
      this.drawOver(g, LW, LH, H - my, mx);
      this.drawBanner(g, LW);
      g.setTransform(at);
      // The home bar stays on the phone's bottom edge (the left side when sideways) and swipes the same way.
      this.drawHomeBar(g, false);
   }

   // ------------------------------------------------------------------ menus and undo

   private static final long HOLD = 420_000_000L;
   private static final long UNDO_STAYS = 5_500_000_000L;
   private float pointerX = -1000.0F;
   private float pointerY = -1000.0F;
   private Menu menu;
   private AppEntry menuOf;
   private boolean menuWide;
   /** Pressed on something that has a menu: it is a tap if let go soon. In the app's own coordinates. */
   private Menu heldMenu;
   private float heldX;
   private float heldY;
   private long heldAt;
   private String undoText;
   private Runnable undo;
   private String undoLabel = "Undo";
   private long undoAt;
   private AppEntry undoOf;

   /** Shows it there (the app's coordinates), for buttons that open one. */
   public synchronized void show(Menu m, float x, float y) {
      if (m == null || m.isEmpty()) {
         return;
      }

      m.place(x + this.shiftX, y);
      this.menu = m;
      this.menuOf = this.open;
      this.menuWide = this.full() || this.landscapeActive();
   }

   private float shiftX;

   /** A part of the app that begins there is being pressed: its menus open beside it. */
   public synchronized void shift(float x) {
      this.shiftX = x;
   }

   private Ask ask;
   private AppEntry askOf;

   /** Asks for one line of text; {@code done} gets it if the player does not cancel (it may be empty). */
   public synchronized void ask(String title, String hint, String now, java.util.function.Consumer<String> done) {
      this.ask = new Ask(title, hint, now, 60, done);
      this.askOf = this.open;
   }

   private boolean asking() {
      if (this.ask != null && this.askOf != this.open) {
         this.ask = null;
      }

      return this.ask != null && !this.locked && !this.switcher && !this.callScreen.covering();
   }

   /** Says what was done, with a button to take it back for a few seconds. */
   public synchronized void undo(String text, Runnable back) {
      this.offer(text, "Undo", back);
   }

   /** Says something, with a button for a few seconds that does something about it. */
   public synchronized void offer(String text, String button, Runnable does) {
      this.undoText = text;
      this.undo = does;
      this.undoLabel = button;
      this.undoOf = this.open;
      this.undoAt = System.nanoTime();
   }

   /** What it says is no longer so. */
   void hush() {
      this.undoText = null;
      this.undo = null;
   }

   private boolean undoShows() {
      if (this.undoText != null && (this.undoOf != this.open || System.nanoTime() - this.undoAt > UNDO_STAYS)) {
         this.undoText = null;
         this.undo = null;
      }

      return this.undoText != null && (!this.locked || this.lockGrid.takesTop()) && !this.switcher;
   }

   private Menu menuAt(float x, float y) {
      return this.open != null ? this.open.app().menu(x, y, this) : this.homeMenu(x, y);
   }

   private void drawOver(Graphics2D g, float areaW, float areaH, float mx, float my) {
      if (this.menu != null && (this.menuOf != this.open || this.locked || this.switcher || this.menuWide != areaW > W)) {
         this.menu = null;
      }

      if (this.undoShows()) {
         float x = (areaW - 460.0F) * 0.5F;
         float y = this.undoY(areaH);
         float t = Math.min(1.0F, (System.nanoTime() - this.undoAt) / 1.8E8F);
         java.awt.Composite old = g.getComposite();
         g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, t));
         g.setColor(new Color(0, 0, 0, 40));
         g.fill(Ui.round(x, y + 4.0F, 460.0F, 58.0F, 18.0F));
         g.setColor(new Color(44, 44, 48));
         g.fill(Ui.round(x, y, 460.0F, 58.0F, 18.0F));
         Font f = this.fonts.thai(19.0F);
         Font key = this.fonts.semibold(20.0F);
         Ui.text(g, f, Color.WHITE, Ui.fit(g, f, this.undoText, this.undo == null ? 420.0F : 405.0F - Ui.width(g, key, this.undoLabel)), x + 20.0F, y + 36.0F);
         if (this.undo != null) {
            Ui.right(g, key, new Color(100, 180, 255), this.undoLabel, x + 440.0F, y + 36.0F);
         }

         g.setComposite(old);
      }

      if (this.menu != null) {
         this.menu.draw(g, this, areaW, areaH, mx, my);
      }

      if (this.asking()) {
         this.ask.draw(g, this, areaW, areaH);
      }
   }

   private float undoY(float areaH) {
      // On the home screen it stays off the dock and what is above that.
      return this.full() ? areaH - 120.0F : areaH <= W ? areaH - 84.0F : (this.locked ? !this.lockGrid.editing() : this.open == null && !this.grid.editing()) ? 762.0F : 884.0F;
   }

   /** A press while a menu or the undo bar shows. True if it was for them. */
   private boolean pressOver(float x, float y) {
      boolean wide = this.landscapeActive();
      return this.pressOver(wide ? H - y : x, wide ? x : y, wide ? LW : W, wide ? LH : H);
   }

   private boolean pressOver(float px, float py, float areaW, float areaH) {
      if (this.asking()) {
         Ask a = this.ask;
         if (a.press(px, py) && this.ask == a) {
            this.ask = null;
         }

         return true;
      }

      if (this.menu != null) {
         Menu m = this.menu;
         this.menu = null;
         m.press(px, py);
         return true;
      }

      float uy = this.undoY(areaH);
      if (this.undoShows() && py >= uy && py <= uy + 58.0F && Math.abs(px - areaW * 0.5F) <= 230.0F) {
         Runnable back = this.undo;
         if (back != null && px > areaW * 0.5F + 90.0F) {
            this.undoText = null;
            this.undo = null;
            back.run();
         }

         return true;
      }

      return false;
   }

   /** A press in the app: at once, or when let go if holding it means something. */
   private void pressApp(float x, float y) {
      Menu m = this.menuAt(x, y);
      if (m != null && !m.isEmpty()) {
         this.heldMenu = m;
         this.heldX = x;
         this.heldY = y;
         this.heldAt = this.clock();
         this.appPressed = false;
      } else {
         this.appPressed = this.open.app().press(x, y, this);
      }
   }

   /** What was held back is a tap or a drag after all. */
   private void pressHeld() {
      if (this.heldMenu != null) {
         this.heldMenu = null;
         if (this.open != null) {
            this.appPressed = this.open.app().press(this.heldX, this.heldY, this);
         }
      }
   }

   private void watchHeld() {
      if (this.heldMenu != null && System.nanoTime() - this.heldAt > HOLD) {
         Menu m = this.heldMenu;
         this.heldMenu = null;
         this.callPressed = true;
         this.show(m, this.heldX, this.heldY);
      }
   }

   private void stepAnimations(float dt) {
      this.rotSpring.target = this.landscapeActive() ? 1.0F : 0.0F;
      this.rotSpring.step(dt);
      this.appSpring.step(dt);
      if (this.closing != null && this.appSpring.x <= 0.0F && this.appSpring.settled()) {
         this.closing = null;
      }

      if (!this.barDrag || this.open == null) {
         float decay = Math.min(1.0F, dt * 12.0F);
         this.dragK += (1.0F - this.dragK) * decay;
         this.dragDy += (0.0F - this.dragDy) * decay;
         if (Math.abs(1.0F - this.dragK) < 0.001F) {
            this.dragK = 1.0F;
         }

         if (Math.abs(this.dragDy) < 0.5F) {
            this.dragDy = 0.0F;
         }
      }

      if (!this.lockDragging) {
         this.lockSpring.step(dt);
      }

      this.switchSpring.step(dt);
      this.swShift = Math.abs(this.swShift) < 0.5F ? 0.0F : this.swShift * (1.0F - Math.min(1.0F, dt * 11.0F));
      if (!this.swPressed) {
         this.swScroll += (this.swScrollTarget - this.swScroll) * Math.min(1.0F, dt * 14.0F);
         if (Math.abs(this.swScrollTarget - this.swScroll) < 0.5F) {
            this.swScroll = this.swScrollTarget;
         }
      }
   }

   private boolean animating() {
      return !this.rotSpring.settled() || !this.appSpring.settled() || this.dragK != 1.0F || this.dragDy != 0.0F || !this.lockSpring.settled() || this.lockDragging
         || !this.switchSpring.settled() || this.swScroll != this.swScrollTarget || this.swShift != 0.0F || this.flying() || this.swPressed || this.barDrag || this.control.moving();
   }

   // ------------------------------------------------------------------ layers

   /** A layer that a wallpaper fills: without holes it is copied faster. */
   private static BufferedImage fullLayer(BufferedImage old, double scale) {
      int w = (int)Math.ceil(W * scale);
      int h = (int)Math.ceil(H * scale);
      return old != null && old.getWidth() == w && old.getHeight() == h ? old : new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
   }

   private BufferedImage newLayer(BufferedImage old, double scale) {
      int w = (int)Math.ceil(W * scale);
      int h = (int)Math.ceil(H * scale);
      if (old != null && old.getWidth() == w && old.getHeight() == h) {
         Graphics2D g = old.createGraphics();
         g.setComposite(java.awt.AlphaComposite.Clear);
         g.fillRect(0, 0, w, h);
         g.dispose();
         return old;
      } else {
         return new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
      }
   }

   private static Graphics2D layerGraphics(BufferedImage img, double scale) {
      Graphics2D g = img.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.scale(scale, scale);
      return g;
   }

   private int homeHash() {
      return this.grid.hash() * 31 + Long.hashCode(this.home.key) + System.identityHashCode(this.hiddenIcon) + AppIcons.revision() * 131 + this.fonts.revision() * 8191;
   }

   /** Draws the wallpaper and the first screens once, on a thread of its own, before the phone is taken out. */
   public void warm() {
      Thread t = new Thread(() -> {
         try {
            synchronized (this) {
               this.homeLayer(1.25);
               this.lockLayer(1.25);
               // The first word in each of the letters takes long, too.
               Graphics2D g = this.lockLayer.createGraphics();
               g.setClip(0, 0, 1, 1);
               for (Font f : new Font[]{this.fonts.regular(20.0F), this.fonts.semibold(20.0F), this.fonts.bold(20.0F), this.fonts.bold(44.0F)}) {
                  Ui.text(g, f, Color.WHITE, "Getting ready\u2026", -400.0F, -400.0F);
               }

               g.dispose();
            }
         } catch (RuntimeException | LinkageError e) {
            // Then they are drawn when the phone needs them.
         }
      }, "OSS Phone first screen");
      t.setDaemon(true);
      t.start();
   }

   private BufferedImage homeLayer(double scale) {
      this.ensureWallpaper();
      int hash = this.homeHash();
      if (this.homeLayer == null || scale != this.layerScale || hash != this.homeLayerHash) {
         this.homeLayer = fullLayer(this.homeLayer, scale);
         this.homeLayerHash = hash;
         Graphics2D g = layerGraphics(this.homeLayer, scale);
         this.drawHome(g, -1000.0F, -1000.0F);
         g.dispose();
      }

      this.layerScale = scale;
      return this.homeLayer;
   }

   private BufferedImage lockLayer(double scale) {
      this.ensureWallpaper();
      int hash = ((int)(System.currentTimeMillis() / 60000L) * 31 + (this.torch ? 1 : 0)) * 31 + Long.hashCode(this.lock.key) + this.fonts.revision() * 8191 + this.lockGrid.hash() * 131 + AppIcons.revision() * 127;
      if (this.lockLayer == null || this.lockLayer.getWidth() != (int)Math.ceil(W * scale) || hash != this.lockLayerHash) {
         this.lockLayer = fullLayer(this.lockLayer, scale);
         this.lockLayerHash = hash;
         Graphics2D g = layerGraphics(this.lockLayer, scale);
         this.drawLock(g, 0.0F);
         g.dispose();
      }

      return this.lockLayer;
   }

   /** A picture of an app as it is now, at the screen's resolution. */
   private BufferedImage snapshot(AppEntry e, BufferedImage reuse, double scale) {
      BufferedImage img = this.newLayer(reuse, scale);
      Graphics2D g = layerGraphics(img, scale);
      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, W, H);
      this.app(e, g, -1000.0F, -1000.0F);
      g.dispose();
      return img;
   }

   /** Draws a layer into a rectangle, optionally cut to a shape (rounded window corners). */
   private void drawLayer(Graphics2D g, BufferedImage img, float x, float y, float w, float h, Shape clip) {
      Shape old = g.getClip();
      if (clip != null) {
         g.clip(clip);
      }

      AffineTransform t = g.getTransform();
      if (w == W && h == H && t.getShearX() == 0.0 && t.getShearY() == 0.0) {
         // Pixel for pixel: draw without resampling.
         double sx = t.getScaleX();
         g.setTransform(new AffineTransform(1.0, 0.0, 0.0, 1.0, t.getTranslateX() + x * sx, t.getTranslateY() + y * sx));
         g.drawImage(img, 0, 0, null);
         g.setTransform(t);
      } else {
         // Apps' pictures: they have no holes.
         if (!Smooth.window(g, img, x, y, w, h)) {
            g.drawImage(img, Math.round(x * 4.0F) / 4, Math.round(y * 4.0F) / 4, Math.round(w), Math.round(h), null);
         }
      }

      g.setClip(old);
   }

   /** Darkens what is around the app window; under it nobody would see it, and it takes long. */
   private void dim(Graphics2D g, float t) {
      RoundRectangle2D.Float r = this.window(t);
      double in = r.getArcWidth() * 0.15 + 2.0;
      AffineTransform at = g.getTransform();
      double k = at.getScaleX();
      int w = (int)Math.ceil(W * k);
      int h = (int)Math.ceil(H * k);
      int left = (int)Math.max(0.0, Math.min(w, Math.ceil((r.getX() + in) * k)));
      int right = (int)Math.max(left, Math.min(w, Math.floor((r.getMaxX() - in) * k)));
      int top = (int)Math.max(0.0, Math.min(h, Math.ceil((r.getY() + in) * k)));
      int bottom = (int)Math.max(top, Math.min(h, Math.floor((r.getMaxY() - in) * k)));
      g.setColor(new Color(0, 0, 0, (int)(70 * Math.min(1.0F, t))));
      g.setTransform(new AffineTransform());
      g.fillRect(0, 0, w, top);
      g.fillRect(0, bottom, w, h - bottom);
      g.fillRect(0, top, left, bottom - top);
      g.fillRect(right, top, w - right, bottom - top);
      g.setTransform(at);
   }

   /** Where the app window is, see {@link #drawAppWindow}. */
   private RoundRectangle2D.Float window(float t) {
      float tc = Math.max(0.0F, Math.min(1.0F, t));
      // The window's rectangle goes from the icon's square to the whole screen.
      float x = this.originX + (0.0F - this.originX) * tc;
      float y = this.originY + (0.0F - this.originY) * tc;
      float w0 = this.originSize + (W - this.originSize) * tc;
      float h = this.originSize + (H - this.originSize) * tc;
      // Home-bar drag: shrink about the middle and follow the finger.
      float k = this.dragK;
      x = W * 0.5F + (x - W * 0.5F) * k;
      y = H * 0.5F + (y - H * 0.5F) * k + this.dragDy;
      float r = (this.originSize * 0.225F + (55.0F - this.originSize * 0.225F) * tc) * k;
      return new RoundRectangle2D.Float(x, y, w0 * k, h * k, r * 2.0F, r * 2.0F);
   }

   /** The app window between its icon (t = 0) and full screen (t = 1), shrunk and moved by a home-bar drag. */
   private void drawAppWindow(Graphics2D g, AppEntry entry, float t, double scale) {
      int hash = stateOf(entry) + this.fonts.revision() * 8191 + (Ui.dark() ? 77 : 0);
      if (this.appLayer == null || this.appLayerEntry != entry || this.appLayerHash != hash || this.appLayer.getWidth() != (int)Math.ceil(W * scale)) {
         this.appLayer = this.snapshot(entry, this.appLayer, scale);
         this.appLayerEntry = entry;
         this.appLayerHash = hash;
      }

      float tc = Math.max(0.0F, Math.min(1.0F, t));
      RoundRectangle2D.Float window = this.window(t);
      float x = window.x;
      float y = window.y;
      float w = window.width;
      float h = window.height;
      float r = window.arcwidth * 0.5F;
      float k = this.dragK;
      if (tc < 0.999F || k < 0.999F) {
         g.setColor(new Color(0, 0, 0, (int)(45 * tc)));
         g.fill(new RoundRectangle2D.Float(x, y + 6.0F * k, w, h, r * 2.0F, r * 2.0F));
      }

      // The app's picture covers the window (cropped, not squashed, while it is still squarish).
      float cover = Math.max(w / W, h / H);
      float pw = W * cover;
      float ph = H * cover;
      this.drawLayer(g, this.appLayer, x + (w - pw) * 0.5F, y + (h - ph) * 0.5F, pw, ph, window);
      float iconA = 1.0F - Math.min(1.0F, tc / 0.5F);
      if (iconA > 0.0F) {
         // Near the icon the window turns into the icon itself: same place, size and corners.
         java.awt.Composite oc = g.getComposite();
         g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, iconA));
         Shape old = g.getClip();
         g.clip(window);
         this.grid.stretch(g, entry.id, x, y + (h - w) * 0.5F, w);
         g.setClip(old);
         g.setComposite(oc);
      }
   }

   // ------------------------------------------------------------------ notifications

   /** A notification: shown as a banner that drops down from the top of the screen. */
   public record Note(String app, String title, String body, java.util.UUID with) {
   }

   private static final long BANNER_IN = 380_000_000L;
   private static final long BANNER_STAY = 4_200_000_000L;
   private static final long BANNER_OUT = 300_000_000L;
   private static final float BANNER_Y = 70.0F;
   private static final float BANNER_H = 96.0F;
   private final java.util.concurrent.ConcurrentLinkedQueue<Note> notes = new java.util.concurrent.ConcurrentLinkedQueue<>();
   private Note banner;
   private long bannerAt;
   private long bannerOutAt;

   /** Any thread. Queues a banner; {@code app} is the app id opened when it is tapped. */
   public void notify(String app, String title, String body) {
      this.notify(app, title, body, null);
   }

   /** Any thread; does not wait for a picture that is being drawn. {@code with}: who can be answered in the banner. */
   public void notify(String app, String title, String body, java.util.UUID with) {
      if (this.notes.size() < 8) {
         this.notes.add(new Note(app, title, body, with));
      }

      Device.get().alert(app);
   }

   /** 0..1 how far the banner has dropped in; advances the queue. */
   private float bannerDrop(long now) {
      if (this.bannerHeld) {
         // Under a finger it stays, however long.
         this.bannerAt = Math.min(now - BANNER_IN, Math.max(this.bannerAt, now - BANNER_IN - BANNER_STAY / 2L));
         return 1.0F;
      }

      if (this.quick.writing()) {
         // It stays as long as something is written in it.
         this.bannerAt = Math.min(this.bannerAt, now - BANNER_IN);
         return 1.0F;
      }

      if (this.banner == null) {
         this.banner = this.notes.poll();
         if (this.banner == null) {
            return 0.0F;
         }

         this.bannerAt = now;
         this.bannerOutAt = 0L;
      }

      long age = now - this.bannerAt;
      if (this.bannerOutAt == 0L && (this.quick.sent() ? this.quick.over() : age > BANNER_IN + BANNER_STAY)) {
         this.bannerOutAt = now;
      }

      if (this.bannerOutAt != 0L) {
         float t = Math.min(1.0F, (float)(now - this.bannerOutAt) / BANNER_OUT);
         if (t >= 1.0F) {
            this.banner = null;
            this.bannerX = 0.0F;
            this.bannerY = 0.0F;
            this.bannerAway = 0;
            this.quick.end();
            return 0.0F;
         }

         return 1.0F - t * t;
      } else {
         float t = Math.min(1.0F, (float)age / BANNER_IN);
         // Ease out with a little overshoot, like iOS springs.
         float u = t - 1.0F;
         return 1.0F + 2.2F * u * u * u + 1.2F * u * u;
      }
   }

   private void drawBanner(Graphics2D g) {
      this.drawBanner(g, W);
   }

   /** Banner width on a screen {@code areaW} wide (portrait W, or LW when sideways). */
   private static float bannerW(float areaW) {
      return Math.min(areaW - 24.0F, W - 24.0F);
   }

   /** Banner top in the current layout: lower in portrait (below the Dynamic Island), near the edge when sideways. */
   private static float bannerTop(float areaW) {
      return areaW > W ? 16.0F : BANNER_Y;
   }

   /** The apps that show what people wrote. */
   private static final java.util.Set<String> WRITTEN = java.util.Set.of("messages", "notes", "music", "metube", "browser", "translate", "calendar", "phone");

   private static final long SLOW_MS = 400L;
   private static final long FAILED_REST = 5_000_000_000L;

   /** An app that fails is on its own with that: the phone and the other apps go on. */
   private static void failed(AppEntry e, Throwable why) {
      long now = System.nanoTime();
      if (now >= e.restsUntil) {
         e.restsUntil = now + FAILED_REST;
         e.broke = true;
         LOGGER.error("OSS Phone: the app {} failed", e.id, why);
      }
   }

   /** The names of the apps that failed since the start of the game. */
   List<String> broken() {
      return this.all.stream().filter(e -> e.broke).map(e -> e.name).toList();
   }

   private static int stateOf(AppEntry e) {
      try {
         return e.app().stateHash();
      } catch (RuntimeException | LinkageError | StackOverflowError ex) {
         failed(e, ex);
         // Another picture now and then: it may be well again.
         return (int)(System.nanoTime() / 500_000_000L);
      }
   }

   private void app(AppEntry e, Graphics2D g, float mx, float my) {
      AffineTransform at = g.getTransform();
      Shape clip = g.getClip();
      java.awt.Composite over = g.getComposite();
      long began = System.nanoTime();
      try {
         this.appItself(e, g, mx, my);
         long took = (System.nanoTime() - began) / 1_000_000L;
         if (++e.drawn > 3 && took > SLOW_MS) {
            // The first pictures load what the app needs; later ones should not take long.
            dev.ossphone.Troubles.get().slow(e.id, took);
         }
      } catch (RuntimeException | LinkageError | StackOverflowError ex) {
         failed(e, ex);
         g.setTransform(at);
         g.setClip(clip);
         g.setComposite(over);
         float w = this.renderingLandscape ? LW : W;
         float h = this.renderingLandscape ? LH : H;
         g.setColor(Ui.PAGE);
         g.fill(new java.awt.geom.Rectangle2D.Float(0.0F, 0.0F, w, h));
         this.grid.icon(g, e.id, w * 0.5F - 48.0F, h * 0.5F - 130.0F, 96.0F);
         Ui.center(g, this.fonts.semibold(25.0F), Ui.LABEL, "This app has a problem", w * 0.5F, h * 0.5F + 24.0F);
         Ui.center(g, this.fonts.regular(18.0F), Ui.SECONDARY, "Everything else goes on. Try it again later.", w * 0.5F, h * 0.5F + 58.0F);
      }
   }

   private void appItself(AppEntry e, Graphics2D g, float mx, float my) {
      if (WRITTEN.contains(e.id)) {
         Lang.written(() -> e.app().render(g, mx, my, this));
      } else {
         e.app().render(g, mx, my, this);
      }
   }

   private volatile boolean hushed;

   /** Others look at the screen: what comes in meanwhile waits, it is not for them. */
   public void hush(boolean on) {
      this.hushed = on;
   }

   private final ControlCenter control = new ControlCenter(this);
   private boolean controlPressed;

   /** What is on the screen now, half as large, for the glass of the switches. */
   BufferedImage capture(boolean wide) {
      int w = (int)(wide ? LW : W) / 2;
      int h = (int)(wide ? LH : H) / 2;
      BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
      Graphics2D g = layerGraphics(img, 0.5);
      if (this.locked) {
         this.drawLock(g, 0.0F);
      } else if (this.open != null) {
         g.setColor(Ui.PAGE);
         g.fillRect(0, 0, w * 2, h * 2);
         this.renderingLandscape = wide;
         try {
            this.app(this.open, g, -1000.0F, -1000.0F);
         } finally {
            this.renderingLandscape = false;
         }
      } else {
         this.drawHome(g, -1000.0F, -1000.0F);
      }

      g.dispose();
      return img;
   }

   /** Opens an app from there, also over the lock screen. */
   void go(String id) {
      this.control.close();
      if (this.locked) {
         this.unlock();
      }

      this.openApp(id);
   }

   boolean torchLit() {
      return this.torch;
   }

   void toggleTorch() {
      this.torch = !this.torch;
   }

   /** True if the switches took the press. */
   private boolean pressControl(float x, float y) {
      boolean wide = this.landscapeActive();
      float px = wide ? H - y : x;
      float py = wide ? x : y;
      if (this.control.open()) {
         this.control.press(px, py, this.clock());
         return true;
      }

      if (this.switcher || !ControlCenter.corner(px, py, wide) || (this.locked ? this.lockGrid.takesTop() : this.open == null && this.grid.takesTop())) {
         return false;
      }

      this.control.corner(px, py, this.clock(), wide);
      this.controlWide = wide;
      return true;
   }

   private boolean controlWide;

   private void drawBanner(Graphics2D g, float areaW) {
      if (this.callScreen.covering()) {
         this.control.drop();
      } else {
         boolean wide = areaW > W;
         this.control.draw(g, areaW, wide ? LH : H, wide ? H - this.pointerY : this.pointerX, wide ? this.pointerX : this.pointerY, this.dt);
      }

      if (this.hushed) {
         return;
      }

      Lang.written(() -> this.banner(g, areaW));
   }

   private void banner(Graphics2D g, float areaW) {
      float drop = this.bannerDrop(System.nanoTime());
      Note note = this.banner;
      if (note != null && drop > 0.0F) {
         float w = bannerW(areaW);
         float x = (areaW - w) * 0.5F;
         float tall = BANNER_H + this.quick.taller();
         float y = bannerTop(areaW);
         this.settleBanner();
         if (this.bannerAway == 0) {
            y -= (1.0F - drop) * (tall + bannerTop(areaW) + 10.0F);
         } else {
            // To the side, from where the finger let go of it.
            x += this.bannerAway * (1.0F - drop) * areaW;
         }

         x += this.bannerX;
         y += this.bannerY;
         java.awt.geom.AffineTransform old = g.getTransform();
         g.setColor(new Color(0, 0, 0, 40));
         g.fill(Ui.round(x, y + 4.0F, w, tall, 28.0F));
         g.setColor(Ui.shade(0xF0F6F6F8, 0xF0262629));
         g.fill(Ui.round(x, y, w, tall, 28.0F));
         AppEntry entry = this.all.stream().filter(e -> e.id.equals(note.app())).findFirst().orElse(null);
         g.translate(x + 16.0F, y + 22.0F);
         if (entry != null) {
            this.grid.icon(g, entry.id, 0.0F, 0.0F, 52.0F);
         } else {
            // Chat bubble icon (our own design).
            g.setColor(new Color(52, 199, 89));
            g.fill(Icons.squircle(0.0F, 0.0F, 52.0F));
            g.setColor(Color.WHITE);
            g.fill(new java.awt.geom.Ellipse2D.Float(9.0F, 11.0F, 34.0F, 27.0F));
            java.awt.geom.Path2D.Float tail = new java.awt.geom.Path2D.Float();
            tail.moveTo(14.0F, 31.0F);
            tail.lineTo(10.0F, 42.0F);
            tail.lineTo(22.0F, 36.0F);
            tail.closePath();
            g.fill(tail);
         }

         g.setTransform(old);
         float tx = x + 82.0F;
         float right = x + w - 18.0F;
         Ui.right(g, this.fonts.regular(15.0F), Ui.SECONDARY, "now", right, y + 36.0F);
         Ui.text(g, this.fonts.thaiBold(18.0F), Ui.LABEL, Ui.fit(g, this.fonts.thaiBold(18.0F), note.title(), right - tx - 50.0F), tx, y + 38.0F);
         Ui.text(g, this.fonts.thai(17.0F), Ui.LABEL, Ui.fit(g, this.fonts.thai(17.0F), note.body(), right - tx - (note.with() == null ? 0.0F : QuickReply.PILL_W + 10.0F)), tx, y + 66.0F);
         if (note.with() != null) {
            this.quick.draw(g, this, note, x, y, w, !this.pointer || this.holdsMouse);
         }
      }
   }

   private final QuickReply quick = new QuickReply();
   /** There is a mouse on the phone. */
   private boolean pointer;
   private volatile boolean canReply;

   /** A message that can be answered shows now. Any thread. */
   public boolean canReply() {
      return this.canReply;
   }

   /** Writes an answer right in the banner. */
   public synchronized void reply() {
      if (this.banner != null && this.banner.with() != null && this.bannerOutAt == 0L && !this.quick.sent()) {
         this.quick.start();
         this.canReply = false;
         this.typing = true;
      }
   }

   /** The phone is no longer used: an answer that was only begun with nothing in it is over. */
   public synchronized void leave() {
      this.near = false;
      this.fullPressed = false;
      this.big = false;
      if (this.open != null && this.open.app().full()) {
         this.open.app().near(false, this);
      }

      if (this.quick.writing() && this.quick.draft().isBlank()) {
         this.endReply();
      }
   }

   private void endReply() {
      this.quick.cancel();
      this.bannerOutAt = System.nanoTime();
   }

   /** The press was for the answer in the banner: its button, its field, or beside it with nothing written. */
   private boolean pressReply(float x, float y) {
      Note note = this.banner;
      if (note == null || note.with() == null || this.bannerOutAt != 0L || this.quick.sent()) {
         return false;
      }

      float areaW = W;
      if (this.landscapeActive() && !this.callScreen.covering()) {
         float u = H - y;
         y = x;
         x = u;
         areaW = LW;
      }

      float w = bannerW(areaW);
      float bx = x - (areaW - w) * 0.5F;
      float by = y - bannerTop(areaW);
      boolean on = bx >= 0.0F && bx <= w && by >= 0.0F && by <= BANNER_H + this.quick.taller();
      if (!this.quick.writing()) {
         if (on && bx >= w - QuickReply.PILL_W - 24.0F && by >= 40.0F) {
            this.reply();
            return true;
         }

         return false;
      }

      if (on && by >= BANNER_H - 6.0F) {
         if (bx >= w - 70.0F) {
            this.quick.send(note);
         }

         return true;
      }

      if (!on && this.quick.draft().isBlank()) {
         this.endReply();
      }

      return false;
   }

   private static final float BANNER_MOVED = 10.0F;
   /** That far up, or to a side, and it is gone; a flick needs less. */
   private static final float BANNER_UP = 34.0F;
   private static final float BANNER_SIDE = 110.0F;
   private static final float BANNER_FLICK = 350.0F;
   private boolean bannerHeld;
   private boolean bannerSideways;
   private boolean bannerMoved;
   private float bannerFromX;
   private float bannerFromY;
   /** How far it is pulled from its place. */
   private float bannerX;
   private float bannerY;
   private float bannerSpeed;
   private long bannerDragAt;
   private long bannerSettled;
   /** Leaves up (0), to the left (-1) or to the right (1). */
   private int bannerAway;

   /** True if the press is on the banner: let go it opens, pulled up or to a side it goes away. */
   private boolean pressBanner(float x, float y) {
      this.bannerSideways = this.landscapeActive() && !this.callScreen.covering();
      float areaW = W;
      if (this.bannerSideways) {
         float u = H - y;
         y = x;
         x = u;
         areaW = LW;
      }

      float w = bannerW(areaW);
      float left = (areaW - w) * 0.5F;
      float top = bannerTop(areaW);
      Note note = this.banner;
      if (note == null || this.bannerOutAt != 0L || y < top || y > top + BANNER_H || x < left || x > left + w) {
         return false;
      }

      this.bannerHeld = true;
      this.bannerMoved = false;
      this.bannerFromX = x - this.bannerX;
      this.bannerFromY = y - this.bannerY;
      this.bannerSpeed = 0.0F;
      this.bannerDragAt = this.clock();
      return true;
   }

   private void dragBanner(float x, float y) {
      if (this.bannerSideways) {
         float u = H - y;
         y = x;
         x = u;
      }

      float dx = x - this.bannerFromX;
      float dy = y - this.bannerFromY;
      if (!this.bannerMoved && Math.hypot(dx, dy) < BANNER_MOVED) {
         return;
      }

      boolean first = !this.bannerMoved;
      this.bannerMoved = true;
      // One way at a time, and down it only gives a little.
      boolean side = Math.abs(dx) > Math.abs(dy);
      float toX = side ? dx : 0.0F;
      float toY = side ? 0.0F : dy < 0.0F ? dy : Math.min(24.0F, dy * 0.25F);
      long now = this.clock();
      float sec = Math.max(0.001F, (now - this.bannerDragAt) / 1.0E9F);
      float speed = (toX - this.bannerX + toY - this.bannerY) / sec;
      // In a slow game a flick is only two or three steps: the first counts in full.
      this.bannerSpeed = first ? speed : this.bannerSpeed * 0.6F + speed * 0.4F;
      this.bannerDragAt = now;
      this.bannerX = toX;
      this.bannerY = toY;
   }

   private void releaseBanner() {
      this.bannerHeld = false;
      this.bannerSettled = System.nanoTime();
      if (!this.bannerMoved) {
         this.openBanner();
         return;
      }

      if (this.clock() - this.bannerDragAt > 120_000_000L) {
         this.bannerSpeed = 0.0F;
      }

      // What is being written in it is not thrown away.
      if (this.quick.writing() && !this.quick.draft().isBlank()) {
         return;
      }

      boolean side = this.bannerX != 0.0F && (Math.abs(this.bannerX) > BANNER_SIDE || this.bannerSpeed * Math.signum(this.bannerX) > BANNER_FLICK);
      boolean up = this.bannerY < 0.0F && (this.bannerY < -BANNER_UP || this.bannerSpeed < -BANNER_FLICK);
      if (side || up) {
         this.bannerAway = side ? (int)Math.signum(this.bannerX) : 0;
         this.quick.cancel();
         this.bannerOutAt = System.nanoTime();
      }
   }

   /** Let go and not gone, it slides back to its place. */
   private void settleBanner() {
      long now = System.nanoTime();
      if (!this.bannerHeld && this.bannerOutAt == 0L && (this.bannerX != 0.0F || this.bannerY != 0.0F)) {
         float k = (float)Math.exp(-(now - this.bannerSettled) / 1.0E9F * 16.0F);
         this.bannerX = Math.abs(this.bannerX) < 0.5F ? 0.0F : this.bannerX * k;
         this.bannerY = Math.abs(this.bannerY) < 0.5F ? 0.0F : this.bannerY * k;
      }

      this.bannerSettled = now;
   }

   private void openBanner() {
      Note note = this.banner;
      if (note != null && this.bannerOutAt == 0L) {
         this.bannerOutAt = System.nanoTime();
         if (this.callScreen.covering()) {
            this.callScreen.minimize();
         }

         if (note.with() != null) {
            dev.ossphone.os.apps.MessagesApp.openThread(note.with(), this.quick.draft());
            this.quick.cancel();
         }

         if ((note.app().equals("pool") || note.app().equals("chess") || note.app().equals("sports")) && !this.installed(note.app())) {
            // A friend asks for a game: answering is getting it.
            this.setInstalled(note.app(), true);
         }

         if (this.all.stream().anyMatch(e -> e.id.equals(note.app()) && (!e.optional || this.installed(e.id)))) {
            this.openApp(note.app());
         }
      }
   }

   /** Status bar with the time, signal, Wi-Fi and battery, plus the Dynamic Island. */
   public void drawStatusBar(Graphics2D g, boolean lightText) {
      if (this.filling) {
         return;
      }

      Color fg = lightText ? Color.WHITE : Color.BLACK;
      g.setColor(Color.BLACK);
      g.fill(new RoundRectangle2D.Float(176.0F, 15.0F, 160.0F, 46.0F, 46.0F, 46.0F));
      g.setColor(new Color(22, 22, 30));
      g.fill(new Ellipse2D.Float(304.0F, 29.0F, 18.0F, 18.0F));
      g.setColor(new Color(40, 44, 70));
      g.fill(new Ellipse2D.Float(309.0F, 34.0F, 8.0F, 8.0F));
      String time = LocalDateTime.now().format(CLOCK);
      Ui.center(g, this.fonts.semibold(22.0F), fg, time, 88.0F, 46.0F);
      g.setColor(fg);
      if (Device.get().quiet()) {
         g.fill(Ui.crescent(141.0F, 38.0F, 8.5F));
      }

      // Signal bars.
      for (int i = 0; i < 4; i++) {
         float bh = 6.0F + i * 3.6F;
         g.fill(new RoundRectangle2D.Float(372.0F + i * 6.8F, 45.0F - bh, 4.6F, bh, 2.0F, 2.0F));
      }

      // Wi-Fi.
      g.setStroke(new BasicStroke(2.8F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

      for (int i = 0; i < 3; i++) {
         float r = 4.6F + i * 4.8F;
         g.draw(new java.awt.geom.Arc2D.Float(417.0F - r, 45.0F - r, r * 2.0F, r * 2.0F, 48.0F, 84.0F, java.awt.geom.Arc2D.OPEN));
      }

      g.fill(new Ellipse2D.Float(415.0F, 41.5F, 4.0F, 4.0F));
      // Battery.
      g.setStroke(new BasicStroke(1.6F));
      g.setColor(new Color(fg.getRed(), fg.getGreen(), fg.getBlue(), 100));
      g.draw(new RoundRectangle2D.Float(437.0F, 31.5F, 31.0F, 15.0F, 7.0F, 7.0F));
      g.fill(new RoundRectangle2D.Float(469.5F, 36.0F, 2.6F, 6.0F, 2.0F, 2.0F));
      g.setColor(fg);
      g.fill(new RoundRectangle2D.Float(439.5F, 34.0F, 26.0F, 10.0F, 4.0F, 4.0F));
   }

   private void drawHomeBar(Graphics2D g, boolean dark) {
      float y = 1070.0F + Math.max(-60.0F, this.barOffset * 0.25F);
      g.setColor(dark ? new Color(0, 0, 0, 220) : new Color(255, 255, 255, 235));
      g.fill(new RoundRectangle2D.Float(W * 0.5F - 70.0F, y, 140.0F, 7.0F, 7.0F, 7.0F));
   }

   private void ensureWallpaper() {
      this.load(this.home, this.lock, false);
      this.load(this.lock, this.home, true);
   }

   private void load(Wall wall, Wall other, boolean lock) {
      long key = 0L;
      try {
         key = OssConfig.get().wallpaperKey(lock);
      } catch (RuntimeException | LinkageError e) {
         // Outside the game: the first one.
      }

      if (key == wall.key) {
         return;
      }

      wall.key = key;
      if (key == other.key) {
         wall.image = other.image;
         wall.blur = other.blur;
         return;
      }

      BufferedImage picture = null;
      if (key < 0L) {
         try {
            picture = javax.imageio.ImageIO.read(OssConfig.get().customWallpaperFile(lock).toFile());
         } catch (java.io.IOException | RuntimeException | LinkageError e) {
            // A painted one instead.
         }
      }

      wall.image = picture != null ? Wallpapers.fit(picture, W * 2, H * 2) : Wallpapers.make((int)Math.max(0L, key), W, H);
      wall.blur = Wallpapers.blur(picture != null ? Wallpapers.fit(picture, W, H) : wall.image);
   }

   /** White text with a soft dark shadow, readable on any wallpaper. */
   static void shadowed(Graphics2D g, Font f, String s, float cx, float y) {
      Smooth.name(g, f, s, cx, y);
   }

   private void drawHome(Graphics2D g, float mx, float my) {
      this.ensureWallpaper();
      Smooth.cover(g, this.home.image);
      this.grid.draw(g, mx, my, this.dt);
   }

   /** The home screen's wallpaper as it is now, or null before it was drawn for the first time. */
   BufferedImage homeWall() {
      return this.home.image;
   }

   BufferedImage lockWall() {
      return this.lock.image;
   }

   /** Blurred wallpaper under a shape, tinted: the frosted glass look. */
   void frostHome(Graphics2D g, Shape shape, Color tint) {
      this.frost(g, this.home, shape, tint);
   }

   private void frost(Graphics2D g, Wall wall, Shape shape, Color tint) {
      Shape old = g.getClip();
      g.clip(shape);
      if (shape instanceof java.awt.geom.Rectangle2D) {
         // Much of the screen: with the color already in it.
         Smooth.cover(g, wall.blur, tint);
         g.setClip(old);
         return;
      }

      Smooth.cover(g, wall.blur);
      g.setColor(tint);
      g.fill(shape);
      g.setClip(old);
   }

   /** The icon an app window is zooming out of or into: not drawn on the home screen meanwhile. */
   private AppEntry hiddenIcon;

   boolean zooming(String app) {
      return this.hiddenIcon != null && this.hiddenIcon.id.equals(app);
   }

   // ------------------------------------------------------------------ lock screen

   private boolean locked;
   private boolean lockDragging;
   private float lockStartY;
   private float lockDrag;
   /** Lock screen position: 0 = covering, -H = slid away. */
   private final Spring lockSpring = new Spring(0.42F, 0.9F, 0.5F);
   private float lockVelocity;
   private long lockLastNanos;
   private float lockLastY;
   private boolean torch;

   /** Locks the phone (taken out of the pocket): swipe up to get in. */
   /** The rotation key: apps that support it turn sideways (and back). */
   public synchronized void toggleLandscape() {
      this.landscapeWanted = !this.landscapeWanted;
      if (this.landscapeWanted && !this.landscapeActive()) {
         this.notify("settings", "Landscape On", "Camera, Photos, Browser, TokTok and MeTube videos turn sideways");
      }
   }

   /** Turns the screen for an app (its full screen button). */
   public synchronized void setLandscape(boolean on) {
      this.landscapeWanted = on;
   }

   public synchronized boolean landscapeWanted() {
      return this.landscapeWanted;
   }

   /** The screen is sideways right now. */
   public synchronized boolean landscapeActive() {
      return this.landscapeWanted && !this.callScreen.covering() && this.open != null && this.closing == null && !this.locked && !this.switcher && this.open.app().landscape()
         && this.appSpring.x > 0.98F;
   }

   /** For apps while they draw: lay out sideways (LW x LH). */
   public boolean landscapeLayout() {
      return this.renderingLandscape;
   }

   /** How far the phone is turned, 0 upright .. 1 sideways (springy). */
   /** The phone is in the hand. */
   private volatile boolean out = true;
   private boolean covered;

   /** That app is really looked at: not on its way out, in the overview, or on a phone that was put away. */
   public synchronized boolean inFront(PhoneApp app) {
      return this.out && !this.locked && !this.switcher && this.open != null && this.open.app() == app;
   }

   /** Any thread; does not wait for a picture that is being drawn. */
   public void out(boolean now) {
      this.out = now;
      if (!now) {
         Thread.ofPlatform().daemon(true).name("ossphone-put-away").start(() -> {
            synchronized (this) {
               if (!this.out && this.open != null) {
                  this.open.app().hidden();
               }
            }
         });
      }
   }

   public float rotation() {
      return this.rotSpring.x;
   }

   /** The screen is off: 0 on, 1 dark. */
   private boolean asleep;
   private float dark;
   /** The finger that woke it does nothing else. */
   private boolean woke;

   public synchronized boolean asleep() {
      return this.asleep;
   }

   /** The button on the side: locks the phone and turns the screen off, or on again. */
   public synchronized void sideButton() {
      if (this.asleep) {
         this.wake();
      } else if (!this.callScreen.covering()) {
         boolean was = this.locked;
         if (!was && this.open != null) {
            this.open.app().hidden();
         }

         this.lock();
         this.asleep = true;
         // From the lock screen it only goes dark; otherwise the lock screen must not be seen first.
         this.dark = was ? 0.0F : 0.55F;
      }

      Device.get().tapped();
   }

   private void wake() {
      this.asleep = false;
   }

   /** Something is touched: true if that only turned the screen on. */
   private boolean wakes() {
      if (!this.asleep) {
         return false;
      }

      this.wake();
      return true;
   }

   /** Taken into the hand. */
   public synchronized void taken() {
      this.asleep = false;
      this.dark = 0.0F;
      if (OssConfig.get().locksAway()) {
         this.lock();
      }
   }

   private void darken(Graphics2D g) {
      if (this.asleep && (this.callScreen.covering() || this.banner != null)) {
         // A call or a message lights it up.
         this.wake();
      }

      float to = this.asleep ? 1.0F : 0.0F;
      float step = this.dt / (this.asleep ? 0.16F : 0.22F);
      this.dark = this.dark < to ? Math.min(to, this.dark + step) : Math.max(to, this.dark - step);
      // Turned down all the way it can still be read.
      float dim = (1.0F - OssConfig.get().brightness()) * 0.78F;
      if (this.dark > 0.0F || dim > 0.0F) {
         float d = this.dark * this.dark * (3.0F - 2.0F * this.dark);
         d += (1.0F - d) * dim;
         AffineTransform at = g.getTransform();
         g.setColor(new Color(3, 3, 5, Math.round(255.0F * d)));
         g.fillRect(-W, -H, W * 3 + H, H * 3);
         g.setTransform(at);
      }
   }

   public synchronized void lock() {
      this.asleep = false;
      this.lockGrid.stop();
      this.locked = true;
      this.control.drop();
      this.lockDragging = false;
      this.lockDrag = 0.0F;
      this.lockSpring.snap(0.0F);
      this.switcher = false;
   }

   public synchronized boolean locked() {
      return this.locked;
   }

   /** The lock screen is arranged like the home screen. */
   synchronized void arrangeLock() {
      this.grid.stop();
      this.lock();
      this.lockGrid.arrange();
   }

   /** A finger that stays where it is on the lock screen begins it. */
   private void watchLock() {
      if (this.locked && this.lockDragging && !this.lockMoved && System.nanoTime() - this.lockAt > HOLD && !this.callScreen.covering()) {
         this.lockDragging = false;
         this.lockDrag = 0.0F;
         this.lockSpring.snap(0.0F);
         this.lockGrid.arrange();
      }
   }

   private void unlock() {
      this.lockGrid.stop();
      this.locked = false;
      this.lockSpring.x = this.lockDrag;
      this.lockSpring.v = Math.min(this.lockVelocity, -1500.0F);
      this.lockSpring.target = -H;
      this.lockDrag = 0.0F;
      this.lockDragging = false;
   }

   private static final float LOCK_BTN = 66.0F;
   static final float LOCK_BTN_Y = 950.0F;
   private boolean arranged;
   private long lockAt;
   private float lockStartX;
   private boolean lockMoved;

   private void drawLock(Graphics2D g, float offset) {
      AffineTransform saved = g.getTransform();
      g.translate(0.0F, offset);
      this.ensureWallpaper();
      Smooth.cover(g, this.lock.image);
      g.setPaint(new GradientPaint(0.0F, 0.0F, new Color(0, 0, 0, 70), 0.0F, 420.0F, new Color(0, 0, 0, 0)));
      g.fillRect(0, 0, W, 420);
      g.setPaint(new GradientPaint(0.0F, H - 260.0F, new Color(0, 0, 0, 0), 0.0F, H, new Color(0, 0, 0, 80)));
      g.fillRect(0, H - 260, W, 260);
      // Padlock.
      float lx = W * 0.5F;
      float ly = 92.0F;
      g.setColor(Color.WHITE);
      g.setStroke(new BasicStroke(3.2F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new java.awt.geom.Arc2D.Float(lx - 8.0F, ly - 14.0F, 16.0F, 18.0F, 0.0F, 180.0F, java.awt.geom.Arc2D.OPEN));
      g.draw(new java.awt.geom.Line2D.Float(lx - 8.0F, ly - 5.0F, lx - 8.0F, ly + 1.0F));
      g.draw(new java.awt.geom.Line2D.Float(lx + 8.0F, ly - 5.0F, lx + 8.0F, ly + 1.0F));
      g.fill(new RoundRectangle2D.Float(lx - 12.5F, ly, 25.0F, 19.0F, 6.0F, 6.0F));
      this.lockButton(g, this.lockGrid.state().left, false);
      this.lockButton(g, this.lockGrid.state().right, true);
      if (!this.lockGrid.takesTop()) {
         shadowed(g, this.fonts.regular(17.0F), "Swipe up to unlock", W * 0.5F, 1040.0F);
      }

      g.setColor(Color.WHITE);
      g.fill(new RoundRectangle2D.Float(W * 0.5F - 70.0F, 1070.0F, 140.0F, 7.0F, 7.0F, 7.0F));
      this.lockGrid.draw(g, -1000.0F, -1000.0F, this.dt);
      g.setTransform(saved);
   }

   /** One of the two at the bottom: the flashlight, the camera, another app, or nothing. */
   void lockButton(Graphics2D g, String what, boolean right) {
      float x = right ? W - 44.0F - LOCK_BTN : 44.0F;
      Shape circle = new Ellipse2D.Float(x, LOCK_BTN_Y, LOCK_BTN, LOCK_BTN);
      boolean camera = what.equals("camera");
      boolean app = !camera && !what.equals("torch") && this.grid.apps().containsKey(what);
      if (!camera && !app && !what.equals("torch")) {
         if (this.lockGrid.takesTop()) {
            g.setColor(new Color(255, 255, 255, 170));
            g.setStroke(new BasicStroke(2.5F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1.0F, new float[]{7.0F, 7.0F}, 0.0F));
            g.draw(circle);
         }

         return;
      }

      boolean lit = what.equals("torch") && this.torch;
      if (lit) {
         g.setColor(Color.WHITE);
         g.fill(circle);
      } else {
         this.frost(g, this.lock, circle, new Color(30, 30, 40, 110));
      }

      if (app) {
         this.grid.icon(g, what, x + 13.0F, LOCK_BTN_Y + 13.0F, LOCK_BTN - 26.0F);
         return;
      }

      float cx = x + LOCK_BTN * 0.5F;
      float cy = LOCK_BTN_Y + LOCK_BTN * 0.5F;
      Color c = lit ? new Color(20, 20, 24) : Color.WHITE;
      g.setColor(c);
      if (camera) {
         g.fill(Ui.round(cx - 15.0F, cy - 9.0F, 30.0F, 21.0F, 6.0F));
         g.fill(Ui.round(cx - 6.0F, cy - 13.0F, 12.0F, 6.0F, 2.0F));
         g.setColor(lit ? Color.WHITE : new Color(60, 60, 70));
         g.fill(new Ellipse2D.Float(cx - 6.0F, cy - 4.5F, 12.0F, 12.0F));
      } else {
         torch(g, cx, cy, c);
      }
   }

   static void torch(Graphics2D g, float cx, float cy, Color c) {
      Path2D.Float head = new Path2D.Float();
      head.moveTo(cx - 9.0F, cy - 15.0F);
      head.lineTo(cx + 9.0F, cy - 15.0F);
      head.lineTo(cx + 9.0F, cy - 9.0F);
      head.lineTo(cx + 5.0F, cy - 3.0F);
      head.lineTo(cx - 5.0F, cy - 3.0F);
      head.lineTo(cx - 9.0F, cy - 9.0F);
      head.closePath();
      g.setColor(c);
      g.fill(head);
      g.fill(Ui.round(cx - 5.0F, cy - 3.0F, 10.0F, 19.0F, 3.0F));
   }

   /** True if the button is one that does something. */
   private boolean lockButton(String what) {
      if (what.equals("torch")) {
         this.torch = !this.torch;
      } else if (this.grid.apps().containsKey(what)) {
         this.unlock();
         this.openApp(what);
      } else {
         return false;
      }

      return true;
   }

   private boolean pressLock(float x, float y) {
      if (y >= LOCK_BTN_Y && y <= LOCK_BTN_Y + LOCK_BTN) {
         if (x >= 44.0F && x <= 44.0F + LOCK_BTN && this.lockButton(this.lockGrid.state().left)) {
            return true;
         }

         if (x >= W - 44.0F - LOCK_BTN && x <= W - 44.0F && this.lockButton(this.lockGrid.state().right)) {
            return true;
         }
      }

      this.lockDragging = true;
      this.lockAt = this.clock();
      this.lockStartX = x;
      this.lockMoved = false;
      this.lockStartY = y;
      this.lockDrag = this.lockSpring.x;
      this.lockStartY = y - this.lockSpring.x;
      this.lockLastY = y;
      this.lockLastNanos = this.clock();
      this.lockVelocity = 0.0F;
      return true;
   }

   // ------------------------------------------------------------------ app switcher

   private static final float CARD = 0.64F;
   private static final float CARD_GAP = 26.0F;
   private static final float CARD_TOP = 200.0F;
   /** Apps left open, most recent first. */
   private final List<AppEntry> recents = new ArrayList<>();
   private boolean switcher;
   private final Spring switchSpring = new Spring(0.38F, 0.86F, 0.001F);
   private float swScrollTarget;
   private float swScroll;
   private boolean swPressed;
   private float swPressX;
   private float swPressY;
   private float swStartScroll;
   private int swCard = -1;
   private float swCardDy;
   private boolean swMoved;

   /** The card that was thrown away and still flies, where from and since when. */
   private AppEntry swGone;
   private BufferedImage swGonePicture;
   private float swGoneX;
   private float swGoneY;
   private long swGoneAt;
   /** How far the older cards still have to come up, from this one on. */
   private float swShift;
   private int swShiftFrom;
   private float swFast;
   private float swLastY;
   private long swLastAt;
   private static final long FLIES = 260_000_000L;

   private boolean flying() {
      return this.swGone != null;
   }

   /** An app is thrown out of the open ones: it is over, not only out of sight. */
   private void quit(int i) {
      AppEntry e = this.recents.get(i);
      this.swGone = e;
      this.swGonePicture = this.snaps.remove(e);
      this.snapHash.remove(e);
      this.swGoneX = this.cardX(i, 1.0F);
      this.swGoneY = this.cardY(i, 1.0F);
      this.swGoneAt = 0L;
      this.recents.remove(i);
      this.swShift = -(W * CARD + CARD_GAP);
      this.swShiftFrom = i;
      this.quit(e);
   }

   private void quit(AppEntry e) {
      try {
         if (!e.app().quit(this)) {
            return;
         }

         e.app().rest();
      } catch (RuntimeException | LinkageError | StackOverflowError ex) {
         // It is taken away all the more.
         failed(e, ex);
      }

      if (this.appLayerEntry == e) {
         this.appLayer = null;
         this.appLayerEntry = null;
      }

      e.anew();
   }

   private void enterSwitcher() {
      if (this.open != null) {
         this.open.app().closed();
            this.open.app().hidden();
         this.open = null;
      }

      this.closing = null;
      if (this.recents.isEmpty()) {
         return;
      }

      this.switcher = true;
      this.swShift = 0.0F;
      this.swGone = null;
      this.swGonePicture = null;
      this.switchSpring.x = 0.0F;
      this.switchSpring.v = 0.0F;
      this.switchSpring.target = 1.0F;
      this.swScroll = 0.0F;
      this.swScrollTarget = 0.0F;
      this.swCard = -1;
      this.swCardDy = 0.0F;
   }

   private float switcherT() {
      return Math.max(0.0F, this.switchSpring.x);
   }

   private final java.util.Map<AppEntry, BufferedImage> snaps = new java.util.HashMap<>();
   private final java.util.Map<AppEntry, Integer> snapHash = new java.util.HashMap<>();
   private long snapAt;

   private float cardScale(float t) {
      return 1.0F + (CARD - 1.0F) * t;
   }

   private float cardX(int i, float t) {
      float cw = W * this.cardScale(t);
      return (W - cw) * 0.5F - i * (cw + CARD_GAP * t) + this.swScroll + (i >= this.swShiftFrom ? this.swShift : 0.0F);
   }

   private float cardY(int i, float t) {
      return CARD_TOP * t + (i == this.swCard ? Math.min(0.0F, this.swCardDy) : 0.0F);
   }

   private void drawSwitcher(Graphics2D g, double scale) {
      this.ensureWallpaper();
      float t = this.switcherT();
      boolean refreshed = false;
      Smooth.cover(g, this.home.blur);
      g.setColor(new Color(0, 0, 0, (int)(110 * t)));
      g.fillRect(0, 0, W, H);
      float s = this.cardScale(t);
      float cw = W * s;
      float ch = H * s;

      // Back to front: older cards to the left, under the newer ones.
      for (int i = this.recents.size() - 1; i >= 0; i--) {
         float x = this.cardX(i, t);
         if (!(x > W + 10.0F) && !(x + cw < -10.0F)) {
            AppEntry e = this.recents.get(i);
            float y = this.cardY(i, t);
            g.setColor(new Color(0, 0, 0, 60));
            g.fill(Ui.round(x, y + 6.0F, cw, ch, 70.0F * s));
            BufferedImage snap = this.snaps.get(e);
            int hash = stateOf(e) + this.fonts.revision() * 8191 + (Ui.dark() ? 77 : 0);
            // Only the newest comes up from full size; the others need no more pixels than they are shown with.
            double fine = i == 0 ? scale : scale * CARD;
            boolean stale = snap == null || snap.getWidth() != (int)Math.ceil(W * fine)
               || !Integer.valueOf(hash).equals(this.snapHash.get(e)) && System.nanoTime() - this.snapAt > 300_000_000L;
            if (stale && (snap == null || !refreshed)) {
               // One live card is refreshed at a time, a few times a second.
               snap = this.snapshot(e, snap, fine);
               this.snaps.put(e, snap);
               this.snapHash.put(e, hash);
               this.snapAt = System.nanoTime();
               refreshed = true;
            }

            this.drawLayer(g, snap, x, y, cw, ch, Ui.round(x, y, cw, ch, 55.0F * s));
            if (t > 0.6F) {
               this.grid.icon(g, e.id, x + 4.0F, y - 54.0F, 40.0F);
               Ui.text(g, this.fonts.semibold(19.0F), Color.WHITE, e.name, x + 54.0F, y - 27.0F);
            }
         } else if (x > W * 2.0F || x + cw < -W) {
            // Far out of sight: drawn again when it comes near.
            this.snaps.remove(this.recents.get(i));
            this.snapHash.remove(this.recents.get(i));
         }
      }

      if (this.flying()) {
         // From its first picture on: ending an app may take a moment.
         this.swGoneAt = this.swGoneAt == 0L ? System.nanoTime() : this.swGoneAt;
         float p = Math.min(1.0F, (System.nanoTime() - this.swGoneAt) / (float)FLIES);
         float y = this.swGoneY - p * p * 300.0F - p * (this.swGoneY + ch + 20.0F);
         if (this.swGonePicture != null) {
            this.drawLayer(g, this.swGonePicture, this.swGoneX, y, cw, ch, Ui.round(this.swGoneX, y, cw, ch, 55.0F * s));
         }

         if (p >= 1.0F) {
            this.swGone = null;
            this.swGonePicture = null;
            if (this.recents.isEmpty()) {
               this.switcher = false;
            }
         }
      }
   }

   private int cardAt(float x, float y) {
      float t = this.switcherT();
      float cw = W * this.cardScale(t);
      float ch = H * this.cardScale(t);

      for (int i = 0; i < this.recents.size(); i++) {
         float cx = this.cardX(i, t);
         float cy = this.cardY(i, t);
         if (x >= cx && x <= cx + cw && y >= cy && y <= cy + ch) {
            return i;
         }
      }

      return -1;
   }

   private void releaseSwitcher(float x, float y) {
      this.swPressed = false;
      float spacing = W * CARD + CARD_GAP;
      if (this.swCard >= 0) {
         boolean thrown = this.swCardDy < -170.0F || this.swCardDy < -40.0F && this.swFast < -900.0F;
         if (thrown && this.swCard < this.recents.size()) {
            this.quit(this.swCard);
         }

         this.swCard = -1;
         this.swCardDy = 0.0F;
      } else if (!this.swMoved) {
         int i = this.cardAt(x, y);
         this.switcher = false;
         if (i >= 0) {
            AppEntry e = this.recents.get(i);
            float cw = W * CARD;
            this.launch(e, this.cardX(i, 1.0F), CARD_TOP - (cw - H * CARD) * 0.5F, cw);
         }
      }

      float moved = this.swScroll - this.swStartScroll;
      int target = Math.round(this.swStartScroll / spacing) + (moved > 50.0F ? 1 : (moved < -50.0F ? -1 : 0));
      this.swScrollTarget = Math.max(0.0F, Math.min((this.recents.size() - 1) * spacing, target * spacing));
   }

   // ------------------------------------------------------------------ input

   private record Input(long at, Runnable what) {
   }

   /** What the player did, in order, until the phone's own thread comes round to it. */
   private final java.util.concurrent.ConcurrentLinkedQueue<Input> inputs = new java.util.concurrent.ConcurrentLinkedQueue<>();
   private long inputAt;
   private volatile long usedAt;

   /** The player pulls or turns something at this moment: what follows the hand has to come as often as the monitor shows it. */
   public boolean used() {
      return System.nanoTime() - this.usedAt < 250_000_000L;
   }

   /**
    * Any thread. The game must hand everything the player does to the phone this way: painting a picture takes a while,
    * and calling the phone meanwhile would make the game stand still until it is done.
    */
   public void post(Runnable input) {
      this.inputs.add(new Input(System.nanoTime(), input));
   }

   /** The phone's thread, between two pictures: does what was handed over. */
   public void takeInput() {
      if (this.inputs.isEmpty()) {
         return;
      }

      this.usedAt = System.nanoTime();

      synchronized (this) {
         for (Input i = this.inputs.poll(); i != null; i = this.inputs.poll()) {
            this.inputAt = i.at;
            try {
               i.what.run();
            } catch (RuntimeException | LinkageError | StackOverflowError e) {
               LOGGER.error("OSS Phone: a touch or key failed", e);
            } finally {
               this.inputAt = 0L;
            }
         }

         this.takeMotion();
      }
   }

   /** The time (as of System.nanoTime) at which the player did what is being handled, or now. How fast a finger moved is told by this. */
   public long clock() {
      return this.inputAt == 0L ? System.nanoTime() : this.inputAt;
   }

   private float penForce = -1.0F;
   private boolean penRubs;

   /** How hard a pen presses at the touch that follows, 0 to 1, or -1 for a mouse; {@code rubs}: with its other end. */
   public synchronized void pen(float force, boolean rubs) {
      this.penForce = force;
      this.penRubs = rubs;
   }

   public float penForce() {
      return this.penForce;
   }

   public boolean penRubs() {
      return this.penRubs;
   }

   /** Mouse button down at a screen point. */
   public synchronized void press(float x, float y) {
      this.woke = this.wakes();
      if (this.woke) {
         return;
      }

      this.takeMotion();
      this.touchX = x;
      this.touchY = y;
      this.callPressed = false;
      if (this.pressReply(x, y)) {
         this.callPressed = true;
         return;
      }

      if (this.pressBanner(x, y)) {
         return;
      }

      if (this.callScreen.covering()) {
         this.callPressed = true;
         this.callScreen.press(x, y);
         return;
      }

      if (this.callScreen.pressPill(x, y)) {
         this.callPressed = true;
         return;
      }

      if (this.welcomes()) {
         this.callPressed = true;
         this.welcome.press(x, y);
         return;
      }

      this.heldMenu = null;
      if (this.pressOver(x, y)) {
         this.callPressed = true;
         return;
      }

      this.controlPressed = this.pressControl(x, y);
      if (!this.controlPressed) {
         this.pressScreen(x, y);
      }
   }

   private float[] barTap;

   private void pressScreen(float x, float y) {
      this.pressLandscape = this.landscapeActive();
      this.barTap = null;
      if (this.pressLandscape) {
         // The home bar is checked in portrait terms: it is on the phone's bottom edge.
         if (y >= HOME_BAR_ZONE && y <= H) {
            this.barDrag = true;
            this.barStartY = y;
            this.barOffset = 0.0F;
            this.barLastY = y;
            this.barStillSince = this.clock();
            this.barLastNanos = this.clock();
            this.barVelocity = 0.0F;
            // The app's buttons lie there as well: what turns out to be no swipe is for them.
            this.barTap = new float[]{H - y, x};
         } else {
            float u = H - y;
            y = x;
            x = u;
            this.pressApp(x, y);
         }

         return;
      }

      if (this.locked && this.lockGrid.takesTop()) {
         this.lockGrid.press(x, y);
         return;
      } else if (this.locked) {
         this.pressLock(x, y);
         return;
      }

      if (this.switcher) {
         if (y >= HOME_BAR_ZONE) {
            this.switcher = false;
         } else {
            this.swPressed = true;
            this.swFast = 0.0F;
            this.swLastAt = 0L;
            this.swPressX = x;
            this.swPressY = y;
            this.swStartScroll = this.swScroll;
            this.swMoved = false;
            this.swCard = -1;
         }

         return;
      }

      if (y >= HOME_BAR_ZONE && (this.open != null || y <= H)) {
         this.barDrag = true;
         this.barStartY = y;
         this.barOffset = 0.0F;
         this.barLastY = y;
         this.barStillSince = this.clock();
         this.barLastNanos = this.clock();
         this.barVelocity = 0.0F;
      } else if (this.open != null) {
         if (this.appSpring.x > 0.9F) {
            this.pressApp(x, y);
         }
      } else {
         this.grid.press(x, y);
      }
   }

   private Menu homeMenu(float x, float y) {
      Menu m = new Menu();
      AppEntry e = this.grid.appAt(x, y);
      this.grid.menu(m, x, y, e);
      if (e != null && e.optional) {
         m.red("Remove App", Icons.TRASH, () -> {
            this.setInstalled(e.id, false);
            this.undo(Lang.f("{} removed", Lang.t(e.name())), () -> this.setInstalled(e.id, true));
         });
      }

      if (e == null && !m.isEmpty()) {
         m.add("Lock", Icons.LOCK, this::sideButton);
      }

      return m;
   }

   /** Held long enough: the same menu as with a right click. */
   void homeMenuAt(float x, float y) {
      Menu m = this.homeMenu(x, y);
      if (!m.isEmpty()) {
         this.show(m, x, y);
      }
   }

   /** A tap on the home screen. */
   private void tapHome(float x, float y) {
      AppEntry e = this.grid.appAt(x, y);
      if (e != null) {
         this.launch(e, e.lastX, e.lastY, ICON);
         return;
      }

      HomeGrid.Tapped w = this.grid.tap(x, y);
      if (w != null) {
         this.all.stream().filter(a -> a.id.equals(w.app())).findFirst().ifPresent(a -> this.launch(a, w.x(), w.y(), w.size()));
      }
   }

   public synchronized void drag(float x, float y) {
      if (this.woke) {
         return;
      }

      if (this.bannerHeld) {
         this.dragBanner(x, y);
         return;
      }

      if (this.callPressed) {
         return;
      }

      if (this.controlPressed) {
         if (this.control.drag(this.controlWide ? H - y : x, this.controlWide ? x : y, this.clock())) {
            return;
         }

         // Not a pull: what is there gets it from its beginning.
         this.controlPressed = false;
         this.pressScreen(this.touchX, this.touchY);
      }

      if (this.pressLandscape && !this.barDrag) {
         float u = H - y;
         y = x;
         x = u;
      }

      if (this.locked) {
         this.lockGrid.drag(x, y);
         this.lockMoved |= Math.hypot(x - this.lockStartX, y - this.touchY) > 9.0;
         if (this.lockDragging) {
            long now = this.clock();
            float sec = Math.max(0.001F, (now - this.lockLastNanos) / 1.0E9F);
            this.lockVelocity = this.lockVelocity * 0.6F + (y - this.lockLastY) / sec * 0.4F;
            this.lockLastNanos = now;
            this.lockLastY = y;
            this.lockDrag = Math.min(0.0F, y - this.lockStartY);
         }
      } else if (this.switcher) {
         if (this.swPressed) {
            float dx = x - this.swPressX;
            float dy = y - this.swPressY;
            if (!this.swMoved && Math.abs(dx) + Math.abs(dy) > 10.0F) {
               this.swMoved = true;
               if (dy < 0.0F && Math.abs(dy) > Math.abs(dx)) {
                  this.swCard = this.cardAt(this.swPressX, this.swPressY);
               }
            }

            if (this.swCard >= 0) {
               long at = this.clock();
               if (this.swLastAt != 0L) {
                  this.swFast = this.swFast * 0.5F + (y - this.swLastY) / Math.max(0.001F, (at - this.swLastAt) / 1.0E9F) * 0.5F;
               }

               this.swLastAt = at;
               this.swLastY = y;
               this.swCardDy = dy;
            } else if (this.swMoved) {
               float max = (this.recents.size() - 1) * (W * CARD + CARD_GAP);
               this.swScroll = Math.max(-60.0F, Math.min(max + 60.0F, this.swStartScroll + dx));
            }
         }
      } else if (this.barDrag) {
         long now = this.clock();
         this.barOffset = Math.min(0.0F, y - this.barStartY);
         float sec = Math.max(0.001F, (now - this.barLastNanos) / 1.0E9F);
         this.barVelocity = this.barVelocity * 0.6F + (y - this.barLastY) / sec * 0.4F;
         if (Math.abs(y - this.barLastY) > 3.0F) {
            this.barStillSince = now;
         }

         this.barLastY = y;
         this.barLastNanos = now;
         if (this.open != null && !this.pressLandscape) {
            // The app window follows the finger and shrinks as it goes up.
            float up = Math.min(1.0F, -this.barOffset / 900.0F);
            this.dragK = 1.0F - up * 0.62F;
            this.dragDy = this.barOffset * 0.45F;
         }
      } else {
         if (this.open == null) {
            this.grid.drag(x, y);
         }

         if (this.heldMenu != null && Math.hypot(x - this.heldX, y - this.heldY) > 12.0) {
            this.pressHeld();
         }

         if (this.open != null && this.appPressed) {
            this.open.app().drag(x, y, this);
         }
      }
   }

   private float touchX;
   private float touchY;

   public synchronized void release(float x, float y) {
      if (this.woke) {
         this.woke = false;
         return;
      }

      if (Math.abs(x - this.touchX) + Math.abs(y - this.touchY) < 14.0F) {
         Device.get().tapped();
      }

      if (this.bannerHeld) {
         this.releaseBanner();
         return;
      }

      if (this.callPressed) {
         this.callPressed = false;
         return;
      }

      if (this.controlPressed) {
         this.controlPressed = false;
         if (this.control.release(this.controlWide ? H - y : x, this.controlWide ? x : y, this.clock())) {
            return;
         }

         this.pressScreen(this.touchX, this.touchY);
      }

      if (this.pressLandscape && !this.barDrag) {
         float u = H - y;
         y = x;
         x = u;
      }

      if (this.locked) {
         this.lockGrid.release(x, y);
         if (this.lockDragging && !this.lockMoved) {
            // Only the button of the music does something here.
            this.lockGrid.tap(x, y);
         }

         if (this.lockDragging) {
            this.lockDragging = false;
            if (this.clock() - this.lockLastNanos > 120_000_000L) {
               this.lockVelocity = 0.0F;
            }

            if (this.lockDrag < -150.0F || this.lockVelocity < -900.0F && this.lockDrag < -30.0F) {
               this.unlock();
            } else {
               this.lockSpring.x = this.lockDrag;
               this.lockSpring.v = this.lockVelocity;
               this.lockSpring.target = 0.0F;
               this.lockDrag = 0.0F;
            }
         }
      } else if (this.switcher) {
         if (this.swPressed) {
            this.releaseSwitcher(x, y);
         }
      } else if (this.barDrag) {
         this.barDrag = false;
         boolean tap = Math.abs(y - this.barStartY) < 8.0F;
         float[] at = this.barTap;
         this.barTap = null;
         if (tap && at != null && this.open != null) {
            this.barOffset = 0.0F;
            this.pressApp(at[0], at[1]);
            this.pressHeld();
            if (this.open != null && this.appPressed) {
               this.appPressed = false;
               this.open.app().release(at[0], at[1], this);
            }

            return;
         }

         if (this.clock() - this.barLastNanos > 120_000_000L) {
            // No movement for a while: the finger was resting, not flicking.
            this.barVelocity = 0.0F;
         }

         // Swipe up and pause = the apps left open; a swipe or flick = home (iOS).
         boolean paused = this.barOffset < -110.0F && this.clock() - this.barStillSince > 220_000_000L && this.barVelocity > -400.0F;
         // On the home screen any swipe up shows them (there is no app to go home from).
         if ((paused || this.open == null && this.barOffset < -60.0F) && !this.recents.isEmpty()) {
            this.enterSwitcher();
         } else if (this.open != null && (tap || this.barOffset < -70.0F || this.barVelocity < -900.0F)) {
            this.goHome();
         }

         this.barOffset = 0.0F;
      } else {
         if (this.open == null && this.grid.release(x, y)) {
            this.tapHome(this.touchX, this.touchY);
            return;
         }

         this.pressHeld();
         if (this.open != null && this.appPressed) {
            this.appPressed = false;
            this.open.app().release(x, y, this);
         }
      }
   }

   public synchronized void scroll(float x, float y, double amount) {
      if (this.wakes() || this.welcomes() && !this.callScreen.covering()) {
         return;
      }

      if (this.landscapeActive()) {
         float u = H - y;
         y = x;
         x = u;
      }

      if (this.control.open()) {
         this.control.scroll(x, y, amount);
         return;
      }

      if (this.switcher) {
         float max = (this.recents.size() - 1) * (W * CARD + CARD_GAP);
         this.swScrollTarget = Math.max(0.0F, Math.min(max, this.swScrollTarget + (float)amount * (W * CARD + CARD_GAP)));
      } else if (this.locked) {
         if (this.lockGrid.takesTop() && !this.callScreen.covering()) {
            this.lockGrid.scroll(x, y, amount);
         }
      } else if (this.open != null) {
         this.open.app().scroll(x, y, amount, this);
      } else if (!this.callScreen.covering()) {
         this.grid.scroll(x, y, amount);
      }
   }

   /** Escape: back to the home screen. Returns false when already home. */
   public synchronized boolean back() {
      if (this.asleep) {
         return false;
      }

      if (this.quick.writing()) {
         this.endReply();
         return true;
      }

      if (this.welcomes() && !this.callScreen.covering()) {
         return this.welcome.back();
      }

      if (this.control.open()) {
         this.control.close();
         return true;
      }

      if (this.menu != null) {
         this.menu = null;
         return true;
      }

      if (this.asking()) {
         this.ask = null;
         return true;
      }

      if (this.callScreen.covering()) {
         this.callScreen.minimize();
         return true;
      } else if (this.locked) {
         return this.lockGrid.back();
      } else if (this.switcher) {
         this.switcher = false;
         return true;
      } else if (this.open != null) {
         if (!this.open.app().back(this)) {
            if (this.bigNow()) {
               this.big = false;
            } else {
               this.goHome();
            }
         }

         return true;
      } else {
         return this.grid.back();
      }
   }

   public synchronized boolean secondaryClick() {
      if (this.welcomes() && !this.callScreen.covering()) {
         return true;
      }

      if (this.control.open()) {
         return true;
      }

      if (this.locked && !this.callScreen.covering() && this.pointer) {
         if (!this.lockGrid.takesTop()) {
            this.lockGrid.arrange();
         }

         return true;
      }

      if (this.callScreen.covering() || this.locked || this.switcher || this.closing != null) {
         return false;
      } else if (this.asking()) {
         return true;
      }

      boolean wide = !this.full() && this.landscapeActive();
      float x = wide ? H - this.pointerY : this.pointerX;
      float y = wide ? this.pointerX : this.pointerY;
      if (this.menu != null) {
         this.menu = null;
         return true;
      }

      Menu m = this.pointer ? this.menuAt(x, y) : null;
      if (m != null && !m.isEmpty()) {
         this.show(m, x, y);
         return true;
      }

      return this.open != null && this.open.app().secondaryClick(this);
   }

   public synchronized boolean grabsLook(float x, float y) {
      if (this.callScreen.covering() || this.control.open() || this.welcomes()) {
         return false;
      }

      if (y >= HOME_BAR_ZONE && y <= H) {
         // The home bar (the phone's bottom edge, also when sideways) is always a swipe, never a look.
         return false;
      }

      if (this.landscapeActive()) {
         float u = H - y;
         y = x;
         x = u;
      }

      return !this.locked && !this.switcher && this.open != null && this.closing == null && this.open.app().grabsLook(x, y);
   }

   public synchronized boolean wantsText() {
      return this.quick.writing() || !this.welcomes() && !this.control.open() && this.writes();
   }

   private boolean writes() {
      return this.asking() || this.homeWriting() || !this.callScreen.covering() && !this.locked && !this.switcher && this.open != null && this.open.app().wantsText();
   }

   /** Something on the home or the lock screen gets its name or its text. */
   private boolean homeWriting() {
      return !this.callScreen.covering() && (this.locked ? this.lockGrid.writing() : this.open == null && this.grid.writing() && !this.switcher);
   }

   private HomeGrid board() {
      return this.locked ? this.lockGrid : this.grid;
   }

   public synchronized boolean typed(String text) {
      if (this.quick.writing()) {
         this.quick.typed(text);
         return true;
      } else if (this.asking()) {
         this.ask.typed(text);
         return true;
      } else if (this.homeWriting()) {
         this.board().typed(text);
         return true;
      }

      return !this.callScreen.covering() && !this.locked && !this.switcher && this.open != null && this.open.app().typed(text, this);
   }

   /** The app in front takes the keys that move the player. */
   // The game asks for these with every frame and every move of the mouse. It must not wait for a picture that is being
   // painted, so it gets what was true a moment ago, and moves are kept until the phone comes round to them.
   private volatile boolean holdsMouse;
   private volatile boolean typing;
   private volatile boolean walked;
   private volatile int[] keys;
   private final float[] motion = new float[2];

   /** The app holds the mouse: no pointer, only how far it moves. */
   public boolean locksMouse() {
      return this.holdsMouse;
   }

   /** Like {@link #wantsText}, without waiting. */
   public boolean typing() {
      return this.typing;
   }

   /** Like {@link #wantsKeys}, without waiting. */
   public boolean walked() {
      return this.walked;
   }

   public void moved(float dx, float dy) {
      synchronized (this.motion) {
         this.motion[0] += dx;
         this.motion[1] += dy;
      }
   }

   private void takeMotion() {
      this.watchHeld();
      this.watchLock();
      if (this.open == null && !this.locked && !this.switcher) {
         this.grid.watch();
      }

      if (this.out && this.open != null && !this.locked && !this.switcher && !this.callScreen.covering()) {
         Badges.seen(this.open.id);
      }

      this.typing = this.wantsText();
      this.canReply = this.banner != null && this.banner.with() != null && this.bannerOutAt == 0L && !this.quick.writing() && !this.quick.sent();
      this.walked = this.wantsKeys();
      this.keys = this.reached() ? this.open.app().keys() : null;
      this.fills = this.full();
      this.holdsMouse = this.walked && this.open.app().locksMouse();
      float dx;
      float dy;
      synchronized (this.motion) {
         dx = this.motion[0];
         dy = this.motion[1];
         this.motion[0] = 0.0F;
         this.motion[1] = 0.0F;
      }

      if (this.holdsMouse && (dx != 0.0F || dy != 0.0F)) {
         this.open.app().moved(dx, dy);
      }
   }

   public synchronized boolean wantsKeys() {
      return this.reached() && this.open.app().wantsKeys();
   }

   /** An app is open, and nothing lies over it that takes the keys. */
   private boolean reached() {
      return !this.quick.writing() && !this.welcomes() && !this.asking() && !this.callScreen.covering() && !this.locked && !this.switcher && this.open != null && this.closing == null;
   }

   /** The app that is open is played with this key right now. Without waiting. */
   public boolean plays(int key) {
      int[] all = this.keys;
      if (all != null) {
         for (int k : all) {
            if (k == key) {
               return true;
            }
         }
      }

      return false;
   }

   public synchronized void held(int key, boolean down) {
      if (this.open != null) {
         this.open.app().held(key, down, this);
      }
   }

   public synchronized boolean pasted(String text) {
      if (this.quick.writing()) {
         this.quick.typed(text.replaceAll("\\R", " "));
         return true;
      } else if (this.asking()) {
         this.ask.typed(text);
         return true;
      } else if (this.homeWriting()) {
         this.board().typed(text);
         return true;
      }

      return !this.callScreen.covering() && !this.locked && !this.switcher && this.open != null && this.open.app().pasted(text, this);
   }

   public synchronized boolean key(int key) {
      if (this.wakes()) {
         return true;
      }

      if (this.quick.writing()) {
         this.quick.key(key, this.banner);
         return true;
      } else if (this.welcomes() && !this.callScreen.covering()) {
         return this.welcome.key(key);
      } else if (this.control.open()) {
         return true;
      } else if (this.asking()) {
         Ask a = this.ask;
         if (a.key(key) && this.ask == a) {
            this.ask = null;
         }

         return true;
      } else if (this.homeWriting()) {
         this.board().key(key);
         return true;
      }

      return !this.callScreen.covering() && !this.locked && !this.switcher && this.open != null && this.open.app().key(key, this);
   }

   public synchronized void goHome() {
      this.big = false;
      if (this.open != null) {
         this.open.app().closed();
            this.open.app().hidden();
         this.closing = this.open;
         this.open = null;
         this.appSpring.target = 0.0F;
         AppEntry e = this.closing;
         if (e.lastX != 0.0F || e.lastY != 0.0F) {
            // Close into the icon where it is on the home screen now.
            this.originX = e.lastX;
            this.originY = e.lastY;
            this.originSize = ICON;
         }
      }
   }

   private void launch(AppEntry entry, float x, float y, float size) {
      this.big = false;
      this.control.close();
      this.switcher = false;
      this.grid.stop();
      this.recents.remove(entry);
      this.recents.add(0, entry);
      // Reopened while still closing: carry on from where the window is.
      if (this.closing != entry) {
         this.appSpring.x = 0.0F;
         this.appSpring.v = 0.0F;
      }

      this.open = entry;
      entry.usedAt = System.nanoTime();
      this.closing = null;

      this.appSpring.target = 1.0F;
      this.originX = x;
      this.originY = y;
      this.originSize = size;
      entry.app().opened(this);
   }

   /** Changes whenever the screen should be drawn again. */
   /** Where the mouse is now; the number is another one only if the picture is, too. */
   public synchronized int point(float mx, float my) {
      this.pointer = mx > -500.0F;
      this.pointerX = mx;
      this.pointerY = my;
      int h = this.pointer ? 1 : 0;
      if (this.callScreen.covering()) {
         return h;
      }

      if (this.welcomes()) {
         return h * 1000003 + this.welcome.hover(mx, my);
      }

      boolean wide = this.landscapeActive();
      float x = wide ? H - my : mx;
      float y = wide ? mx : my;
      if (this.control.open()) {
         return h * 1000003 + this.control.hover(x, y);
      }

      if (this.menu != null) {
         h = h * 1000003 + this.menu.hover(x, y);
      }

      if (!this.locked && !this.switcher) {
         h = h * 1000003 + (this.open == null ? this.grid.hover(mx, my) : this.open.app().hover(x, y));
      }

      return h;
   }

   private static final long UNUSED = 180_000_000_000L;
   /** The same while memory is short. */
   private static final long UNUSED_TIGHT = 20_000_000_000L;
   /** Pictures of the open apps are large and quickly made. */
   private static final long SNAPS = 8_000_000_000L;
   private long tidiedAt;

   /**
    * The screen's thread, now and then: what was not used for some minutes gives its memory back. {@code away}: for how
    * long nobody has seen the phone, in nanoseconds.
    */
   public synchronized void tidy(long away) {
      long now = System.nanoTime();
      if (now - this.tidiedAt < 5_000_000_000L) {
         return;
      }

      this.tidiedAt = now;
      boolean unseen = away > UNUSED;
      boolean full = Room.computerShort();
      boolean tight = full || Room.gameShort();
      long unused = tight ? UNUSED_TIGHT : UNUSED;
      dev.ossphone.web.PageKeeper.hurry(full);
      if (unseen || tight && away > unused) {
         Smooth.rest();
      }

      if (this.open != null && !unseen) {
         this.open.usedAt = now;
      }

      for (AppEntry e : this.all) {
         if (e != this.open && e.usedAt != 0L && now - e.usedAt > unused || unseen && e.usedAt != 0L && now - e.usedAt > unused) {
            e.usedAt = 0L;
            try {
               e.app().rest();
            } catch (RuntimeException | LinkageError ex) {
               failed(e, ex);
            }
         }
      }

      if (!this.switcher && now - this.snapAt > SNAPS) {
         this.snaps.clear();
         this.snapHash.clear();
      }

      if (unseen || this.open == null && this.closing == null && now - this.snapAt > UNUSED) {
         this.appLayer = null;
         this.appLayerEntry = null;
      }
   }

   /** Any thread: a friend's picture is on the screen now. */
   public boolean showsFriend() {
      return this.callScreen.showsFriend();
   }

   /** Pictures that come by a clock of their own are on the screen: it looks for them more often. */
   public boolean moving() {
      AppEntry o = this.open;
      return this.showsFriend() || o != null && o.app().moving();
   }

   public synchronized int stateHash() {
      this.takeMotion();
      long now = System.nanoTime();
      int h = (this.open == null ? 0 : stateOf(this.open) + this.open.hashCode()) + this.fonts.revision() * 8191 + (Ui.wantsDark() ? 77 : 0) + (Device.get().quiet() ? 13 : 0);
      h = 31 * h + (this.welcomes() ? this.welcome.hash() : 0);
      h = 31 * h + this.control.hash();
      h = 31 * h + (this.asleep ? 7 : 0) + (this.dark > 0.0F && this.dark < 1.0F ? (int)(now / 4_000_000L) : 0);
      h = 31 * h + AppIcons.made() + Emoji.made() * 127;
      h = 31 * h + this.callScreen.stateHash() + dev.ossphone.comms.Comms.get().revision();
      h = 31 * h + Math.round(this.barOffset) + (this.landscapeActive() ? 101 : 0);
      boolean animating = this.animating() || this.menu != null && this.menu.moving() || this.undoText != null && now - this.undoAt < 250_000_000L;
      h = 31 * h + (this.menu == null ? 0 : System.identityHashCode(this.menu)) + (this.undoShows() ? (int)(this.undoAt >> 20) : 0) + (this.asking() ? this.ask.stateHash() : 0);
      h = 31 * h + (this.locked ? 7 : 0) + Math.round(this.lockDrag) * 3 + (this.torch ? 11 : 0);
      if (this.banner != null && this.quick.still()) {
         h = 31 * h + this.quick.stateHash();
         if (animating) {
            h = 31 * h + (int)(now / 8_000_000L);
         }
      } else if (animating || this.banner != null || !this.notes.isEmpty()) {
         h = 31 * h + (int)(now / 8_000_000L);
      }

      if (this.open == null) {
         h = 31 * h + this.grid.hash() + (this.grid.moving() ? (int)(now / 8_000_000L) : 0) + (this.grid.writing() ? (int)(System.currentTimeMillis() / 530L) : 0) + Long.hashCode(this.home.key) + Long.hashCode(this.lock.key) * 7;
      }

      if (this.locked) {
         h = 31 * h + this.lockGrid.hash() + (this.lockGrid.moving() ? (int)(now / 8_000_000L) : 0) + (this.lockGrid.writing() ? (int)(System.currentTimeMillis() / 530L) : 0) + Long.hashCode(this.lock.key) * 7;
      }

      // The clock in the status bar.
      return 31 * h + (int)(System.currentTimeMillis() / 1000L);
   }

   static float ease(float t) {
      return 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
   }

   /** One app on the home screen. */
   public static final class AppEntry {
      public final String id;
      private final String name;
      private final java.util.function.Supplier<PhoneApp> maker;
      private PhoneApp app;
      final boolean optional;
      float lastX = -1000.0F;
      float lastY = -1000.0F;
      /** When it was last open, or 0 if it has nothing to give back. */
      long usedAt;
      /** It failed: until then it is left alone in the background. */
      long restsUntil = Long.MIN_VALUE;
      boolean broke;
      int drawn;

      AppEntry(String id, String name, java.util.function.Supplier<PhoneApp> maker, boolean optional) {
         this.id = id;
         this.name = name;
         this.maker = maker;
         this.app = maker.get();
         this.optional = optional;
      }

      public String name() {
         return this.name;
      }

      PhoneApp app() {
         return this.app;
      }

      /** As if the phone had just been switched on. */
      private void anew() {
         this.app = this.maker.get();
         this.usedAt = 0L;
         this.restsUntil = Long.MIN_VALUE;
         this.broke = false;
         this.drawn = 0;
      }
   }

   /**
    * UI fonts: Segoe UI (close to phone system fonts) when present, else the default sans. Text that may hold
    * Thai uses {@link #thai}/{@link #thaiBold}: Java's logical font, which falls back to a Thai font.
    */
   public static final class Fonts {
      private final String family;
      private final String thaiFamily;
      private final java.util.Map<String, Font> cache = new java.util.concurrent.ConcurrentHashMap<>();
      /** Always the system's letters, whatever is chosen. */
      private final Fonts system;

      Fonts() {
         this(new Fonts(null));
      }

      private Fonts(Fonts system) {
         this.system = system;
         String found = "SansSerif";

         try {
            for (String name : java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames(Locale.ENGLISH)) {
               if (name.equals("Segoe UI")) {
                  found = "Segoe UI";
                  break;
               }
            }
         } catch (RuntimeException | LinkageError var6) {
         }

         this.family = found;
         // A font that really has Thai letters (Java's logical fonts may not on every PC).
         String thai = "SansSerif";

         for (String name : new String[]{"Noto Sans Thai", "Leelawadee UI", "Tahoma"}) {
            try {
               if (new Font(name, Font.PLAIN, 12).canDisplayUpTo("\u0e2a\u0e27\u0e31\u0e2a\u0e14\u0e35") == -1) {
                  thai = name;
                  break;
               }
            } catch (RuntimeException | LinkageError var8) {
            }
         }

         this.thaiFamily = thai;
      }

      private Font get(String name, int style, float size) {
         String key = name + style + "/" + size;
         Font f = this.cache.get(key);
         if (f == null) {
            f = new Font(name, style, 12).deriveFont(size);
            this.cache.put(key, f);
         }

         return f;
      }

      public Fonts system() {
         return this.system == null ? this : this.system;
      }

      /** Changes when the letters do. */
      public int revision() {
         // The language too: whatever keeps a finished picture of some text asks here.
         return PixelFont.revision() * 31 + Lang.changes();
      }

      /** Minecraft's letters if they are chosen and ready, or else null. */
      private Font pixels(boolean bold, float size) {
         return this.system != null && PixelFont.chosen() ? this.sample(bold, size) : null;
      }

      /** Minecraft's letters, chosen or not; null while they are not ready. */
      public Font sample(boolean bold, float size) {
         Font[] faces = PixelFont.faces();
         return faces == null ? null : this.cache.computeIfAbsent((bold ? "pixels bold/" : "pixels/") + size, k -> faces[bold ? 1 : 0].deriveFont(PixelFont.size(size)));
      }

      private boolean segoe() {
         return this.family.equals("Segoe UI");
      }

      public Font regular(float size) {
         Font f = this.pixels(false, size);
         return f != null ? f : this.get(this.family, Font.PLAIN, size);
      }

      public Font light(float size) {
         return this.segoe() && this.pixels(false, size) == null ? this.get("Segoe UI Light", Font.PLAIN, size) : this.regular(size);
      }

      public Font semibold(float size) {
         Font f = this.pixels(size >= 24.0F, size);
         return f != null ? f : (this.segoe() ? this.get("Segoe UI Semibold", Font.PLAIN, size) : this.bold(size));
      }

      public Font bold(float size) {
         Font f = this.pixels(true, size);
         return f != null ? f : this.get(this.family, Font.BOLD, size);
      }

      public Font thai(float size) {
         Font f = this.pixels(false, size);
         return f != null ? f : this.get(this.thaiFamily, Font.PLAIN, size);
      }

      public Font thaiBold(float size) {
         Font f = this.pixels(true, size);
         return f != null ? f : this.get(this.thaiFamily, Font.BOLD, size);
      }
   }

   /** Helper for apps: a path for a chevron "<". */
   public static Path2D chevron(float x, float y, float size) {
      Path2D.Float p = new Path2D.Float();
      p.moveTo(x + size * 0.5F, y - size * 0.5F);
      p.lineTo(x, y);
      p.lineTo(x + size * 0.5F, y + size * 0.5F);
      return p;
   }
}
