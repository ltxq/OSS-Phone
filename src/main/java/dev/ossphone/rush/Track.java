package dev.ossphone.rush;

import dev.ossphone.os.Device;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

/** Draws a run: the ravine, the rails, what stands on them, and the player. The pictures are the game's own blocks. */
public final class Track {
   private static final float SEEN = 95.0F;
   private static final float WALL = 4.4F;
   private static final float TOP = 6.0F;
   /** Height of the rock over the mine and the Nether. */
   private static final float ROOF = 8.8F;
   private static final int GRASS = 0x7FBF55;
   private static final int LEAVES = 0x5FA83C;
   private static final Map<String, Integer> PLAIN = Map.ofEntries(
      Map.entry("block/gravel", 0x857F7E), Map.entry("block/rail", 0x8A6F4A), Map.entry("block/stone", 0x7D7D7D), Map.entry("block/grass_block_side", 0x7A6A42),
      Map.entry("block/grass_block_top", 0xAAAAAA), Map.entry("block/oak_log", 0x6D5532), Map.entry("block/oak_leaves", 0xAAAAAA), Map.entry("block/oak_planks", 0xA2834F),
      Map.entry("block/spruce_planks", 0x735531), Map.entry("block/red_concrete", 0x8E2121), Map.entry("block/white_concrete", 0xCFD5D6), Map.entry("block/yellow_concrete", 0xF1AF15),
      Map.entry("block/black_concrete", 0x080A0F), Map.entry("block/iron_block", 0xDCDCDC), Map.entry("block/copper_block", 0xC06C50), Map.entry("block/redstone_lamp_on", 0xE0A860),
      Map.entry("block/coal_ore", 0x5A5A5A), Map.entry("block/iron_ore", 0x9A8878), Map.entry("block/gold_ore", 0xA39A6A), Map.entry("block/diamond_ore", 0x79A5A3),
      Map.entry("block/cobblestone", 0x7A7A7A), Map.entry("item/gold_ingot", 0xFDD23C),
      Map.entry("block/tuff", 0x6C6D66), Map.entry("block/deepslate", 0x505052), Map.entry("block/cobbled_deepslate", 0x4D4D50), Map.entry("block/deepslate_gold_ore", 0x73674E),
      Map.entry("block/deepslate_diamond_ore", 0x536A6B), Map.entry("block/deepslate_redstone_ore", 0x684949), Map.entry("block/soul_soil", 0x4B3A2E), Map.entry("block/netherrack", 0x612726),
      Map.entry("block/nether_gold_ore", 0x73372A), Map.entry("block/nether_quartz_ore", 0x75423E), Map.entry("block/magma", 0x8E3F1F), Map.entry("block/lava_still", 0xD45A12), Map.entry("block/glowstone", 0xAB8354),
      Map.entry("block/shroomlight", 0xF09347), Map.entry("block/nether_bricks", 0x2C161A), Map.entry("block/red_nether_bricks", 0x460709), Map.entry("block/crimson_planks", 0x653147), Map.entry("block/blackstone", 0x2A2329),
      Map.entry("block/polished_blackstone_bricks", 0x302B32), Map.entry("block/end_stone", 0xDCDF9E), Map.entry("block/end_stone_bricks", 0xDAE0A2), Map.entry("block/purpur_block", 0xAA7EAA), Map.entry("block/obsidian", 0x0F0A18),
      Map.entry("block/crying_obsidian", 0x200A3C), Map.entry("block/nether_portal", 0x5A0CC0), Map.entry("block/warped_planks", 0x2B6963), Map.entry("block/sea_lantern", 0xACC8BE),
      Map.entry("environment/clouds", 0xFFFFFF), Map.entry("item/elytra", 0x8D8DA8), Map.entry("item/golden_boots", 0xF2C93A), Map.entry("item/nether_star", 0xE8F0F0), Map.entry("item/totem_of_undying", 0xE0C060), Map.entry("entity/equipment/wings/elytra", 0x8D8DA8), Map.entry("entity/warden/warden", 0x0F4650)
   );
   private static final BufferedImage MAGNET = magnet();
   /** Clouds: a square of them, how high they are, and how light from each side. */
   private static final float CLOUD = 12.0F;
   private static final float CLOUD_Y = 27.0F;
   private static final float CLOUD_BOTTOM = 0.9F;
   private static final float CLOUD_FRONT = 0.96F;
   private static final float CLOUD_SIDE = 0.86F;
   private static final Tex WHITE = Tex.flat(0xFFFFFF);
   private java.util.Iterator<String> ahead = PLAIN.keySet().iterator();
   private final Map<String, BufferedImage> pictures = new HashMap<>();
   private final Raster r;
   private final Runner runner;
   private final Mover mover = new Mover();
   private final Warden warden;
   private final Sparks sparks = new Sparks();
   private double trail;
   /** Seconds since a firework rocket was lit for the elytra, or less than 0. */
   private double rocket = -1.0;
   private int blasts;
   /** Bangs that were not heard yet. */
   public int bangs;
   private static final double[][] STARS = {{0.95, 0.0, 12.0, 17.0}, {1.45, -5.0, 10.5, 20.0}, {1.85, 5.5, 11.5, 21.0}};
   private static final String[][] STAR_COLORS = {{"FFD84A", "FF8A2A", "FFFFFF"}, {"5EC8FF", "8E6BFF", "FFFFFF"}, {"FF5E8A", "7FE07A", "FFFFFF"}};
   /** The camera steps back while something is right behind the player. */
   private float chased;
   private final Map<String, Tex> textures = new HashMap<>();
   private final Map<String, Long> asked = new HashMap<>();
   private final float[] v = new float[20];
   private BufferedImage skinImage;
   private Tex skin;
   private boolean slim;
   /** Blocks are drawn from here on, so that numbers stay small on a long run. */
   private double origin;
   private float eyeY;

   public Track(int w, int h) {
      this.r = new Raster(w, h);
      this.runner = new Runner(this.r);
      this.warden = new Warden(this.r);
   }

   public BufferedImage image() {
      return this.r.image();
   }

