package dev.ossphone.ui;

import dev.ossphone.draw.Pen;
import dev.ossphone.mc.Mc;
import dev.ossphone.os.Keys;

import dev.ossphone.OssPhone;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.render.FullView;
import dev.ossphone.render.PhoneRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.joml.Vector2f;

/**
 * Open while the player uses the phone: shows the mouse, sends clicks, drags, the wheel and typing to the
 * phone, and leaves the game visible behind it (no blur, no pause). The keys that move the player still do (see
 * {@link Walking}), and dragging beside the phone turns the view, so that one can walk while using it.
 */
public final class PhoneUiScreen extends dev.ossphone.mc.PhoneScreenBase {
   /** Taken from the game: SDL (26.3) numbers left/right 1 and 3, GLFW (26.2, 1.21.11) 0 and 1. */
   private static final int LEFT_BUTTON = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;
   private static final int RIGHT_BUTTON = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT;
   private static final int WHEEL_BUTTON = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_MIDDLE;
   private boolean pressed;
   /** Holding the left button on the camera's picture turns the view instead of tapping; the cursor hides. */
   private static boolean looking;
   private static boolean gaming;
   private double lookFromX;
   private double lookFromY;
   private final Walking walking = walking();
   /** Keys that a game on the phone has now, and what they are for it. */
   private final java.util.Map<com.mojang.blaze3d.platform.InputConstants.Key, Integer> playing = new java.util.HashMap<>();

   private static Walking walking() {
      net.minecraft.client.Options o = Minecraft.getInstance().options;
      return new Walking(o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift, o.keySprint);
   }

   public PhoneUiScreen() {
      super(Component.translatable("ossphone.screen"));
   }

   @Override
   protected void init() {
      super.init();
      // 26.x only sends typed characters while text input is on (Notes, Calculator, App Store search).
      Mc.startTextInput(this);
   }

   /** The phone has the mouse right now (its screen is open). */
   public static boolean isOpen() {
      return Mc.screen() instanceof PhoneUiScreen;
   }

   /** The mouse is held and has no pointer: it turns the view, or plays a game on the phone (see MouseHandlerMixin). */
   public static boolean holdsMouse() {
      return looking || gaming;
   }

   /** How far the held mouse moved. */
   public static void moved(double dx, double dy) {
      if (looking) {
         dev.ossphone.os.Device.get().look(dx, dy);
      } else {
         os().moved((float)dx, (float)dy);
      }
   }

   /** Takes the mouse for a game on the phone that is played with it, and gives it back. */
   private void game(boolean on) {
      if (on == gaming || looking) {
         return;
      }

      Minecraft mc = Minecraft.getInstance();
      gaming = on;
      if (on) {
         if (this.pressed) {
            this.pressed = false;
            post(os -> os.release(-1000.0F, -1000.0F));
         }

         this.lookFromX = Mc.mouseX();
         this.lookFromY = Mc.mouseY();
         Mc.grabMouse(mc.getWindow(), this.lookFromX, this.lookFromY);
      } else {
         Mc.releaseMouse(mc.getWindow(), this.lookFromX, this.lookFromY);
      }
   }

   private void startLooking() {
      Minecraft mc = Minecraft.getInstance();
      looking = true;
      this.lookFromX = Mc.mouseX();
      this.lookFromY = Mc.mouseY();
      // Hide the cursor and keep it where it is (relative motion, like playing).
      Mc.grabMouse(mc.getWindow(), this.lookFromX, this.lookFromY);
   }

   private void stopLooking() {
      if (looking) {
         looking = false;
         Mc.releaseMouse(Minecraft.getInstance().getWindow(), this.lookFromX, this.lookFromY);
      }
   }

   @Override
   public void removed() {
      this.stopLooking();
      this.game(false);
      if (this.pressed) {
         // Closed in the middle of a drag: let go where it is.
         this.pressed = false;
         post(os -> os.release(-1000.0F, -1000.0F));
      }

      Pen.stop();
      PhoneRenderer.steadyMouse(false);
      post(PhoneOS::leave);
      PhoneRenderer.setMouse(-1000.0F, -1000.0F);
      this.playing.values().forEach(code -> post(os -> os.held(code, false)));
      this.playing.clear();
      this.walking.stop();
      Mc.stopTextInput(this);
      super.removed();
   }

   private static PhoneOS os() {
      return PhoneRenderer.os();
   }

   /** Everything the player does goes this way, so that the game never waits for the phone (see {@link PhoneOS#post}). */
   private static void post(java.util.function.Consumer<PhoneOS> input) {
      PhoneOS os = os();
      os.post(() -> input.accept(os));
   }

