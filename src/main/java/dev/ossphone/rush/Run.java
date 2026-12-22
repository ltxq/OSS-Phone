package dev.ossphone.rush;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.Random;

/** The rules of one run: three lanes, what stands in them, jumping, sliding and crashing. Knows nothing of drawing. */
public final class Run {
   public static final float LANE = 2.1F;
   /** Height of a train's roof. */
   public static final float ROOF = 2.3F;
   public static final float RAMP = 3.4F;
   public static final float BEAM_LOW = 1.15F;
   public static final float BEAM_HIGH = 2.7F;
   public static final float FENCE = 0.95F;
   /** How far ahead the track is made. */
   private static final double AHEAD = 120.0;
   private static final double STEP = 1.0 / 120.0;
   /** Seconds without anything in the way after a portal. */
   private static final double CALM = 2.4;
   private static final double GRAVITY = 36.0;
   private static final double JUMP = 11.2;
   private static final double BOOTS_JUMP = 14.6;
   /** How high the elytra carries. */
   public static final double FLIGHT = 5.0;
   private static final double SLIDE = 0.62;
   /** Getting up again: no new slide before that. One asked for a little too early is kept and comes right after. */
   private static final double UP = 0.3;
   private static final double KEPT = 0.4;
   private static final double SIDE_SPEED = 19.0;
   private static final double TRAIN_HALF = 0.95;
   private static final double BODY_HALF = 0.28;

   public enum Kind { TRAIN, FENCE, BEAM }

   /** What just happened, for sounds and flashes. */
   public enum Event { COIN, JUMP, SLIDE, LAND, BUMP, CRASH, POWER, SAVED, PLACE, TRAIN }

   public static final class Pickup {
      public final Power power;
      public final int lane;
      public final double z;
      boolean taken;

      Pickup(Power power, int lane, double z) {
         this.power = power;
         this.lane = lane;
         this.z = z;
      }
   }

   /** Something in a lane. A train that comes closer reaches {@code z} just when the player does. */
   public static final class Thing {
      public final Kind kind;
      public final int lane;
      public final double z;
      public final double length;
      public final boolean ramp;
      public final double coming;
      public final int look;

      Thing(Kind kind, int lane, double z, double length, boolean ramp, double coming, int look) {
         this.kind = kind;
         this.lane = lane;
         this.z = z;
         this.length = length;
         this.ramp = ramp;
         this.coming = coming;
         this.look = look;
      }

      public double front(double playerZ) {
         return this.z + (this.z - playerZ) * this.coming;
      }
   }

   public static final class Coin {
      public double x;
      public double y;
      public double z;
      public boolean taken;
      /** Drawn by the magnet: it does not stop any more. */
      private boolean pulled;

      Coin(int lane, double y, double z) {
         this.x = lane * LANE;
         this.y = y;
         this.z = z;
      }
   }

   public final List<Thing> things = new ArrayList<>();
   public final List<Coin> coins = new ArrayList<>();
   public final List<Pickup> pickups = new ArrayList<>();
   public final Queue<Event> events = new ArrayDeque<>();
   public double x;
   public double y;
   public double z;
   public int lane;
   /** Totems at hand. */
   public int totems;
   public int powers;
   /** The last thing picked up. */
   public Power got;
   private double points;
   private final int[] levels;
   /** Seconds left of each power; the elytra goes by distance. */
   private final double[] remaining = new double[Power.values().length];
   private double flightFrom;
   private double flightTo = -1.0;
   private boolean flying;
   private Place place = Place.RAVINE;
   private double heardTrain;
   public int collected;
   public boolean over;
   /** Seconds left of sliding. */
   public double sliding;
   /** Seconds since the last bump against the side of a train. */
   public double sinceBump = 99.0;
   public double time;
   /** How far the legs have swung, in radians: half a turn is one step. */
   public double stride;
   private double vy;
   private boolean grounded = true;
   private int cameFrom;
   private double left;
   private double jumpWanted;
   /** Pressed down hard in the air: slides on touching the ground. */
   private boolean slideWanted;
   private double slideAsked;
   /** Seconds until the next slide can start, counted from the end of the last one. */
   private double rising;
   private final Random random;
   private double nextZ = 34.0;
   private int safe;
   private final double[] busy = new double[3];
   private double nextPickup = 110.0;
   /** Stretches of track that have to stay empty: from, to. */
   private final List<double[]> empty = new ArrayList<>();
   /** The lane that can be run through at each stretch, for tests: z from, lane, kind in the way (or -1). */
   final List<double[]> way = new ArrayList<>();

   public Run(long seed) {
      this(seed, new int[Power.values().length], 0);
   }

   /** @param levels how far each power was improved in the shop; totems: taken along from the start */
   public Run(long seed, int[] levels, int totems) {
      this.random = new Random(seed);
      this.levels = levels;
      this.totems = totems;
      this.extend();
   }

