package dev.ossphone.render;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * How the phone is held: where it is in view, how it is turned, and the arm that goes with it. The player may change
 * the first two; the hand always touches the phone's back, and the other end of the arm is always outside the picture.
 * No game classes here: the settings page draws its preview with the same numbers.
 */
public final class Hold {
   public static final float MOST_TILT = 20.0F;
   public static final float MOST_TURN = 25.0F;
   public static final float MOST_LEAN = 20.0F;
   public static final float LEAST_SIZE = 0.8F;
   public static final float MOST_SIZE = 1.2F;
   /** Blocks per millimetre of the model: the phone is about 0.62 blocks tall in view. */
   public static final float MODEL_SCALE = 0.0042F;
   /** How far the phone may reach in the picture (-1 to 1): towards the other hand, outwards, down and up. */
   public static final float INNER = -0.08F;
   public static final float INNER_SIDEWAYS = -0.28F;
   public static final float OUTER = 0.94F;
   /** Below it there is always some room, so that one sees the hand that holds it. */
   public static final float LOW = -0.84F;
   public static final float TOP = 0.985F;
   private static final float EDGE = 0.985F;
   private static final float MOST_BEND = 1.0F;
   /** The arm keeps pointing at where it came from: a point this many arms away from the hand. */
   private static final float FAR = 2.5F;
   /** How far inside the phone's outline the finger tips stay. */
   private static final float HIDDEN = 0.03F;

   /**
    * One way of holding it. x and tilt, turn count towards the side of the hand that holds the phone, so they are
    * mirrored when the hand changes. x, y: blocks; tilt, turn, lean: degrees; size: 1 as it always was.
    */
   public record Way(float x, float y, float tilt, float turn, float lean, float size) {
      public static final Way USUAL = new Way(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F);

      /** Whatever a settings file says, within the limits. */
      public Way {
         x = within(x, -2.0F, 2.0F, 0.0F);
         y = within(y, -2.0F, 2.0F, 0.0F);
         tilt = within(tilt, -MOST_TILT, MOST_TILT, 0.0F);
         turn = within(turn, -MOST_TURN, MOST_TURN, 0.0F);
         lean = within(lean, -MOST_LEAN, MOST_LEAN, 0.0F);
         size = within(size, LEAST_SIZE, MOST_SIZE, 1.0F);
      }

      /** For the settings file. */
      public float[] numbers() {
         return new float[]{this.x, this.y, this.tilt, this.turn, this.lean, this.size};
      }

      public static Way of(float[] n) {
         return n == null || n.length != 6 ? USUAL : new Way(n[0], n[1], n[2], n[3], n[4], n[5]);
      }

      private static float within(float v, float least, float most, float usual) {
         return Float.isFinite(v) ? Math.max(least, Math.min(most, v)) : usual;
      }

      /** Part of the way from one to another. */
      static Way between(Way a, Way b, float t) {
         return new Way(lerp(t, a.x, b.x), lerp(t, a.y, b.y), lerp(t, a.tilt, b.tilt), lerp(t, a.turn, b.turn), lerp(t, a.lean, b.lean), lerp(t, a.size, b.size));
      }
   }

   /** Right before the eye the screen covers so much of the view, one way or the other, until it touches an edge. */
   public static final float LEAST_COVER = 0.6F;
   public static final float USUAL_COVER = 0.85F;
   /** Sideways it is as wide as the view, so that a video or a game fills it. */
   public static final float USUAL_COVER_SIDEWAYS = 0.96F;
   private static final float NEAR = 0.52F;
   private float coverUpright = USUAL_COVER;
   private float coverSideways = USUAL_COVER_SIDEWAYS;
   private float near = 1.0F;

   /** How much the zoomed screen covers, up to 1: from edge to edge. */
   public void cover(float upright, float sideways) {
      this.coverUpright = upright;
      this.coverSideways = sideways;
   }

   /** How many times its size the phone has right before the eye; its glass is nearer than its middle. */
   private static float near(float cover, float across, float up, float wide, float high) {
      return NEAR / MODEL_SCALE * cover * Math.min(wide / (across * 0.5F + cover * wide * PhoneModel.SCREEN_Z), high / (up * 0.5F + cover * high * PhoneModel.SCREEN_Z));
   }