   private Tex tex(String name) {
      Tex t = this.textures.get(name);
      Long wait = this.asked.get(name);
      if (wait != null && System.currentTimeMillis() < wait || t != null && wait == null) {
         return t;
      }

      // "particle/glitter_3#FFCC00": in that colour.
      int hash = name.indexOf('#');
      int tint = hash >= 0 ? Integer.parseInt(name.substring(hash + 1), 16) : (name.endsWith("grass_block_top") ? GRASS : (name.endsWith("leaves") ? LEAVES : 0xFFFFFF));
      BufferedImage image = name.equals("rush/magnet") ? MAGNET : Device.get().texture(hash >= 0 ? name.substring(0, hash) : name);
      if (image != null) {
         t = Tex.of(image, tint);
         this.asked.remove(name);
      } else {
         // The game gives pictures a moment later; until then (or where there are none) a plain colour.
         t = t != null ? t : hash >= 0 ? Tex.flat(tint) : Tex.plain(PLAIN.getOrDefault(name, 0x888888));
         this.asked.put(name, System.currentTimeMillis() + 500L);
      }

      this.textures.put(name, t);
      return t;
   }

   /** Asks for the blocks of all places, and says how many of them are there, 0 to 1. */
   public double part() {
      int there = 0;
      for (String name : PLAIN.keySet()) {
         this.tex(name);
         there += this.asked.containsKey(name) ? 0 : 1;
      }

      return (double)there / PLAIN.size();
   }

   /** A picture to show flat on the screen, or null while it is not there. */
   public BufferedImage picture(String name) {
      return name.equals("rush/magnet") ? MAGNET : this.pictures.computeIfAbsent(name, n -> Device.get().texture(n));
   }

   private static BufferedImage magnet() {
      String[] rows = {"................", "..rrrr....rrrr..", ".rRRRr....rRRRr.", ".rRRRr....rRRRr.", ".rRRRr....rRRRr.", ".rRRRr....rRRRr.", ".rRRRr....rRRRr.", ".rRRRr....rRRRr.",
         ".rRRRRr..rRRRRr.", ".rRRRRRrrRRRRRr.", "..rRRRRRRRRRRr..", "...rRRRRRRRRr...", "....rrRRRRrr....", "......rrrr......", "................", "................"};
      BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
      for (int y = 0; y < 16; y++) {
         for (int x = 0; x < 16; x++) {
            char c = rows[y].charAt(x);
            if (c != '.') {
               image.setRGB(x, y, y < 4 ? (c == 'R' ? 0xFFF2F4F6 : 0xFF9AA0A8) : (c == 'R' ? 0xFFE03030 : 0xFF8E1414));
            }
         }
      }

      return image;
   }

   /** False until the player's skin is there. */
   private boolean skin() {
      Device.Skin s = Device.get().skin();
      if (s != null && s.image() != this.skinImage) {
         this.skinImage = s.image();
         this.skin = Tex.of(s.image(), 0xFFFFFF);
         this.slim = s.slim();
      }

      return this.skin != null;
   }

   /** Forgets the pictures, so that another resource pack shows. */
   public void refresh() {
      this.textures.clear();
      this.asked.clear();
      this.pictures.clear();
      this.ahead = PLAIN.keySet().iterator();
   }

   /**
    * @param front 1: the camera looks the player in the face, 0: it follows behind
    * @param fall seconds since the crash, or less than 0
    * @param now seconds, for things that turn on their own
    */
   public void draw(Run run, Hunter hunter, float front, float fall, double now, double dt) {
      this.origin = Math.floor(run.z / 16.0) * 16.0;
      // The pictures of places further on are fetched one by one before they are needed.
      if (this.ahead.hasNext()) {
         this.tex(this.ahead.next());
      }

      float z = (float)(run.z - this.origin);
      float x = (float)run.x;
      float y = (float)run.y;
      this.eyeY += (y - this.eyeY) * (float)Math.min(1.0, dt * 7.0);
      if (front > 0.0F) {
         this.eyeY = y;
      }

      float ease = front * front * (3.0F - 2.0F * front);
      float yaw = ease * 2.75F;
      this.chased += ((hunter.meeting > 0.0 || fall >= 0.0F ? 1.0F : hunter.near()) - this.chased) * (float)(1.0 - Math.exp(-dt * 3.0));
      float back = this.chased * (1.0F - ease);
      float away = 5.4F - ease * 2.0F + back * 2.6F;
      float high = 3.5F - ease * 2.05F + back * 1.9F;
      float shake = fall >= 0.0F && fall < 0.35F ? (float)Math.sin(fall * 70.0F) * 0.12F * (1.0F - fall / 0.35F) : 0.0F;
      double fright = hunter.fright();
      if (fright >= 0.0 && fright < 0.9) {
         shake += (float)(Math.sin(now * 80.0) * 0.045 * (1.0 - fright / 0.9));
      }

      this.r.camera(x * (0.8F + 0.2F * ease) - (float)Math.sin(yaw) * away + shake, this.eyeY * 0.75F + high, z - (float)Math.cos(yaw) * away, yaw, 0.3F - ease * 0.2F, 285.0F - this.boost());
      Place here = Place.at(run.z);
      this.r.begin(here.sky, here.haze, here.fogFrom, here.fogTo);
      if (here == Place.END) {
         this.r.stars(260, (float)(-yaw * 0.6));
      }

      // The next place stays unseen until the player has gone through the portal.
      double portal = Place.end(run.z);
      float gate = (float)(portal - this.origin);
      float near = z - (ease > 0.01F ? 60.0F : 12.0F);
      if (here == Place.RAVINE) {
         this.clouds(z, now, ease > 0.01F);
      }

      this.place(here, near, Math.min(z + SEEN, gate), z);
      this.stands(run, z, z - 100.0F, Math.min(z + SEEN, gate), now);
      this.sparks.move(dt);
      this.hunter(hunter, run, z, now, ease > 0.01F);
      this.player(run, x, y, z, fall, fright, now, dt);
      this.sparks();
      if (gate < z + SEEN && gate > z - 1.0F) {
         this.portal(gate, now);
      }

      this.r.darken(hunter.near() * (0.42F + 0.4F * hunter.beat()));
   }

