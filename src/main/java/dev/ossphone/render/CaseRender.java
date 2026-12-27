package dev.ossphone.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.ossphone.OssPhone;
import dev.ossphone.cases.Batch;
import dev.ossphone.cases.Cases;
import dev.ossphone.cases.Decorator;
import dev.ossphone.cases.Dress;
import dev.ossphone.cases.Pane;
import dev.ossphone.cases.Stage;
import dev.ossphone.mc.Mc;
import dev.ossphone.mc.ScreenTexture;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryUtil;

/** Draws the case, the stickers and the strap of the player's own phone, and the window in which it is decorated. */
public final class CaseRender {
   private static final int FULL_BRIGHT = 15728880;

   /** A picture on the graphics card that is replaced now and then. */
   static final class Skin {
      final Identifier id;
      private ScreenTexture texture;
      private NativeImage[] images = new NativeImage[0];
      private Object now;

      Skin(String name) {
         this.id = Identifier.fromNamespaceAndPath(OssPhone.ID, name);
      }

      private void size(int w, int h, int levels) {
         if (this.images.length != levels || this.images[0].getWidth() != w || this.images[0].getHeight() != h) {
            this.free();
            this.images = new NativeImage[levels];
            for (int i = 0; i < levels; i++) {
               this.images[i] = new NativeImage(Math.max(1, w >> i), Math.max(1, h >> i), false);
            }
         }
      }

      private void send(int w, int h) {
         boolean first = this.texture == null;
         if (first) {
            this.texture = new ScreenTexture(this.images.length);
         }

         this.texture.upload(w, h, this.images, new int[]{0, h});
         if (first) {
            this.texture.register(this.id);
         }
      }

      private static void copy(int[] from, NativeImage to) {
         IntBuffer out = MemoryUtil.memIntBuffer(dev.ossphone.mc.Mc.address(to), to.getWidth() * to.getHeight());
         out.put(from, 0, out.capacity());
      }

      void put(Dress.Sheet s) {
         if (s != this.now) {
            this.now = s;
            this.size(s.w(), s.h(), s.levels().length);
            for (int i = 0; i < s.levels().length; i++) {
               copy(s.levels()[i], this.images[i]);
            }

            this.send(s.w(), s.h());
         }
      }

      void put(Pane.Frame f) {
         this.size(f.w, f.h, 1);
         copy(f.px, this.images[0]);
         this.send(f.w, f.h);
      }

      boolean ready() {
         return this.texture != null;
      }

      private void free() {
         for (NativeImage i : this.images) {
            i.close();
         }

         this.images = new NativeImage[0];
      }

      /** Not used again. */
      void drop() {
         this.free();
         if (this.texture != null) {
            this.texture.drop(this.id);
            this.texture = null;
         }
      }
   }

   private final Skin under;
   private final Skin on;
   private final Skin marks;
   private final Stage held = new Stage();
   private long last;
   private float yaw;
   private float pitch;
   private double fall;
   private double step;
   private float flip;

   CaseRender() {
      this("");
   }

   /** @param whose keeps the pictures of several phones apart */
   CaseRender(String whose) {
      this.under = new Skin("case_under" + whose);
      this.on = new Skin("case_on" + whose);
      this.marks = new Skin("case_marks" + whose);
   }

   /** Not used again. */
   void drop() {
      this.under.drop();
      this.on.drop();
      this.marks.drop();
      for (Part p : this.parts) {
         p.kept.drop();
      }

      this.parts.clear();
   }

   private static final List<Skin> PANES = new ArrayList<>();
   private static Decorator decorator;

   // ------------------------------------------------------------ the decorating window

   /** While the phone is being decorated, else null. */
   public static void decorate(Decorator d) {
      decorator = d;
      if (d == null) {
         dropPanes();
      }
   }

   /** The window is gone. */
   public static void dropPanes() {
      PANES.forEach(Skin::drop);
      PANES.clear();
   }

   public static boolean decorating() {
      return decorator != null;
   }

   /** Draws a picture in the window, in its pixels. */
   public interface Blitter {
      void picture(Identifier id, int x, int y, int w, int h);
   }

   public static void panes(Decorator d, Blitter to) {
      panes(d.panes(), d.scale(), to);
   }

