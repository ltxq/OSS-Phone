package dev.ossphone.render;

import dev.ossphone.mc.Mc;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ossphone.OssConfig;
import dev.ossphone.headphones.Headphones;
import dev.ossphone.os.PhoneOS;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector4f;

/** Draws the phone in the player's hand (first person) and maps the mouse onto its screen. */
public final class PhoneRenderer {
   private static final PhoneModel MODEL = new PhoneModel();
   private static final PhoneMesh MESH = new PhoneMesh();
   private static final PhoneOS OS = new PhoneOS();
   private static final ScreenCanvas CANVAS = new ScreenCanvas();
   private static final State STATE = new State();

   static {
      CANVAS.glimpse(Showing::glimpse);
   }

   /** Blocks per millimetre of the model: the phone is about 0.62 blocks tall in view. */
   private static final int FULL_BRIGHT = 15728880;
   private static final Matrix4f INVERSE_MVP = new Matrix4f();
   private static boolean mvpValid;
   private static float mouseX = -1000.0F;
   private static float mouseY = -1000.0F;
   private static int lastLight = FULL_BRIGHT;
   private static volatile boolean photoMode;
   /** Runs just before the phone is drawn: the world is in the frame, the phone and HUD are not yet. */
   private static Runnable beforePhone;

   private PhoneRenderer() {
   }

   public static State state() {
      return STATE;
   }

   public static PhoneOS os() {
      return OS;
   }

   /** True while the phone should replace the item in the given arm, or both arms are out of the way to decorate it. */
   public static boolean coversArm(boolean rightArm) {
      return STATE.visible() && (rightArm != OssConfig.get().leftHand() || CaseRender.decorating() || Headphones.worn() && Headphones.aside() >= 1.0F);
   }

   /** While a photo is taken the phone and both hands are hidden. */
   public static void setPhotoMode(boolean on) {
      photoMode = on;
   }

   private static volatile boolean selfie;

   public static void setSelfie(boolean on) {
      selfie = on;
   }

   /** True while the game shows the front view for the selfie camera (the phone is still drawn). */
   public static boolean selfieView() {
      return selfie && STATE.held;
   }

   /** The game draws the hand with the phone: not in the views from outside, nor without the HUD. */
   public static boolean drawn() {
      return (selfieView() || Minecraft.getInstance().options.getCameraType().isFirstPerson()) && !Mc.hudHidden();
   }

   /** Render thread, the world is drawn: what is done before the phone is drawn, if the game leaves the phone out. */
   public static void worldDrawn() {
      Runnable hook = beforePhone;
      if (hook != null && STATE.held() && !photoMode && !drawn()) {
         hook.run();
      }

      if (Showing.on() && !drawn()) {
         // The others still look at it.
         CANVAS.update(OS, -1000.0F, -1000.0F, 600.0F);
      }
   }

   /** The crosshair is hidden while the phone screen is in use (mouse on the phone), zoomed, or in the selfie view. */
   public static boolean hideCrosshair() {
      return STATE.held && (STATE.zoomed || STATE.zoom > 0.3F || selfie || CaseRender.decorating() || Mc.screen() instanceof dev.ossphone.ui.PhoneUiScreen);
   }

   /** The hotbar, hearts and food are hidden while the phone is zoomed: they would cover its bottom end. */
   public static boolean hideHotbar() {
      return STATE.held && (STATE.zoomed || STATE.zoom > 0.3F || CaseRender.decorating() || FitCam.on());
   }

   /** The player model should hold the phone up (third person views). In a selfie the arm belongs in the photo too. */
   public static boolean holdingPose() {
      return STATE.held && (!photoMode || selfie);
   }

   /** The phone in this player's hand as other players see it. */
   public static dev.ossphone.air.Air.Held inHand() {
      OssConfig cfg = OssConfig.get();
      return new dev.ossphone.air.Air.Held(cfg.leftHand(), OS.rotation() > 0.5F, 0xFF000000 | cfg.frameColor(), 0xFF000000 | cfg.backColor(), dev.ossphone.cases.Cases.get().told(), dev.ossphone.headphones.Headphones.place(), Showing.on());
   }

