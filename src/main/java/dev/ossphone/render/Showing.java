package dev.ossphone.render;

import dev.ossphone.OssPhone;
import dev.ossphone.comms.Comms;
import dev.ossphone.mc.Mc;
import dev.ossphone.ui.PhoneUiScreen;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** This player holds the phone out, with its screen to the others. */
public final class Showing {
   private static volatile boolean on;
   /** It was in use before, and will be again. */
   private static boolean used;
   private static final Swing SWING = new Swing();

   private Showing() {
   }

   /**
    * An arm on its way out and back, the same for this player and for the others. It draws back a little first, goes too far
    * and settles; the wrist turns the phone after the arm has left, and is the last to come to rest.
    */
   static final class Swing {
      private static final float WIND = 0.11F;
      private static final float LET_GO = 0.06F;
      /** 0 as it is held to use it, 1 held out; less than 0 while it draws back. */
      final Moves.Spring out = new Moves.Spring();
      /** How far it is turned round. */
      final Moves.Spring face = new Moves.Spring();
      private boolean wanted;
      private float since;

      boolean rests() {
         return !this.wanted && this.out.at == 0.0F && this.face.at == 0.0F;
      }

      void step(boolean on, float dt) {
         if (on != this.wanted) {
            this.wanted = on;
            // From where it is halfway it just turns back.
            this.since = on ? this.out.at < 0.2F ? 0.0F : WIND : this.out.at > 0.8F ? 0.0F : LET_GO;
         }

         if (!on && this.rests()) {
            return;
         }

         int n = Math.max(1, (int)Math.ceil(dt * 240.0F));
         float h = dt / n;
         for (int i = 0; i < n; i++) {
            this.since += h;
            if (on) {
               if (this.since < WIND) {
                  this.out.go(-0.15F, h, 24.0F, 1.0F);
               } else {
                  this.out.go(1.0F, h, 13.0F, 0.66F);
               }
            } else if (this.since < LET_GO) {
               this.out.go(1.05F, h, 22.0F, 1.0F);
            } else {
               this.out.go(0.0F, h, 13.0F, 0.8F);
            }

            // The wrist waits for the arm on the way out, and turns at once on the way back.
            this.face.go(on ? Moves.ease(0.12F, 0.8F, this.out.at) : 0.0F, h, on ? 17.0F : 15.0F, on ? 0.68F : 0.84F);
         }
      }

      /** In a bow, not in a straight line: 0 at both ends. */
      float bow() {
         return (float)Math.sin(Math.PI * Math.max(0.0F, Math.min(1.0F, this.out.at)));
      }
   }

   // ------------------------------------------------------------ the key

   /** Others see the screen right now. */
   public static boolean on() {
      return on && PhoneRenderer.state().held();
   }

   /** Client thread: out to the others, or back to where it was. */
   public static void toggle(Minecraft mc) {
      if (on()) {
         stop();
         if (used && Mc.screen() == null) {
            OssPhone.openPhone(mc);
         }

         return;
      }

      if (!PhoneRenderer.state().held() || PhoneRenderer.selfieView() || CaseRender.decorating()) {
         return;
      }

      used = Mc.screen() instanceof PhoneUiScreen;
      if (used) {
         Mc.setScreen(null);
      }

      PhoneRenderer.state().away();
      on = true;
      PhoneRenderer.os().hush(true);
   }

   public static void stop() {
      if (on) {
         on = false;
         PhoneRenderer.os().hush(false);
      }
   }

   /** Each tick: it is put away, or used again. */
   public static void tick() {
      if (on && (!PhoneRenderer.state().held() || Mc.screen() instanceof PhoneUiScreen || PhoneRenderer.selfieView() || CaseRender.decorating())) {
         stop();
      }
   }

   /** Where the pictures for the others go, or null while nothing is shown. */
   static dev.ossphone.air.Glimpse.Mine glimpse() {
      return on() && Comms.get().air() != null ? Comms.get().air().mine() : null;
   }

   // ------------------------------------------------------------ in the player's own view

   private static long last;

   static void step() {
      long now = Moves.now();
      SWING.step(on(), last == 0L ? 0.0F : Math.min(0.1F, (now - last) / 1.0E9F));
      last = now;
   }

   /** It is not held out, nor on its way. */
   static boolean rests() {
      return SWING.rests();
   }

   /** More of its back is seen than of its screen. */
   static boolean turned() {
      return SWING.face.at > 0.5F;
   }

   /** Moves the phone and the hand out to the others, after {@link Hold} has found their usual places. */
   static void over(Hold hold, boolean left) {
      if (SWING.rests()) {
         return;
      }

      float side = left ? -1.0F : 1.0F;
      float o = SWING.out.at;
      float f = SWING.face.at;
      float bow = SWING.bow();
      Vector3f p = hold.phone.getTranslation(new Vector3f());
      Vector3f to = new Vector3f(p).lerp(new Vector3f(Tune.get("shx", 0.2F) * side, Tune.get("shy", 0.0F), Tune.get("shz", -1.0F)), o);
      to.x += 0.05F * side * bow;
      to.y -= 0.08F * bow;
      // Held out it is never quite still.
      to.y += 0.004F * o * (float)Math.sin(Moves.now() / 1.0E9 * 1.7);
      Matrix4f d = new Matrix4f().translation(to)
         .rotateZ(-0.16F * side * bow + 0.07F * side * (f - o))
         .rotateX(0.22F * bow - 0.1F * Math.min(0.0F, o) - Tune.get("shr", 0.04F) * o)
         .rotateY((float)Math.PI * f * -side)
         .translate(-p.x, -p.y, -p.z);
      Vector3f grip = hold.grip();
      Vector3f moved = d.transformPosition(new Vector3f(grip));
      // The arm keeps coming from the player: the hand goes with the place where it holds, and lies on the back that is now
      // on this side.
      Matrix4f hand = new Matrix4f().translation(moved.sub(grip)).translate(0.0F, 0.0F, hold.thick() * Math.max(0.0F, Math.min(1.0F, f)));
      d.mul(hold.phone, hold.phone);
      hand.mul(hold.hand, hold.hand);
   }
}