   /**
    * Where the phone is when it is flat on the screen, without a hand: part of the way from the middle to the edge of the
    * picture, -1 to 1 (x towards the side of the hand that would hold it), and how much of the picture its long side takes.
    */
   public record Spot(float x, float y, float size) {
      public static final float LEAST = 0.3F;
      private static final Spot UPRIGHT = new Spot(0.9F, 0.0F, 0.86F);
      private static final Spot SIDEWAYS = new Spot(0.95F, 0.2F, 0.52F);

      public Spot {
         x = Way.within(x, -1.0F, 1.0F, 0.9F);
         y = Way.within(y, -1.0F, 1.0F, 0.0F);
         size = Way.within(size, LEAST, 1.0F, 0.86F);
      }

      public static Spot usual(boolean side) {
         return side ? SIDEWAYS : UPRIGHT;
      }

      public float[] numbers() {
         return new float[]{this.x, this.y, this.size};
      }

      public static Spot of(float[] n, boolean side) {
         return n == null || n.length != 3 ? usual(side) : new Spot(n[0], n[1], n[2]);
      }

      static Spot between(Spot a, Spot b, float t) {
         return new Spot(lerp(t, a.x, b.x), lerp(t, a.y, b.y), lerp(t, a.size, b.size));
      }
   }

   /** Half the phone's reach in the picture when it is flat: across and up, 1 is the edge. */
   public static float[] half(Spot s, float turned, float wide, float high) {
      float upright = s.size * 0.97F / PhoneModel.HEIGHT * Math.min(high, wide * PhoneModel.HEIGHT / PhoneModel.WIDTH);
      float sideways = s.size * 0.97F / PhoneModel.HEIGHT * Math.min(wide, high * PhoneModel.HEIGHT / PhoneModel.WIDTH);
      float one = lerp(turned, upright, sideways);
      return new float[]{one * lerp(turned, PhoneModel.WIDTH, PhoneModel.HEIGHT) / wide, one * lerp(turned, PhoneModel.HEIGHT, PhoneModel.WIDTH) / high, one};
   }

   /**
    * After {@link #solve}: takes the phone out of the hand and lays it flat on the screen. It is drawn as if it were right
    * before the eye and then pushed aside as a picture, so that no edge of it shows, wherever it is.
    *
    * @param how 0 in the hand, 1 flat; the hand goes down out of the picture
    */
   public void flat(float how, Spot upright, Spot sideways, float turned, float zoom, int side, float wide, float high) {
      if (how <= 0.0F) {
         return;
      }

      Spot s = Spot.between(upright, sideways, turned);
      float[] h = half(s, turned, wide, high);
      // Millimetres to blocks, at the distance where it lies; zoomed in it is what it is in the hand.
      float scale = lerp(zoom, h[2] * 2.0F * NEAR, this.near * MODEL_SCALE * smaller(turned));
      float x = side * s.x * Math.max(0.0F, 0.985F - h[0]) * wide * (1.0F - zoom);
      float y = s.y * Math.max(0.0F, 0.985F - h[1]) * high * (1.0F - zoom);
      Matrix4f m = new Matrix4f().m20(-x).m21(-y).translate(0.0F, 0.0F, -NEAR).rotateZ((float)Math.toRadians(-90.0F * turned)).scale(scale);
      if (how >= 1.0F) {
         this.phone.set(m);
      } else {
         this.phone.lerp(m, how);
      }

      this.hand.translateLocal(0.0F, -1.6F * how * how, 0.0F);
   }

   /** The place the hand lies in and the bare arm is drawn from, in the eye's view. */
   public final Matrix4f hand = new Matrix4f();
   /** From the phone's millimetres to the eye's view. */
   public final Matrix4f phone = new Matrix4f();
   /** Where the phone went after keeping it in the picture (see {@link Way}). */
   public float x;
   public float y;
   /** How much longer the arm is than the game's, 1 or more. */
   public float reach = 1.0F;
   /** How far the wrist is bent along the phone's back, and towards the eye; radians. */
   public float bend;
   public float lift;
   /** Where the arm meets the phone's edge, seen from the phone. */
   final Vector3f rim = new Vector3f();