   /** The finger that is down; {@code look}: it turned out to turn the view. */
   private static final class Touch {
      private volatile boolean look;
   }

   private Touch touch = new Touch();
   /** Escape was pressed and the phone has not said yet whether it had a use for it. */
   private long askedBack;

   private Vector2f canvas(double x, double y) {
      return PhoneRenderer.toCanvas(x, y, this.width, this.height);
   }

   /** The same for an app that fills the window. */
   private Vector2f window(double x, double y) {
      com.mojang.blaze3d.platform.Window w = Minecraft.getInstance().getWindow();
      return new Vector2f(FullView.get().measure(x / Math.max(1, this.width) * w.getWidth()), FullView.get().measure(y / Math.max(1, this.height) * w.getHeight()));
   }

   @Override
   protected void over(dev.ossphone.render.CaseRender.Blitter to) {
      com.mojang.blaze3d.platform.Window w = Minecraft.getInstance().getWindow();
      FullView.get().frame(to, w.getWidth(), w.getHeight(), Mc.mouseX() / Math.max(1, w.getScreenWidth()) * w.getWidth(), Mc.mouseY() / Math.max(1, w.getScreenHeight()) * w.getHeight());
   }

   private boolean wasNear;
   /** The button that is down began in an app that fills the window. */
   private boolean inWindow;

   /** Each frame, from the version's screen base: where the mouse is on the phone. */
   @Override
   protected void mouseAt(int mouseX, int mouseY) {
      Pen.frame();
      this.game(os().locksMouse());
      boolean near = PhoneRenderer.state().zoomed();
      if (near || this.wasNear) {
         this.wasNear = near;
         post(os -> os.near(near));
      }

      if (gaming) {
         PhoneRenderer.setMouse(PhoneOS.W * 0.5F, PhoneOS.H * 0.5F);
      } else {
         Vector2f p = this.canvas(mouseX, mouseY);
         PhoneRenderer.setMouse(p.x, p.y);
      }

      if (os().typing()) {
         this.walking.stop();
      }
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }

   @Override
   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      if (gaming) {
         if (event.button() == LEFT_BUTTON) {
            post(os -> {
               os.press(PhoneOS.W * 0.5F, PhoneOS.H * 0.5F);
               os.release(PhoneOS.W * 0.5F, PhoneOS.H * 0.5F);
            });
         } else if (event.button() == RIGHT_BUTTON) {
            post(PhoneOS::secondaryClick);
         }
      } else if (event.button() == WHEEL_BUTTON) {
         this.inWindow = FullView.get().takes();
         this.wheel(event, 0);
      } else if (FullView.get().takes() && event.button() == LEFT_BUTTON) {
         this.pressed = true;
         this.inWindow = true;
         this.touch = new Touch();
         Vector2f p = this.window(event.x(), event.y());
         float force = Pen.force();
         boolean rubs = Pen.rubs();
         post(os -> {
            os.pen(force, rubs);
            os.pressFull(p.x, p.y);
         });
      } else if (event.button() == LEFT_BUTTON) {
         this.inWindow = false;
         Vector2f p = this.canvas(event.x(), event.y());
         if (p.x >= 0.0F && p.x <= PhoneOS.W && p.y >= 0.0F && p.y <= PhoneOS.H) {
            this.pressed = true;
            Touch t = this.touch = new Touch();
            float force = Pen.force();
            boolean rubs = Pen.rubs();
            post(os -> {
               os.pen(force, rubs);
               t.look = os.grabsLook(p.x, p.y);
               if (t.look) {
                  Minecraft.getInstance().execute(() -> {
                     if (this.pressed && this.touch == t && Mc.screen() == this) {
                        this.pressed = false;
                        this.startLooking();
                     }
                  });
               } else {
                  os.press(p.x, p.y);
               }
            });
         } else if (PhoneRenderer.sideButton(p.x, p.y)) {
            post(PhoneOS::sideButton);
         } else {
            this.startLooking();
         }
      } else if (event.button() == RIGHT_BUTTON) {
         post(PhoneOS::secondaryClick);
      }

