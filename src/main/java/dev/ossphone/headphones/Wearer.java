package dev.ossphone.headphones;

import dev.ossphone.render.Moves;

/**
 * Somebody who wears headphones, and where their plug is: one clock runs from 0 (it is in the pocket) to
 * {@link Headphones#DONE} (it is in the phone), and back when the music is over. Render thread.
 */
public final class Wearer {
   public HeadLook look;
   public boolean slim;
   float plugged;
   private float carry;
   private float aside;
   private final Moves.Spring over = new Moves.Spring();
   private final Moves.Spring nudge = new Moves.Spring();
   private double clock;
   private double blinkAt = -9.0;
   private long last;
   /** There is music, though it may be paused; and it plays. */
   private boolean music;
   private boolean plays;
   /** Where the skin has an outer layer on both sides of the head; or null if only {@link #lift} is known. */
   boolean[] outer;
   private float liftLeft;
   private float liftRight;
   private String said = "";

   void hears(boolean music, boolean plays) {
      if (!this.music && music) {
         this.blinkAt = this.clock;
      }

      this.music = music;
      this.plays = plays;
   }

   // ------------------------------------------------------------ for the others

   String told() {
      return (this.music ? 1 : 0) + "," + (this.plays ? 1 : 0) + "," + (this.lift(true) > 0.0F ? 1 : 0) + "," + (this.lift(false) > 0.0F ? 1 : 0) + "," + this.look.toldSet();
   }

   /** What somebody said about theirs. False if that is nothing we know; then they wear none. */
   public boolean hear(String text, HeadLook.Place at) {
      if (this.look == null || !text.equals(this.said)) {
         String[] s = text.length() > HeadLook.LONGEST ? new String[0] : text.split(",", 5);
         HeadLook l = s.length == 5 ? HeadLook.readSet(s[4]) : null;
         if (l == null) {
            return false;
         }

         boolean first = this.look == null;
         this.said = text;
         this.look = l;
         this.liftLeft = s[2].equals("1") ? 0.5F : 0.0F;
         this.liftRight = s[3].equals("1") ? 0.5F : 0.0F;
         this.hears(s[0].equals("1"), s[1].equals("1"));
         if (first) {
            this.settle();
         }
      }

      this.look.phone = at;
      return true;
   }

   /** The phone is there already. */
   public void carried(float carry) {
      this.carry = carry;
   }

   // ------------------------------------------------------------ the clock

   /** As if it had always been so. */
   void settle() {
      this.plugged = this.wants() ? Headphones.DONE : 0.0F;
      this.blinkAt = this.clock;
   }

   void unplug() {
      this.plugged = 0.0F;
      this.blinkAt = this.clock;
   }

   /**
    * Any number of times a picture.
    *
    * @param out they want the phone in the hand; it comes out for the plug, too
    * @param seconds how long that takes
    * @param starts how far the phone has come when the other hand sets out for the plug
    */
   public void step(boolean out, float seconds, float starts) {
      long now = Moves.now();
      float dt = Math.min(0.1F, (now - this.last) / 1.0E9F);
      this.last = now;
      this.clock += dt;
      this.carry = clamp(this.carry + (out || this.moving() ? dt : -dt) / seconds);
      if (!this.look.wired()) {
         this.plugged = 0.0F;
      } else if (this.carry >= (this.wants() ? starts : 1.0F) || !this.moving()) {
         // The other hand sets out while the phone is still settling.
         float was = this.plugged;
         this.plugged = Math.max(0.0F, Math.min(Headphones.DONE, this.plugged + (this.wants() ? dt : -dt)));
         if (was < Headphones.IN && this.plugged >= Headphones.IN) {
            this.nudge.speed += 38.0F;
         } else if (was >= Headphones.IN && this.plugged < Headphones.IN) {
            this.nudge.speed -= 26.0F;
         }
      }

      boolean moving = this.moving();
      this.aside = clamp(this.aside + (moving ? dt / 0.22F : -dt / 0.3F));
      this.over.go(moving && this.plugged > 0.05F && (this.wants() ? this.plugged < Headphones.LET_GO : this.plugged > Headphones.THERE - 0.15F) ? 1.0F : 0.0F, dt, 9.5F, 0.78F);
      this.nudge.go(0.0F, dt, 26.0F, 0.38F);
   }

