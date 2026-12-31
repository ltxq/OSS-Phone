package dev.ossphone.render;

import org.joml.Matrix3f;

/**
 * Where the lens of a video call is, as the player wants it: how high the arm holds it and how far to a side, in degrees
 * around the neck, how far away, in blocks, and how much it sees from top to bottom, in degrees. It always looks at the
 * player, and the arm always goes to it.
 */
public record SelfieAngle(float up, float side, float distance, float view) {
   public static final float LOWEST = -15.0F;
   public static final float HIGHEST = 40.0F;
   public static final float MOST_SIDE = 35.0F;
   public static final float NEAREST = 1.3F;
   public static final float FARTHEST = 2.2F;
   public static final float NARROWEST = 46.0F;
   public static final float WIDEST = 80.0F;
   /** What it looks at: so high above the feet, in blocks. */
   public static final float NECK = 1.42F;
   public static final SelfieAngle USUAL = new SelfieAngle(15.0F, 0.0F, 1.65F, 62.0F);

   /** The player's picture is a little smaller than the player. */
   private static final float SCALE = 0.9375F;
   /** The arm stays this much below the lens and to its own side: straight at it, it would hide everything. */
   private static final float BELOW = 0.231F;
   private static final float BESIDE = 0.082F;
   /** Longer than the way there, so that its end is out of the picture. */
   private static final float LENGTH = 1.587F;

   /** Whatever a settings file says, within the limits. */
   public SelfieAngle {
      up = within(up, LOWEST, HIGHEST, 15.0F);
      side = within(side, -MOST_SIDE, MOST_SIDE, 0.0F);
      distance = within(distance, NEAREST, FARTHEST, 1.65F);
      view = within(view, NARROWEST, WIDEST, 62.0F);
   }

   private static float within(float v, float least, float most, float usual) {
      return Float.isFinite(v) ? Math.max(least, Math.min(most, v)) : usual;
   }

   /** For the settings file. */
   public float[] numbers() {
      return new float[]{this.up, this.side, this.distance, this.view};
   }

   public static SelfieAngle of(float[] n) {
      return n == null || n.length != 4 ? USUAL : new SelfieAngle(n[0], n[1], n[2], n[3]);
   }

   /** How the player's picture is turned for this lens. Up is down there, and it is mirrored: {@link SelfieCam} turns it over at the end. */
   private Matrix3f lens() {
      return new Matrix3f().rotateX(-(float)Math.toRadians(this.up)).rotateY((float)Math.toRadians(this.side)).scale(1.0F, 1.0F, -1.0F).rotateZ((float)Math.PI);
   }

   /**
    * How the player's model is turned in the world, from how it is turned before this lens, where the player is made to
    * face it ({@code yaw} is where they really look). What hangs on them must know where down is.
    */
   public Matrix3f world(Matrix3f before, float yaw) {
      return new Matrix3f().rotateY((float)Math.toRadians(180.0F - yaw)).mul(this.lens().invert()).mul(before);
   }

   /**
    * How the arm must be to hold the lens: turned up and down, turned to the side, and how many times its length.
    * {@code x}, {@code y} and {@code z} are its shoulder in the player's model, in pixels; {@code out} is 1 for an arm
    * on the side where x grows, else -1.
    */
   public float[] arm(float x, float y, float z, float out) {
      double u = Math.toRadians(this.up);
      double s = Math.toRadians(this.side);
      double flat = this.distance * Math.cos(u);
      double dx = -flat * Math.sin(s) / SCALE - x / 16.0;
      double dy = 1.501 - (NECK + this.distance * Math.sin(u)) / SCALE - y / 16.0;
      double dz = -flat * Math.cos(s) / SCALE - z / 16.0;
      double far = Math.hypot(dx, dz);
      return new float[]{
         (float)(-Math.PI / 2.0 - Math.atan2(-dy, far) + BELOW),
         (float)(Math.atan2(-dx, -dz) - BESIDE * out),
         (float)(Math.hypot(far, dy) * LENGTH)
      };
   }
}
