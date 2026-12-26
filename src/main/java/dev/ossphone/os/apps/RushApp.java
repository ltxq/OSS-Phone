package dev.ossphone.os.apps;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Keys;
import dev.ossphone.os.Loading;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.rush.Hunter;
import dev.ossphone.rush.Pixels;
import dev.ossphone.rush.Place;
import dev.ossphone.rush.Power;
import dev.ossphone.rush.Run;
import dev.ossphone.rush.Track;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Minecart Rush: run down three lanes of rails as yourself, past trains, over fences and under beams. */
public final class RushApp implements PhoneApp {
   private static final float SWIPE = 26.0F;
   /** One after the other, so that the newest is what stays. */
   private static final java.util.concurrent.ExecutorService SAVER = java.util.concurrent.Executors.newSingleThreadExecutor(Thread.ofVirtual().factory());

   /** What the next step of a power costs, and one totem. */
   private static final int[] PRICES = {100, 250, 500, 1000, 2000};
   private static final int TOTEM_PRICE = 200;
   private static final int TOTEMS = 9;

   private enum Stage { READY, RUNNING, PAUSED, OVER }

   private enum Page { HOME, SHOP, STATS, SOUND }

   private final Hits hits = new Hits();
   private Track track;
   private Loading loading = new Loading();
   private double loadingFor;
   private Run run = new Run(1L);
   private final Hunter hunter = new Hunter();
   /** Seconds since a totem broke, or less than 0: it flies up in front of everything. */
   private double totem = -1.0;
   private Stage stage = Stage.READY;
   private long last;
   /** 1: the camera shows the player's face; it swings behind them when they start. */
   private float front = 1.0F;
   private double fall = -1.0;
   /** Seconds until a paused run goes on. */
   private double countdown;
   private float health = -1.0F;
   private Page page = Page.HOME;
   private boolean record;
   // What is kept.
   private int best = -1;
   private int gold;
   private final int[] levels = new int[Power.values().length];
   private int totems;
   private int runs;
   private double blocks;
   private double furthest;
   private int goldEver;
   private int powers;
   /** How loud, 0 to 10. The game's effects are much sharper than its songs: they start at half. */
   private int musicVolume = 10;
   private int soundVolume = 5;
   /** How much of this run is already in what is kept. */
   private int savedGold;
   private double savedBlocks;
   private int savedPowers;
   private boolean broughtTotem;
   // What shows for a moment: seconds left.
   private double flash;
   private Color flashColor = Color.WHITE;
   private double said;
   private double saidFor;
   private String saying = "";
   /** The place just reached, while its name shows. */
   private Place arrived;
   private int combo;
   private double lastCoin;
   private int steps;
   private float pressX;
   private float pressY;
   private boolean swiping;

   // ------------------------------------------------------------ life

   @Override
   public void opened(PhoneOS os) {
      this.last = 0L;
      if (this.track != null) {
         this.track.refresh();
      }

      if (this.best < 0) {
         this.load();
      }
   }

   @Override
   public void closed() {
      this.pause();
   }

   private int touches;
   private long touchedAt;

   /** No run, and nobody touched anything for a moment: half as many pictures look the same. */
   private boolean calm() {
      long t = System.nanoTime();
      if (this.hits.revision() != this.touches || this.stage == Stage.RUNNING || this.loading.on()) {
         this.touches = this.hits.revision();
         this.touchedAt = t;
      }

      return t - this.touchedAt > 2_500_000_000L;
   }

   @Override
   public void rest() {
      if (this.stage == Stage.READY) {
         this.track = null;
         this.loading = new Loading();
      }
   }

   private void pause() {
      if (this.stage == Stage.RUNNING) {
         this.stage = Stage.PAUSED;
         this.bank();
      }

      this.countdown = 0.0;
   }

   private void start() {
      this.start(false);
   }

   /** @param again right after another run: the Warden is still there */
   private void start(boolean again) {
      this.bank();
      this.broughtTotem = this.totems > 0;
      this.run = new Run(System.nanoTime(), this.levels.clone(), this.broughtTotem ? 1 : 0);
      this.savedGold = 0;
      this.savedBlocks = 0.0;
      this.savedPowers = 0;
      this.runs++;
      this.stage = Stage.RUNNING;
      this.page = Page.HOME;
      this.fall = -1.0;
      this.countdown = 0.0;
      this.record = false;
      this.flash = 0.0;
      this.arrive(Place.RAVINE, 2.2);
      this.hunter.meet(again);
      this.totem = -1.0;
      if (this.track != null) {
         this.track.clear(again);
      }

      this.steps = 0;
      this.health = Device.get().health();
      this.save();
   }

   private void resume() {
      this.stage = Stage.RUNNING;
      this.countdown = 3.0;
      this.health = Device.get().health();
   }

   /** Ends a paused run by choice. */
   private void end() {
      this.score();
      this.home();
   }

   private void home() {
      this.stage = Stage.READY;
      this.page = Page.HOME;
      this.run = new Run(1L);
      this.hunter.leave();
      this.savedGold = 0;
      this.savedBlocks = 0.0;
      this.savedPowers = 0;
      this.fall = -1.0;
   }

   private void score() {
      this.record = this.run.score() > this.best && this.best > 0;
      this.best = Math.max(this.best, this.run.score());
      this.bank();
   }

   /** Puts what this run brought so far into what is kept. */
   private void bank() {
      if (this.run.z <= this.savedBlocks) {
         return;
      }

      this.gold += this.run.collected - this.savedGold;
      this.goldEver += this.run.collected - this.savedGold;
      this.blocks += this.run.z - this.savedBlocks;
      this.powers += this.run.powers - this.savedPowers;
      this.furthest = Math.max(this.furthest, this.run.z);
      this.savedGold = this.run.collected;
      this.savedBlocks = this.run.z;
      this.savedPowers = this.run.powers;
      this.save();
   }

