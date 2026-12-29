package dev.ossphone.cases;

import java.util.ArrayList;
import java.util.List;

/**
 * A loop of beads on a cord. Each bead is a point that is pulled down and held at its distance to the next, in steps of
 * 1/120 of a second or less, a whole number of them a picture, or it would tremble; once it hangs still nothing is counted until something moves it. Millimetres.
 */
public final class Strap {
   private static final float STEP = 1.0F / 120.0F;
   private static final int MOST = 190;

   /** A bead as it hangs: {@code of}: which one of the player's own string, or -1. */
   record Hung(String shape, int color, float r, float half, String mark, int of) {
   }

   /** What is around the strap. */
   interface Room {
      /** So much of this picture's time is over (0 to 1): things go on moving. */
      void time(float t);

      /** Moves the bead at {@code i} out of the things there are; true if it lies on the arm. */
      boolean keepOut(float[] p, int i, float r);

      /** Decorating: both sides next to each other, to be seen. */
      boolean flat();
   }

   /** Round the wrist: how long all of it is, how long each end, and where round the wrist the player's beads begin. */
   record Wear(double total, double reach, double start) {
   }

   int n;
   List<Hung> beads = List.of();
   float[] p = new float[0];
   private float[] before = new float[0];
   /** Those that lie on the arm. */
   private boolean[] lies = new boolean[0];
   private boolean wears;
   /** Beads and cord are so many times their size: seen from some steps away. */
   float grown = 1.0F;
   /** Heavy beads round a wrist that sticks out of a fist: slower, and held together more often, or they would never rest. */
   boolean calm;
   /** 0: it swings as it likes, 1: it goes along with the hand and hardly swings. */
   float stiff;
   private float left;
   private float was = STEP;
   private float still;
   boolean awake = true;
   boolean fresh;
   /** Changes whenever a bead moved. */
   int moved;

   private static float half(Beads.Shape s, float r) {
      return s.half() * r;
   }

   private static void add(List<Hung> to, String shape, int color, float r, String mark, int of) {
      Beads.Shape s = shape == null ? Beads.GAP : Beads.SHAPES.get(shape);
      to.add(new Hung(shape, color, r, half(s, r), mark, of));
   }

   private static double length(List<Hung> l) {
      double sum = 0.0;
      for (Hung h : l) {
         sum += h.half() * 2.0;
      }

      return sum;
   }

   /** @param soft the new beads take their places along the old line, so that the strap does not jump */
   void make(Look look, Wear wear, boolean soft) {
      List<Hung> old = this.beads;
      this.wears = wear != null;
      float[] was = this.p;
      boolean keep = soft && this.n > 3 && !this.fresh;
      float z = look.beadSize * this.grown;
      double total = wear != null ? wear.total() : look.length * 2.0;
      List<Hung> out = new ArrayList<>();
      if (look.strap.equals("own") && look.own != null) {
         own(look, wear, total, z, out);
      } else if (Beads.STRAPS.containsKey(look.strap)) {
         ready(look, wear, total, z, out);
      }

      this.beads = List.copyOf(out);
      this.n = out.size();
      this.p = new float[this.n * 3];
      this.before = new float[this.n * 3];
      this.lies = new boolean[this.n];
      this.fresh = true;
      this.moved++;
      this.wake();
      if (keep && this.n > 0) {
         this.fresh = false;
         double[] o = places(old);
         double[] k = places(this.beads);
         int j = 0;
         for (int i = 0; i < k.length; i++) {
            while (j < o.length - 2 && o[j + 1] < k[i]) {
               j++;
            }

            double u = Math.max(0.0, Math.min(1.0, (k[i] - o[j]) / Math.max(1.0E-9, o[j + 1] - o[j])));
            for (int c = 0; c < 3; c++) {
               this.p[i * 3 + c] = this.before[i * 3 + c] = (float)(was[j * 3 + c] * (1.0 - u) + was[j * 3 + 3 + c] * u);
            }
         }
      }
   }

   private static double[] places(List<Hung> l) {
      double all = length(l);
      double[] at = new double[l.size()];
      double s = 0.0;
      for (int i = 0; i < at.length; i++) {
         at[i] = (s + l.get(i).half()) / all;
         s += l.get(i).half() * 2.0;
      }

      return at;
   }