   public static void panes(List<Pane> panes, float k, Blitter to) {
      for (int i = 0; i < panes.size(); i++) {
         Pane p = panes.get(i);
         if (PANES.size() <= i) {
            PANES.add(new Skin("case_pane_" + i));
         }

         Skin s = PANES.get(i);
         Pane.Frame f = p.take();
         if (f != null) {
            s.put(f);
            p.back(f);
            s.now = new int[]{f.w, f.h};
         }

         if (s.ready()) {
            int[] size = (int[])s.now;
            to.picture(s.id, Math.round(p.x * k), Math.round(p.y * k), size[0], size[1]);
         }
      }
   }

   /** The phone in the middle of the window, in place of the one in the hand. Returns where the phone's millimetres go. */
   PoseStack decorated(SubmitNodeCollector queue, Matrix4f projection) {
      Dress dress = Cases.get().dress();
      PoseStack pose = new PoseStack();
      float wide = 1.0F / Math.abs(projection.m00());
      float high = 1.0F / Math.abs(projection.m11());
      float depth = 0.001F;
      float k = (float)(depth / Stage.VIEW);
      Minecraft mc = Minecraft.getInstance();
      float aspect = (float)mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
      pose.mulPose(Mc.modelView().invert().scale(k * wide / aspect, k * high, depth));
      Stage stage = decorator.stage;
      if (dress != null) {
         this.emit(pose, queue, stage, dress, FULL_BRIGHT);
      }

      pose.mulPose(new Matrix4f().set(stage.matrix()));
      return pose;
   }

   // ------------------------------------------------------------ in the hand

   /** How far it is turned round to look at the back: 0 to 1. */
   float flip(boolean wanted, float dt) {
      this.flip = wanted ? Math.min(1.0F, this.flip + dt / 0.35F) : Math.max(0.0F, this.flip - dt / 0.35F);
      return this.flip * this.flip * (3.0F - 2.0F * this.flip);
   }

   /**
    * @param base the eye's view, as the hand is drawn in it
    * @param phone from the phone's millimetres to that
    */
   void hold(Matrix4f base, Matrix4f phone, Hold hold, SubmitNodeCollector queue, boolean flipped, boolean arm, int light) {
      long now = System.nanoTime();
      double dt = Math.min(0.05, (now - this.last) / 1.0E9);
      boolean fresh = now - this.last > 300_000_000L;
      this.last = now;
      Dress dress = Cases.get().dress();
      if (dress == null || dress.look.plain()) {
         return;
      }

      Minecraft mc = Minecraft.getInstance();
      double swayX = 0.0;
      double swayY = 0.0;
      if (mc.player != null && dress.look.strapped()) {
         float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
         float y = mc.player.getViewYRot(partial);
         float p = mc.player.getViewXRot(partial);
         net.minecraft.world.phys.Vec3 v = mc.player.getDeltaMovement();
         double speed = mc.player.onGround() ? Math.hypot(v.x, v.z) : 0.0;
         this.step += dt * 9.5;
         if (!fresh) {
            // Turning, jumping and landing, and walking swing it.
            swayX = Math.toRadians(Math.IEEEremainder(y - this.yaw, 360.0)) * 260.0 + Math.sin(this.step) * Math.min(0.3, speed) * 420.0 * dt * (speed > 0.02 ? 1.0 : 0.0);
            swayY = -Math.toRadians(p - this.pitch) * 200.0 + (v.y - this.fall) * 34.0;
            swayX = Math.max(-60.0, Math.min(60.0, swayX));
            swayY = Math.max(-60.0, Math.min(60.0, swayY));
         }

         this.yaw = y;
         this.pitch = p;
         this.fall = v.y;
      }

      Matrix4f view = Mc.modelView().mul(base);
      Matrix4f all = new Matrix4f(view).mul(phone);
      double[] end = null;
      double[] along = null;
      double[] across = null;
      float[] w = null;
      if (arm && dress.look.strapped()) {
         w = hold.wrist(mc.player != null && mc.player.getSkin().model() == net.minecraft.world.entity.player.PlayerModelType.SLIM);
         org.joml.Vector3f e = view.transformPosition(new org.joml.Vector3f(w[0], w[1], w[2]));
         org.joml.Vector3f a = view.transformDirection(new org.joml.Vector3f(w[3], w[4], w[5]));
         org.joml.Vector3f x = view.transformDirection(new org.joml.Vector3f(w[6], w[7], w[8]));
         end = new double[]{e.x, e.y, e.z};
         along = new double[]{a.x, a.y, a.z};
         across = new double[]{x.x, x.y, x.z};
      }

      this.held.hold(dress, all.get(new float[16]), end, along, across, w == null ? 0.0 : w[11], w == null ? 0.0 : w[9], w == null ? 0.0 : w[10], flipped, swayX, swayY, fresh ? 0.0 : dt);
      float s = (float)Math.sqrt(all.m00() * all.m00() + all.m01() * all.m01() + all.m02() * all.m02());
      if (direct) {
         this.keep(this.held, dress, light, s);
      } else {
         PoseStack pose = new PoseStack();
         pose.mulPose(Mc.modelView().invert().scale(s));
         this.emit(pose, queue, this.held, dress, light);
      }
   }

