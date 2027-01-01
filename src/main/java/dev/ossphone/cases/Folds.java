package dev.ossphone.cases;

import dev.ossphone.os.Motion;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** What moves in the panel of a decorating window: parts that fold open and shut, and the thing just picked, which bounces. */
public final class Folds {
   private static final double SECONDS = 0.26;
   private static final double POP = 0.5;
   private final Set<String> open = new HashSet<>();
   private final Map<String, Double> at = new HashMap<>();
   private String picked = "";
   private double since = POP;

   public void turn(String id) {
      if (!this.open.remove(id)) {
         this.open.add(id);
      }

      this.at.putIfAbsent(id, this.open.contains(id) ? 0.0 : 1.0);
   }

   private float show = -1.0F;

   /** What was just opened is brought up: {@code at} is how far down in the panel it begins. */
   public void show(String id, float at) {
      this.show = this.open.contains(id) ? Math.max(0.0F, at - 8.0F) : -1.0F;
   }

   /** The hand on the wheel knows better. */
   public void stay() {
      this.show = -1.0F;
   }

   /** Where the panel is scrolled to next. */
   public float scroll(float now, float longest, double dt) {
      if (this.show < 0.0F) {
         return now;
      }

      float to = Math.min(this.show, Math.max(0.0F, longest));
      float next = to <= now ? now : now + (to - now) * (1.0F - (float)Math.exp(-dt * 11.0));
      if (this.at.isEmpty() && to - next < 0.5F) {
         this.show = -1.0F;
         return Math.max(now, to);
      }

      return next;
   }

   /** 0 shut to 1 open. */
   public float part(String id) {
      Double t = this.at.get(id);
      return Motion.ease(t == null ? this.open.contains(id) ? 1.0 : 0.0 : t);
   }

   public void pick(String id) {
      this.picked = id;
      this.since = 0.0;
   }

   /** How large it is drawn: a little flat at first, then past its size and back. */
   public float pop(String id) {
      return !id.equals(this.picked) || this.since >= POP ? 1.0F : 0.8F + 0.2F * Motion.settle(this.since / POP);
   }

   /** True as long as something moves. */
   public boolean frame(double dt) {
      boolean moves = this.since < POP || !this.at.isEmpty() || this.show >= 0.0F;
      this.since = Math.min(POP, this.since + dt);
      this.at.replaceAll((id, t) -> t + (this.open.contains(id) ? dt : -dt) / SECONDS);
      this.at.entrySet().removeIf(e -> e.getValue() <= 0.0 && !this.open.contains(e.getKey()) || e.getValue() >= 1.0 && this.open.contains(e.getKey()));
      return moves;
   }
}
