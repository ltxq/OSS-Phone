package dev.ossphone.sport;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;

/** Archery: twelve arrows in four rounds, each with a trick of its own, and a wind that grows. The sight is set for the distance. */
public final class Archery extends Match {
   public static final double[] FAR = {30.0, 40.0, 50.0, 60.0};
   public static final int EACH = 3;
   /** Of the target: its radius and the height of its middle. */
   public static final double FACE = 0.61;
   public static final double MIDDLE = 1.35;
   public static final double EYE = 1.62;
   private static final double FAST = 58.0;
   private static final double G = 9.81;
   private static final double STEP = 1.0 / 240.0;
   /** How long it takes to draw the bow, and how long the arms stay calm. */
   public static final double DRAW = 0.85;
   public static final double CALM = 2.2;
   /** One breath: in the pause after it the hand is still. */
   private static final double BREATH = 1.9;

   /** What makes a round hard. */
   public enum Trick {
      STILL("Hold your breath"), RAIL("Moving target"), SWING("Swinging target"), MILL("The windmill");

      public final String label;

      Trick(String label) {
         this.label = label;
      }
   }

   // The golden apple beside the target, there for the last arrow of each round.
   public static final double APPLE_X = -1.55;
   public static final double APPLE = 0.075;
   public static final int GOLD = 15;
   // The windmill stands before the target, its middle to the right of it.
   public static final double MILL_X = 1.55;
   public static final double MILL_Y = 1.6;
   public static final double MILL_NEAR = 3.2;
   public static final double BLADE = 2.35;
   public static final double BLADE_WIDE = 0.26;

   public enum Phase { AIM, FLY, SHOW }

   /** An arrow: in the target, from its middle; with {@link #GOLD} points in the apple; or not {@code stuck}, on the ground at x. Metres. */
   public record Hit(int who, double x, double y, int points, boolean stuck) {
   }

   public Phase phase = Phase.AIM;
   private int turn;
   private final int[] shot = new int[2];
   private final int[][] points = new int[2][FAR.length * EACH];
   public final List<Hit> hits = new ArrayList<>();
   /** To the right is more, in metres a second. */
   public double wind;
   private double steady;
   private double gust;
   /** Goes on while somebody aims or an arrow flies: where the target is hangs on it. */
   public double clock;
   private double sent;
   /** 1 the arrow hit a blade, 2 the apple. */
   private int met;
   public double t;
   // The bow: how far it is drawn, for how long, and where it points, in metres on the target.
   public double drawn;
   public double held;
   public boolean drawing;
   public double aimX;
   public double aimY;
   // The arrow in the air.
   public double x;
   public double y;
   public double z;
   public double vx;
   public double vy;
   public double vz;
   private double left;
   private Hit result;
   private double[] plan;
   private double wait;
   private int end;

   Archery(Rival rival, int level, String friend, boolean first, long seed) {
      super(Sport.ARCHERY, rival, level, friend, first, seed);
      this.turn = rival == Rival.FRIEND && !first ? 1 : 0;
      this.blow();
   }

   @Override
   public int turn() {
      return this.turn;
   }

   public int round() {
      return this.end;
   }

   public double far() {
      return FAR[this.end];
   }

   public int[] points(int who) {
      return this.points[who];
   }

   public int shots(int who) {
      return this.shot[who];
   }

   /** The same wind for both, and on both phones. */
   private void blow() {
      java.util.Random r = new java.util.Random(this.seed * 31L + this.shot[this.turn] * 7919L);
      double most = new double[]{1.5, 2.4, 3.2, 4.4}[this.end];
      this.steady = (r.nextDouble() * 2.0 - 1.0) * most;
      this.gust = (0.25 + r.nextDouble() * 0.35) * most * (this.end == 0 ? 0.0 : 1.0);
      this.blowing();
   }

   private void blowing() {
      this.wind = Math.round((this.steady + this.gust * Math.sin(this.clock * 0.8 + this.steady) * (0.7 + 0.3 * Math.sin(this.clock * 2.1))) * 10.0) / 10.0;
   }

   public Trick trick() {
      return Trick.values()[this.end];
   }