   // ------------------------------------------------------------ on the graphics card

   /** One batch as it was last sent to the graphics card. */
   private static final class Part {
      final Kept kept = new Kept("ossphone case");
      int made = -1;
      int light;
      float size;
      RenderType like;
      Identifier skin;
      boolean asked;
   }

   private final List<Part> parts = new ArrayList<>();

   /** Sends what has changed, and remembers what is to be drawn: most of the time only a few beads have moved, if anything. */
   private void keep(Stage stage, Dress dress, int light, float size) {
      List<Batch> batches = stage.batches();
      while (this.parts.size() < batches.size()) {
         this.parts.add(new Part());
      }

      for (int k = 0; k < batches.size(); k++) {
         Batch b = batches.get(k);
         Part p = this.parts.get(k);
         p.asked = false;
         Dress.Sheet sheet = sheet(b, dress);
         if (b.n == 0 || sheet == null && b.with != Batch.With.NOTHING) {
            continue;
         }

         Identifier id = this.skin(b, sheet);
         if (id != p.skin) {
            p.skin = id;
            p.like = RenderTypes.text(id);
         }

         if (b.made != p.made || light != p.light || size != p.size) {
            p.made = b.made;
            p.light = light;
            p.size = size;
            float[] v = b.v;
            p.kept.put(p.like, null, to -> {
               for (int i = 0, o = 0; i < b.n; i++, o += 5) {
                  to.addVertex(v[o] * size, v[o + 1] * size, v[o + 2] * size).setColor(b.c[i]).setUv(v[o + 3], v[o + 4]).setLight(light);
               }
            });
         }

         p.asked = true;
      }
   }

   /** After the hands and the screen. One after the other: what lies further inside is drawn first, so that it shines through. */
   //? if >=1.21.5 {
   void draw(com.mojang.renderpearl.api.commands.RenderPass pass) {
   //?} else {
   /*void draw(Object pass) {
   *///?}
      for (Part p : this.parts) {
         if (p.asked) {
            p.asked = false;
            p.kept.draw(pass, p.like, p.skin, HERE);
         }
      }
   }

   boolean asked() {
      for (Part p : this.parts) {
         if (p.asked) {
            return true;
         }
      }

      return false;
   }

   private static final Matrix4f HERE = new Matrix4f();
   /** The case is kept on the graphics card; false if that does not work here. */
   static boolean direct = true;

   private static Dress.Sheet sheet(Batch b, Dress dress) {
      return switch (b.with) {
         case UNDER -> dress.under;
         case ON -> dress.on;
         case MARKS -> dress.marks;
         case NOTHING -> null;
      };
   }

   private Identifier skin(Batch b, Dress.Sheet sheet) {
      if (sheet == null) {
         return ScreenCanvas.WHITE;
      }

      Skin skin = b.with == Batch.With.UNDER ? this.under : b.with == Batch.With.ON ? this.on : this.marks;
      skin.put(sheet);
      return skin.id;
   }

   void emit(PoseStack pose, SubmitNodeCollector queue, Stage stage, Dress dress, int light) {
      int order = 1;
      for (Batch b : stage.batches()) {
         Dress.Sheet sheet = sheet(b, dress);
         if (b.n == 0 || sheet == null && b.with != Batch.With.NOTHING) {
            continue;
         }

         Identifier id = this.skin(b, sheet);
         // One after the other: what lies further inside is drawn first, so that it shines through.
         queue.order(order++).submitCustomGeometry(pose, RenderTypes.text(id), (entry, vc) -> {
            float[] v = b.v;
            org.joml.Vector3f n = entry.transformNormal(0.0F, 0.0F, 1.0F, new org.joml.Vector3f());
            for (int i = 0, o = 0; i < b.n; i++, o += 5) {
               vc.addVertex(entry, v[o], v[o + 1], v[o + 2])
                  .setColor(b.c[i])
                  .setUv(v[o + 3], v[o + 4])
                  .setOverlay(OverlayTexture.NO_OVERLAY)
                  .setLight(light)
                  .setNormal(n.x, n.y, n.z);
            }
         });
      }
   }
}
