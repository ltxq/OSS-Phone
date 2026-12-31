package dev.ossphone.sport;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.ossphone.OssConfig;
import dev.ossphone.kart.Kart;
import dev.ossphone.kart.Race;
import dev.ossphone.kart.Track;
import java.util.List;

/**
 * Three laps in a kart: against five bots, against one's own best lap, or with a friend and four bots. With a friend
 * every phone drives its own kart and tells the other ten times a second where it is; the phone of whoever asked drives
 * the bots as well. It starts once both have painted the circuit, and both watches run from there.
 */
public final class Karts extends Match {
   private static final double SEND = 0.1;
   /** So long after the first of the two the other one may take. */
   private static final double WAIT = 45.0;
   /** The best laps as they were driven, until the game is closed. */
   @SuppressWarnings("unchecked")
   private static final List<float[]>[] GHOSTS = new List[Track.Place.values().length];

   public Track.Place place = Track.Place.BAY;
   public Kart.Model model = Kart.Model.ACE;
   /** Null until it can begin. */
   public Race race;
   private Kart.Model theirs;
   private boolean said;
   private boolean told;
   private double sent;

   Karts(Rival rival, int level, String friend, boolean first, long seed) {
      super(Sport.KARTS, rival, level, friend, first, seed);
   }

   public void on(Track.Place place, Kart.Model model) {
      this.place = place;
      this.model = model;
   }

   @Override
   public void tick(double dt) {
      Track track = Track.of(this.place);
      if (this.race == null) {
         if (!track.ready()) {
            return;
         }

         if (this.rival == Rival.FRIEND) {
            if (!this.said) {
               this.said = true;
               JsonObject o = new JsonObject();
               o.addProperty("ready", this.model.name());
               this.out.accept(o);
            }

            if (this.theirs == null) {
               return;
            }
         }

         int i = this.place.ordinal();
         this.race = new Race(track, this.model, this.rival == Rival.NONE, this.rival == Rival.FRIEND ? 1 : this.level, GHOSTS[i], OssConfig.get().kartLap(i) / 100.0, this.theirs, this.first);
         this.race.me().help = OssConfig.get().kartHelp();
      }

      this.race.advance(dt);
      for (Race.Event e = this.race.events.poll(); e != null; e = this.race.events.poll()) {
         this.happen("kart", e.who(), e.what(), 0.0, 1.0);
         if (e.who() == 0 && (e.what() == 14 || e.what() == 15) && this.race.best > 0.0) {
            GHOSTS[this.place.ordinal()] = this.race.ghost;
            OssConfig.get().kartLap(this.place.ordinal(), (int)Math.ceil(this.race.best * 100.0));
         }
      }

      if (this.rival != Rival.FRIEND) {
         if (this.race.over()) {
            this.end();
         }

         return;
      }

      double mine = this.race.me().done;
      double other = this.race.karts.get(1).done;
      if (mine <= 0.0 && other > 0.0 && this.race.time > other + WAIT) {
         this.race.giveUp();
         mine = Race.OUT;
      }

      if (mine > 0.0 && !this.told) {
         this.told = true;
         JsonObject o = new JsonObject();
         o.addProperty("done", mine);
         this.out.accept(o);
      }

      if (mine > 0.0 && (other > 0.0 || this.race.time > mine + WAIT + 5.0)) {
         this.end();
      }

      this.sent += dt;
      if (this.sent >= SEND) {
         this.sent = 0.0;
         this.live.accept(this.tell());
      }
   }

   private JsonObject tell() {
      JsonObject o = new JsonObject();
      o.addProperty("t", round(this.race.time));
      JsonArray all = new JsonArray();
      for (int i = 0; i < this.race.karts.size(); i++) {
         if (i != 1 && (i == 0 || this.first)) {
            JsonArray a = new JsonArray();
            for (double v : this.race.tell(i)) {
               a.add(round(v));
            }

            all.add(a);
         }
      }

      o.add("k", all);
      return o;
   }

   private static double round(double v) {
      return Math.round(v * 1000.0) / 1000.0;
   }

   @Override
   public void hear(JsonObject o) {
      if (this.race == null) {
         return;
      }

      double t = o.get("t").getAsDouble();
      JsonArray all = o.getAsJsonArray("k");
      // The first is the friend; the bots follow, from the phone that drives them.
      for (int i = 0; i < all.size() && i < (this.first ? 1 : 5); i++) {
         JsonArray a = all.get(i).getAsJsonArray();
         double[] v = new double[10];
         for (int j = 0; j < 10; j++) {
            v[j] = a.get(j).getAsDouble();
            if (!(Math.abs(v[j]) < 1.0E5)) {
               return;
            }
         }

         if (t < this.race.time + 5.0) {
            this.race.hear(i + 1, t, v);
         }
      }
   }

   @Override
   public void receive(JsonObject o) {
      if (o.has("ready")) {
         for (Kart.Model m : Kart.Model.values()) {
            if (m.name().equals(o.get("ready").getAsString())) {
               this.theirs = m;
            }
         }
      } else if (o.has("done") && this.race != null) {
         double t = o.get("done").getAsDouble();
         if (t > 20.0) {
            this.race.karts.get(1).done = Math.min(Race.OUT, t);
         }
      }
   }

   /** Its place in the race, 1 for the first. */
   @Override
   public int score(int who) {
      return this.race == null ? 0 : this.race.place(this.race.karts.get(Math.min(who, this.race.karts.size() - 1)));
   }

   @Override
   protected int better() {
      if (this.rival == Rival.BOT) {
         return this.score(0) == 1 ? 0 : 1;
      }

      double a = this.race.me().done;
      double b = this.race.karts.get(1).done;
      return b <= 0.0 || a < b ? 0 : a > b ? 1 : -1;
   }

   @Override
   public int turn() {
      return 0;
   }
}