   public static void setBeforePhone(Runnable hook) {
      beforePhone = hook;
   }

   public static boolean photoMode() {
      return photoMode;
   }

   public static void rememberLight(int light) {
      lastLight = light;
   }

   /** Mouse position on the phone screen (canvas pixels), set by the phone UI screen. */
   public static void setMouse(float x, float y) {
      mouseX = x;
      mouseY = y;
   }

   /** Draws the player's bare hand for an arm with the current pose (set by the hands renderer mixin). */
   public interface HandPainter {
      void paint(PoseStack pose, boolean rightArm);
   }

   /** The first-person hand view before bobbing, view sway and hurt shake (render thread). */
   public static final org.joml.Matrix4f STEADY = new org.joml.Matrix4f();

   public static PoseStack steadyPose() {
      PoseStack pose = new PoseStack();
      pose.mulPose(STEADY);
      return pose;
   }

   private static boolean handStep;
   private static boolean sent;

   /** The game begins (or ends) its own step of drawing the hands. */
   public static void handStep(boolean on) {
      handStep = on;
      sent = false;
   }

   /** In that step, and the phone was not sent yet: a shader mod left out the game's hands. */
   public static boolean leftOut() {
      return handStep && !sent;
   }

   /**
    * True once in the game's own step. A shader mod (Iris) draws the hands earlier and by itself, twice a frame and
    * through a view of its own: the phone is not for then, it goes over the finished picture and keeps its colors.
    */
   public static boolean takeTurn() {
      boolean now = leftOut();
      sent |= now;
      return now;
   }

   private static final Hold HOLD = new Hold();
   /** How it is held right now: glides to what the settings say, so a preset does not make the phone jump. */
   private static Hold.Way upright;
   private static Hold.Way sideways;
   private static long followedAt;

   private static void followWay(OssConfig cfg) {
      long now = Moves.now();
      float dt = (now - followedAt) / 1.0E9F;
      followedAt = now;
      float step = upright == null || dt > 0.5F ? 1.0F : 1.0F - (float)Math.exp(-dt * 18.0F);
      upright = step >= 1.0F ? cfg.way(false) : Hold.Way.between(upright, cfg.way(false), step);
      sideways = step >= 1.0F ? cfg.way(true) : Hold.Way.between(sideways, cfg.way(true), step);
   }

   private static float flatAt;
   private static long flatWhen;
   private static Hold.Spot spotUpright = Hold.Spot.usual(false);
   private static Hold.Spot spotSideways = Hold.Spot.usual(true);

   /** 0 in the hand, 1 flat on the screen. It goes back into the hand for what only a hand can do. */
   private static float flat(OssConfig cfg, float zoom) {
      long now = Moves.now();
      float dt = (now - flatWhen) / 1.0E9F;
      flatWhen = now;
      boolean fresh = dt > 0.5F || STATE.low();
      float step = fresh ? 1.0F : 1.0F - (float)Math.exp(-dt * 18.0F);
      spotUpright = step >= 1.0F ? cfg.spot(false) : Hold.Spot.between(spotUpright, cfg.spot(false), step);
      spotSideways = step >= 1.0F ? cfg.spot(true) : Hold.Spot.between(spotSideways, cfg.spot(true), step);
      boolean on = cfg.stuck() && !selfieView() && Showing.rests() && !(Headphones.worn() && Headphones.look().wired() && Headphones.moving());
      float to = on ? 1.0F : 0.0F;
      flatAt = fresh ? to : flatAt < to ? Math.min(to, flatAt + dt / 0.24F) : Math.max(to, flatAt - dt / 0.24F);
      return flatAt * flatAt * (3.0F - 2.0F * flatAt);
   }

   private static final HeldItem HELD = new HeldItem();
   private static final CaseRender CASE = new CaseRender();
   private static boolean flipped;
   private static long flippedAt;

   /** Turns the phone round in the hand to look at its back, and back again. */
   public static void turnOver() {
      flipped = !flipped;
   }