   private void own(Look look, Wear wear, double total, float z, List<Hung> out) {
      List<Hung> list = new ArrayList<>();
      for (Look.Bead b : look.own) {
         add(list, b.shape, b.color, Beads.SHAPES.get(b.shape).r() * b.size * z, b.mark, list.size());
      }

      double one = length(list);
      int count = list.size();
      if (count > 0 && look.repeat && one < total * 0.52) {
         // Down from the ring on both sides alike, so that a word reads the same way twice.
         double l = 0.0;
         for (int k = 0; l < total * 0.5 && out.size() < MOST / 2; k++) {
            out.add(list.get(k % count));
            l += list.get(k % count).half() * 2.0;
         }

         for (int k = out.size() - 1; k >= 0; k--) {
            out.add(out.get(k));
         }
      } else if (count > 0 && look.repeat) {
         double l = 0.0;
         for (int k = 0; (l < total || k < count) && out.size() < MOST; k++) {
            out.add(list.get(k % count));
            l += list.get(k % count).half() * 2.0;
         }
      } else {
         double gap = half(Beads.GAP, Beads.GAP.r() * this.grown) * 2.0;
         int all = Math.max(2, Math.min(MOST - count, (int)Math.round((total - one) / gap)));
         // Worn, they lie on the side one sees.
         int first = wear != null ? Math.max(1, Math.min(all - 1, (int)Math.round((wear.reach() + wear.start()) / gap))) : all / 2;
         for (int k = 0; k < all; k++) {
            if (k == first) {
               out.addAll(list);
            }

            add(out, null, look.cord, Beads.GAP.r() * this.grown, "", -1);
         }
      }
   }

   private static void ready(Look look, Wear wear, double total, float z, List<Hung> out) {
      Beads.Kind kind = Beads.STRAPS.get(look.strap);
      boolean rope = look.strap.equals("rope");
      if (look.strap.equals("name")) {
         // Down one side: a few beads, the name, then beads all the way round.
         List<String> text = Look.letters(look.name.toUpperCase(java.util.Locale.ROOT));
         int lead = wear != null ? Math.max(3, (int)Math.round((total * 0.5 - text.size() * 8.4 * z) / 2.0 / (7.4 * z))) : 2;
         for (int k = 0; k < Math.min(60, lead); k++) {
            add(out, "ball", look.cols[1], 3.7F * z, "", -1);
         }

         if (!text.isEmpty()) {
            add(out, "disc", look.cols[2], 3.2F * z, "", -1);
            for (String c : text) {
               add(out, "cube", look.cols[0], 4.2F * z, c, -1);
            }

            add(out, "disc", look.cols[2], 3.2F * z, "", -1);
         }
      }

      double l = length(out);
      for (int k = 0; l < total && out.size() < MOST; k++) {
         Beads.Step s = kind.steps().get(k % kind.steps().size());
         float r = s.r() * z;
         if (rope) {
            out.add(new Hung("ball", look.cols[s.color()], r, r * 0.86F, "", -1));
         } else {
            add(out, s.shape(), look.cols[s.color()], r, "", -1);
         }

         l += out.get(out.size() - 1).half() * 2.0;
      }
   }

   /** From the ring to where the first bead begins. */
   static float reach() {
      return 2.2F;
   }

   void clear() {
      this.n = 0;
      this.beads = List.of();
   }

   void wake() {
      this.awake = true;
      this.still = 0.0F;
   }

   void put(int k, double x, double y, double z) {
      this.p[k * 3] = this.before[k * 3] = (float)x;
      this.p[k * 3 + 1] = this.before[k * 3 + 1] = (float)y;
      this.p[k * 3 + 2] = this.before[k * 3 + 2] = (float)z;
   }