   // The place of the phone before it is turned sideways, and the same as it would be without the player's changes.
   private final Matrix4f body = new Matrix4f();
   private final Matrix4f usual = new Matrix4f();
   private final Matrix4f usualHand = new Matrix4f();
   private final Matrix4f usualHandNear = new Matrix4f();

   private static float lerp(float t, float a, float b) {
      return a + (b - a) * t;
   }

   /**
    * @param turned 0 upright, 1 sideways; zoom: 0 in the hand, 1 right before the eye
    * @param side 1 the right hand, -1 the left
    * @param wide tangent of half the angle of view across, high: of half the angle from top to bottom
    */
   public void solve(Way upright, Way sideways, float turned, float zoom, int side, float wide, float high) {
      Asked now = new Asked(upright, sideways, turned, zoom, side, wide, high, this.coverUpright, this.coverSideways, Tune.version());
      if (now.equals(this.asked)) {
         // Held just as before, as it is most of the time. Whoever asked may have moved the two since.
         this.phone.set(this.solvedPhone);
         this.hand.set(this.solvedHand);
         return;
      }

      this.work(upright, sideways, turned, zoom, side, wide, high);
      this.asked = now;
      this.solvedPhone.set(this.phone);
      this.solvedHand.set(this.hand);
   }

   private record Asked(Way upright, Way sideways, float turned, float zoom, int side, float wide, float high, float coverUpright, float coverSideways, int tune) {
   }

   private Asked asked;
   private final Matrix4f solvedPhone = new Matrix4f();
   private final Matrix4f solvedHand = new Matrix4f();

   private void work(Way upright, Way sideways, float turned, float zoom, int side, float wide, float high) {
      this.turned = turned;
      this.side = side;
      Way w = Way.between(upright, sideways, turned);
      float free = 1.0F - zoom;
      this.near = lerp(turned, near(this.coverUpright, PhoneModel.SCREEN_W, PhoneModel.SCREEN_H, wide, high), near(this.coverSideways, PhoneModel.SCREEN_H, PhoneModel.SCREEN_W, wide, high) / smaller(1.0F));
      place(this.usual, Way.USUAL, 0.0F, 0.0F, turned, zoom, side, this.near);

      // Kept in the picture. Where the usual place is over an edge already (a very narrow window), that far is fine.
      float[] was = this.extent(this.usual, turned, side, wide, high);
      float inner = Math.min(was[0], lerp(zoom, lerp(turned, INNER, INNER_SIDEWAYS), -EDGE));
      float outer = Math.max(was[1], lerp(zoom, OUTER, EDGE));
      float low = Math.min(was[2], lerp(zoom, LOW, -EDGE));
      float top = Math.max(was[3], TOP);
      this.x = 0.0F;
      this.y = 0.0F;
      for (int i = 0; i < 48; i++) {
         place(this.body, w, this.x, this.y, turned, zoom, side, this.near);
         if (free < 0.001F) {
            break;
         }

         // How far it can go from here before an edge stops it.
         float[] e = this.extent(this.body, turned, side, wide, high);
         float depth = -this.body.m32() / free;
         float nx = this.x + allowed(w.x - this.x, (inner - e[0]) * wide * depth, (outer - e[1]) * wide * depth);
         // Too tall to leave room below: then down to the very edge.
         float bottom = e[3] - e[2] > top - low ? Math.max(Math.min(was[2], -EDGE), top - (e[3] - e[2])) : low;
         float ny = this.y + allowed(w.y - this.y, (bottom - e[2]) * high * depth, (top - e[3]) * high * depth);
         boolean there = Math.abs(nx - this.x) + Math.abs(ny - this.y) < 0.0002F;
         // Near an edge the phone's corner is closer than its middle and moves more: later steps are shorter.
         float step = i < 6 ? 1.0F : 0.5F;
         this.x += (nx - this.x) * step;
         this.y += (ny - this.y) * step;
         if (there) {
            break;
         }
      }

      this.phone.set(this.body);
      sideways(this.phone, turned);
      this.arm(turned, side, wide, high);
   }