   /** Not while its screen is in use, of course. */
   private static boolean showsBack() {
      if (!STATE.held || Showing.on() || Mc.screen() instanceof dev.ossphone.ui.PhoneUiScreen) {
         flipped = false;
      }

      return flipped;
   }

   private static void decorated(SubmitNodeCollector queue, Matrix4f projection) {
      PoseStack pose = CASE.decorated(queue, projection);
      CANVAS.update(OS, -1000.0F, -1000.0F, 700.0F);
      submitScreen(pose, queue.order(1));
   }

   private static Hold.Way shaken(Hold.Way way, float by) {
      return by == 0.0F ? way : new Hold.Way(way.x(), way.y(), way.tilt() + by, way.turn(), way.lean(), way.size());
   }

   private static volatile boolean steadyMouse;

   /** While on, the mouse is read as if the phone stood where it was when this began (its place is being changed). */
   public static void steadyMouse(boolean on) {
      steadyMouse = on;
   }

   /** Render thread, after the hands were submitted. */
   public static void submit(PoseStack pose, SubmitNodeCollector queue, HandPainter hand) {
      if (STATE.visible() && !photoMode) {
         Runnable hook = beforePhone;
         if (hook != null) {
            hook.run();
         }

         Minecraft mc = Minecraft.getInstance();
         OssConfig cfg = OssConfig.get();
         float zoom = STATE.zoom();
         boolean left = cfg.leftHand();
         Matrix4f projection = Mc.handProjection(mc);
         followWay(cfg);
         if (CaseRender.decorating()) {
            decorated(queue, projection);
            return;
         }

         beforeOver();
         // A shake is a very small tilt to and fro, so the hand shakes along with the phone.
         float shake = dev.ossphone.OssPhone.device().shaking() * (float)Math.sin(System.nanoTime() / 1.0E9 * 75.0) * 0.7F;
         HOLD.cover(cfg.cover(false), cfg.cover(true));
         HOLD.solve(shaken(upright, shake), shaken(sideways, shake), OS.rotation(), zoom, left ? -1 : 1, 1.0F / Math.abs(projection.m00()), 1.0F / Math.abs(projection.m11()));
         HeadRender.over(HOLD, left, zoom);
         Showing.step();
         Showing.over(HOLD, left);
         float flat = flat(cfg, zoom);
         HOLD.flat(flat, spotUpright, spotSideways, OS.rotation(), zoom, left ? -1 : 1, 1.0F / Math.abs(projection.m00()), 1.0F / Math.abs(projection.m11()));
         Matrix4f way = flat >= 1.0F ? STATE.up() : STATE.way(HOLD.phone.transformPosition(new org.joml.Vector3f(0.0F, -0.25F * PhoneModel.HEIGHT, 0.0F)), left ? -1.0F : 1.0F);
         pose.pushPose();
         pose.mulPose(way);
         if (hand != null && !selfieView() && flat < 1.0F && Tune.get("hand", 1.0F) > 0.5F) {
            // The hand grips the phone from below and behind, like holding a real phone.
            pose.pushPose();
            pose.mulPose(HOLD.hand);
            hand.paint(pose, !left);
            pose.popPose();
            HELD.submit(pose, queue, lastLight, HOLD, left);
         }

         long now = Moves.now();
         float flip = CASE.flip(showsBack(), Math.min(0.1F, (now - flippedAt) / 1.0E9F));
         flippedAt = now;
         Matrix4f base = new Matrix4f(pose.last().pose());
         Matrix4f phone = new Matrix4f(HOLD.phone);
         if (flip > 0.0F) {
            phone.rotateY((float)Math.PI * flip * (left ? 1.0F : -1.0F));
         }

         if (!selfieView()) {
            // The other hand and the cord do not swing along with the phone.
            pose.popPose();
            HeadRender.own(pose, queue, hand, new Matrix4f(way).mul(phone), left, lastLight);
            pose.pushPose();
            pose.mulPose(way);
         }

         pose.mulPose(phone);
         float screenPixels = rememberProjection(mc, pose);
         CANVAS.update(OS, mouseX, mouseY, screenPixels);
         int light = lastLight;
         int frame = 0xFF000000 | cfg.frameColor();
         int back = 0xFF000000 | cfg.backColor();
         // In first person only the front and sides can be seen: the back and the camera (most of the
         // triangles) are skipped. The selfie view looks at the back, so it draws everything.
         boolean frontOnly = !selfieView() && flip == 0.0F && !Showing.turned() && !leans(new Matrix4f(way).mul(phone));
         if (MESH.usable()) {
            // The body lives on the GPU: only its transform is sent, and it is drawn in the hand pass.
            MESH.request(Mc.modelView().mul(pose.last().pose()), !frontOnly, MODEL, frame, back, light);
         } else queue.submitCustomGeometry(pose, RenderTypes.entityCutout(ScreenCanvas.WHITE), (entry, vc) -> {
            for (PhoneModel.Part part : PhoneModel.Part.values()) {
               float[] m = frontOnly && backSide(part) ? null : MODEL.mesh(part);
               if (m != null) {
                  int color = colorOf(part, frame, back);
                  int l = part == PhoneModel.Part.FLASH ? FULL_BRIGHT : light;

                  for (int t = 0; t < m.length; t += 18) {
                     for (int k = 0; k < 4; k++) {
                        int o = t + Math.min(k, 2) * 6;
                        vc.addVertex(entry, m[o], m[o + 1], m[o + 2])
                           .setColor(color)
                           .setUv(0.5F, 0.5F)
                           .setOverlay(OverlayTexture.NO_OVERLAY)
                           .setLight(l)
                           .setNormal(entry, m[o + 3], m[o + 4], m[o + 5]);
                     }
                  }
               }
            }

            for (PhoneModel.Face face : MODEL.faces()) {
               int color = colorOf(face.part(), frame, back);
               float[] v = face.v();

               for (int k = 0; k < 4; k++) {
                  int o = k * 6;
                  vc.addVertex(entry, v[o], v[o + 1], v[o + 2])
                     .setColor(color)
                     .setUv(0.5F, 0.5F)
                     .setOverlay(OverlayTexture.NO_OVERLAY)
                     .setLight(face.part() == PhoneModel.Part.FLASH ? FULL_BRIGHT : light)
                     .setNormal(entry, v[o + 3], v[o + 4], v[o + 5]);
               }
            }
         });
         if (CaseRender.direct) {
            screenAt = Mc.modelView().mul(pose.last().pose());
         } else {
            submitScreen(pose, queue);
         }

         CASE.hold(base, phone, HOLD, queue, flip > 0.5F != Showing.turned(), hand != null && !selfieView(), light);
         pose.popPose();
      }
   }