   /** Where the target is at that time: to the right of the middle and above it. */
   public double[] target(double when) {
      switch (this.trick()) {
         case RAIL -> {
            return new double[]{1.2 * Math.sin(when * 0.95), 0.0};
         }
         case SWING -> {
            double a = 0.46 * Math.sin(when * 1.35);
            return new double[]{ROPE * Math.sin(a), ROPE * (1.0 - Math.cos(a))};
         }
         default -> {
            return new double[2];
         }
      }
   }

   public static final double ROPE = 2.5;

   public double apple(double when) {
      return MIDDLE + 0.35 + 0.28 * Math.sin(when * 1.7);
   }

   /** The last arrow of a round may go for the apple. */
   public boolean golden() {
      return (this.practice ? this.tries : this.shot[this.turn] - (this.phase == Phase.SHOW ? 1 : 0)) % EACH == EACH - 1;
   }

   private int tries;

   /** How far round the blades are. */
   public double mill(double when) {
      return when * 0.85;
   }

   /** Whether a blade is there just then. */
   private boolean blade(double x, double y, double when) {
      double dx = x - MILL_X;
      double dy = y - MILL_Y;
      for (int i = 0; i < 4; i++) {
         double a = this.mill(when) + i * Math.PI / 2.0;
         double along = dx * Math.cos(a) + dy * Math.sin(a);
         double beside = -dx * Math.sin(a) + dy * Math.cos(a);
         if (along > 0.0 && along < BLADE && Math.abs(beside) < BLADE_WIDE) {
            return true;
         }
      }

      return false;
   }

   // ------------------------------------------------------------ the bow

   /** 0 between two breaths, when the hand is still; 1 in the middle of one. */
   public double breath() {
      return 0.5 - 0.5 * Math.cos((this.held - DRAW * 0.6) * Math.PI * 2.0 / BREATH);
   }

   /** The hand moves with the breath, and trembles when the bow is held for long. */
   public double[] sway() {
      double tired = clamp((this.held - CALM) / 2.2, 0.0, 1.0);
      double a = (0.018 + 0.12 * this.breath() + 0.26 * tired) * this.far() / 45.0;
      double s = this.held;
      return new double[]{a * (Math.sin(s * 1.9) * 0.7 + Math.sin(s * 4.7 + 1.0) * 0.4), a * (Math.sin(s * 2.4 + 2.0) * 0.7 + Math.sin(s * 5.3) * 0.4)};
   }

   /** The player begins to draw; the bow points somewhere near the target. */
   public void grip() {
      if (this.phase == Phase.AIM && this.turn == 0 && !this.over && !this.drawing) {
         this.drawing = true;
         this.drawn = 0.0;
         this.held = 0.0;
         this.aimX = this.random.nextGaussian() * 0.45;
         this.aimY = -0.35 - this.random.nextDouble() * 0.5;
         this.happen("draw", 0.0, EYE, 0.0, 0.5);
      }
   }

   public void aim(double dx, double dy) {
      if (this.drawing) {
         this.aimX = clamp(this.aimX + dx, -2.6, 2.6);
         this.aimY = clamp(this.aimY + dy, -1.3, 2.2);
      }
   }

   /** Lets go. A bow that is hardly drawn is put down again. */
   public void loose() {
      if (!this.drawing) {
         return;
      }

      this.drawing = false;
      if (this.drawn < 0.45) {
         this.drawn = 0.0;
         return;
      }

      double[] s = this.sway();
      this.shoot(this.aimX + s[0], this.aimY + s[1], this.drawn, null);
   }

   private void shoot(double ax, double ay, double power, Hit known) {
      double when = this.clock;
      this.launch(ax, ay, power);
      this.result = known;
      if (known == null) {
         double[] was = {this.x, this.y, this.z, this.vx, this.vy, this.vz};
         while (this.fly()) {
         }

         this.result = this.landed();
         this.x = was[0];
         this.y = was[1];
         this.z = was[2];
         this.vx = was[3];
         this.vy = was[4];
         this.vz = was[5];
         this.clock = when;
      }

      if (this.turn == 0) {
         JsonObject o = new JsonObject();
         o.addProperty("x", ax);
         o.addProperty("y", ay);
         o.addProperty("f", power);
         o.addProperty("hx", this.result.x);
         o.addProperty("hy", this.result.y);
         o.addProperty("p", this.result.points);
         o.addProperty("in", this.result.stuck);
         o.addProperty("at", when);
         o.addProperty("w", this.wind);
         o.addProperty("m", this.met);
         this.out.accept(o);
      }

      this.phase = Phase.FLY;
      this.t = 0.0;
      this.left = 0.0;
      this.happen("shoot", 0.0, EYE, 0.0, power);
   }