   private void hunter(Hunter h, Run run, float z, double now, boolean around) {
      if (!h.there()) {
         return;
      }

      float at = z - (float)h.behind();
      float x = (float)h.x();
      float y = (float)h.y();
      double met = h.met();
      if (met >= 0.0 && met < 1.05 && h.bob < -1.0F) {
         // The ground breaks open.
         String block = Place.at(run.z).ground;
         for (int i = 0; i < 3; i++) {
            this.sparks.crumb(x + this.sparks.any(0.9), 0.1, run.z - h.behind() + this.sparks.any(0.6), 0.07 + this.sparks.random.nextDouble() * 0.09, 0.7, block).speed(this.sparks.any(2.4), 2.5 + this.sparks.random.nextDouble() * 4.0, this.sparks.any(2.4));
         }

         if (this.sparks.random.nextInt(4) == 0) {
            this.sparks.add(x + this.sparks.any(0.8), 0.3, run.z - h.behind() + this.sparks.any(0.5), 0.3, 1.0, row("particle/sculk_soul_", 0, 10, "FFFFFF")).speed(0.0, 1.3, 0.0).light(1.4);
         }
      }

      // Close to the camera it gives the view free.
      float gap = around ? 9.0F : at - (z - 5.4F - this.chased * 2.5F);
      this.r.sheer = gap < 2.6F ? Math.min(8, (int)((2.6F - gap) * 5.0F)) : 0;
      if (this.r.sheer < 8) {
         if (h.bob > -8.0F) {
            this.face(null, 0.6F, false, x - 0.75F, y + 0.05F, at + 0.6F, x + 0.75F, y + 0.05F, at + 0.6F, x + 0.75F, y + 0.05F, at - 0.6F, x - 0.75F, y + 0.05F, at - 0.6F, 1.0F, 1.0F);
         }

         this.warden.draw(this.tex("entity/warden/warden"), this.tex("entity/warden/warden_bioluminescent_layer"), this.tex("entity/warden/warden_heart"), h.beat(), h, x, y, at);
      }

      this.r.sheer = 0;
   }

   // ------------------------------------------------------------ effects

   /** What flies about when something happens. */
   public enum Burst { TOTEM, COIN, LAND, SLIDE, JUMP, POWER, PORTAL, CRASH, BUMP }

   private static final String[] TOTEM = {"B9C820", "D9EE3C", "2F8C1C", "4FBF34", "3AA526"};

   /** The pictures of a particle from its first to its last, in a colour. */
   private static String[] row(String name, int from, int to, String color) {
      String[] all = new String[Math.abs(to - from) + 1];
      for (int i = 0; i < all.length; i++) {
         all[i] = name + (from < to ? from + i : from - i) + "#" + color;
      }

      return all;
   }

   /** The rocket that carries the player up, as in the game: lit in the hand, a tail of sparks, and stars in the sky. */
   public void launch(Run run) {
      this.rocket = 0.0;
      this.blasts = 0;
      double pace = Run.speed(run.z);
      Sparks s = this.sparks;
      for (int i = 0; i < 26; i++) {
         s.add(run.x + s.any(0.4), run.y + 0.4, run.z + s.any(0.4), 0.16 + s.random.nextDouble() * 0.14, 0.7, row("particle/generic_", 7, 0, i % 2 == 0 ? "FFFFFF" : "C8C8C8")).speed(s.any(3.0), s.any(0.8), pace * 0.8 + s.any(3.0)).falls(0.0, 2.0);
      }
   }

   /** The picture widens while the rocket pushes. */
   private float boost() {
      if (this.rocket < 0.0 || this.rocket > 1.5) {
         return 0.0F;
      }

      double k = Math.min(1.0, this.rocket * 5.0) * Math.min(1.0, (1.5 - this.rocket) / 0.7);
      return (float)(62.0 * k * k * (3.0 - 2.0 * k));
   }

   private void rocket(Run run, double dt) {
      if (this.rocket < 0.0 || dt <= 0.0) {
         return;
      }

      this.rocket += dt;
      double pace = Run.speed(run.z);
      Sparks s = this.sparks;
      if (this.rocket < 1.1 && run.flying()) {
         // The tail: the more pictures a second, the fewer each time.
         int n = (int)(dt * 130.0 + s.random.nextDouble());
         for (int i = 0; i < n; i++) {
            s.add(run.x + 0.35 + s.any(0.12), run.y + 0.7 + s.any(0.12), run.z - 0.5 - s.random.nextDouble() * 0.5, 0.09 + s.random.nextDouble() * 0.08, 0.45 + s.random.nextDouble() * 0.3, row("particle/spark_", 7, 0, i % 3 == 0 ? "FFFFFF" : i % 3 == 1 ? "FFE08A" : "FFA94A"))
               .speed(s.any(1.3), -1.2 + s.any(1.0), pace * 0.6).falls(2.0, 1.0).light(1.6);
         }

         this.r.sprite(this.tex("item/firework_rocket"), 1.3F, (float)(run.x + 0.42), (float)(run.y + 1.0 + Math.sin(this.rocket * 40.0) * 0.03), (float)(run.z - this.origin) + 0.3F, 0.34F, 0.0F, 0.0F, 1.0F);
      }

      for (int i = 0; i < STARS.length; i++) {
         double[] star = STARS[i];
         // Each climbs for a while before it opens.
         double t = this.rocket - (star[0] - 0.7);
         if (t > 0.0 && t < 0.7) {
            double k = t / 0.7;
            double sx = run.x * (1.0 - k) + star[1] * k;
            double sy = run.y + 1.0 + (star[2] - run.y - 1.0) * (1.0 - (1.0 - k) * (1.0 - k));
            double sz = run.z + 1.0 + (star[3] - 1.0) * k;
            this.r.sprite(this.tex("item/firework_rocket"), 1.3F, (float)sx, (float)sy, (float)(sz - this.origin), 0.3F, 0.0F, 0.0F, 1.0F);
            if (s.random.nextDouble() < dt * 60.0) {
               s.add(sx, sy - 0.3, sz, 0.12, 0.5, row("particle/spark_", 7, 0, "FFE9B0")).speed(s.any(0.4), -1.0, pace * 0.9).light(1.6);
            }
         }

         if (this.rocket >= star[0] && this.blasts == i) {
            this.blasts++;
            this.bangs++;
            this.star(star[1], star[2], run.z + star[3], pace, STAR_COLORS[i]);
         }
      }

      if (this.rocket > 4.0) {
         this.rocket = -1.0;
      }
   }