   /** Its back may be seen past an edge, as in no usual way of holding it. */
   private static boolean leans(Matrix4f phone) {
      org.joml.Vector3f eye = new Matrix4f(phone).invert().transformPosition(new org.joml.Vector3f());
      return eye.z < 0.0F;
   }

   private static void submitScreen(PoseStack pose, net.minecraft.client.renderer.OrderedSubmitNodeCollector queue) {
      queue.submitCustomGeometry(pose, RenderTypes.text(ScreenCanvas.TEXTURE), (entry, vc) -> {
         for (PhoneModel.ScreenVertex[] tri : MODEL.screenTriangles()) {
            for (int k = 0; k < 4; k++) {
               PhoneModel.ScreenVertex s = tri[Math.min(k, 2)];
               screenVertex(vc, entry, s);
            }
         }
      });
   }

   private static void screenVertex(VertexConsumer vc, PoseStack.Pose entry, PhoneModel.ScreenVertex s) {
      vc.addVertex(entry, s.x(), s.y(), s.z())
         .setColor(-1)
         .setUv(s.u(), s.v())
         .setOverlay(OverlayTexture.NO_OVERLAY)
         .setLight(FULL_BRIGHT)
         .setNormal(entry, 0.0F, 0.0F, 1.0F);
   }

   /** The phone body waits to be drawn from the GPU this frame. */
   public static boolean meshPending() {
      return MESH.pending();
   }