   public static double speed(double z) {
      return 10.0 + 11.0 * Math.min(1.0, Math.max(0.0, z) / 1800.0);
   }

   public boolean grounded() {
      return this.grounded;
   }

   public double rising() {
      return this.vy;
   }

   /** How high the roof of a train is at a point, or 0 for the ground. */
   public double ground(double x, double z) {
      double high = 0.0;
      for (Thing t : this.things) {
         double front = t.front(this.z);
         if (t.kind == Kind.TRAIN && z >= front && z <= front + t.length && Math.abs(x - t.lane * LANE) < 1.0) {
            high = t.ramp ? ROOF * Math.min(1.0, (z - front) / RAMP) : ROOF;
         }
      }

      return high;
   }

   public int score() {
      return (int)this.points;
   }

   public boolean flying() {
      return this.flying;
   }

   /** How much is left of a power, 1 to 0. */
   public float left(Power p) {
      if (p == Power.ELYTRA) {
         return this.flying ? (float)((this.flightTo - this.z) / (this.flightTo - this.flightFrom)) : 0.0F;
      }

      return p == Power.TOTEM ? 0.0F : (float)Math.max(0.0, this.remaining[p.ordinal()] / p.seconds(this.levels[p.ordinal()]));
   }

   private boolean has(Power p) {
      return this.remaining[p.ordinal()] > 0.0;
   }

   // ------------------------------------------------------------ what the player does

   public void side(int by) {
      int to = Math.max(-1, Math.min(1, this.lane + by));
      if (to != this.lane && !this.over) {
         this.cameFrom = this.lane;
         this.lane = to;
      }
   }

   public void jump() {
      this.jumpWanted = 0.16;
      this.slideWanted = false;
      this.slideAsked = 0.0;
   }

   public void slide() {
      this.jumpWanted = 0.0;
      if (this.flying) {
         return;
      }

      this.slideAsked = KEPT;
      if (!this.grounded && !this.slideWanted) {
         this.vy = Math.min(this.vy, -22.0);
         this.slideWanted = true;
      }
   }

   private void sink() {
      this.sliding = SLIDE;
      this.rising = UP;
      this.slideAsked = 0.0;
      this.events.add(Event.SLIDE);
   }

   // ------------------------------------------------------------ time

   public void advance(double seconds) {
      this.left += Math.min(seconds, 0.1);
      while (this.left >= STEP && !this.over) {
         this.left -= STEP;
         this.step();
      }

      this.extend();
      this.things.removeIf(t -> t.front(this.z) + t.length < this.z - 14.0);
      this.coins.removeIf(c -> c.taken || c.z < this.z - 10.0);
      this.pickups.removeIf(p -> p.taken || p.z < this.z - 10.0);
      this.empty.removeIf(e -> e[1] < this.z - 50.0);
   }