   boolean wants() {
      return this.look.wired() && this.music;
   }

   public boolean moving() {
      return this.look.wired() && (this.wants() ? this.plugged < Headphones.DONE : this.plugged > 0.0F);
   }

   public boolean playing() {
      return this.plays;
   }

   public float plugged() {
      return this.plugged;
   }

   /** 0 put away, 1 in the hand; evenly. */
   public float carry() {
      return this.carry;
   }

   /** How much the phone is held over to the other hand, and the player looks at it. A little more than 1 or less than 0 where it goes too far. */
   public float busy() {
      return this.over.at;
   }

   /** How much the other hand is at the plug. */
   public float reach() {
      return Moves.ease(0.0F, Headphones.GRAB, this.plugged) * (1.0F - Moves.ease(Headphones.LET_GO, Headphones.DONE, this.plugged));
   }

   /** How far that hand is on its way out of the picture, as the player sees it: 0 at the plug, 1 not to be seen. */
   public float gone() {
      return clamp(Math.max((Headphones.GRAB - this.plugged) / (Headphones.GRAB * 0.6F), (this.plugged - Headphones.LET_GO) / (Headphones.DONE - Headphones.LET_GO)));
   }

   /** The knock when the plug goes in, and the tug when it comes out: 1 up, -1 down. */
   public float nudge() {
      return this.nudge.at;
   }

   float aside() {
      return smooth(0.0F, 1.0F, this.aside);
   }

   /** The blue light of those without a cord: quick while they find the phone, then a glimpse now and then. */
   public boolean lit() {
      double s = this.clock - this.blinkAt;
      return !this.look.wired() && (s < 1.6 ? (int)(s * 6.0) % 2 == 0 : this.plays && this.clock % 3.0 < 0.12);
   }

   public static float smooth(float a, float b, float x) {
      float t = clamp((x - a) / (b - a));
      return t * t * (3.0F - 2.0F * t);
   }

   private static float clamp(float v) {
      return Math.max(0.0F, Math.min(1.0F, v));
   }

   // ------------------------------------------------------------ the skin

   private boolean outer(boolean left, int y, int z) {
      return y >= 0 && y < 8 && z >= 0 && z < 8 && this.outer[(left ? 0 : 64) + y * 8 + z];
   }

   /** How far the skin's outer layer stands out where this one sits. */
   public float lift(boolean left) {
      if (this.outer == null) {
         return left ? this.liftLeft : this.liftRight;
      }

      HeadLook l = this.look;
      HeadLook.Set s = l.set();
      HeadLook.Ear e = s.ear(left);
      boolean on = false;
      if (l.over()) {
         for (int y = 0; y < 8 && !on; y++) {
            for (int z = 0; z < 8 && !on; z++) {
               float a = Math.max(0.0F, Math.abs(8.0F - e.up - y - 0.5F) - 0.5F) / (HeadShapes.RY * s.size);
               float b = Math.max(0.0F, Math.abs(4.0F - e.front - z - 0.5F) - 0.5F) / (HeadShapes.RZ * s.size);
               on = Math.pow(a, HeadShapes.SQUARE) + Math.pow(b, HeadShapes.SQUARE) < 1.0 && this.outer(left, y, z);
            }
         }
      } else if (l.clip()) {
         for (int a = 0; a < 12 && !on; a++) {
            for (float d : new float[]{0.0F, 1.1F, 2.1F}) {
               double t = a * Math.PI / 6.0;
               on |= this.outer(left, (int)Math.floor(8.0F - e.up - d * Math.sin(t) * s.size), (int)Math.floor(4.0F - e.front + d * Math.cos(t) * s.size));
            }
         }
      } else {
         on = this.outer(left, Math.max(0, Math.min(7, (int)Math.floor(8.0F - e.up))), Math.max(0, Math.min(7, (int)Math.floor(4.0F - e.front))));
      }

      return on ? 0.5F : 0.0F;
   }
}