   private void play(String name, float volume, float pitch) {
      if (this.soundVolume > 0) {
         Device.get().sound(name, volume * this.soundVolume / 10.0F, pitch);
      }
   }

   private void say(String text, double seconds) {
      this.saying = text;
      this.said = seconds;
      this.saidFor = seconds;
      this.arrived = null;
   }

   private void arrive(Place p, double seconds) {
      this.choose(p);
      this.say(p.label, seconds);
      this.arrived = p;
   }

   private void flash(Color color) {
      this.flashColor = color;
      this.flash = 0.6;
   }

   /** Sounds and flashes for what just happened. */
   private void events() {
      for (Run.Event e = this.run.events.poll(); e != null; e = this.run.events.poll()) {
         switch (e) {
            case COIN -> {
               // A row of gold climbs in pitch.
               this.combo = this.run.time - this.lastCoin < 0.6 ? Math.min(12, this.combo + 1) : 0;
               this.lastCoin = this.run.time;
               this.coinPop = 1.0;
               this.play("entity.experience_orb.pickup", 0.3F, 0.8F + this.combo * 0.06F);
               this.track.burst(Track.Burst.COIN, this.run);
            }
            case JUMP -> {
               this.play("entity.bat.takeoff", 0.16F, 1.5F);
               if (this.run.left(Power.BOOTS) > 0.0F) {
                  this.track.burst(Track.Burst.JUMP, this.run);
               }
            }
            case SLIDE -> {
               this.play("entity.player.attack.sweep", 0.2F, 1.3F);
               this.track.burst(Track.Burst.SLIDE, this.run);
            }
            case LAND -> {
               this.play(Place.at(this.run.z).step, 0.4F, 0.8F);
               this.track.burst(Track.Burst.LAND, this.run);
            }
            case BUMP -> {
               this.play("entity.player.hurt", 0.7F, 1.0F);
               this.play("entity.warden.nearby_closest", 0.9F, 1.0F);
               this.track.burst(Track.Burst.BUMP, this.run);
               this.flash(new Color(220, 30, 30, 90));
            }
            case CRASH -> {
               this.play("entity.player.big_fall", 1.0F, 0.8F);
               this.play("block.anvil.land", 0.3F, 0.7F);
               this.track.burst(Track.Burst.CRASH, this.run);
            }
            case POWER -> {
               this.play(this.run.got == Power.ELYTRA ? "item.armor.equip_elytra" : "entity.player.levelup", 0.6F, 1.3F);
               this.track.burst(Track.Burst.POWER, this.run);
               this.say(this.run.got.label, 1.4);
               if (this.run.got == Power.ELYTRA) {
                  this.play("entity.firework_rocket.launch", 1.0F, 1.0F);
                  this.track.launch(this.run);
               }
            }
            case SAVED -> {
               this.play("item.totem.use", 1.0F, 1.0F);
               this.flash(new Color(255, 226, 90, 130));
               this.track.burst(Track.Burst.TOTEM, this.run);
               this.hunter.shake();
               this.totem = 0.0;
               this.say("Saved by the totem!", 1.6);
               if (this.broughtTotem && this.run.totems == 0) {
                  this.broughtTotem = false;
                  this.totems--;
                  this.save();
               }
            }
            case PLACE -> {
               this.play("entity.enderman.teleport", 0.5F, 0.7F);
               this.flash(new Color(140, 40, 230, 190));
               this.arrive(Place.at(this.run.z), 2.2);
               this.track.burst(Track.Burst.PORTAL, this.run);
            }
            case TRAIN -> this.play("block.bell.use", 0.3F, 1.2F);
         }
      }

      int step = (int)(this.run.stride / Math.PI + 0.5);
      if (step != this.steps) {
         this.steps = step;
         if (this.run.grounded() && this.run.sliding <= 0.0 && !this.run.flying()) {
            this.play(Place.at(this.run.z).step, 0.12F, 0.95F + step % 3 * 0.05F);
         }
      }
   }

   /** What the Warden does can be heard. */
   private void heard() {
      for (Hunter.Event e = this.hunter.events.poll(); e != null; e = this.hunter.events.poll()) {
         switch (e) {
            case DIG -> this.play("entity.warden.emerge", 0.8F, 1.25F);
            case ROAR -> this.play("entity.warden.roar", 1.0F, 1.15F);
            case STEP -> this.play("entity.ravager.step", 0.4F * this.hunter.near(), 0.8F);
            case BEAT -> this.play("entity.warden.heartbeat", 0.8F * this.hunter.near(), 1.0F);
            case HIT -> this.play("entity.warden.attack_impact", 1.0F, 0.9F);
         }
      }
   }

   private void time() {
      long now = System.nanoTime();
      double dt = this.last == 0L ? 0.0 : (now - this.last) / 1.0E9;
      this.last = now;
      if (this.stage == Stage.RUNNING) {
         float h = Device.get().health();
         // Something else needs the player: the phone was away, the game took over, or something hurts.
         if (dt > 0.4 || h < this.health || !Device.get().usingPhone()) {
            this.pause();
         }

         this.health = h;
      }

      dt = Math.min(dt, 0.1);
      this.dt = dt;
      if (this.stage == Stage.READY) {
         this.front = 1.0F;
      } else {
         // It turns away from the player's face only after the fright.
         if (this.hunter.meeting < 0.75) {
            this.front = Math.max(0.0F, this.front - (float)dt / 0.8F);
         }
      }

      if (this.totem >= 0.0) {
         this.totem = this.totem > 2.0 ? -1.0 : this.totem + (this.stage == Stage.PAUSED ? 0.0 : dt);
      }

      if (this.stage == Stage.RUNNING) {
         if (this.countdown > 0.0) {
            this.countdown -= dt;
         } else if (this.hunter.meeting > 0.0) {
            this.hunter.advance(this.run, -1.0, dt);
            this.heard();
         } else {
            this.run.advance(dt);
            this.events();
            this.hunter.advance(this.run, -1.0, dt);
            this.heard();
            this.flash -= dt;
            this.said -= dt;
            if (this.run.over) {
               this.stage = Stage.OVER;
               this.fall = 0.0;
               this.score();
            }
         }
      } else if (this.stage == Stage.OVER) {
         this.fall += dt;
         this.hunter.advance(this.run, this.fall, dt);
         this.heard();
      }
   }