   /** The step asked for, between the two limits; in the middle of them where the phone is bigger than the room. */
   private static float allowed(float step, float least, float most) {
      return least > most ? (least + most) * 0.5F : Math.max(least, Math.min(most, step));
   }

   private static void place(Matrix4f m, Way w, float x, float y, float turned, float zoom, int side, float near) {
      float free = 1.0F - zoom;
      float tx = (Tune.get("px", 0.47F) + x) * side * free;
      float ty = lerp(zoom, Tune.get("py", -0.05F) + y, 0.0F);
      float tz = lerp(zoom, Tune.get("pz", -0.68F), -NEAR);
      // Turn the screen to face the eye: the phone sits off to the side, so without this its edge shows and the
      // screen looks skewed. "face" 1 = square on to the eye, 0 = parallel to the view.
      float shift = -Tune.get("lx", 0.07F) * side * turned * free;
      float faceYaw = (float)Math.toDegrees(Math.atan2(tx + shift, -tz)) * Tune.get("face", 0.85F);
      float yaw = (Tune.get("pyaw", 8.0F) + w.turn) * side * free - faceYaw;
      float pitch = (Tune.get("ppitch", 0.0F) - w.lean) * free;
      float roll = (Tune.get("proll", 0.0F) - w.tilt) * side * free;
      m.translation(tx, ty, tz).rotateZ((float)Math.toRadians(roll)).rotateY((float)Math.toRadians(yaw)).rotateX((float)Math.toRadians(pitch));
      m.translate(shift, Tune.get("ly", -0.10F) * turned * free, 0.0F);
      m.scale(lerp(zoom, w.size, near));
   }

   /** Turn about the screen's middle, a quarter to the right (top goes right), and shrink a little since it is now wide. */
   private static void sideways(Matrix4f m, float turned) {
      if (turned > 0.0005F) {
         m.rotateZ((float)Math.toRadians(-90.0F * turned));
      }

      m.scale(MODEL_SCALE * smaller(turned));
   }

   private static float smaller(float turned) {
      return 1.0F - Tune.get("lsc", 0.12F) * turned;
   }

   /** How far the phone reaches in the picture: towards the other hand, outwards, down, up; the edges are -1 and 1. */
   private float[] extent(Matrix4f body, float turned, int side, float wide, float high) {
      Matrix4f m = new Matrix4f(body);
      sideways(m, turned);
      float[] e = {9.0F, -9.0F, 9.0F, -9.0F};
      Vector3f p = new Vector3f();
      for (int i = 0; i < 4; i++) {
         m.transformPosition(p.set((i & 1) == 0 ? -0.5F * PhoneModel.WIDTH : 0.5F * PhoneModel.WIDTH, (i & 2) == 0 ? -0.5F * PhoneModel.HEIGHT : 0.5F * PhoneModel.HEIGHT, 0.0F));
         float x = side * p.x / (-p.z * wide);
         float y = p.y / (-p.z * high);
         e[0] = Math.min(e[0], x);
         e[1] = Math.max(e[1], x);
         e[2] = Math.min(e[2], y);
         e[3] = Math.max(e[3], y);
      }

      return e;
   }

   // ------------------------------------------------------------ the arm

   /** Half the arm's thickness with its sleeve, and its ends, in the arm's own blocks. */
   private static final float HALF = 2.25F / 16.0F;
   private static final float SHOULDER = -2.25F / 16.0F;
   private static final float FINGERS = 10.25F / 16.0F;

   /** Where the palm lies on the phone's back, in the eye's view. */
   Vector3f grip() {
      return new Matrix4f(this.hand).mul(joint(this.side)).transformPosition(new Vector3f(-this.side / 16.0F, FINGERS - 3.0F / 16.0F, HALF));
   }

   /** How thick the hand is, as it is drawn. */
   float thick() {
      return 2.0F * HALF * this.hand.getScale(new Vector3f()).z;
   }

