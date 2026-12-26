package dev.ossphone.pool;

import dev.ossphone.os.Lang;
import java.util.ArrayList;
import java.util.List;

/** What the coach has to say, step by step: some of it only to read, some to be tried on the table. */
public final class Lesson {
   /** READ: a tap goes on. The rest is done by playing. */
   private enum Goal { READ, AIM, POT, BACK, PLACE, RULE }

   /** @param lay number, x and y of every ball on the table, or null to leave it */
   private record Step(String text, Goal goal, double[] lay, double aim, boolean colour) {
   }

   private static final String[] PRAISE = {"Nice!", "Just like that!", "Perfect!", "You've got it!"};
   private static final String[] AGAIN = {"Almost! Once more.", "So close. Try again.", "Not yet. You'll get it."};
   private static final double UP = -Math.PI / 2;

   public final Mode mode;
   private final List<Step> steps = new ArrayList<>();
   private int at;
   private String extra;
   private boolean passed;
   private boolean over;
   private double placeX;
   private double placeY;
   /** When the coach last began to speak, on the game's clock. */
   public double spokeAt;
   private int spoken;

   private Lesson(Mode mode) {
      this.mode = mode;
   }

   private Lesson read(String text, double... lay) {
      this.steps.add(new Step(text, Goal.READ, lay.length == 0 ? null : lay, UP, false));
      return this;
   }

   private Lesson step(Goal goal, double aim, String text, double... lay) {
      this.steps.add(new Step(text, goal, lay, aim, false));
      return this;
   }

   /** Aiming, shooting, spin and the rest that is the same in every game. */
   public static Lesson basics() {
      double x = 290.0;
      return new Lesson(Mode.EIGHT)
         .read("Hi, I'm Chalky! I sit on the edge of the table and know every trick. Tap me to begin.", 0, x, 560, 1, x, 330)
         .step(Goal.AIM, UP + 0.5, "Drag around the white ball to aim. Turn the line until it meets the yellow ball.", 0, x, 560, 1, x, 330)
         .step(Goal.POT, Math.atan2(-185.6, 49.9), "Now pull the bar on the left down and let go. Pot the yellow ball in the corner!", 0, 283, 420, 1, 338, 212)
         .step(Goal.BACK, UP, "Tap the white dot at the lower right and move the red point down. Then shoot: the white ball comes back.", 0, x, 480, 2, x, 330)
         .step(Goal.PLACE, UP, "After a foul the ball is in your hand. Drag the white ball itself to another place.", 0, x, 600, 3, 300, 300)
         .read("That's all you need! Slide to a game you like. Each one has its own 'How to play', and I'll be there.");
   }

   /** The rules of one game. */
   public static Lesson of(Mode mode) {
      Lesson l = new Lesson(mode);
      switch (mode) {
         case EIGHT -> l.read("8-Ball: one of you plays the solid balls, the other one the striped ones. The first ball that drops decides.", 0, 280, 600, 1, 220, 300, 2, 330, 380, 9, 300, 250, 10, 250, 420, 8, 300, 330)
            .step(Goal.RULE, UP, "Say you play solids. Hit one of yours first, and pot it.", 0, 283, 420, 1, 338, 212, 9, 230, 500, 8, 220, 300)
            .read("When all of yours are gone, the black 8 wins the game. Pot it too early and you lose!");
         case NINE -> l.read("9-Ball: always hit the lowest number first. Whatever drops after that is fine.", 0, 280, 600, 1, 300, 420, 5, 230, 300, 9, 340, 200)
            .step(Goal.RULE, UP, "The 1 is the lowest. Hit it first and pot it.", 0, 283, 420, 1, 338, 212, 9, 220, 420, 4, 250, 560)
            .read("Pot the 9 with a fair shot, even right at the start, and you win at once.");
         case SPEED -> l.read("Speed Run: only you and the clock. Pot every ball, in any order.", 0, 280, 600, 1, 300, 420, 2, 230, 300, 3, 340, 250)
            .read("The clock starts with your first shot. The white ball in a pocket, or no ball hit, costs 10 seconds. Beat your best!");
         case SNOOKER -> {
            double[] lay = {0, 283, 420, 1, 338, 212, 7, 258, 588, 8, 134, 588, 9, 196, 588, 10, 196, 392, 11, 196, 196, 12, 196, 70};
            l.read("Snooker: pot a red for 1 point, then any colour, then a red again.", lay)
               .step(Goal.RULE, UP, "First a red. Pot it in the corner!", lay);
            l.steps.add(new Step("Now a colour. Try the blue one: it is worth 5.", Goal.RULE, new double[]{0, 240, 455, 7, 258, 588, 8, 134, 588, 9, 196, 588, 10, 330, 420, 11, 196, 196, 12, 196, 70}, -0.9, true));
            l.read("Colours come back while there are reds. At the end they go one by one: yellow 2, green 3, brown 4, blue 5, pink 6, black 7. Most points win.");
         }
         case FOUR -> l.read("Four-Ball has no pockets. One white or yellow ball is yours, and there are two red ones.", 0, 290, 600, 1, 220, 180, 2, 330, 400, 3, 270, 300)
            .step(Goal.RULE, UP, "Hit both red balls with one shot. Aim at the edge of the first one.", 0, 290, 600, 1, 200, 640, 2, 296, 440, 3, 240, 300)
            .read("Both reds make a point and you go on. Touch the other player's ball and you lose one. Five points win.");
         case THREE -> l.read("Three-Cushion is the art of it: touch both other balls, but meet three cushions before the second one.", 0, 290, 600, 1, 220, 180, 2, 330, 400)
            .step(Goal.AIM, UP + 0.4, "First you need a ball to start from. Turn the line until it meets the red one.", 0, 290, 600, 1, 220, 180, 2, 330, 400)
            .read("Hit it thin, hard and with spin, and let the ball run around the table. Three points win. Even I don't get them all!");
      }

      return l;
   }

