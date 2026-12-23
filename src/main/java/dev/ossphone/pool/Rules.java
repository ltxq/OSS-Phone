package dev.ossphone.pool;

import java.util.ArrayList;
import java.util.List;

/** What a shot is worth in the games other than eight-ball. Both phones judge every shot, so it only looks at the table. */
final class Rules {
   static final int WHITE = 1;
   static final int NOTHING = 2;
   static final int WRONG = 3;
   static final int CUSHION = 4;
   static final int OTHER_CUE = 6;
   static final int WRONG_POT = 7;

   /** What the one who plays must do. {@code colour}: in snooker, after a red. */
   record Want(Mode mode, Game.Kind own, boolean colour) {
   }

   /** @param points for the one who played; given: for the other one */
   record Call(int foul, int points, int given, boolean again, boolean wins) {
   }

   private Rules() {
   }

   /** Snooker: what a ball counts. */
   static int value(int n) {
      return n <= 6 ? 1 : n - 5;
   }

   /** Snooker: where a colour belongs. */
   static double[] spot(int n) {
      double x = Table.W / 2;
      return switch (n) {
         case 7 -> new double[]{x + 62.0, Table.LINE};
         case 8 -> new double[]{x - 62.0, Table.LINE};
         case 9 -> new double[]{x, Table.LINE};
         case 10 -> new double[]{x, Table.H / 2};
         case 11 -> new double[]{x, Table.H * 0.25};
         default -> new double[]{x, Table.H * 0.09};
      };
   }

   /** The balls that may be hit first; those in {@code back} count as still there. */
   static List<Ball> legal(Want w, List<Ball> balls, List<Integer> back) {
      if (w.mode == Mode.EIGHT) {
         return Game.legal(balls, w.own);
      }

      List<Ball> there = new ArrayList<>();
      for (Ball b : balls) {
         if (b.n != 0 && (!b.out || back.contains(b.n))) {
            there.add(b);
         }
      }

      switch (w.mode) {
         case NINE -> {
            return there.isEmpty() ? there : there.subList(0, 1);
         }
         case SNOOKER -> {
            List<Ball> reds = there.stream().filter(b -> b.n <= 6).toList();
            if (w.colour) {
               return there.stream().filter(b -> b.n > 6).toList();
            }

            return !reds.isEmpty() ? reds : there.isEmpty() ? there : there.subList(0, 1);
         }
         case FOUR -> {
            return there.stream().filter(b -> b.n > 1).toList();
         }
         default -> {
            return there;
         }
      }
   }

   static Call judge(Want w, List<Ball> balls, Table.Shot e) {
      boolean white = e.potted.contains(0);
      List<Ball> legal = legal(w, balls, e.potted);
      boolean right = legal.stream().anyMatch(b -> b.n == e.first);
      List<Integer> in = e.potted.stream().filter(n -> n != 0).toList();
      switch (w.mode) {
         case NINE -> {
            int foul = white ? WHITE : e.first < 0 ? NOTHING : !right ? WRONG : !e.rail && in.isEmpty() ? CUSHION : 0;
            return new Call(foul, 0, 0, foul == 0 && !in.isEmpty(), foul == 0 && in.contains(9));
         }
         case SPEED -> {
            boolean empty = balls.stream().allMatch(b -> b.n == 0 || b.out);
            return new Call(white ? WHITE : e.first < 0 ? NOTHING : 0, 0, 0, true, empty);
         }
         case SNOOKER -> {
            boolean red = !w.colour && !legal.isEmpty() && legal.get(0).n <= 6;
            int on = red || legal.isEmpty() ? 1 : w.colour ? 4 : value(legal.get(0).n);
            boolean fine = in.stream().allMatch(n -> red ? n <= 6 : n == e.first);
            int foul = white ? WHITE : e.first < 0 ? NOTHING : !right ? WRONG : !fine ? WRONG_POT : 0;
            if (foul != 0) {
               int most = Math.max(4, Math.max(on, e.first < 1 ? 0 : value(e.first)));
               for (int n : in) {
                  most = Math.max(most, value(n));
               }

               return new Call(foul, 0, most, false, false);
            }

            int points = in.stream().mapToInt(Rules::value).sum();
            return new Call(0, points, 0, points > 0, false);
         }
         case FOUR -> {
            int foul = (e.touched & 2) != 0 ? OTHER_CUE : e.touched == 0 ? NOTHING : 0;
            boolean point = foul == 0 && (e.touched & 12) == 12;
            return new Call(foul, point ? 1 : foul != 0 ? -1 : 0, 0, point, false);
         }
         default -> {
            boolean point = e.touched == 6 && e.before >= 3;
            return new Call(0, point ? 1 : 0, 0, point, false);
         }
      }
   }
}