   /** One picture further. a0, a1: where the cord goes through the ring, before and now. False if it rests. */
   boolean step(float dt, double[] a0, double[] a1, Room room) {
      int n = this.n;
      if (n == 0) {
         return false;
      }

      float[] p = this.p;
      float[] o = this.before;
      if (this.fresh) {
         this.fresh = false;
         this.moved++;
         for (int k = 0; k < n; k++) {
            int u = Math.min(k, n - 1 - k);
            this.put(k, a1[0] + (k < n / 2 ? -4 : 4), a1[1] - 6.0 - u * this.beads.get(k).half() * 1.9, a1[2]);
         }
      }

      if (Math.abs(a1[0] - a0[0]) + Math.abs(a1[1] - a0[1]) + Math.abs(a1[2] - a0[2]) > 0.02) {
         this.wake();
      }

      if (!this.awake) {
         return false;
      }

      this.left = Math.min(this.left + dt, STEP * 5.0F);
      int steps = this.left < 1.0F / 260.0F ? 0 : (int)Math.ceil(this.left / STEP - 0.01F);
      float h = steps == 0 ? STEP : this.left / steps;
      this.left = steps == 0 ? this.left : 0.0F;
      float part = h / STEP;
      float most = 0.0F;
      // On the arm hangs a longer string with all its weight on one edge: lighter, and pulled together more often.
      float fall = (this.wears ? -3800.0F * Math.min(1.0F, 70.0F / n) : -7000.0F) * h * h;
      boolean calm = this.calm && this.wears;
      int rounds = calm ? 27 : this.wears ? 15 : 9;
      float keeps = (float)Math.pow(calm ? 0.965F : 0.986F, part);
      float rubs = 1.0F - (float)Math.pow(calm ? 0.4F : 0.7F, part);
      float follows = 1.0F - (float)Math.exp(-40.0F * this.stiff * this.stiff * h);
      float fast = 9.0F * part;
      float[] goes = new float[3];
      for (int c = 0; c < 3 && steps > 0; c++) {
         goes[c] = (float)(a1[c] - a0[c]) / steps * follows;
      }

      float sx = 0.0F;
      float sy = 0.0F;
      float sz = 0.0F;
      if (steps > 0) {
         sx = Math.max(-this.mostSway, Math.min(this.mostSway, this.swayX / steps));
         sy = Math.max(-this.mostSway, Math.min(this.mostSway, this.swayY / steps));
         sz = Math.max(-this.mostSway, Math.min(this.mostSway, this.swayZ / steps));
         this.swayX = this.swayY = this.swayZ = 0.0F;
      }

      for (int s = 1; s <= steps; s++) {
         float t = (float)s / steps;
         float ax = (float)(a0[0] + (a1[0] - a0[0]) * t);
         float ay = (float)(a0[1] + (a1[1] - a0[1]) * t);
         float az = (float)(a0[2] + (a1[2] - a0[2]) * t);
         room.time(t);
         float drag = keeps * (1.0F - follows) * h / this.was;
         this.was = h;
         for (int k = 0; k < n * 3; k++) {
            float v = (p[k] - o[k]) * drag + goes[k % 3];
            o[k] = p[k];
            p[k] += Math.max(-fast, Math.min(fast, v));
         }

         for (int k = 1; k < n * 3; k += 3) {
            p[k] += fall;
         }

         if (sx != 0.0F || sy != 0.0F || sz != 0.0F) {
            for (int k = 0; k < n * 3; k += 3) {
               p[k] += sx;
               o[k] += sx;
               p[k + 1] += sy;
               o[k + 1] += sy;
               p[k + 2] += sz;
               o[k + 2] += sz;
            }
         }

         for (int it = 0; it < rounds; it++) {
            this.tie(0, ax, ay, az);
            this.tie(n - 1, ax, ay, az);
            if ((it & 1) != 0) {
               for (int k = n - 2; k >= 0; k--) {
                  this.link(k, k + 1);
               }
            } else {
               for (int k = 0; k < n - 1; k++) {
                  this.link(k, k + 1);
               }
            }

            if (it % 3 == 0) {
               this.within(ax, ay, az);
            }

            for (int k = 0; k < n - 2; k++) {
               this.apart(k, k + 2, (this.half(k) + this.half(k + 1) * 2.0F + this.half(k + 2)) * (this.wears ? 0.8F : 0.8F + 0.12F * this.stiff));
            }

            for (int k = 0, j = n - 1; k < j - 2; k++, j--) {
               this.apart(k, j, Math.min((this.r(k) + this.r(j)) * 1.1F, (k + 1) * this.r(k) * 2.0F));
            }

            if (it % 3 == 2) {
               for (int k = 0; k < n; k++) {
                  this.lies[k] = room.keepOut(p, k * 3, this.r(k));
               }
            }
         }

         for (int k = 0; k < n * 3; k++) {
            if (this.lies[k / 3]) {
               // Skin is not smooth: what lies on it slides, but slower and slower.
               o[k] += (p[k] - o[k]) * rubs;
            }
         }

         if (room.flat()) {
            for (int k = 2; k < n * 3; k += 3) {
               p[k] += (az - p[k]) * 0.03F;
            }
         }

         for (int k = 0; k < n * 3; k++) {
            most = Math.max(most, Math.abs(p[k] - o[k]));
         }
      }

      if (steps > 0) {
         this.moved++;
         if (!(most < 1000.0F)) {
            // Something went wrong with the numbers: hang it up anew.
            this.fresh = true;
         }

         this.still = most < (calm ? 0.16F : 0.045F) * part ? this.still + steps * part : 0.0F;
         if (this.still > 40) {
            this.awake = false;
         }
      }

      return true;
   }