   /** The hand render pass, after the hands and the screen were drawn: draws the phone body from the GPU. */
   //? if >=1.21.5 {
   public static void drawMesh(com.mojang.renderpearl.api.commands.RenderPass pass) {
   //?} else {
   /*public static void drawMesh(Object pass) {
   *///?}
      MESH.draw(pass);
   }

   private static final Kept SCREEN = new Kept("ossphone screen");
   private static boolean screenKept;
   /** The screen waits to be drawn this frame: from its millimetres to the eye's view. */
   private static Matrix4f screenAt;
   private static int missed;

   /** Something waits to be drawn over the hands this frame. */
   public static boolean overPending() {
      return screenAt != null || CASE.asked();
   }

   /** The hand render pass, after the hands: the screen, then the case and its strap. */
   //? if >=1.21.5 {
   public static void drawOver(com.mojang.renderpearl.api.commands.RenderPass pass) {
   //?} else {
   /*public static void drawOver(Object pass) {
   *///?}
      Matrix4f at = screenAt;
      screenAt = null;
      missed = 0;
      try {
         if (at != null) {
            SCREEN.draw(pass, RenderTypes.text(ScreenCanvas.TEXTURE), ScreenCanvas.TEXTURE, at);
         }

         CASE.draw(pass);
      } catch (RuntimeException | LinkageError e) {
         CaseRender.direct = false;
         dev.ossphone.OssPhone.LOGGER.error("Phone screen draw failed; falling back to per-frame geometry", e);
      }
   }

   /** Before anything of this frame is sent. */
   private static void beforeOver() {
      if (!CaseRender.direct) {
         return;
      }

      // Another mod draws the hands in its own way, without us: back to the game's own way.
      if (overPending() && ++missed > 3) {
         CaseRender.direct = false;
         screenAt = null;
         dev.ossphone.OssPhone.LOGGER.warn("The phone's screen is not drawn from the graphics card here; sending it with the hands instead");
         return;
      }

      if (!screenKept) {
         screenKept = true;
         SCREEN.put(RenderTypes.text(ScreenCanvas.TEXTURE), null, to -> {
            for (PhoneModel.ScreenVertex[] tri : MODEL.screenTriangles()) {
               for (int k = 0; k < 4; k++) {
                  PhoneModel.ScreenVertex s = tri[Math.min(k, 2)];
                  to.addVertex(s.x(), s.y(), s.z()).setColor(-1).setUv(s.u(), s.v()).setLight(FULL_BRIGHT);
               }
            }
         });
      }
   }

   static boolean backSide(PhoneModel.Part part) {
      return switch (part) {
         case BACK, BUMP, LENS_RING, LENS, FLASH -> true;
         default -> false;
      };
   }

   static int colorOf(PhoneModel.Part part, int frame, int back) {
      return switch (part) {
         case FRAME -> frame;
         case BACK -> back;
         case GLASS -> 0xFF0C0C0E;
         case BUMP -> shade(back, 0.94F);
         case LENS_RING -> 0xFF2B2B30;
         case LENS -> 0xFF0A0C16;
         case FLASH -> 0xFFF2ECD8;
         case BUTTON -> shade(frame, 0.86F);
      };
   }

   private static int shade(int argb, float f) {
      int r = Math.min(255, Math.round((argb >> 16 & 0xFF) * f));
      int g = Math.min(255, Math.round((argb >> 8 & 0xFF) * f));
      int b = Math.min(255, Math.round((argb & 0xFF) * f));
      return 0xFF000000 | r << 16 | g << 8 | b;
   }