   /** A ball of sparks that opens quickly, hangs for a moment and sinks. */
   private void star(double x, double y, double z, double pace, String[] colors) {
      Sparks s = this.sparks;
      s.add(x, y, z, 2.6, 0.16, "particle/flash#" + colors[0]).speed(0.0, 0.0, pace).light(1.6);
      int n = 84;
      for (int i = 0; i < n; i++) {
         // Evenly over a ball.
         double h = 1.0 - 2.0 * (i + 0.5) / n;
         double r = Math.sqrt(1.0 - h * h);
         double a = i * 2.39996;
         double v = i % 4 == 0 ? 6.0 : 11.0;
         s.add(x, y, z, 0.27 + s.random.nextDouble() * 0.1, 1.1 + s.random.nextDouble() * 0.6, row("particle/spark_", 7, 0, colors[i % 4 == 0 ? 2 : i % 2])).speed(Math.cos(a) * r * v, h * v, Math.sin(a) * r * v * 0.6).along(pace).falls(1.6, 2.3).light(1.2);
      }
   }

   /** @param chased the camera stands where it stands during a chase */
   public void clear(boolean chased) {
      this.sparks.clear();
      this.rocket = -1.0;
      this.bangs = 0;
      this.chased = chased ? 1.0F : 0.0F;
   }

   public void burst(Burst what, Run run) {
      Sparks s = this.sparks;
      double pace = Run.speed(run.z);
      double x = run.x;
      double y = run.y;
      double z = run.z;
      String ground = Place.at(z).ground;
      switch (what) {
         case TOTEM -> {
            // Along with the player, spreading out, like the game's.
            for (int i = 0; i < 130; i++) {
               s.add(x + s.any(0.4), y + 0.4 + s.random.nextDouble() * 1.4, z + s.any(0.4), 0.09 + s.random.nextDouble() * 0.09, 0.9 + s.random.nextDouble() * 1.1, row("particle/glitter_", 7, 0, TOTEM[s.random.nextInt(TOTEM.length)]))
                  .speed(s.any(6.5), 1.0 + s.random.nextDouble() * 8.0, pace + s.any(6.5)).falls(7.0, 1.6).light(1.45);
            }
         }
         case COIN -> {
            for (int i = 0; i < 5; i++) {
               s.add(x + s.any(0.3), y + 0.9 + s.any(0.3), z + 0.5, 0.06 + s.random.nextDouble() * 0.05, 0.38, row("particle/glitter_", 6, 0, i % 2 == 0 ? "FFE36B" : "FFB52E")).speed(s.any(2.2), s.any(2.2) + 1.0, pace + 1.0).light(1.4);
            }
         }
         case LAND, SLIDE -> {
            for (int i = 0; i < (what == Burst.LAND ? 14 : 9); i++) {
               s.crumb(x + s.any(0.4), y + 0.1, z + s.any(0.3), 0.045 + s.random.nextDouble() * 0.05, 0.5, ground).speed(s.any(2.6), 1.2 + s.random.nextDouble() * 2.2, pace * 0.6 + s.any(1.6));
            }
         }
         case JUMP -> {
            for (int i = 0; i < 9; i++) {
               s.add(x + s.any(0.4), y + 0.12, z + s.any(0.3), 0.14 + s.random.nextDouble() * 0.1, 0.5, row("particle/generic_", 7, 0, "FFFFFF")).speed(s.any(1.5), 0.4, pace * 0.4).falls(0.0, 2.0);
            }
         }
         case POWER -> {
            for (int i = 0; i < 26; i++) {
               double a = i * Math.PI / 13.0;
               s.add(x + Math.cos(a) * 0.5, y + 0.3 + i % 5 * 0.35, z + Math.sin(a) * 0.5, 0.08 + s.random.nextDouble() * 0.05, 0.75, row("particle/glitter_", 7, 0, i % 3 == 0 ? "FFFFFF" : "7FE9FF")).speed(Math.cos(a) * 1.8, 2.4, pace + Math.sin(a) * 1.8).light(1.4);
            }
         }
         case PORTAL -> {
            for (int i = 0; i < 70; i++) {
               s.add(x + s.any(3.2), 0.4 + s.random.nextDouble() * 5.0, z + 1.0 + s.any(1.0), 0.08 + s.random.nextDouble() * 0.08, 0.7 + s.random.nextDouble() * 0.6, row("particle/generic_", 7, 0, i % 3 == 0 ? "E6A8FF" : "9A3BEA")).speed(s.any(2.0), s.any(1.5), pace * 1.15 + s.any(4.0)).light(1.4);
            }
         }
         case CRASH, BUMP -> {
            for (int i = 0; i < (what == Burst.CRASH ? 26 : 10); i++) {
               s.crumb(x + s.any(0.5), y + 0.5 + s.random.nextDouble() * 1.2, z + 0.4, 0.06 + s.random.nextDouble() * 0.07, 0.8, i % 2 == 0 ? "block/oak_planks" : "block/iron_block").speed(s.any(4.0), 1.5 + s.random.nextDouble() * 4.0, (what == Burst.BUMP ? pace * 0.7 : -2.0) + s.any(2.5));
            }

            for (int i = 0; i < 8; i++) {
               s.add(x + s.any(0.5), y + 0.8 + s.any(0.6), z + 0.3, 0.18 + s.random.nextDouble() * 0.12, 0.6, row("particle/generic_", 7, 0, "D8D8D8")).speed(s.any(1.6), 1.0, what == Burst.BUMP ? pace * 0.8 : 0.0).falls(0.0, 2.0);
            }
         }
      }
   }

   private void sparks() {
      this.sparks.each((s, picture) -> {
         float z = (float)(s.z - this.origin);
         this.r.sprite(this.tex(picture), s.shade, (float)s.x, (float)s.y, z, s.size, Math.max(0.0F, s.u), s.v, s.u >= 0.0F ? 0.25F : 1.0F);
      });
   }