   /** The sight is set so that in still air a fully drawn bow hits where it points. */
   private void launch(double ax, double ay, double power) {
      double d = this.far();
      double v = FAST * (0.55 + 0.45 * power);
      double time = d / FAST;
      this.x = 0.0;
      this.y = EYE;
      this.z = 0.0;
      this.met = 0;
      this.vz = v;
      this.vx = ax / d * v;
      this.vy = ((MIDDLE + ay - EYE) / time + 0.5 * G * time) / FAST * v;
   }

   /** False when it has arrived somewhere. */
   private boolean fly() {
      this.clock += STEP;
      this.vy -= G * STEP;
      this.vx += this.wind * 0.24 * STEP;
      this.x += this.vx * STEP;
      this.y += this.vy * STEP;
      this.z += this.vz * STEP;
      double before = this.z - this.vz * STEP;
      double mill = this.far() - MILL_NEAR;
      if (this.trick() == Trick.MILL && this.z >= mill && before < mill && this.blade(this.x, this.y, this.clock)) {
         this.met = 1;
         return false;
      }

      if (this.z >= this.far() && before < this.far()) {
         if (this.golden() && Math.hypot(this.x - APPLE_X, this.y - this.apple(this.clock)) <= APPLE) {
            this.met = 2;
            return false;
         }

         double[] t = this.target(this.clock);
         if (Math.hypot(this.x - t[0], this.y - MIDDLE - t[1]) <= FACE) {
            return false;
         }
      }

      return this.y > 0.03 && this.z < this.far() + 25.0;
   }

   private Hit landed() {
      if (this.met == 2) {
         return new Hit(this.turn, this.x, this.y, GOLD, true);
      }

      double[] t = this.target(this.clock);
      double x = this.x - t[0];
      double y = this.y - MIDDLE - t[1];
      double d = Math.hypot(x, y);
      boolean in = this.met == 0 && d <= FACE && this.z < this.far() + 1.0;
      return in ? new Hit(this.turn, x, y, Math.max(1, 10 - (int)(d / (FACE / 10.0))), true) : new Hit(this.turn, this.x, this.met == 1 ? -1.0 : 0.0, 0, false);
   }

   // ------------------------------------------------------------ time

   @Override
   public void receive(JsonObject o) {
      for (int i = 0; i < 4000 && (this.phase != Phase.AIM || this.turn != 1 || this.plan != null) && !this.over; i++) {
         this.tick(0.05);
      }

      this.plan = new double[]{o.get("x").getAsDouble(), o.get("y").getAsDouble(), clamp(o.get("f").getAsDouble(), 0.4, 1.0)};
      this.sent = clamp(o.get("at").getAsDouble(), 0.0, 1.0E6);
      this.sentWind = clamp(o.get("w").getAsDouble(), -9.0, 9.0);
      this.sentMet = o.get("m").getAsInt();
      this.theirs = new Hit(1, o.get("hx").getAsDouble(), o.get("hy").getAsDouble(), (int)clamp(o.get("p").getAsInt(), 0, GOLD), o.get("in").getAsBoolean());
      this.wait = 1.3;
      this.clock = this.sent - this.wait;
   }

   private Hit theirs;
   private double sentWind;
   private int sentMet;
   private boolean greedy;

   private void think() {
      double off = new double[]{0.3, 0.17, 0.095}[this.level] * (0.6 + this.far() / 75.0);
      this.greedy = this.golden() && this.random.nextDouble() < new double[]{0.15, 0.3, 0.55}[this.level];
      this.plan = new double[]{this.random.nextGaussian() * off, this.random.nextGaussian() * off, 1.0};
      this.theirs = null;
      this.wait = 2.3 + this.random.nextDouble() * 1.2;
   }