   public String text() {
      return this.extra != null ? this.extra : this.steps.get(this.at).text;
   }

   public int step() {
      return this.at;
   }

   public int steps() {
      return this.steps.size();
   }

   /** A tap goes on. */
   public boolean waits() {
      return this.passed || this.steps.get(this.at).goal == Goal.READ;
   }

   /** Everything has been said. */
   public boolean over() {
      return this.over;
   }

   /** The coach is happy. */
   public boolean glad() {
      return this.passed;
   }

   int hash() {
      return this.at * 31 + this.spoken * 977 + (this.passed ? 7 : 0) + (this.over ? 3 : 0);
   }

   private void speak(Game g, String extra) {
      this.extra = extra;
      this.spokeAt = g.clock;
      this.spoken++;
   }

   /** Lays the balls for this step. */
   void set(Game g) {
      Step s = this.steps.get(this.at);
      g.broken = true;
      g.phase = Game.Phase.AIM;
      if (s.lay != null) {
         g.clear();
         for (int i = 0; i < s.lay.length; i += 3) {
            g.balls.get((int)s.lay[i]).put(s.lay[i + 1], s.lay[i + 2]);
         }
      }

      g.hand = s.goal == Goal.PLACE;
      g.colour = s.colour;
      g.prepare();
      g.aim = s.aim;
      this.placeX = g.balls.get(0).x;
      this.placeY = g.balls.get(0).y;
      if (this.extra == null) {
         this.speak(g, null);
      }
   }

   /** The player tapped the coach. */
   public void tap(Game g) {
      if (!this.waits() || g.phase != Game.Phase.AIM) {
         return;
      }

      if (this.at + 1 >= this.steps.size()) {
         this.over = true;
         return;
      }

      this.at++;
      this.passed = false;
      this.extra = null;
      this.set(g);
   }

   /** Only what this step is about can be done. */
   public boolean mayShoot() {
      Goal o = this.steps.get(this.at).goal;
      return !this.passed && (o == Goal.POT || o == Goal.BACK || o == Goal.RULE);
   }

   /** What the player should look at: 0 nothing, 1 the line, 2 the bar on the left, 3 where the cue hits, 4 the white ball. */
   public int hint(Game g) {
      return this.passed || g.phase != Game.Phase.AIM ? 0 : switch (this.steps.get(this.at).goal) {
         case READ -> 0;
         case AIM -> 1;
         case POT, RULE -> 2;
         case BACK -> g.spinY > -0.3 ? 3 : 2;
         case PLACE -> 4;
      };
   }

   /** Looked at while the player aims and places. */
   public void watch(Game g, int aimedAt, boolean held) {
      Step s = this.steps.get(this.at);
      if (this.passed || held || g.phase != Game.Phase.AIM) {
         return;
      }

      Ball white = g.balls.get(0);
      if (s.goal == Goal.AIM && aimedAt > 0 && g.allowed(g.balls.get(aimedAt)) || s.goal == Goal.PLACE && Math.hypot(white.x - this.placeX, white.y - this.placeY) > 45.0) {
         this.pass(g);
      }
   }

   private void pass(Game g) {
      this.passed = true;
      g.hand = false;
      g.ears.hear(Table.Sound.WIN, 1.0);
      this.speak(g, Lang.t(PRAISE[this.at % PRAISE.length]) + " " + Lang.t("Tap me to go on."));
   }

   /** The balls have come to rest. */
   void judge(Game g, Table.Shot e) {
      Step s = this.steps.get(this.at);
      boolean good = switch (s.goal) {
         case POT -> !e.potted.isEmpty() && !e.potted.contains(0);
         case BACK -> e.first > 0 && !e.potted.contains(0) && g.balls.get(0).y > s.lay[2] - 115.0;
         case RULE -> this.mode == Mode.EIGHT ? e.first > 0 && e.first < 8 && e.potted.contains(1) && !e.potted.contains(0) : Rules.judge(new Rules.Want(this.mode, null, s.colour), g.balls, e).again();
         default -> false;
      };
      g.balls.forEach(Ball::stop);
      if (good) {
         g.prepare();
         this.pass(g);
      } else {
         this.speak(g, AGAIN[(this.spoken & 0xFFFF) % AGAIN.length] + " " + s.text);
         this.set(g);
      }
   }
}