   /** The game's own clouds, high over the ravine: square and flat, drifting to the side. */
   private void clouds(float z, double now, boolean around) {
      Tex t = this.tex("environment/clouds");
      if (t.w < 32) {
         return;
      }

      this.r.fog(Place.RAVINE.haze, 150.0F, 330.0F);
      double drift = now * 0.9;
      int cx = (int)Math.floor(drift / CLOUD);
      int cz = (int)Math.floor((this.origin + z) / CLOUD);
      for (int i = around ? -26 : 3; i <= 26; i++) {
         if (Math.abs(i) < 3) {
            continue;
         }

         for (int k = -14; k <= 14; k++) {
            if (this.cloud(t, k + cx, i + cz)) {
               float x0 = (float)((k + cx) * CLOUD - drift);
               float z0 = (float)((i + cz) * CLOUD - this.origin);
               this.face(WHITE, CLOUD_BOTTOM, true, x0, CLOUD_Y, z0, x0 + CLOUD, CLOUD_Y, z0, x0 + CLOUD, CLOUD_Y, z0 + CLOUD, x0, CLOUD_Y, z0 + CLOUD, 1.0F, 1.0F);
               if (!this.cloud(t, k + cx, i + cz - 1)) {
                  this.face(WHITE, CLOUD_FRONT, true, x0, CLOUD_Y + 4.0F, z0, x0 + CLOUD, CLOUD_Y + 4.0F, z0, x0 + CLOUD, CLOUD_Y, z0, x0, CLOUD_Y, z0, 1.0F, 1.0F);
               }

               int s = x0 > 0.0F ? 0 : 1;
               if (!this.cloud(t, k + cx + (s == 0 ? -1 : 1), i + cz)) {
                  float side = x0 + s * CLOUD;
                  this.face(WHITE, CLOUD_SIDE, true, side, CLOUD_Y + 4.0F, z0, side, CLOUD_Y + 4.0F, z0 + CLOUD, side, CLOUD_Y, z0 + CLOUD, side, CLOUD_Y, z0, 1.0F, 1.0F);
               }
            }
         }
      }

      this.r.fog(Place.RAVINE.haze, Place.RAVINE.fogFrom, Place.RAVINE.fogTo);
   }

   private boolean cloud(Tex t, int x, int z) {
      return t.levels[0][Math.floorMod(z, t.h) * t.w + Math.floorMod(x, t.w)] < 0;
   }

   /** Trains, fences, gold and items between two points. */
   private void stands(Run run, float z, float from, float to, double now) {
      for (Run.Thing t : run.things) {
         float at = (float)(t.front(run.z) - this.origin);
         if (at < from || at >= to) {
            continue;
         }

         if (t.kind != Run.Kind.TRAIN && at < z - 0.3F) {
            // What was passed would stand right in front of the camera: it fades.
            this.r.sheer = 1 + (int)((z - 0.3F - at) * 3.0F);
            if (this.r.sheer >= 8) {
               this.r.sheer = 0;
               continue;
            }
         }

         this.thing(t, at, Place.at(t.z));
         this.r.sheer = 0;
      }

      for (Run.Coin c : run.coins) {
         float at = (float)(c.z - this.origin);
         if (!c.taken && at >= from && at < to && at < z + 70.0F && at > z - 5.0F) {
            // Gold that was missed right here would hide the player from the camera.
            if (at < z - 0.3F && Math.abs(c.x - run.x) < 1.3) {
               continue;
            }

            float a = (float)(now * 4.0 + c.z * 0.4);
            float dx = (float)Math.cos(a) * 0.36F;
            float dz = (float)Math.sin(a) * 0.36F;
            float cx = (float)c.x;
            float cy = (float)c.y;
            this.face(this.tex("item/gold_ingot"), 1.15F, true, cx - dx, cy + 0.36F, at - dz, cx + dx, cy + 0.36F, at + dz, cx + dx, cy - 0.36F, at + dz, cx - dx, cy - 0.36F, at - dz, 1.0F, 1.0F);
         }
      }

      for (Run.Pickup p : run.pickups) {
         float at = (float)(p.z - this.origin);
         if (!p.taken && at >= from && at < to && at < z + 80.0F && at > z - 2.0F) {
            float a = (float)(now * 2.6);
            float dx = (float)Math.cos(a) * 0.62F;
            float dz = (float)Math.sin(a) * 0.62F;
            float cx = p.lane * Run.LANE;
            float cy = 1.15F + (float)Math.sin(now * 3.0) * 0.1F;
            this.face(this.tex(p.power.picture), 1.2F, true, cx - dx, cy + 0.62F, at - dz, cx + dx, cy + 0.62F, at + dz, cx + dx, cy - 0.62F, at + dz, cx - dx, cy - 0.62F, at - dz, 1.0F, 1.0F);
            this.r.sheer = 3;
            this.flat(this.tex("block/glowstone"), 1.4F, cx - 0.7F, cx + 0.7F, 0.08F, at - 0.7F, at + 0.7F, 1.4F);
            this.r.sheer = 0;
         }
      }
   }

   /** The corners of the portal's inside. */
   private void opening(float z, float roll) {
      float w = WALL - 0.7F;
      this.put(0, -w, 8.0F, z, 0.0F, roll);
      this.put(1, w, 8.0F, z, w * 2.0F, roll);
      this.put(2, w, 0.0F, z, w * 2.0F, 8.0F + roll);
      this.put(3, -w, 0.0F, z, 0.0F, 8.0F + roll);
   }

   private void portal(float z, double now) {
      Tex frame = this.tex("block/obsidian");
      for (int s = -1; s <= 1; s += 2) {
         this.box(frame, Math.min(s * (WALL - 0.7F), s * (WALL + 0.6F)), 0.0F, z - 0.5F, Math.max(s * (WALL - 0.7F), s * (WALL + 0.6F)), 9.0F, z + 0.5F);
      }

      this.box(frame, -WALL - 0.6F, 8.0F, z - 0.5F, WALL + 0.6F, 9.2F, z + 0.5F);
      this.opening(z, (float)(now * 0.7 % 1.0));
      this.r.face(this.tex("block/nether_portal"), 1.5F, true, true, this.v);
   }