   /** The bot leads the target and leans into the wind, as far as it understands them. */
   private double[] aimed() {
      double time = this.far() / FAST;
      double knows = new double[]{0.35, 0.78, 0.97}[this.level];
      double when = this.clock + time * knows;
      double[] t = this.target(when);
      double x = this.greedy ? APPLE_X : t[0];
      double y = this.greedy ? this.apple(when) - MIDDLE : t[1];
      double k = this.greedy ? 0.6 : 1.0;
      return new double[]{x - 0.5 * this.wind * 0.24 * time * time * knows + this.plan[0] * k, y + this.plan[1] * k};
   }

   /** Whether a blade would be in the way of an arrow shot now. */
   private boolean blocked(double[] a) {
      double time = (this.far() - MILL_NEAR) / FAST;
      return this.trick() == Trick.MILL && this.blade(a[0] * 0.95, MIDDLE + a[1] + 0.3, this.clock + time);
   }

   @Override
   public void tick(double dt) {
      this.t += dt;
      if (this.over) {
         return;
      }

      switch (this.phase) {
         case AIM -> {
            this.clock += dt;
            this.blowing();
            if (this.drawing) {
               this.drawn = Math.min(1.0, this.drawn + dt / DRAW);
               this.held += dt;
            }

            if (this.turn == 1) {
               if (this.plan == null && this.rival == Rival.BOT) {
                  this.think();
               }

               if (this.plan != null) {
                  this.wait -= dt;
                  this.drawn = clamp(1.0 - (this.wait - 0.3) / 0.8, 0.0, 1.0);
                  if (this.wait <= 0.0) {
                     double[] p = this.plan;
                     if (this.theirs == null) {
                        double[] a = this.aimed();
                        // It waits for the blade to pass; the weakest one does not look.
                        if (this.level > 0 && this.wait > -2.5 && this.blocked(a)) {
                           return;
                        }

                        p = new double[]{a[0], a[1], p[2]};
                     } else {
                        this.clock = this.sent;
                        this.wind = this.sentWind;
                     }

                     this.plan = null;
                     this.drawn = 0.0;
                     this.shoot(p[0], p[1], p[2], this.theirs);
                  }
               }
            }
         }
         case FLY -> {
            this.left += dt;
            boolean on = true;
            while (this.left >= STEP && on) {
               this.left -= STEP;
               on = this.fly();
            }

            if (!on) {
               if (this.theirs != null && this.turn == 1) {
                  this.met = this.sentMet;
               }

               this.hits.add(this.result);
               if (!this.practice) {
                  this.points[this.turn][this.shot[this.turn]] = this.result.points;
               }

               this.shot[this.turn] += this.practice ? 0 : 1;
               this.phase = Phase.SHOW;
               this.t = 0.0;
               this.drawn = 0.0;
               this.happen(this.met == 2 ? "apple" : this.met == 1 ? "blocked" : this.result.stuck ? "hit" : "miss", this.x, this.y, this.z, this.result.points);
            }
         }
         case SHOW -> {
            if (this.t > 1.9) {
               this.next();
            }
         }
      }
   }

   public Hit last() {
      return this.result;
   }

   private void next() {
      this.phase = Phase.AIM;
      this.t = 0.0;
      this.aimX = 0.0;
      this.aimY = 0.0;
      this.held = 0.0;
      if (this.practice) {
         // Three at each, round and round.
         this.tries++;
         if (this.tries % EACH == 0) {
            this.end = (this.end + 1) % FAR.length;
            this.hits.clear();
            this.happen("far", 0.0, 0.0, this.far(), 1.0);
         }

         this.blow();
         return;
      }

      if (this.players() == 2) {
         this.turn = 1 - this.turn;
      }

      int n = this.shot[this.turn];
      if (n >= FAR.length * EACH) {
         this.end();
         return;
      }

      if (n / EACH != this.end) {
         this.end = n / EACH;
         this.hits.clear();
         this.happen("far", 0.0, 0.0, this.far(), 1.0);
      }

      this.blow();
   }

   @Override
   public int score(int who) {
      int s = 0;
      for (int p : this.points[who]) {
         s += p;
      }

      return s;
   }

   /** For a lesson: this distance and this wind. */
   void drill(int end, double wind) {
      this.end = end;
      this.wind = wind;
      this.hits.clear();
      this.phase = Phase.AIM;
      this.t = 0.0;
      this.aimX = 0.0;
      this.aimY = 0.0;
   }
}