   /** From the arm's own place (its joint, along the arm) to where the game is asked to draw it. */
   static Matrix4f joint(int side) {
      return new Matrix4f().translation(-side * 5.0F / 16.0F, 2.0F / 16.0F, 0.0F).rotateZ(side * 0.1F);
   }

   /** One of the arm's eight corners; the arm is 4 wide, 1 dot off its joint. */
   static Vector3f corner(int side, boolean fingers, boolean outer, boolean front) {
      return new Vector3f((-side + (outer ? 2.25F : -2.25F)) / 16.0F, fingers ? FINGERS : SHOULDER, front ? HALF : -HALF);
   }

   private void arm(float turned, int side, float wide, float high) {
      // Where the hand has always been, seen from the phone: below it and behind it, with a gap between the two.
      Matrix4f old = this.usualHand.translation(lerp(turned, Tune.get("hx", 0.85F), Tune.get("lhx", 1.05F)) * side, lerp(turned, Tune.get("hy", -0.68F), Tune.get("lhy", -0.52F)), lerp(turned, Tune.get("hz", -0.36F), Tune.get("lhz", -0.36F)))
         .rotateZ((float)Math.toRadians(lerp(turned, Tune.get("hrz", 34.0F), Tune.get("lhrz", 34.0F)) * side))
         .rotateY((float)Math.toRadians(lerp(turned, Tune.get("hry", 0.0F), Tune.get("lhry", 0.0F)) * side))
         .rotateX((float)Math.toRadians(lerp(turned, Tune.get("hrx", 0.0F), Tune.get("lhrx", 0.0F))))
         .scale(Tune.get("hs", 1.0F));
      Matrix4f joint = joint(side);
      Matrix4f toPhone = new Matrix4f(old).mul(joint);
      // Drawn smaller and as much nearer to the eye it looks exactly the same, but now it touches the phone's back:
      // seen from the front nothing changes, and when the phone is turned no gap shows.
      Vector3f eye = new Matrix4f(this.usual).invert().transformPosition(new Vector3f());
      float front = -9.0F;
      for (int i = 0; i < 4; i++) {
         front = Math.max(front, toPhone.transformPosition(corner(side, (i & 1) == 0, (i & 2) == 0, true)).z);
      }

      float back = -0.5F * PhoneModel.THICK * MODEL_SCALE * smaller(turned) + 0.002F;
      float near = (eye.z - back) / (eye.z - front);
      Matrix4f hand = this.usualHandNear.translation(eye).scale(near).translate(-eye.x, -eye.y, -eye.z).mul(old);
      toPhone.set(hand).mul(joint);

      // The hand stays where it is on the phone; the wrist bends so that the arm still comes from where it came.
      Vector3f grip = toPhone.transformPosition(new Vector3f(-side / 16.0F, FINGERS - 3.0F / 16.0F, HALF));
      Vector3f shoulder = toPhone.transformPosition(new Vector3f(-side / 16.0F, SHOULDER, HALF));
      Vector3f along = new Vector3f(shoulder).sub(grip);
      Vector3f from = this.usual.transformPosition(new Vector3f(along).mul(FAR).add(grip));
      new Matrix4f(this.body).invert().transformPosition(from);
      double angle = Math.atan2(from.y - grip.y, from.x - grip.x) - Math.atan2(along.y, along.x);
      this.bend = Math.max(-MOST_BEND, Math.min(MOST_BEND, (float)Math.atan2(Math.sin(angle), Math.cos(angle))));

      // The finger tips stay behind the phone: where the turned hand would let them out, it reaches further in.
      // Counted along the phone's own edges, which are aslant while it is turning sideways.
      float shrink = MODEL_SCALE * smaller(turned) * 0.5F;
      float w = PhoneModel.WIDTH * shrink;
      float h = PhoneModel.HEIGHT * shrink;
      float aslant = (float)Math.toRadians(90.0F * turned);
      float left = 9.0F;
      float right = -9.0F;
      float lowest = 9.0F;
      float highest = -9.0F;
      for (int i = 0; i < 2; i++) {
         Vector3f p = toPhone.transformPosition(corner(side, true, i == 0, true)).sub(grip).rotateZ(this.bend).add(grip).rotateZ(aslant);
         left = Math.min(left, p.x);
         right = Math.max(right, p.x);
         lowest = Math.min(lowest, p.y);
         highest = Math.max(highest, p.y);
      }

      Vector3f held = new Vector3f(grip).rotateZ(aslant).add(inside(left, right, w - HIDDEN), inside(lowest, highest, h - HIDDEN), 0.0F);
      Vector3f way = new Vector3f(along).rotateZ(this.bend).normalize();
      Vector3f run = new Vector3f(way).rotateZ(aslant);
      // It also bends towards the eye, about the point where the arm meets the phone's edge: there it always touches.
      float edge = Math.max(0.0F, Math.min((run.x >= 0.0F ? w - held.x : w + held.x) / Math.max(1.0E-4F, Math.abs(run.x)), (run.y >= 0.0F ? h - held.y : h + held.y) / Math.max(1.0E-4F, Math.abs(run.y))));
      held.rotateZ(-aslant);
      this.rim.set(way).mul(edge).add(held);
      this.lift = Math.max(0.0F, Math.min(MOST_BEND, (float)Math.atan2(from.z - this.rim.z, Math.hypot(from.x - this.rim.x, from.y - this.rim.y))));
      Vector3f axis = new Vector3f(way).cross(0.0F, 0.0F, 1.0F).normalize();
      Matrix4f bent = new Matrix4f(this.body).translate(this.rim).rotate(this.lift, axis).translate(-this.rim.x, -this.rim.y, -this.rim.z)
         .translate(held).rotateZ(this.bend);

      // Long enough to end outside the picture, below it or beside it.
      Vector3f farther = bent.transformDirection(new Vector3f(along));
      float below = 0.0F;
      float beside = 0.0F;
      float down = farther.y - high * farther.z;
      float out = -side * farther.x - wide * farther.z;
      for (int i = 0; i < 4; i++) {
         Vector3f p = bent.transformPosition(toPhone.transformPosition(corner(side, false, (i & 1) == 0, (i & 2) == 0)).sub(grip));
         below = Math.max(below, longer(p.y - high * p.z, down));
         beside = Math.max(beside, longer(-side * p.x - wide * p.z, out));
      }

      float s = Math.min(below, beside);
      this.reach = 1.0F + s;
      along.normalize();
      Matrix4f stretch = new Matrix4f(
         1.0F + s * along.x * along.x, s * along.x * along.y, s * along.x * along.z, 0.0F,
         s * along.x * along.y, 1.0F + s * along.y * along.y, s * along.y * along.z, 0.0F,
         s * along.x * along.z, s * along.y * along.z, 1.0F + s * along.z * along.z, 0.0F,
         0.0F, 0.0F, 0.0F, 1.0F
      );
      this.hand.set(bent).mul(stretch).translate(-grip.x, -grip.y, -grip.z).mul(hand);
   }