   private void player(Run run, float x, float y, float z, float fall, double fright, double now, double dt) {
      // The shadow lies on whatever is below.
      float ground = (float)run.ground(run.x, run.z);

      if (ground <= y + 0.1F) {
         // Smaller the higher the player is.
         float s = 0.42F * Math.max(0.45F, 1.0F - (y - ground) * 0.12F);
         this.face(null, 0.6F, false, x - s, ground + 0.06F, z + s, x + s, ground + 0.06F, z + s, x + s, ground + 0.06F, z - s, x - s, ground + 0.06F, z - s, 1.0F, 1.0F);
      }

      Pose pose = this.mover.move(run, fall, fright, now, dt);
      if (run.flying() && dt > 0.0) {
         this.trail += dt;
         if (this.trail > 0.045) {
            // White puffs, as from a rocket.
            this.trail = 0.0;
            this.sparks.add(run.x + this.sparks.any(0.25), run.y + 0.8 + this.sparks.any(0.1), run.z - 1.3, 0.13, 0.55, row("particle/generic_", 6, 0, "FFFFFF")).speed(this.sparks.any(0.5), -0.4, Run.speed(run.z) * 0.72);
         }
      }

      this.rocket(run, dt);
      if (this.skin()) {
         this.runner.draw(this.skin, this.slim, x, y, z, pose, this.mover.spread > 0.03F ? this.tex("entity/equipment/wings/elytra") : null, this.mover.spread, (float)Math.sin(now * 5.0) * 0.07F);
      }
   }

   // ------------------------------------------------------------ the place

   /** The ground, the sides and what is over the track, from one point to another. */
   private void place(Place p, float from, float to, float z) {
      if (to <= from) {
         return;
      }

      this.flat(this.tex(p.ground), p == Place.END ? 0.85F : 1.0F, -WALL, WALL, 0.0F, from, to, 1.0F);
      for (int l = -1; l <= 1; l++) {
         this.flat(this.tex("block/rail"), 1.0F, l * Run.LANE - 0.9F, l * Run.LANE + 0.9F, 0.03F, from, to, 1.8F);
      }

      switch (p) {
         case RAVINE -> this.ravine(from, to, z);
         case MINE -> this.mine(from, to);
         case NETHER -> this.nether(from, to);
         case END -> this.end(from, to);
      }
   }

   private void ravine(float from, float to, float z) {
      Tex grass = this.tex("block/grass_block_top");
      this.flat(grass, 1.0F, -30.0F, -WALL, TOP, from, to, 1.0F);
      this.flat(grass, 1.0F, WALL, 30.0F, TOP, from, to, 1.0F);
      for (int s = -1; s <= 1; s += 2) {
         this.wall(this.tex("block/stone"), 0.72F, s, WALL, 0.0F, TOP - 1.0F, from, to);
         this.wall(this.tex("block/grass_block_side"), 0.78F, s, WALL, TOP - 1.0F, TOP, from, to);
         for (int c = (int)Math.ceil(from); c < to; c++) {
            long block = c + (long)this.origin;
            int h = hash(block, s);
            if (h % 5 == 0) {
               int kind = h / 25 % 20;
               this.spot(kind < 7 ? "block/coal_ore" : (kind < 12 ? "block/iron_ore" : (kind < 15 ? "block/gold_ore" : (kind < 16 ? "block/diamond_ore" : "block/cobblestone"))), 0.72F, s, h / 5 % 5, c);
            }

            if (hash(block, s + 7) % 9 == 0 && c < z + 80.0F && c + 3.0F < to) {
               this.tree(s * (6.5F + hash(block, s + 11) % 7), c, 2 + h % 2);
            }

            this.arch(block, c, 40, "block/oak_log", "block/oak_planks", "block/redstone_lamp_on", s);
         }
      }
   }

   private void mine(float from, float to) {
      this.roof("block/deepslate", from, to);
      for (int s = -1; s <= 1; s += 2) {
         this.wall(this.tex("block/deepslate"), 0.8F, s, WALL, 0.0F, ROOF, from, to);
         for (int c = (int)Math.ceil(from); c < to; c++) {
            long block = c + (long)this.origin;
            int h = hash(block, s + 20);
            if (h % 2 == 0) {
               int kind = h / 32 % 20;
               this.spot(kind < 6 ? "block/deepslate_gold_ore" : (kind < 9 ? "block/deepslate_diamond_ore" : (kind < 13 ? "block/deepslate_redstone_ore" : "block/cobbled_deepslate")), kind < 13 ? 1.0F : 0.75F, s, h / 2 % 8, c);
            }

            this.arch(block, c, 14, "block/oak_log", "block/oak_planks", "block/glowstone", s);
         }
      }
   }

   private void nether(float from, float to) {
      this.roof("block/netherrack", from, to);
      Tex lava = this.tex("block/lava_still");
      for (int s = -1; s <= 1; s += 2) {
         this.flat(lava, 1.35F, s < 0 ? -WALL : 3.35F, s < 0 ? -3.35F : WALL, 0.04F, from, to, 1.0F);
         this.wall(this.tex("block/netherrack"), 0.85F, s, WALL, 0.0F, ROOF, from, to);
         for (int c = (int)Math.ceil(from); c < to; c++) {
            long block = c + (long)this.origin;
            int h = hash(block, s + 30);
            if (h % 4 == 0) {
               int kind = h / 32 % 10;
               this.spot(kind < 3 ? "block/nether_gold_ore" : (kind < 6 ? "block/nether_quartz_ore" : (kind < 8 ? "block/magma" : "block/blackstone")), 0.95F, s, h / 4 % 8, c);
            }

            // Lava runs down the walls here and there, and light grows from the roof.
            if (h % 23 == 0) {
               this.wall(lava, 1.35F, s, WALL - 0.02F, 0.0F, ROOF, c, c + 2.0F);
            }

            if (hash(block, s + 34) % 11 == 0 && c + 2.0F < to) {
               float x = s * (1.0F + h % 3);
               this.box(this.tex(h % 2 == 0 ? "block/glowstone" : "block/shroomlight"), x - 0.8F, ROOF - 0.9F, c, x + 0.8F, ROOF, c + 1.5F);
            }

            this.arch(block, c, 50, "block/nether_bricks", "block/red_nether_bricks", "block/shroomlight", s);
         }
      }
   }