   private double dt;

   // ------------------------------------------------------------ picture

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.hits.clear();
      if (this.track == null) {
         this.track = new Track(256, 546);
      }

      this.mouseX = mx;
      this.mouseY = my;
      this.px.use(this.track.picture("font/ascii"), os.fonts::bold);
      this.time();
      if (this.loading.on()) {
         // Where a pack has no such picture nothing comes: not longer than a few seconds.
         double part = this.track.part();
         this.loadingFor += this.dt;
         if (this.loadingFor > 3.0 && Device.get().texturesComing() == 0) {
            part = 1.0;
         }

         // Behind the page, so that nothing is drawn for the very first time when it goes.
         this.track.draw(this.run, this.hunter, this.front, (float)this.fall, System.nanoTime() / 1.0E9 % 10000.0, this.dt);
         this.track.image();
         if (this.loading.show(g, os, PhoneOS.W, PhoneOS.H, "Minecart Rush", new Color(0x5E9BE8), new Color(0x23406E), part)) {
            return;
         }
      }

      this.music();
      this.track.draw(this.run, this.hunter, this.front, (float)this.fall, System.nanoTime() / 1.0E9 % 10000.0, this.dt);
      for (; this.track.bangs > 0; this.track.bangs--) {
         this.play("entity.firework_rocket.blast", 0.8F, 0.9F + 0.1F * this.track.bangs);
         this.play("entity.firework_rocket.twinkle", 0.5F, 1.0F);
      }