   private float turned;
   private int side;

   /** Where an item one block tall goes that is held together with the phone: behind it, on the side of the other hand.
    *  out: how far its middle is from the phone's edge, in blocks of the item. */
   public Matrix4f beside(float out) {
      float shrink = MODEL_SCALE * smaller(this.turned);
      float half = lerp(this.turned, PhoneModel.WIDTH, PhoneModel.HEIGHT) * 0.5F * shrink;
      float tall = lerp(this.turned, PhoneModel.HEIGHT, PhoneModel.WIDTH) * 0.5F * shrink;
      float size = Tune.get("isize", 0.30F);
      Matrix4f m = new Matrix4f(this.body);
      m.translate(-this.side * (half + size * out), lerp(this.turned, -tall * Tune.get("ilow", 0.42F), 0.0F), -PhoneModel.THICK * 0.5F * shrink - Tune.get("iback", 0.01F));
      return m.rotateZ((float)Math.toRadians(Tune.get("iroll", 8.0F)) * this.side).scale(size);
   }

   /**
    * The arm, for a strap round the wrist, in the eye's view: its end, the way to the elbow and the way across it (three
    * numbers each), half its thickness, how far from its end the wrist is, just clear of the phone, and half its width.
    *
    * @param slim an arm three dots wide instead of four
    */
   public float[] wrist(boolean slim) {
      Matrix4f arm = new Matrix4f(this.hand).mul(joint(this.side));
      // Both kinds end at the same place next to the body; a slim one is one dot narrower on the outside.
      float middle = -this.side * (slim ? 0.5F : 1.0F) / 16.0F;
      Vector3f end = arm.transformPosition(new Vector3f(middle, FINGERS, 0.0F));
      Vector3f along = arm.transformPosition(new Vector3f(middle, SHOULDER, 0.0F)).sub(end).normalize();
      Vector3f across = arm.transformDirection(new Vector3f(1.0F, 0.0F, 0.0F));
      float thick = arm.transformDirection(new Vector3f(0.0F, 0.0F, HALF)).length();
      Vector3f edge = this.body.transformPosition(new Vector3f(this.rim)).sub(end);
      return new float[]{end.x, end.y, end.z, along.x, along.y, along.z, across.x, across.y, across.z, thick, Math.max(0.0F, edge.dot(along)) + thick * 0.55F,
         arm.transformDirection(new Vector3f((slim ? 1.75F : 2.25F) / 16.0F, 0.0F, 0.0F)).length()};
   }