   /** Remembers the projection for mouse picking; returns the screen's height in window pixels. */
   private static float rememberProjection(Minecraft mc, PoseStack pose) {
      Matrix4f modelView = Mc.modelView().mul(pose.last().pose());
      Matrix4f mvp = Mc.handProjection(mc).mul(modelView);
      if (!steadyMouse && Math.abs(mvp.determinant()) > 1.0E-12F) {
         INVERSE_MVP.set(mvp).invert();
         mvpValid = true;
      }

      Vector4f top = new Vector4f(PhoneModel.SCREEN_CX, PhoneModel.SCREEN_CY + PhoneModel.SCREEN_H * 0.5F, PhoneModel.SCREEN_Z, 1.0F).mul(mvp);
      Vector4f bottom = new Vector4f(PhoneModel.SCREEN_CX, PhoneModel.SCREEN_CY - PhoneModel.SCREEN_H * 0.5F, PhoneModel.SCREEN_Z, 1.0F).mul(mvp);
      if (Math.abs(top.w) < 1.0E-9F || Math.abs(bottom.w) < 1.0E-9F) {
         return 0.0F;
      }

      float ndc = Math.abs(top.y / top.w - bottom.y / bottom.w);
      return ndc * 0.5F * mc.getWindow().getHeight();
   }

   /** Where a point of the game window (GUI coordinates) lands on the phone screen, in canvas pixels. */
   public static Vector2f toCanvas(double guiX, double guiY, int guiW, int guiH) {
      if (mvpValid && guiW > 0 && guiH > 0) {
         float nx = (float)(guiX / guiW * 2.0 - 1.0);
         float ny = (float)(1.0 - guiY / guiH * 2.0);
         Vector4f a = new Vector4f(nx, ny, -0.5F, 1.0F).mul(INVERSE_MVP);
         Vector4f b = new Vector4f(nx, ny, 0.5F, 1.0F).mul(INVERSE_MVP);
         if (Math.abs(a.w) > 1.0E-9F && Math.abs(b.w) > 1.0E-9F) {
            a.div(a.w);
            b.div(b.w);
            float dz = b.z - a.z;
            if (Math.abs(dz) > 1.0E-9F) {
               float t = (PhoneModel.SCREEN_Z - a.z) / dz;
               float x = a.x + t * (b.x - a.x);
               float y = a.y + t * (b.y - a.y);
               return new Vector2f(((x - PhoneModel.SCREEN_CX) / PhoneModel.SCREEN_W + 0.5F) * PhoneOS.W, (0.5F - (y - PhoneModel.SCREEN_CY) / PhoneModel.SCREEN_H) * PhoneOS.H);
            }
         }
      }

      return new Vector2f(-1000.0F, -1000.0F);
   }

   /** Whether the button on the right side of the phone is there, or close enough: in the screen's points, which go on beside it. */
   public static boolean sideButton(float x, float y) {
      float mm = PhoneOS.H / PhoneModel.SCREEN_H;
      float edge = PhoneOS.W * 0.5F + PhoneModel.WIDTH * 0.5F * mm;
      return x > edge - 2.5F * mm && x < edge + 6.0F * mm && Math.abs(y - PhoneOS.H * 0.5F + PhoneModel.SIDE_AT * mm) < (PhoneModel.SIDE_LONG * 0.5F + 2.5F) * mm;
   }

   private static volatile boolean watched;

   /** The app on a real phone shows the screen. */
   public static boolean watched() {
      return watched;
   }

   /** Client thread. {@code to} gets each new picture, ARGB; null: nobody watches any more. */
   public static void watch(Watching to, java.util.function.IntSupplier rate, java.util.function.Consumer<PhoneOS> before) {
      watched = to != null;
      if (to != null) {
         OS.out(true);
         CANVAS.watch(OS, new ScreenCanvas.Watcher() {
            @Override
            public boolean on() {
               return watched;
            }

            @Override
            public void before(PhoneOS os) {
               before.accept(os);
            }

            @Override
            public int rate() {
               return rate.getAsInt();
            }

            @Override
            public void picture(int[] argb, int w, int h) {
               to.picture(argb, w, h);
            }
         });
      } else if (!STATE.held()) {
         OS.out(false);
      }
   }

   public interface Watching {
      void picture(int[] argb, int w, int h);
   }

   private static float lerp(float t, float a, float b) {
      return a + (b - a) * t;
   }