   private void step() {
      this.time += STEP;
      this.sinceBump += STEP;
      this.jumpWanted -= STEP;
      if (this.sliding > 0.0) {
         this.sliding = Math.max(0.0, this.sliding - STEP);
      } else {
         this.rising -= STEP;
      }

      this.slideAsked -= STEP;
      double wasX = this.x;
      double to = this.lane * LANE;
      // Off at once, and gently into the new lane.
      double move = Math.min(SIDE_SPEED, 5.0 + Math.abs(to - this.x) * 13.0) * STEP;
      this.x = Math.abs(to - this.x) <= move ? to : this.x + Math.signum(to - this.x) * move;
      double forward = speed(this.z) * STEP;
      this.z += forward;
      if (this.grounded && this.sliding <= 0.0) {
         this.stride += (9.0 + speed(this.z) * 0.42) * STEP;
      }

      this.points += this.has(Power.DOUBLE) ? forward * 2.0 : forward;
      for (int i = 0; i < this.remaining.length; i++) {
         this.remaining[i] = Math.max(0.0, this.remaining[i] - STEP);
      }

      Place now = Place.at(this.z);
      if (now != this.place) {
         this.place = now;
         this.events.add(Event.PLACE);
      }

      if (this.flying) {
         this.fly();
         this.gather();
         return;
      }

      if (this.jumpWanted > 0.0 && this.grounded) {
         this.vy = this.has(Power.BOOTS) ? BOOTS_JUMP : JUMP;
         this.events.add(Event.JUMP);
         this.grounded = false;
         this.jumpWanted = 0.0;
         this.sliding = 0.0;
      }

      if (this.slideAsked > 0.0 && this.grounded && this.sliding <= 0.0 && this.rising <= 0.0) {
         this.sink();
      }

      this.vy -= GRAVITY * STEP;
      this.y += this.vy * STEP;
      double floor = 0.0;
      for (Thing t : this.things) {
         double front = t.front(this.z);
         double middle = t.lane * LANE;
         if (t.kind == Kind.TRAIN) {
            if (t.coming > 0.0 && front > this.z && front < this.z + 45.0 && this.z > this.heardTrain) {
               this.heardTrain = this.z + 30.0;
               this.events.add(Event.TRAIN);
            }

            if (this.z < front || this.z > front + t.length || Math.abs(this.x - middle) >= TRAIN_HALF + BODY_HALF) {
               continue;
            }

            double top = t.ramp ? ROOF * Math.min(1.0, (this.z - front) / RAMP) : ROOF;
            if (this.y >= top - 0.45) {
               floor = Math.max(floor, top);
            } else if (Math.abs(wasX - middle) >= TRAIN_HALF + BODY_HALF && this.z - front > 0.5) {
               // Ran into its side: back to where they came from, once.
               if (this.sinceBump < 4.0) {
                  this.crash();
                  return;
               }

               this.events.add(Event.BUMP);
               this.sinceBump = 0.0;
               this.x = wasX;
               this.lane = this.cameFrom;
            } else {
               this.crash();
               return;
            }
         } else if (Math.abs(this.z - front) < 0.3 && Math.abs(this.x - middle) < 1.05) {
            boolean hit = t.kind == Kind.FENCE ? this.y < FENCE - 0.12 : this.y < BEAM_HIGH && this.y + (this.sliding > 0.0 ? 0.8 : 1.75) > BEAM_LOW;
            if (hit) {
               this.crash();
               return;
            }
         }
      }

      if (this.y <= floor) {
         if (!this.grounded) {
            this.events.add(Event.LAND);
         }

         this.y = floor;
         this.vy = 0.0;
         this.grounded = true;
         if (this.slideWanted) {
            this.slideWanted = false;
            this.slideAsked = KEPT;
         }
      } else if (this.y > floor + 0.12) {
         this.grounded = false;
      } else if (this.grounded) {
         // Down a small step or slope: stay on it.
         this.y = floor;
         this.vy = 0.0;
      }

      this.gather();
   }

   private void crash() {
      if (this.totems == 0) {
         this.over = true;
         this.events.add(Event.CRASH);
         return;
      }

      // The totem breaks, whatever was in the way is gone, and the run goes on with a hop.
      this.totems--;
      this.clear(this.z - 1.0, this.z + speed(this.z) * 1.6 + 6.0);
      this.vy = 9.0;
      this.grounded = false;
      this.sliding = 0.0;
      this.sinceBump = 99.0;
      this.events.add(Event.SAVED);
   }

   /** Takes away what the player would meet between two points, and lets nothing new be put there. */
   private void clear(double from, double to) {
      this.things.removeIf(t -> t.z + t.length > from && t.z < to || t.front(this.z) + t.length > from && t.front(this.z) < Math.min(to, this.z + 8.0));
      this.empty.add(new double[]{from, to});
   }

   private void fly() {
      double left = this.flightTo - this.z;
      this.y += (FLIGHT - this.y) * Math.min(1.0, STEP * 6.0);
      this.vy = 0.0;
      this.grounded = false;
      if (left <= 0.0) {
         this.flying = false;
      }
   }

   private void take(Pickup p) {
      p.taken = true;
      this.got = p.power;
      this.powers++;
      this.events.add(Event.POWER);
      switch (p.power) {
         case TOTEM -> this.totems = Math.min(3, this.totems + 1);
         case ELYTRA -> {
            this.flying = true;
            this.sliding = 0.0;
            this.flightFrom = this.z;
            this.flightTo = this.z + speed(this.z) * Power.ELYTRA.seconds(this.levels[Power.ELYTRA.ordinal()]);
            // Room to come down, and gold on the way.
            this.clear(this.flightTo - 2.0, this.flightTo + speed(this.flightTo) * 1.4);
            int l = this.lane;
            int n = 0;
            for (double at = this.z + speed(this.z); at < this.flightTo - 3.0; at += 2.0) {
               if (++n % 9 == 0) {
                  l = l == 0 ? (this.random.nextBoolean() ? 1 : -1) : 0;
                  at += speed(this.z) * 0.3;
               }

               this.coins.add(new Coin(l, FLIGHT + 0.3, at));
            }
         }
         default -> this.remaining[p.power.ordinal()] = p.power.seconds(this.levels[p.power.ordinal()]);
      }
   }