   /** Where a shield one block tall goes: behind the arm that holds the phone, strapped to it below the phone. */
   public Matrix4f strapped(float raised) {
      Matrix4f arm = new Matrix4f(this.hand).mul(joint(this.side));
      Vector3f wrist = arm.transformPosition(new Vector3f(-this.side / 16.0F, FINGERS, 0.0F));
      Vector3f along = arm.transformPosition(new Vector3f(-this.side / 16.0F, SHOULDER, 0.0F)).sub(wrist).normalize();
      // The arm's thickness: across it nothing is stretched.
      float thick = arm.transformDirection(new Vector3f(0.0F, 0.0F, HALF)).length();
      Vector3f edge = this.body.transformPosition(new Vector3f(this.rim));
      Vector3f p = new Vector3f(along).mul(edge.sub(wrist).dot(along) + Tune.get("sdown", 0.06F)).add(wrist);
      // Raised it comes up behind the phone and is seen on both sides of it, far enough back for its handle.
      Vector3f middle = this.body.transformPosition(new Vector3f(-this.side * 0.05F, Tune.get("bup", 0.02F), -Tune.get("bback", 0.22F)));
      p.lerp(middle, raised);
      // It faces away from the eye along the arm; upright about as the phone is.
      Vector3f back = new Vector3f(p).normalize();
      back.sub(new Vector3f(along).mul(back.dot(along) * Tune.get("sflat", 0.6F))).normalize();
      Vector3f up = this.body.transformDirection(new Vector3f(0.0F, 1.0F, 0.0F)).normalize();
      up.sub(new Vector3f(back).mul(up.dot(back))).normalize();
      Vector3f right = new Vector3f(up).cross(new Vector3f(back).negate()).normalize();
      p.add(new Vector3f(back).mul(thick + Tune.get("sback", 0.015F)));
      return new Matrix4f(
         right.x, right.y, right.z, 0.0F,
         up.x, up.y, up.z, 0.0F,
         -back.x, -back.y, -back.z, 0.0F,
         p.x, p.y, p.z, 1.0F
      ).rotateZ((float)Math.toRadians(Tune.get("sroll", 14.0F)) * -this.side * (1.0F - raised)).scale(Tune.get("ssize", 0.8F) * (1.0F + 0.6F * raised));
   }

   /** The shift that brings a stretch between -most and most. */
   private static float inside(float from, float to, float most) {
      return to - from > most * 2.0F ? -(from + to) * 0.5F : (from < -most ? -most - from : (to > most ? most - to : 0.0F));
   }

   /** How much of the arm's length has to be added until this corner is just past an edge. */
   private static float longer(float inside, float change) {
      float over = inside + 0.03F;
      return over <= 0.0F ? 0.0F : (change < -0.001F ? over / -change : 50.0F);
   }
}