   private void end(float from, float to) {
      for (int s = -1; s <= 1; s += 2) {
         // No walls: a road through nothing, with a kerb.
         float a = s < 0 ? -WALL : WALL - 0.5F;
         this.box(this.tex("block/purpur_block"), a, 0.0F, from, a + 0.5F, 0.5F, to);
         for (int c = (int)Math.ceil(from); c < to; c++) {
            long block = c + (long)this.origin;
            int h = hash(block, s + 40);
            if (h % 13 == 0 && c + 3.0F < to) {
               float x = s * (9.0F + h / 13 % 14);
               float top = 5.0F + h / 200 % 12;
               this.box(this.tex("block/obsidian"), x - 1.5F, -14.0F, c, x + 1.5F, top, c + 3.0F);
               this.box(this.tex("block/crying_obsidian"), x - 0.6F, top, c + 0.9F, x + 0.6F, top + 1.2F, c + 2.1F);
            } else if (h % 13 == 1 && c + 6.0F < to) {
               float x = s * (10.0F + h / 13 % 16);
               float y = -5.0F - h / 200 % 6;
               this.box(this.tex("block/end_stone"), x - 3.0F, y, c, x + 3.0F, y + 1.5F, c + 6.0F);
            }

            if (Math.floorMod(block, 12L) == 6L) {
               this.box(this.tex("block/end_stone_bricks"), s * WALL - 0.3F, 0.0F, c, s * WALL + 0.3F, 1.4F, c + 0.6F);
               this.box(this.tex("block/sea_lantern"), s * WALL - 0.22F, 1.4F, c + 0.08F, s * WALL + 0.22F, 1.85F, c + 0.52F);
            }
         }
      }
   }

   private void roof(String name, float from, float to) {
      this.put(0, -WALL, ROOF, from, 0.0F, from);
      this.put(1, WALL, ROOF, from, WALL * 2.0F, from);
      this.put(2, WALL, ROOF, to, WALL * 2.0F, to);
      this.put(3, -WALL, ROOF, to, 0.0F, to);
      this.r.face(this.tex(name), 0.6F, false, true, this.v);
   }

   /** One other block in a wall. */
   private void spot(String name, float shade, int side, int up, int c) {
      this.wall(this.tex(name), shade, side, WALL - 0.01F, up, up + 1.0F, c, c + 1.0F);
   }

   /** Posts and a beam over the track, high enough to fly under. */
   private void arch(long block, int c, int every, String post, String beam, String lamp, int side) {
      if (Math.floorMod(block, (long)every) == every / 2) {
         this.box(this.tex(post), Math.min(side * 3.5F, side * 4.1F), 0.0F, c, Math.max(side * 3.5F, side * 4.1F), 7.9F, c + 0.6F);
         if (side > 0) {
            this.box(this.tex(beam), -WALL, 7.9F, c, WALL, 8.4F, c + 0.6F);
            this.box(this.tex(lamp), -0.35F, 7.3F, c, 0.35F, 7.9F, c + 0.6F);
         }
      }
   }

   private static int hash(long a, int b) {
      long h = a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL;
      h ^= h >>> 29;
      h *= 0xBF58476D1CE4E5B9L;
      return (int)(h >>> 34);
   }

   private void tree(float x, float z, int height) {
      this.box(this.tex("block/oak_log"), x - 0.5F, TOP, z, x + 0.5F, TOP + height, z + 1.0F);
      Tex leaves = this.tex("block/oak_leaves");
      this.box(leaves, x - 1.5F, TOP + height - 0.5F, z - 1.0F, x + 1.5F, TOP + height + 1.5F, z + 2.0F);
      this.box(leaves, x - 1.0F, TOP + height + 1.5F, z - 0.5F, x + 1.0F, TOP + height + 2.5F, z + 1.5F);
   }

   private void thing(Run.Thing t, float z, Place place) {
      float x = t.lane * Run.LANE;
      switch (t.kind) {
         case FENCE -> {
            this.box(this.tex("block/white_concrete"), x - 0.95F, 0.0F, z - 0.12F, x - 0.75F, Run.FENCE, z + 0.12F);
            this.box(this.tex("block/white_concrete"), x + 0.75F, 0.0F, z - 0.12F, x + 0.95F, Run.FENCE, z + 0.12F);
            this.box(this.tex("block/red_concrete"), x - 0.9F, 0.6F, z - 0.08F, x + 0.9F, Run.FENCE - 0.03F, z + 0.08F);
            this.box(this.tex("block/red_concrete"), x - 0.9F, 0.18F, z - 0.08F, x + 0.9F, 0.42F, z + 0.08F);
         }
         case BEAM -> {
            this.box(this.tex("block/oak_log"), x - 1.0F, 0.0F, z - 0.12F, x - 0.8F, Run.BEAM_HIGH, z + 0.12F);
            this.box(this.tex("block/oak_log"), x + 0.8F, 0.0F, z - 0.12F, x + 1.0F, Run.BEAM_HIGH, z + 0.12F);
            this.box(this.tex("block/yellow_concrete"), x - 0.95F, Run.BEAM_LOW + 0.1F, z - 0.1F, x + 0.95F, Run.BEAM_HIGH, z + 0.1F);
            // An arrow: down here.
            Tex black = this.tex("block/black_concrete");
            for (int i = 0; i < 4; i++) {
               float w = 0.5F - i * 0.13F;
               float top = 2.3F - i * 0.18F;
               this.face(black, 1.0F, false, x - w, top, z - 0.11F, x + w, top, z - 0.11F, x + w, top - 0.18F, z - 0.11F, x - w, top - 0.18F, z - 0.11F, 1.0F, 1.0F);
            }
         }
         case TRAIN -> this.train(t, x, z, place);
      }
   }