      return true;
   }

   private void wheel(MouseButtonEvent event, int step) {
      Vector2f p = this.inWindow ? this.window(event.x(), event.y()) : this.canvas(event.x(), event.y());
      post(os -> os.wheel(p.x, p.y, step));
   }

   @Override
   public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
      if (event.button() == WHEEL_BUTTON) {
         this.wheel(event, 1);
         return true;
      }

      if (looking && event.button() == LEFT_BUTTON) {
         // Turning is done from the raw mouse motion while looking (MouseHandlerMixin).
      } else if (this.pressed && event.button() == LEFT_BUTTON) {
         boolean full = this.inWindow;
         Vector2f p = full ? this.window(event.x(), event.y()) : this.canvas(event.x(), event.y());
         Touch t = this.touch;
         float force = Pen.force();
         boolean rubs = Pen.rubs();
         post(os -> {
            if (!t.look) {
               os.pen(force, rubs);
               if (full) {
                  os.dragFull(p.x, p.y);
               } else {
                  os.drag(p.x, p.y);
               }
            }
         });
      }

      return true;
   }

   @Override
   public boolean mouseReleased(MouseButtonEvent event) {
      if (event.button() == WHEEL_BUTTON) {
         this.wheel(event, 2);
         return true;
      }

      if (looking && event.button() == LEFT_BUTTON) {
         this.stopLooking();
      } else if (this.pressed && event.button() == LEFT_BUTTON) {
         this.pressed = false;
         boolean full = this.inWindow;
         Vector2f p = full ? this.window(event.x(), event.y()) : this.canvas(event.x(), event.y());
         Touch t = this.touch;
         post(os -> {
            if (full) {
               os.releaseFull(p.x, p.y);
            } else if (!t.look) {
               os.release(p.x, p.y);
            }

            os.pen(Pen.NONE, false);
         });
      }

      return true;
   }

   @Override
   public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
      if (FullView.get().takes()) {
         Vector2f p = this.window(x, y);
         post(os -> os.scrollFull(p.x, p.y, vertical));
         return true;
      }

      Vector2f p = this.canvas(x, y);
      post(os -> os.scroll(p.x, p.y, vertical));
      return true;
   }

   /** The key that is being handled goes on to the game, as if no screen were open (see KeyboardHandlerMixin). */
   private static boolean passes;
   /** The game has something to do for a key it got. */
   private boolean passed;
   private final java.util.Set<com.mojang.blaze3d.platform.InputConstants.Key> given = new java.util.HashSet<>();

   public static void nextKey() {
      passes = false;
   }

   public static boolean passesKey() {
      return passes;
   }

   /** The keys F1 to F24, and any key together with F3. Those chosen for the phone itself stay with it. */
   private static boolean forGame(KeyEvent event) {
      net.minecraft.client.Options o = Minecraft.getInstance().options;
      if (event.key() == Keys.ESCAPE || !Keys.function(event.key()) && !Mc.debugKeyDown()) {
         return false;
      }

      return java.util.stream.Stream.of(OssPhone.replyKey, OssPhone.answerKey, OssPhone.hangUpKey, OssPhone.openKey, OssPhone.holdKey, OssPhone.rotateKey, OssPhone.zoomKey, OssPhone.showKey, OssPhone.lockKey, OssPhone.fullKey).noneMatch(k -> k.matches(event));
   }

   @Override
   public void tick() {
      super.tick();
      if (!this.passed) {
         return;
      }

      this.passed = false;
      ((dev.ossphone.mixin.MinecraftInvoker)Minecraft.getInstance()).ossphone$handleKeybinds();
      if (Mc.screen() == this && !PhoneRenderer.drawn()) {
         // Seen from outside, or without the hands, there is no phone to click on: it stays in the hand.
         Mc.setScreen(null);
      }
   }

   @Override
   public boolean keyPressed(KeyEvent event) {
      Minecraft mc = Minecraft.getInstance();
      if (OssPhone.device().takeKey(event)) {
         return true;
      } else if (os().plays(event.key())) {
         // Before the phone's own keys: a lane may well be on one of them.
         this.down(event, event.key());
         return true;
      } else if (forGame(event)) {
         if (PhoneRenderer.selfieView() && mc.options.keyTogglePerspective.matches(event)) {
            // The Camera app has turned the view round and turns it back itself.
            return true;
         }

         this.given.add(com.mojang.blaze3d.platform.InputConstants.getKey(event));
         this.passed = true;
         passes = true;
         return false;
      } else if (event.key() == Keys.ESCAPE) {
         long now = System.nanoTime();
         if (this.askedBack != 0L && now - this.askedBack > 700_000_000L) {
            // The phone does not answer: away with it.
            this.askedBack = 0L;
            this.putAway(mc);
            return true;
         }

         this.askedBack = this.askedBack == 0L ? now : this.askedBack;
         post(os -> {
            boolean used = os.back();
            mc.execute(() -> {
               this.askedBack = 0L;
               if (!used && Mc.screen() == this) {
                  this.putAway(mc);
               }
            });
         });

         return true;
      } else if (os().typing()) {
         if (event.isPaste()) {
            String text = mc.keyboardHandler.getClipboard();
            post(os -> os.pasted(text));
            return true;
         }

         int raw = event.key();
         boolean moves = raw == Keys.LEFT || raw == Keys.RIGHT || raw == Keys.UP || raw == Keys.DOWN || raw == Keys.HOME || raw == Keys.END;
         int ctrl = !event.hasControlDown() || event.hasAltDown() ? 0 : raw == Keys.of('Z') ? event.hasShiftDown() ? Keys.REDO : Keys.UNDO : raw == Keys.of('Y') ? Keys.REDO
            : raw == Keys.of('B') ? Keys.BOLD : raw == Keys.of('I') ? Keys.ITALIC : raw == Keys.of('U') ? Keys.UNDERLINE : 0;
         int key = ctrl != 0 ? ctrl : event.isCopy() ? Keys.COPY : event.isCut() ? Keys.CUT : event.isSelectAll() ? Keys.ALL : moves && event.hasShiftDown() ? raw | Keys.SHIFTED : raw;
         post(os -> os.key(key));
         return true;
      } else if (OssPhone.replyKey.matches(event) && os().canReply()) {
         post(PhoneOS::reply);
         return true;
      } else if (OssPhone.answerKey.matches(event) && dev.ossphone.comms.Comms.get().callState() == dev.ossphone.comms.Comms.CallState.RINGING) {
         dev.ossphone.comms.Comms.get().answer();
         return true;
      } else if (OssPhone.hangUpKey.matches(event) && dev.ossphone.comms.Comms.get().callState() != dev.ossphone.comms.Comms.CallState.IDLE) {
         dev.ossphone.comms.Comms.get().hangUp();
         return true;
      } else if (OssPhone.openKey.matches(event)) {
         this.putAway(mc);
         return true;
      } else if (OssPhone.holdKey.matches(event)) {
         // Keep the phone up and go back to playing; press the key again to use the phone.
         Mc.setScreen(null);
         return true;
      } else if (OssPhone.showKey.matches(event)) {
         dev.ossphone.render.Showing.toggle(mc);
         return true;
      } else if (OssPhone.lockKey.matches(event)) {
         post(PhoneOS::sideButton);
         return true;
      } else if (OssPhone.rotateKey.matches(event)) {
         post(PhoneOS::toggleLandscape);
         return true;
      } else if (OssPhone.fullKey.matches(event)) {
         post(PhoneOS::toggleBig);
         return true;
      } else if (OssPhone.zoomKey.matches(event)) {
         PhoneRenderer.state().toggleZoom();
         return true;
      } else {
         if (this.play(event) || this.walking.press(event)) {
            return true;
         }

         int key = event.key();
         post(os -> os.key(key));
         return super.keyPressed(event);
      }
   }

   @Override
   public boolean keyReleased(KeyEvent event) {
      if (this.given.remove(com.mojang.blaze3d.platform.InputConstants.getKey(event))) {
         passes = true;
         return false;
      }

      Integer code = this.playing.remove(com.mojang.blaze3d.platform.InputConstants.getKey(event));
      if (code != null) {
         post(os -> os.held(code, false));
         return true;
      }

      return this.walking.release(event) || super.keyReleased(event);
   }

   /** A game on the phone that is walked about in gets the keys that move the player, and the arrows. */
   private boolean play(KeyEvent event) {
      if (!os().walked()) {
         return false;
      }

      net.minecraft.client.Options o = Minecraft.getInstance().options;
      int k = event.key();
      Integer code = o.keyUp.matches(event) || k == Keys.UP ? Integer.valueOf(Keys.UP) : o.keyDown.matches(event) || k == Keys.DOWN ? Integer.valueOf(Keys.DOWN) : o.keyLeft.matches(event) || k == Keys.LEFT ? Integer.valueOf(Keys.LEFT)
         : o.keyRight.matches(event) || k == Keys.RIGHT ? Integer.valueOf(Keys.RIGHT) : o.keyJump.matches(event) || k == Keys.SPACE ? Integer.valueOf(Keys.SPACE) : o.keySprint.matches(event) || o.keyShift.matches(event) ? Integer.valueOf(Keys.DASH) : null;
      if (code == null) {
         return false;
      }

      this.down(event, code);
      return true;
   }

   private void down(KeyEvent event, int code) {
      // Held keys repeat.
      if (this.playing.put(com.mojang.blaze3d.platform.InputConstants.getKey(event), code) == null) {
         post(os -> os.held(code, true));
      }
   }

   @Override
   public boolean charTyped(CharacterEvent event) {
      if (Mc.debugKeyDown()) {
         // F3 and a letter is for the game.
         return true;
      }

      String text = event.codepointAsString();
      post(os -> os.typed(text));
      return true;
   }

   @Override
   public boolean shouldCloseOnEsc() {
      return false;
   }

   private void putAway(Minecraft mc) {
      PhoneRenderer.state().putAway();
      Mc.setScreen(null);
   }
}