   private float half(int k) {
      return this.beads.get(k).half();
   }

   private float r(int k) {
      return this.beads.get(k).r();
   }

   private void tie(int k, float ax, float ay, float az) {
      float[] p = this.p;
      int i = k * 3;
      float x = p[i] - ax;
      float y = p[i + 1] - ay;
      float z = p[i + 2] - az;
      float d = (float)Math.sqrt(x * x + y * y + z * z);
      float f = (this.half(k) + 2.2F) / (d < 1.0E-4F ? 1.0F : d);
      p[i] = ax + x * f;
      p[i + 1] = ay + y * f;
      p[i + 2] = az + z * f;
   }

   private void link(int a, int b) {
      this.push(a, b, this.half(a) + this.half(b), 0.5F, false);
   }

   /** None is farther from the ring than the cord is long: or a long string would stretch like rubber. */
   private void within(float ax, float ay, float az) {
      float[] p = this.p;
      for (int side = 0; side < 2; side++) {
         float far = 2.2F;
         for (int u = 0; u < (this.n + 1) / 2; u++) {
            int k = side == 0 ? u : this.n - 1 - u;
            far += this.half(k);
            float x = p[k * 3] - ax;
            float y = p[k * 3 + 1] - ay;
            float z = p[k * 3 + 2] - az;
            float d = x * x + y * y + z * z;
            if (d > far * far) {
               float f = far / (float)Math.sqrt(d);
               p[k * 3] = ax + x * f;
               p[k * 3 + 1] = ay + y * f;
               p[k * 3 + 2] = az + z * f;
            }

            far += this.half(k);
         }
      }
   }

   private void apart(int a, int b, float r) {
      this.push(a, b, r, 0.35F, true);
   }

   private void push(int a, int b, float r, float by, boolean onlyOut) {
      float[] p = this.p;
      int i = a * 3;
      int j = b * 3;
      float x = p[j] - p[i];
      float y = p[j + 1] - p[i + 1];
      float z = p[j + 2] - p[i + 2];
      float d = Math.max(1.0E-4F, (float)Math.sqrt(x * x + y * y + z * z));
      if (onlyOut && d >= r) {
         return;
      }

      float f = (d - r) / d * by;
      p[i] += x * f;
      p[i + 1] += y * f;
      p[i + 2] += z * f;
      p[j] -= x * f;
      p[j + 1] -= y * f;
      p[j + 2] -= z * f;
   }

   private float swayX;
   private float swayY;
   private float swayZ;
   private float mostSway;

   /** The world moves by so much; no more than {@code most} at once, or beads would jump through the arm. */
   void sway(float x, float y, float z, float most) {
      float feels = 1.0F - 0.9F * this.stiff;
      this.swayX += x * feels;
      this.swayY += y * feels;
      this.swayZ += z * feels;
      this.mostSway = most;
      this.wake();
   }

   /** Everything is somewhere else now, but hangs there as it did: a turn and a shift, 16 numbers, column by column. */
   void carry(double[] m) {
      for (int k = 0; k < this.n * 3; k += 3) {
         Stage.carried(m, this.p, k);
         Stage.carried(m, this.before, k);
      }

      this.moved++;
   }

   void shift(float x, float y, float z) {
      for (int k = 0; k < this.n * 3; k += 3) {
         this.p[k] += x;
         this.before[k] += x;
         this.p[k + 1] += y;
         this.before[k + 1] += y;
         this.p[k + 2] += z;
         this.before[k + 2] += z;
      }

      this.moved++;
      this.wake();
   }
}