   /** Phone up/down and zoom, animated with real time so they are smooth at any frame rate. */
   public static final class State {
      private boolean held;
      private boolean zoomed;
      private final Moves.Spring up = new Moves.Spring();
      /** How far it is turned to the eye: after it is up. */
      private final Moves.Spring turned = new Moves.Spring();
      private boolean wanted;
      /** Seconds since it was let go. */
      private float going;
      private float zoom;
      private long lastNanos;

      public boolean held() {
         return this.held;
      }

      public void raise() {
         if (!this.held) {
            if (!watched()) {
               OS.post(OS::taken);
            }

            OS.out(true);
         }

         this.held = true;
         CANVAS.invalidate();
      }

      public void putAway() {
         if (this.held && !watched()) {
            OS.out(false);
         }

         this.held = false;
         this.zoomed = false;
      }

      /** Not before the eye any more. */
      void away() {
         this.zoomed = false;
      }

      public boolean zoomed() {
         return this.zoomed && this.held;
      }

      public void toggleZoom() {
         this.zoomed = !this.zoomed;
      }

      boolean visible() {
         this.step();
         return this.held || this.up.at > 0.0F;
      }

      /**
       * Where it is on its way up: from beside the player in a bow, leaning back, turned to the eye a moment after it is
       * there.
       *
       * @param grip where the hand holds it
       */
      Matrix4f way(org.joml.Vector3f grip, float side) {
         float low = 1.0F - this.up.at;
         float off = 1.0F - this.turned.at;
         if (low == 0.0F && off == 0.0F) {
            return new Matrix4f();
         }

         return new Matrix4f().translation(0.2F * side * low * Math.abs(low), -0.85F * low, 0.1F * low)
            .translate(grip)
            .rotateZ(-0.22F * side * off)
            .rotateY(-0.5F * side * off)
            .rotateX(-1.0F * off)
            .translate(-grip.x, -grip.y, -grip.z);
      }

      /** Flat on the screen it only slides up from below. */
      Matrix4f up() {
         return new Matrix4f().translation(0.0F, -0.85F * (1.0F - this.up.at), 0.0F);
      }

      /** Just taken out: nobody sees how it changes. */
      boolean low() {
         return this.up.at < 0.02F;
      }

      float zoom() {
         float t = this.zoom;
         return t * t * (3.0F - 2.0F * t);
      }

      private void step() {
         long now = Moves.now();
         float dt = this.lastNanos == 0L ? 0.0F : Math.min(0.1F, (now - this.lastNanos) / 1.0E9F);
         this.lastNanos = now;
         // It also comes up by itself for the plug of the headphones.
         boolean plug = false;
         if (Headphones.worn()) {
            Headphones.step();
            plug = !this.held && Headphones.moving();
            if (plug && this.up.at == 0.0F) {
               OS.post(OS::taken);
               CANVAS.invalidate();
            }
         }

         this.move(this.held || plug, dt);
         this.zoom = approach(this.zoom, this.zoomed && this.held ? 1.0F : 0.0F, dt / 0.26F);
      }

      private void move(boolean on, float dt) {
         if (this.wanted && !on) {
            // From where it is held it goes up a little first; on its way up it just turns back.
            this.going = this.up.at > 0.8F ? 0.0F : LIFT;
         }

         this.wanted = on;
         int n = Math.max(1, (int)Math.ceil(dt * 240.0F));
         float h = dt / n;
         for (int i = 0; i < n; i++) {
            if (on) {
               this.up.go(1.0F, h, 15.0F, 0.72F);
            } else {
               this.going += h;
               if (this.going < LIFT) {
                  this.up.go(1.06F, h, 20.0F, 1.0F);
               } else {
                  this.up.go(-0.3F, h, 12.0F, 1.0F);
               }

               if (this.up.at <= 0.0F) {
                  this.up.rest(0.0F);
                  this.turned.rest(0.0F);
                  return;
               }
            }

            this.turned.go(this.up.at, h, 19.0F, 0.62F);
         }
      }

      private static final float LIFT = 0.07F;

      private static float approach(float value, float target, float step) {
         return value < target ? Math.min(target, value + step) : Math.max(target, value - step);
      }
   }
}
