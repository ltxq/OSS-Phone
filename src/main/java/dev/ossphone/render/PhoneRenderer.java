package dev.ossphone.render;

import dev.ossphone.mc.Mc;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.ossphone.OssConfig;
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
   /** Blocks per millimetre of the model: the phone is about 0.62 blocks tall in view. */
   private static final float MODEL_SCALE = 0.0042F;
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

   /** True while the phone should replace the item in the given arm. */
   public static boolean coversArm(boolean rightArm) {
      return STATE.visible() && rightArm != OssConfig.get().leftHand();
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

   /** The crosshair is hidden while the phone screen is in use (mouse on the phone), zoomed, or in the selfie view. */
   public static boolean hideCrosshair() {
      return STATE.held && (STATE.zoomed || STATE.zoom > 0.3F || selfie || Mc.screen() instanceof dev.ossphone.ui.PhoneUiScreen);
   }

   /** The hotbar, hearts and food are hidden while the phone is zoomed: they would cover its bottom end. */
   public static boolean hideHotbar() {
      return STATE.held && (STATE.zoomed || STATE.zoom > 0.3F);
   }

   /** The player model should hold the phone up (third person views). */
   public static boolean holdingPose() {
      return STATE.held && !photoMode;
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

   /** Render thread, after the hands were submitted. */
   public static void submit(PoseStack pose, SubmitNodeCollector queue, HandPainter hand) {
      if (STATE.visible() && !photoMode) {
         Runnable hook = beforePhone;
         if (hook != null) {
            hook.run();
         }

         Minecraft mc = Minecraft.getInstance();
         OssConfig cfg = OssConfig.get();
         float raise = STATE.raiseAmount();
         float zoom = STATE.zoom();
         boolean left = cfg.leftHand();
         float side = left ? -1.0F : 1.0F;
         float tx = lerp(zoom, Tune.get("px", 0.47F) * side, 0.0F);
         float ty = lerp(zoom, Tune.get("py", -0.05F), -0.005F) - (1.0F - raise) * 0.8F;
         float tz = lerp(zoom, Tune.get("pz", -0.68F), -0.52F);
         float turn0 = OS.rotation();
         // Turn the screen to face the eye: the phone sits off to the side, so without this its edge shows and the
         // screen looks skewed. "face" 1 = square on to the eye, 0 = parallel to the view.
         float shiftX = -Tune.get("lx", 0.07F) * side * turn0 * (1.0F - zoom);
         float faceYaw = (float)Math.toDegrees(Math.atan2(tx + shiftX, -tz)) * Tune.get("face", 0.85F);
         float yaw = lerp(zoom, Tune.get("pyaw", 8.0F) * side, 0.0F) - faceYaw;
         float pitch = lerp(zoom, Tune.get("ppitch", 0.0F), 0.0F);
         float roll = lerp(zoom, Tune.get("proll", 0.0F) * side, 0.0F);
         pose.pushPose();
         pose.translate(tx, ty, tz);
         Mc.rotateDegrees(pose, Axis.ZP, roll);
         Mc.rotateDegrees(pose, Axis.YP, yaw);
         Mc.rotateDegrees(pose, Axis.XP, pitch);
         float turn = OS.rotation();
         if (turn > 0.0005F) {
            pose.translate(-Tune.get("lx", 0.07F) * side * turn * (1.0F - zoom), Tune.get("ly", -0.10F) * turn * (1.0F - zoom), 0.0F);
         }

         if (hand != null && !selfieView() && Tune.get("hand", 1.0F) > 0.5F) {
            // The hand grips the phone from below and behind, like holding a real phone.
            pose.pushPose();
            pose.translate(lerp(turn, Tune.get("hx", 0.85F), Tune.get("lhx", 1.05F)) * side, lerp(turn, Tune.get("hy", -0.68F), Tune.get("lhy", -0.52F)), lerp(turn, Tune.get("hz", -0.36F), Tune.get("lhz", -0.36F)));
            Mc.rotateDegrees(pose, Axis.ZP, lerp(turn, Tune.get("hrz", 34.0F), Tune.get("lhrz", 34.0F)) * side);
            Mc.rotateDegrees(pose, Axis.YP, lerp(turn, Tune.get("hry", 0.0F), Tune.get("lhry", 0.0F)) * side);
            Mc.rotateDegrees(pose, Axis.XP, lerp(turn, Tune.get("hrx", 0.0F), Tune.get("lhrx", 0.0F)));
            float hs = Tune.get("hs", 1.0F);
            pose.scale(hs, hs, hs);
            hand.paint(pose, !left);
            pose.popPose();
         }

         float rot = OS.rotation();
         if (rot > 0.0005F) {
            // Sideways: turn about the screen's middle, a quarter to the right (top goes right, the hand holds the
            // bottom end), and shrink a little since it is now wide.
            Mc.rotateDegrees(pose, Axis.ZP, -90.0F * rot);
            float ls = 1.0F - Tune.get("lsc", 0.12F) * rot;
            pose.scale(ls, ls, ls);
         }

         pose.scale(MODEL_SCALE, MODEL_SCALE, MODEL_SCALE);
         float screenPixels = rememberProjection(mc, pose);
         CANVAS.update(OS, mouseX, mouseY, screenPixels);
         int light = lastLight;
         int frame = 0xFF000000 | cfg.frameColor();
         int back = 0xFF000000 | cfg.backColor();
         // In first person only the front and sides can be seen: the back and the camera (most of the
         // triangles) are skipped. The selfie view looks at the back, so it draws everything.
         boolean frontOnly = !selfieView();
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
         queue.submitCustomGeometry(pose, RenderTypes.text(ScreenCanvas.TEXTURE), (entry, vc) -> {
            for (PhoneModel.ScreenVertex[] tri : MODEL.screenTriangles()) {
               for (int k = 0; k < 4; k++) {
                  PhoneModel.ScreenVertex s = tri[Math.min(k, 2)];
                  screenVertex(vc, entry, s);
               }
            }
         });
         pose.popPose();
      }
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
   public static void drawMesh(com.mojang.renderpearl.api.commands.RenderPass pass) {
      MESH.draw(pass);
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
      if (Math.abs(mvp.determinant()) > 1.0E-12F) {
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

   private static float lerp(float t, float a, float b) {
      return a + (b - a) * t;
   }

   /** Phone up/down and zoom, animated with real time so they are smooth at any frame rate. */
   public static final class State {
      private boolean held;
      private boolean zoomed;
      private float raise;
      private float zoom;
      private long lastNanos;

      public boolean held() {
         return this.held;
      }

      public void raise() {
         if (!this.held) {
            OS.lock();
         }

         this.held = true;
         CANVAS.invalidate();
      }

      public void putAway() {
         this.held = false;
         this.zoomed = false;
      }

      public void toggleZoom() {
         this.zoomed = !this.zoomed;
      }

      boolean visible() {
         this.step();
         return this.held || this.raise > 0.0F;
      }

      float raiseAmount() {
         float t = this.raise;
         return 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
      }

      float zoom() {
         float t = this.zoom;
         return t * t * (3.0F - 2.0F * t);
      }

      private void step() {
         long now = System.nanoTime();
         float dt = this.lastNanos == 0L ? 0.0F : Math.min(0.1F, (now - this.lastNanos) / 1.0E9F);
         this.lastNanos = now;
         this.raise = approach(this.raise, this.held ? 1.0F : 0.0F, dt / 0.28F);
         this.zoom = approach(this.zoom, this.zoomed && this.held ? 1.0F : 0.0F, dt / 0.26F);
      }

      private static float approach(float value, float target, float step) {
         return value < target ? Math.min(target, value + step) : Math.max(target, value - step);
      }
   }
}