      Object was = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
      g.drawImage(this.track.image(), 0, 0, PhoneOS.W, PhoneOS.H, null);
      if (was != null) {
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, was);
      }

      if (this.stage != Stage.READY && this.flash > 0.0) {
         g.setColor(new Color(this.flashColor.getRed(), this.flashColor.getGreen(), this.flashColor.getBlue(), (int)(Math.min(1.0, this.flash / 0.6) * this.flashColor.getAlpha())));
         g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      }

      if (this.stage != Stage.READY && this.totem >= 0.0) {
         this.totem(g);
      }

      String view = this.page + " " + this.stage + (this.stage == Stage.OVER && this.fall > 1.35);
      if (!view.equals(this.view)) {
         this.view = view;
         this.seen = 0.0;
      }

      this.seen += this.dt;
      // New panels rise into place.
      this.rise = (float)(46.0 * Math.exp(-this.seen * 11.0));
      if (this.page != Page.HOME) {
         this.dim(g, 170);
         if (this.page == Page.SHOP) {
            this.shop(g);
         } else if (this.page == Page.STATS) {
            this.stats(g);
         } else {
            this.head(g, "SOUND");
            Pixels.panel(g, Pixels.Style.PANEL, 18.0F, 250.0F + this.rise, PhoneOS.W - 36.0F, 330.0F);
            this.sliders(g, 300.0F + this.rise, 130.0F);
            this.px.center(g, "Pull the bars, or press the pictures", MIDDLE, 610.0F, 2.0F, Pixels.SOFT);
         }

         return;
      }

      switch (this.stage) {
         case READY -> this.ready(g);
         case RUNNING -> {
            this.numbers(g);
            if (this.countdown > 0.0) {
               float part = (float)(this.countdown - Math.floor(this.countdown));
               float k = 20.0F + part * part * part * 14.0F;
               this.px.outline(g, String.valueOf((int)Math.ceil(this.countdown)), MIDDLE, 470.0F - k * 3.5F, k, Pixels.WHITE);
            } else {
               this.hits.add(PhoneOS.W - 88.0F, 62.0F, 88.0F, 76.0F, this::pause);
               double fright = this.hunter.fright();
               if (this.hunter.meeting <= 0.0) {
                  this.sayings(g);
               } else if (this.front > 0.9F && fright >= 0.0 && fright < 0.8) {
                  float k = 15.0F * (1.0F + 0.8F * (float)Math.exp(-fright * 18.0));
                  this.px.outline(g, "!", MIDDLE - 120.0F, 400.0F - k * 3.5F, k, new Color(255, 92, 70));
               }
            }
         }
         case PAUSED -> {
            this.numbers(g);
            this.dim(g, 130);
            float y = 270.0F + this.rise;
            Pixels.panel(g, Pixels.Style.PANEL, 46.0F, y, 420.0F, 540.0F);
            this.sliders(g, y + 372.0F, 72.0F);
            this.px.center(g, "PAUSED", MIDDLE, y + 34.0F, 6.0F, Pixels.WHITE);
            this.button(g, Pixels.Style.GREEN, "Go on", 98.0F, y + 104.0F, 316.0F, 72.0F, 4.0F, this::resume);
            this.button(g, Pixels.Style.STONE, "Start again", 98.0F, y + 188.0F, 316.0F, 72.0F, 4.0F, this::again);
            this.button(g, Pixels.Style.RED, "End run", 98.0F, y + 272.0F, 316.0F, 72.0F, 4.0F, this::end);
         }
         case OVER -> {
            if (this.fall < 1.35) {
               this.numbers(g);
            } else {
               this.over(g);
            }
         }
      }
   }

   private static final float MIDDLE = PhoneOS.W * 0.5F;
   private final Pixels px = new Pixels();
   private float mouseX;
   private float mouseY;
   private String view = "";
   private double seen;
   private float rise;
   private double coinPop;

   private void dim(Graphics2D g, int alpha) {
      g.setColor(new Color(8, 10, 16, (int)(alpha * Math.min(1.0, this.seen * 7.0))));
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
   }

   private boolean over(float x, float y, float w, float h) {
      return this.mouseX >= x && this.mouseX < x + w && this.mouseY >= y && this.mouseY < y + h;
   }

   private void tap(float x, float y, float w, float h, Runnable run) {
      this.hits.add(x, y, w, h, () -> {
         this.play("ui.button.click", 0.4F, 1.0F);
         run.run();
      });
   }

   private void button(Graphics2D g, Pixels.Style style, String label, float x, float y, float w, float h, float k, Runnable run) {
      Pixels.button(g, style, x, y, w, h, this.over(x, y, w, h));
      this.px.center(g, label, x + w * 0.5F, y + (h - 6.0F - k * 7.0F) * 0.5F, k, Pixels.WHITE);
      this.tap(x, y, w, h, run);
   }

   /** A button with a small picture before its name. */
   private void button(Graphics2D g, String picture, String label, float x, float y, float w, float h, Runnable run) {
      Pixels.button(g, Pixels.Style.STONE, x, y, w, h, this.over(x, y, w, h));
      float all = 38.0F + this.px.width(g, label, 2.75F);
      this.picture(g, picture, x + (w - all) * 0.5F, y + h * 0.5F - 19.0F, 30.0F);
      this.px.shade(g, label, x + (w - all) * 0.5F + 38.0F, y + h * 0.5F - 13.0F, 2.75F, Pixels.WHITE);
      this.tap(x, y, w, h, run);
   }

   // ------------------------------------------------------------ how loud

   private static final float BAR_X = 142.0F;
   private static final float BAR_W = 268.0F;
   /** The bar being pulled: 0 music, 1 sounds, -1 none. */
   private int pulled = -1;
   private int before = 5;
   private int songsBefore = 10;

   private void sliders(Graphics2D g, float y, float step) {
      this.slider(g, 0, Pixels.NOTE, "Music", this.musicVolume, y);
      this.slider(g, 1, Pixels.SPEAKER, "Sounds", this.soundVolume, y + step);
   }

   private void slider(Graphics2D g, int which, String[] icon, String label, int value, float y) {
      Pixels.button(g, value > 0 ? Pixels.Style.STONE : Pixels.Style.OFF, 66.0F, y, 60.0F, 56.0F, this.over(66.0F, y, 60.0F, 56.0F));
      Pixels.icon(g, icon, 82.0F, y + 11.0F, 3.5F, value > 0 ? Pixels.WHITE : new Color(120, 126, 142));
      this.px.text(g, label, BAR_X, y + 2.0F, 2.25F, Pixels.SOFT);
      this.px.right(g, value == 0 ? "Off" : String.valueOf(value), BAR_X + BAR_W + 36.0F, y + 28.0F, 2.5F, value > 0 ? Pixels.WHITE : Pixels.SOFT);
      for (int i = 0; i < 10; i++) {
         float x = BAR_X + i * BAR_W / 10.0F * 0.94F;
         Pixels.rect(g, new Color(14, 16, 22), x, y + 24.0F, 22.0F, 28.0F);
         if (i < value) {
            Pixels.rect(g, new Color(0x58A83C), x + 2.0F, y + 26.0F, 18.0F, 24.0F);
            Pixels.rect(g, new Color(0x8FDD62), x + 2.0F, y + 26.0F, 18.0F, 5.0F);
         }
      }

      this.hits.add(66.0F, y, 60.0F, 56.0F, () -> {
         int old = which == 0 ? this.songsBefore : this.before;
         if (value > 0) {
            if (which == 0) {
               this.songsBefore = value;
            } else {
               this.before = value;
            }
         }

         this.loud(which, value > 0 ? 0 : old);
      });
      this.hits.add(BAR_X - 12.0F, y + 10.0F, BAR_W + 14.0F, 52.0F, () -> {
         this.pulled = which;
         this.pull(this.pressX);
      });
   }

   private void pull(float x) {
      this.loud(this.pulled, Math.max(0, Math.min(10, (int)Math.ceil((x - BAR_X) / (BAR_W * 0.094F)))));
   }

   private void loud(int which, int value) {
      if (value != (which == 0 ? this.musicVolume : this.soundVolume)) {
         if (which == 0) {
            this.musicVolume = value;
         } else {
            this.soundVolume = value;
            this.play("entity.experience_orb.pickup", 0.5F, 1.0F);
         }

         this.save();
      }
   }

   private void picture(Graphics2D g, String name, float x, float y, float size) {
      Pixels.picture(g, this.track.picture(name), x, y, size);
   }

   /** A picture and a number on dark glass; returns how wide it is. */
   private float chip(Graphics2D g, String picture, String text, float x, float y, Color color, float pop) {
      float w = this.chipWidth(g, text);
      Pixels.box(g, Pixels.GLASS, x, y, w, 46.0F);
      this.picture(g, picture, x + 10.0F - pop, y + 7.0F - pop, 32.0F + pop * 2.0F);
      this.px.shade(g, text, x + 48.0F, y + 12.0F, 3.0F, color);
      return w;
   }

   private float chipWidth(Graphics2D g, String text) {
      return 62.0F + this.px.width(g, text, 3.0F);
   }

   private void ready(Graphics2D g) {
      g.setPaint(new GradientPaint(0.0F, 60.0F, new Color(0, 0, 0, 90), 0.0F, 380.0F, new Color(0, 0, 0, 0)));
      g.fillRect(0, 0, PhoneOS.W, 380);
      g.setPaint(new GradientPaint(0.0F, 740.0F, new Color(0, 0, 0, 0), 0.0F, 900.0F, new Color(0, 0, 0, 160)));
      g.fillRect(0, 740, PhoneOS.W, PhoneOS.H - 740);
      float bob = (float)Math.sin(System.nanoTime() / 1.0E9 % 1000.0 * 1.9) * 5.0F;
      this.px.title(g, "MINECART", MIDDLE, 94.0F + bob * 0.6F, 7.5F, new Color(238, 242, 250), new Color(176, 186, 208), new Color(84, 92, 116));
      this.px.title(g, "RUSH", MIDDLE, 172.0F + bob, 15.0F, new Color(255, 222, 88), new Color(246, 168, 32), new Color(140, 74, 14));
      String purse = String.valueOf(this.gold);
      String top = String.valueOf(Math.max(0, this.best));
      float x = MIDDLE - (this.chipWidth(g, purse) + (this.best > 0 ? 12.0F + this.chipWidth(g, top) : 0.0F)) * 0.5F;
      x += this.chip(g, "item/gold_ingot", purse, x, 316.0F, Pixels.WHITE, 0.0F) + 12.0F;
      if (this.best > 0) {
         this.chip(g, "item/nether_star", top, x, 316.0F, Pixels.GOLD, 0.0F);
      }

      this.button(g, Pixels.Style.GREEN, "RUN", 96.0F, 786.0F, 320.0F, 90.0F, 6.5F, this::start);
      this.button(g, "item/emerald", "Shop", 24.0F, 892.0F, 150.0F, 60.0F, () -> this.page = Page.SHOP);
      this.button(g, "item/book", "Stats", 184.0F, 892.0F, 154.0F, 60.0F, () -> this.page = Page.STATS);
      this.button(g, "block/note_block", "Sound", 348.0F, 892.0F, 140.0F, 60.0F, () -> this.page = Page.SOUND);
      this.px.center(g, "Arrow keys, or swipe with the mouse", MIDDLE, 980.0F, 2.25F, Pixels.WHITE);
      this.px.center(g, "Up: jump   Down: slide", MIDDLE, 1008.0F, 2.25F, Pixels.SOFT);
   }

   // ------------------------------------------------------------ shop and stats

   private void head(Graphics2D g, String title) {
      this.px.outline(g, title, MIDDLE, 78.0F, 6.0F, Pixels.WHITE);
      this.button(g, Pixels.Style.STONE, "Back", 24.0F, 946.0F, 150.0F, 60.0F, 3.0F, () -> this.page = Page.HOME);
   }

   private void shop(Graphics2D g) {
      this.head(g, "SHOP");
      String purse = String.valueOf(this.gold);
      this.chip(g, "item/gold_ingot", purse, MIDDLE - this.chipWidth(g, purse) * 0.5F, 134.0F, Pixels.GOLD, 0.0F);
      for (Power p : Power.values()) {
         int i = p.ordinal();
         float y = 196.0F + i * 146.0F + this.rise * (1.0F + i * 0.5F);
         boolean totem = p == Power.TOTEM;
         int level = this.levels[i];
         boolean full = totem ? this.totems >= TOTEMS : level >= Power.LEVELS;
         int price = totem ? TOTEM_PRICE : (full ? 0 : PRICES[level]);
         Pixels.panel(g, Pixels.Style.PANEL, 18.0F, y, PhoneOS.W - 36.0F, 136.0F);
         Pixels.panel(g, Pixels.Style.SLOT, 34.0F, y + 26.0F, 84.0F, 84.0F);
         this.picture(g, p.picture, 46.0F, y + 38.0F, 60.0F);
         this.px.shade(g, p.label, 134.0F, y + 22.0F, 3.0F, Pixels.WHITE);
         this.px.text(g, p.text, 134.0F, y + 53.0F, 2.0F, Pixels.SOFT);
         if (totem) {
            this.px.shade(g, "You have " + this.totems, 134.0F, y + 78.0F, 2.25F, Pixels.GOLD);
            this.px.text(g, "One goes with each run", 134.0F, y + 104.0F, 2.0F, Pixels.SOFT);
         } else {
            for (int k = 0; k < Power.LEVELS; k++) {
               Pixels.rect(g, new Color(14, 16, 22), 134.0F + k * 28.0F, y + 78.0F, 24.0F, 12.0F);
               if (k < level) {
                  Pixels.rect(g, Pixels.GOLD, 136.0F + k * 28.0F, y + 80.0F, 20.0F, 8.0F);
                  Pixels.rect(g, new Color(255, 236, 150), 136.0F + k * 28.0F, y + 80.0F, 20.0F, 3.0F);
               }
            }

            String now = seconds(p.seconds(level));
            this.px.shade(g, full ? now : now + " > " + seconds(p.seconds(level + 1)), 134.0F, y + 102.0F, 2.0F, Pixels.WHITE);
         }

         boolean can = !full && this.gold >= price;
         float bx = PhoneOS.W - 148.0F;
         float by = y + 38.0F;
         Pixels.button(g, can ? Pixels.Style.GREEN : Pixels.Style.OFF, bx, by, 114.0F, 60.0F, can && this.over(bx, by, 114.0F, 60.0F));
         Color ink = can ? Pixels.WHITE : new Color(140, 146, 162);
         if (full) {
            this.px.center(g, "Full", bx + 57.0F, by + 17.0F, 2.75F, ink);
         } else {
            float w = 28.0F + this.px.width(g, String.valueOf(price), 2.5F);
            this.picture(g, "item/gold_ingot", bx + 57.0F - w * 0.5F, by + 14.0F, 24.0F);
            this.px.shade(g, String.valueOf(price), bx + 57.0F - w * 0.5F + 28.0F, by + 18.0F, 2.5F, ink);
         }

         if (can) {
            this.hits.add(bx, by, 114.0F, 60.0F, () -> {
               this.gold -= price;
               if (totem) {
                  this.totems++;
               } else {
                  this.levels[i]++;
               }

               this.play("entity.player.levelup", 0.4F, 1.5F);
               this.save();
            });
         }
      }
   }

   private static String seconds(double s) {
      return (s == Math.rint(s) ? String.valueOf((int)s) : String.valueOf(s)) + " s";
   }

   private void stats(Graphics2D g) {
      this.head(g, "STATS");
      String[][] rows = {
         {"item/nether_star", "Best score", String.valueOf(Math.max(0, this.best))}, {"item/iron_boots", "Furthest", (int)this.furthest + " m"},
         {"item/ender_pearl", "Reached", this.furthest >= 2150.0 ? "All places" : Place.at(this.furthest).title()}, {"item/minecart", "Runs", String.valueOf(this.runs)},
         {"block/rail", "All the way", (long)this.blocks + " m"}, {"item/gold_ingot", "Gold found", String.valueOf(this.goldEver)}, {"item/chest_minecart", "Items", String.valueOf(this.powers)}
      };
      for (int i = 0; i < rows.length; i++) {
         float y = 150.0F + i * 108.0F + this.rise * (1.0F + i * 0.4F);
         Pixels.panel(g, Pixels.Style.PANEL, 18.0F, y, PhoneOS.W - 36.0F, 98.0F);
         Pixels.panel(g, Pixels.Style.SLOT, 32.0F, y + 17.0F, 64.0F, 64.0F);
         this.picture(g, rows[i][0], 42.0F, y + 27.0F, 44.0F);
         this.px.text(g, rows[i][1], 114.0F, y + 40.0F, 2.5F, Pixels.SOFT);
         this.px.right(g, rows[i][2], PhoneOS.W - 38.0F, y + 38.0F, 3.0F, i == 0 ? Pixels.GOLD : Pixels.WHITE);
      }
   }

   // ------------------------------------------------------------ while running

   private void numbers(Graphics2D g) {
      this.px.outline(g, String.valueOf(this.run.score()), MIDDLE, 72.0F, 6.0F, Pixels.WHITE);
      // How far it is to the next portal.
      Place here = Place.at(this.run.z);
      float part = (float)(1.0 - (Place.end(this.run.z) - this.run.z) / here.length);
      Pixels.box(g, Pixels.GLASS, MIDDLE - 92.0F, 128.0F, 184.0F, 18.0F);
      Pixels.rect(g, here.color, MIDDLE - 88.0F, 132.0F, 176.0F * part, 10.0F);
      Pixels.rect(g, new Color(255, 255, 255, 90), MIDDLE - 88.0F, 132.0F, 176.0F * part, 3.0F);
      this.coinPop = Math.max(0.0, this.coinPop - this.dt * 5.0);
      this.chip(g, "item/gold_ingot", String.valueOf(this.run.collected), 16.0F, 72.0F, Pixels.WHITE, (float)this.coinPop * 5.0F);
      Pixels.box(g, Pixels.GLASS, PhoneOS.W - 68.0F, 72.0F, 52.0F, 46.0F);
      Pixels.rect(g, Pixels.WHITE, PhoneOS.W - 52.0F, 84.0F, 7.0F, 22.0F);
      Pixels.rect(g, Pixels.WHITE, PhoneOS.W - 39.0F, 84.0F, 7.0F, 22.0F);
      this.helpers(g);
   }

   /** What still helps, and for how long. */
   private void helpers(Graphics2D g) {
      float y = 128.0F;
      for (Power p : Power.values()) {
         float left = this.run.left(p);
         if (left > 0.0F || p == Power.TOTEM && this.run.totems > 0) {
            // In its last moments it blinks.
            boolean ending = p != Power.TOTEM && left < 0.25F;
            Pixels.box(g, Pixels.GLASS, 16.0F, y, 60.0F, p == Power.TOTEM ? 56.0F : 64.0F);
            if (!ending || System.nanoTime() / 150_000_000L % 2L == 0L) {
               this.picture(g, p.picture, 26.0F, y + 7.0F, 40.0F);
            }

            if (p == Power.TOTEM) {
               if (this.run.totems > 1) {
                  this.px.shade(g, String.valueOf(this.run.totems), 60.0F, y + 34.0F, 2.25F, Pixels.WHITE);
               }
            } else {
               Pixels.rect(g, new Color(0, 0, 0, 150), 24.0F, y + 51.0F, 44.0F, 6.0F);
               Pixels.rect(g, ending ? new Color(255, 104, 76) : new Color(120, 220, 90), 24.0F, y + 51.0F, 44.0F * Math.min(1.0F, left), 6.0F);
            }

            y += 70.0F;
         }
      }
   }

   /** The totem comes up from below, turns in front of the player and is gone: the way the game shows it. */
   private void totem(Graphics2D g) {
      java.awt.image.BufferedImage image = this.track.picture("item/totem_of_undying");
      if (image == null) {
         return;
      }

      double f = Math.min(1.0, this.totem / 2.0);
      double a = f * f;
      double b = f * a;
      double way = (10.25 * b * a - 24.95 * a * a + 25.5 * b - 13.8 * a + 4.0 * f) * Math.PI;
      double size = 40.0 + 330.0 * Math.sin(way);
      if (size < 4.0) {
         return;
      }

      double turn = Math.toRadians(900.0 * Math.abs(Math.sin(way)));
      double aside = Math.abs(Math.sin(way * 2.0));
      java.awt.geom.AffineTransform was = g.getTransform();
      Object soft = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
      g.translate(MIDDLE + aside * 70.0, 500.0 - aside * 60.0);
      g.rotate(Math.toRadians(6.0 * Math.cos(f * 8.0)));
      // A picture one dot thick: its copies from back to front, a little apart.
      double wide = Math.cos(turn);
      double deep = Math.sin(turn) * size / 16.0;
      for (int i = 0; i <= 8; i++) {
         double at = (i / 8.0 - 0.5) * (wide >= 0.0 ? 1.0 : -1.0);
         double w = size * wide;
         g.drawImage(i == 8 ? image : this.darker(image), new java.awt.geom.AffineTransform(w / image.getWidth(), 0.0, 0.0, size / image.getHeight(), -w * 0.5 + deep * at, -size * 0.5), null);
      }

      g.setTransform(was);
      if (soft != null) {
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, soft);
      }
   }

   private java.awt.image.BufferedImage dark;
   private java.awt.image.BufferedImage darkOf;

   private java.awt.image.BufferedImage darker(java.awt.image.BufferedImage image) {
      if (this.darkOf != image) {
         this.darkOf = image;
         this.dark = new java.awt.image.BufferedImage(image.getWidth(), image.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
         for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
               int c = image.getRGB(x, y);
               this.dark.setRGB(x, y, c & 0xFF000000 | (c >> 1 & 0x7F7F7F) + (c >> 2 & 0x3F3F3F));
            }
         }
      }

      return this.dark;
   }

   /** What just happened, in big letters that jump out; a new place on a band of its own. */
   private void sayings(Graphics2D g) {
      if (this.said <= 0.0) {
         return;
      }

      double t = this.saidFor - this.said;
      if (this.arrived == null) {
         float fits = 460.0F / Math.max(1.0F, this.px.width(g, this.saying, 1.0F));
         float k = Math.min(fits, 4.5F * (1.0F + 0.7F * (float)Math.exp(-t * 14.0)));
         this.px.outline(g, this.saying, MIDDLE, 262.0F - k * 3.5F, k, Pixels.GOLD);
         return;
      }

      float open = (float)Math.min(1.0, Math.min(t * 6.0, this.said * 5.0));
      float h = 124.0F * open;
      float y = 270.0F - h * 0.5F;
      g.setColor(new Color(8, 10, 16, 165));
      g.fill(new java.awt.geom.Rectangle2D.Float(0.0F, y, PhoneOS.W, h));
      Pixels.rect(g, this.arrived.color, 0.0F, y, PhoneOS.W, 5.0F);
      Pixels.rect(g, this.arrived.color, 0.0F, y + h - 5.0F, PhoneOS.W, 5.0F);
      if (open > 0.95F) {
         boolean plays = this.musicVolume > 0 && this.song != null;
         this.px.center(g, this.arrived.title().toUpperCase(java.util.Locale.ROOT), MIDDLE, plays ? 226.0F : 248.0F, 6.5F, Pixels.WHITE);
         if (plays) {
            String name = title(this.song);
            float w = 30.0F + this.px.width(g, name, 2.5F);
            Pixels.icon(g, Pixels.NOTE, MIDDLE - w * 0.5F, 291.0F, 2.5F, this.arrived.color);
            this.px.shade(g, name, MIDDLE - w * 0.5F + 30.0F, 292.0F, 2.5F, Pixels.SOFT);
         }
      }
   }

   private void over(Graphics2D g) {
      this.dim(g, 140);
      float y = 262.0F + this.rise;
      Pixels.panel(g, Pixels.Style.PANEL, 46.0F, y, 420.0F, 520.0F);
      this.px.center(g, this.record ? "NEW BEST!" : "YOU RAN", MIDDLE, y + 32.0F, 4.5F, this.record ? Pixels.GOLD : Pixels.SOFT);
      // The score counts up.
      double part = Math.min(1.0, this.seen / 0.7);
      this.px.center(g, String.valueOf((int)(this.run.score() * (1.0 - (1.0 - part) * (1.0 - part)))), MIDDLE, y + 82.0F, 11.0F, Pixels.WHITE);
      String[][] rows = {{"block/rail", "Distance", (int)this.run.z + " m"}, {"item/gold_ingot", "Gold", "+" + this.run.collected}, {"item/nether_star", "Best", String.valueOf(this.best)}};
      for (int i = 0; i < rows.length; i++) {
         float ry = y + 186.0F + i * 50.0F;
         Pixels.box(g, new Color(0, 0, 0, 90), 70.0F, ry, 372.0F, 44.0F);
         this.picture(g, rows[i][0], 80.0F, ry + 7.0F, 30.0F);
         this.px.text(g, rows[i][1], 122.0F, ry + 13.0F, 2.5F, Pixels.SOFT);
         this.px.right(g, rows[i][2], 430.0F, ry + 13.0F, 2.75F, i == 1 ? Pixels.GOLD : Pixels.WHITE);
      }

      this.button(g, Pixels.Style.GREEN, "Run again", 70.0F, y + 348.0F, 372.0F, 78.0F, 4.5F, () -> this.start(true));
      this.button(g, Pixels.Style.STONE, "Shop", 70.0F, y + 438.0F, 180.0F, 60.0F, 3.0F, () -> {
         this.home();
         this.page = Page.SHOP;
      });
      this.button(g, Pixels.Style.STONE, "Home", 262.0F, y + 438.0F, 180.0F, 60.0F, 3.0F, this::home);
   }

   private void again() {
      this.score();
      this.start(true);
   }

   // ------------------------------------------------------------ music

   private String song;

   /** One of the songs of a place; the Nether has only its own. */
   private void choose(Place p) {
      this.song = p.songs[java.util.concurrent.ThreadLocalRandom.current().nextInt(p.songs.length)];
   }

   /** Asked for with every picture: it fades when the phone is put away. */
   private void music() {
      if (this.musicVolume > 0) {
         boolean quiet = this.stage == Stage.PAUSED || this.stage == Stage.OVER || this.countdown > 0.0 || this.hunter.meeting > 0.0 || this.page != Page.HOME;
         Device.get().music(this.stage == Stage.READY ? "music.menu" : this.song, this.musicVolume / 10.0F * (this.stage == Stage.READY ? 1.0F : (quiet ? 0.3F : 1.0F) * (this.song.endsWith("pigstep") ? 0.82F : 0.95F)));
      } else {
         Device.get().music(null, 0.0F);
      }
   }

   private static String title(String song) {
      String name = song.substring(song.lastIndexOf('.') + 1);
      return Character.toUpperCase(name.charAt(0)) + name.substring(1);
   }

   // ------------------------------------------------------------ playing

   private boolean playing() {
      return this.stage == Stage.RUNNING && this.countdown <= 0.0;
   }

   /** Whoever does not want to wait for the Warden just starts running. */
   private void go() {
      if (this.hunter.meeting > 0.0) {
         this.hunter.skip();
      }
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      if (this.loading.on()) {
         return false;
      }

      this.pressX = x;
      this.pressY = y;
      this.swiping = true;
      this.pulled = -1;
      if (this.hits.press(x, y)) {
         this.swiping = false;
      }

      return true;
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      if (this.pulled >= 0) {
         this.pull(x);
         return;
      }

      float dx = x - this.pressX;
      float dy = y - this.pressY;
      if (!this.swiping || !this.playing() || Math.max(Math.abs(dx), Math.abs(dy)) < SWIPE) {
         return;
      }

      // One swipe is one move: the finger has to come up before the next.
      this.swiping = false;
      this.go();
      if (Math.abs(dx) > Math.abs(dy)) {
         this.run.side(dx > 0.0F ? 1 : -1);
      } else if (dy < 0.0F) {
         this.run.jump();
      } else {
         this.run.slide();
      }
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      if (this.loading.on()) {
         return false;
      }

      if (this.playing()) {
         if (key == Keys.LEFT || key == Keys.RIGHT || key == Keys.UP || key == Keys.DOWN) {
            this.go();
         }

         if (key == Keys.LEFT) {
            this.run.side(-1);
         } else if (key == Keys.RIGHT) {
            this.run.side(1);
         } else if (key == Keys.UP) {
            this.run.jump();
         } else if (key == Keys.DOWN) {
            this.run.slide();
         } else {
            return false;
         }

         return true;
      }

      if (Keys.enter(key) && this.page == Page.HOME) {
         if (this.stage == Stage.PAUSED) {
            this.resume();
         } else if (this.stage == Stage.READY || this.stage == Stage.OVER && this.fall > 1.4) {
            this.start(this.stage == Stage.OVER);
         }

         return true;
      }

      return false;
   }

   @Override
   public boolean back(PhoneOS os) {
      if (this.stage == Stage.RUNNING) {
         this.pause();
         return true;
      } else if (this.page != Page.HOME) {
         this.page = Page.HOME;
         return true;
      }

      return false;
   }

   @Override
   public boolean darkStatusBar() {
      return true;
   }

   @Override
   public int stateHash() {
      return this.hits.revision() * 31 + (int)(System.nanoTime() / (this.calm() ? 33_000_000L : 8_000_000L));
   }

   // ------------------------------------------------------------ what is kept

   private static Path file() {
      return Device.get().dataDir().resolve("rush.json");
   }

   private void load() {
      this.best = 0;
      try {
         JsonObject o = JsonParser.parseString(Files.readString(file())).getAsJsonObject();
         this.best = number(o, "best");
         this.gold = number(o, "gold");
         this.totems = number(o, "totems");
         this.runs = number(o, "runs");
         this.blocks = number(o, "blocks");
         this.furthest = number(o, "furthest");
         this.goldEver = Math.max(number(o, "goldEver"), this.gold);
         this.powers = number(o, "powers");
         // Before there were bars, both could only be on or off.
         this.musicVolume = o.has("musicVolume") ? Math.min(10, number(o, "musicVolume")) : (o.has("music") && !o.get("music").getAsBoolean() ? 0 : 10);
         this.soundVolume = o.has("soundVolume") ? Math.min(10, number(o, "soundVolume")) : (o.has("sound") && !o.get("sound").getAsBoolean() ? 0 : 5);
         if (o.has("levels")) {
            JsonArray l = o.getAsJsonArray("levels");
            for (int i = 0; i < Math.min(l.size(), this.levels.length); i++) {
               this.levels[i] = Math.max(0, Math.min(Power.LEVELS, l.get(i).getAsInt()));
            }
         }
      } catch (IOException | RuntimeException e) {
         // The first run.
      }
   }

   private static int number(JsonObject o, String name) {
      return o.has(name) ? Math.max(0, o.get(name).getAsInt()) : 0;
   }

   private void save() {
      JsonObject o = new JsonObject();
      o.addProperty("best", Math.max(0, this.best));
      o.addProperty("gold", this.gold);
      o.addProperty("totems", this.totems);
      o.addProperty("runs", this.runs);
      o.addProperty("blocks", (int)this.blocks);
      o.addProperty("furthest", (int)this.furthest);
      o.addProperty("goldEver", this.goldEver);
      o.addProperty("powers", this.powers);
      o.addProperty("soundVolume", this.soundVolume);
      o.addProperty("musicVolume", this.musicVolume);
      JsonArray l = new JsonArray();
      for (int level : this.levels) {
         l.add(level);
      }

      o.add("levels", l);
      Path file = file();
      String text = o.toString();
      SAVER.execute(() -> {
         try {
            Files.createDirectories(file.getParent());
            Path part = file.resolveSibling("rush.json.part");
            Files.writeString(part, text);
            Files.move(part, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
         } catch (IOException e) {
            // Tried again with the next change.
         }
      });
   }
}