   private void gather() {
      boolean magnet = this.has(Power.MAGNET);
      double pull = (speed(this.z) + 14.0) * STEP;
      for (Coin c : this.coins) {
         if (c.taken) {
            continue;
         }

         if (c.pulled || magnet && c.z - this.z < 11.0 && c.z > this.z - 2.0) {
            c.pulled = true;
            double dx = this.x - c.x;
            double dy = this.y + 1.0 - c.y;
            double dz = this.z - c.z;
            double far = Math.max(0.01, Math.sqrt(dx * dx + dy * dy + dz * dz));
            double k = Math.min(1.0, pull / far);
            c.x += dx * k;
            c.y += dy * k;
            c.z += dz * k;
         }

         if (Math.abs(c.z - this.z) < 0.6 && Math.abs(c.x - this.x) < 0.9 && c.y > this.y - 0.7 && c.y < this.y + 2.1) {
            c.taken = true;
            this.collected++;
            this.points += this.has(Power.DOUBLE) ? 20.0 : 10.0;
            this.events.add(Event.COIN);
         }
      }

      for (Pickup p : this.pickups) {
         if (!p.taken && Math.abs(p.z - this.z) < 0.7 && Math.abs(p.lane * LANE - this.x) < 0.95 && this.y < 2.2) {
            this.take(p);
         }
      }
   }

   // ------------------------------------------------------------ the track

   /** Stretches with one lane that is always open, and room between them to change lanes. */
   private void extend() {
      while (this.nextZ < this.z + AHEAD) {
         double start = this.nextZ;
         double pace = speed(start);
         double length = 9.0 + this.random.nextInt(3) * 4.0;
         double jumpTo = this.blocked(start, start + length);
         if (jumpTo > start) {
            this.nextZ = jumpTo;
            continue;
         }

         this.safe = Math.max(-1, Math.min(1, this.safe + this.random.nextInt(3) - 1));
         Kind inWay = null;
         for (int l = -1; l <= 1; l++) {
            boolean free = this.busy[l + 1] <= start;
            if (l == this.safe) {
               double middle = start + length * 0.5;
               int pick = this.random.nextInt(10);
               if (free && start > 60.0 && pick < 6) {
                  inWay = pick < 3 ? Kind.FENCE : Kind.BEAM;
                  this.things.add(new Thing(inWay, l, middle, 0.3, false, 0.0, 0));
               }

               if (this.random.nextInt(3) > 0) {
                  // Over a fence the coins show how to jump it.
                  double reach = pace * JUMP / GRAVITY;
                  for (int i = -3; i <= 3; i++) {
                     double at = i * 1.5;
                     double h = inWay == Kind.FENCE ? 1.7 * Math.max(0.0, 1.0 - at * at / (reach * reach)) : 0.0;
                     this.coins.add(new Coin(l, 0.7 + h, middle + at));
                  }
               }
            } else if (free) {
               int pick = this.random.nextInt(20);
               if (pick < 6) {
                  this.things.add(new Thing(Kind.TRAIN, l, start, length, false, 0.0, this.random.nextInt(3)));
               } else if (pick < 10) {
                  this.things.add(new Thing(Kind.TRAIN, l, start, length, true, 0.0, this.random.nextInt(3)));
                  for (double at = RAMP + 1.0; at < length - 0.5; at += 1.5) {
                     this.coins.add(new Coin(l, ROOF + 0.7, start + at));
                  }
               } else if (pick < 14 && start > 120.0) {
                  double coming = 0.6;
                  this.things.add(new Thing(Kind.TRAIN, l, start, length + 4.0, false, coming, 3));
                  // It drives over everything behind it that is close enough to be seen.
                  this.busy[l + 1] = start + length + 4.0 + AHEAD * coming;
               } else if (pick < 17) {
                  this.things.add(new Thing(this.random.nextBoolean() ? Kind.FENCE : Kind.BEAM, l, start + length * 0.5, 0.3, false, 0.0, 0));
               }
            }
         }

         if (start > this.nextPickup) {
            // In the open lane, just before what stands there.
            this.pickups.add(new Pickup(this.power(), this.safe, start - 1.0));
            this.nextPickup = start + 130.0 + this.random.nextInt(90);
         }

         this.way.add(new double[]{start, this.safe, inWay == null ? -1 : inWay.ordinal(), length});
         this.nextZ = start + length + 3.0 + pace * 0.6;
      }
   }

   private Power power() {
      int pick = this.random.nextInt(100);
      return pick < 28 ? Power.MAGNET : (pick < 52 ? Power.BOOTS : (pick < 76 ? Power.DOUBLE : (pick < 92 ? Power.ELYTRA : Power.TOTEM)));
   }

   /** Where the track may go on, if something between two points has to stay empty: portals and landings. */
   private double blocked(double from, double to) {
      // Nobody can see through a portal: behind it the way is clear for a moment, to look around.
      double portal = Place.end(from - 80.0);
      double calm = speed(portal) * CALM;
      if (to > portal - 8.0 && from < portal + calm) {
         return portal + calm;
      }

      for (double[] e : this.empty) {
         if (to > e[0] && from < e[1]) {
            return e[1];
         }
      }

      return from;
   }
}