   private void train(Run.Thing t, float x, float z, Place place) {
      float end = z + (float)t.length;
      float l = x - 0.95F;
      float rt = x + 0.95F;
      float from = z;
      if (t.ramp) {
         from = z + Run.RAMP;
         Tex wood = this.tex("block/spruce_planks");
         float roof = Run.ROOF;
         this.face(wood, 1.0F, false, l, roof, from, rt, roof, from, rt, 0.0F, z, l, 0.0F, z, 1.9F, 4.0F);
         this.face(wood, 0.6F, false, rt, 0.02F, z, rt, roof, from, rt, 0.0F, from, rt, 0.0F, z, 3.4F, 2.3F);
         this.face(wood, 0.6F, false, l, roof, from, l, 0.02F, z, l, 0.0F, z, l, 0.0F, from, 3.4F, 2.3F);
      }

      // The last one is for trains that come closer.
      String[] looks = switch (place) {
         case RAVINE -> new String[]{"block/oak_planks", "block/copper_block", "block/red_concrete", "block/iron_block"};
         case MINE -> new String[]{"block/spruce_planks", "block/copper_block", "block/oak_planks", "block/iron_block"};
         case NETHER -> new String[]{"block/crimson_planks", "block/polished_blackstone_bricks", "block/warped_planks", "block/iron_block"};
         case END -> new String[]{"block/purpur_block", "block/end_stone_bricks", "block/warped_planks", "block/iron_block"};
      };
      Tex body = this.tex(looks[t.look]);
      Tex dark = this.tex("block/black_concrete");
      this.box(dark, l + 0.15F, 0.08F, from + 0.1F, rt - 0.15F, 0.4F, end - 0.1F);
      this.box(body, l, 0.36F, from, rt, Run.ROOF - 0.14F, end);
      this.box(this.tex(t.look == 3 ? "block/yellow_concrete" : "block/iron_block"), l - 0.05F, Run.ROOF - 0.14F, from - 0.05F, rt + 0.05F, Run.ROOF, end + 0.05F);
      // Windows on the sides, one every two blocks, and one in front.
      for (float w = from + 0.5F; w + 1.2F < end; w += 1.9F) {
         this.face(dark, 1.0F, false, rt + 0.01F, 1.75F, w, rt + 0.01F, 1.75F, w + 1.2F, rt + 0.01F, 1.05F, w + 1.2F, rt + 0.01F, 1.05F, w, 1.0F, 1.0F);
         this.face(dark, 1.0F, false, l - 0.01F, 1.75F, w + 1.2F, l - 0.01F, 1.75F, w, l - 0.01F, 1.05F, w, l - 0.01F, 1.05F, w + 1.2F, 1.0F, 1.0F);
      }

      if (!t.ramp) {
         float at = z - 0.01F;
         this.face(dark, 1.0F, false, x - 0.7F, 1.85F, at, x + 0.7F, 1.85F, at, x + 0.7F, 1.2F, at, x - 0.7F, 1.2F, at, 1.0F, 1.0F);
         if (t.coming > 0.0) {
            Tex lamp = this.tex("block/redstone_lamp_on");
            this.face(lamp, 1.5F, false, x - 0.8F, 0.95F, at, x - 0.4F, 0.95F, at, x - 0.4F, 0.55F, at, x - 0.8F, 0.55F, at, 1.0F, 1.0F);
            this.face(lamp, 1.5F, false, x + 0.4F, 0.95F, at, x + 0.8F, 0.95F, at, x + 0.8F, 0.55F, at, x + 0.4F, 0.55F, at, 1.0F, 1.0F);
         }
      }
   }

   // ------------------------------------------------------------ faces

   private void face(Tex t, float shade, boolean both, float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3, float u, float vv) {
      this.put(0, x0, y0, z0, 0.0F, 0.0F);
      this.put(1, x1, y1, z1, u, 0.0F);
      this.put(2, x2, y2, z2, u, vv);
      this.put(3, x3, y3, z3, 0.0F, vv);
      this.r.face(t, shade, both, true, this.v);
   }

   private void put(int i, float x, float y, float z, float u, float vv) {
      this.v[i * 5] = x;
      this.v[i * 5 + 1] = y;
      this.v[i * 5 + 2] = z;
      this.v[i * 5 + 3] = u;
      this.v[i * 5 + 4] = vv;
   }

   /** Ground: pictures {@code size} blocks wide, lying still while the player runs over them. */
   private void flat(Tex t, float shade, float x0, float x1, float y, float z0, float z1, float size) {
      float shift = (float)(this.origin % (size * 80.0));
      float a = (z0 + shift) / size;
      float b = (z1 + shift) / size;
      this.put(0, x0, y, z1, 0.0F, -b);
      this.put(1, x1, y, z1, (x1 - x0) / size, -b);
      this.put(2, x1, y, z0, (x1 - x0) / size, -a);
      this.put(3, x0, y, z0, 0.0F, -a);
      this.r.face(t, shade, false, true, this.v);
   }

   /** A side of the ravine, seen from inside: side -1 is on the left. */
   private void wall(Tex t, float shade, int side, float x, float y0, float y1, float z0, float z1) {
      float a = side < 0 ? z0 : z1;
      float b = side < 0 ? z1 : z0;
      this.put(0, side * x, y1, a, a, 0.0F);
      this.put(1, side * x, y1, b, b, 0.0F);
      this.put(2, side * x, y0, b, b, y1 - y0);
      this.put(3, side * x, y0, a, a, y1 - y0);
      this.r.face(t, shade, false, true, this.v);
   }

   private void box(Tex t, float x0, float y0, float z0, float x1, float y1, float z1) {
      float w = x1 - x0;
      float h = y1 - y0;
      float d = z1 - z0;
      this.face(t, 0.85F, false, x0, y1, z0, x1, y1, z0, x1, y0, z0, x0, y0, z0, w, h);
      this.face(t, 0.85F, false, x1, y1, z1, x0, y1, z1, x0, y0, z1, x1, y0, z1, w, h);
      this.face(t, 0.65F, false, x1, y1, z0, x1, y1, z1, x1, y0, z1, x1, y0, z0, d, h);
      this.face(t, 0.65F, false, x0, y1, z1, x0, y1, z0, x0, y0, z0, x0, y0, z1, d, h);
      this.face(t, 1.0F, false, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, w, d);
      this.face(t, 0.5F, false, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, w, d);
   }
}
