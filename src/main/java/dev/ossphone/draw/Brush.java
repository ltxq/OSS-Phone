package dev.ossphone.draw;

import java.util.ArrayList;
import java.util.List;

/** What a brush is like. The list below is the whole box; a new one is one line there. */
final class Brush {
   enum Group {
      PENS("Pens"), PENCILS("Pencils"), PAINT("Paint"), WATER("Water"), AIR("Airbrush"), MARKERS("Markers"), LIGHT("Light"), STAMPS("Patterns"), NATURE("Nature"), PIXEL("Pixels"),
      SMUDGE("Smudge"), LIQUIFY("Liquify");

      final String title;

      Group(String title) {
         this.title = title;
      }
   }

   enum Tip {
      ROUND, SQUARE, BRISTLE, SPONGE, SPRAY, STAMP
   }

   /** What it does to the picture. */
   enum Act {
      PAINT, PIXEL, SMUDGE, BLUR, SHARPEN, LIGHTER, DARKER, VIVID, PALE, MOSAIC, PUSH, GROW, SHRINK, TWIRL, CLONE
   }

   static final List<Brush> ALL = new ArrayList<>();

   final String name;
   final Group group;
   Tip tip = Tip.ROUND;
   Act act = Act.PAINT;
   String stamp;
   float size = 12.0F;
   float opacity = 1.0F;
   float hard = 1.0F;
   float flow = 1.0F;
   /** From one dab to the next, as a part of its size. */
   float gap = 0.08F;
   /** The most of all dabs counts, not their sum. */
   boolean most;
   /** Thin at the beginning and the end. */
   boolean taper;
   /** A fast line gets thinner. */
   float speed;
   /** How flat the tip is, and how it is turned. */
   float flat = 1.0F;
   float angle;
   boolean follow;
   float turn;
   float scatter;
   float vary;
   /** How much the color changes from dab to dab: its hue, its light. */
   float hue;
   float shade;
   /** Takes up color that is there. */
   float mix;
   Blend.Mode mode = Blend.Mode.NORMAL;
   Grain grain = Grain.NONE;
   float depth;
   boolean rim;
   boolean checks;
   /** A white line in the middle. */
   boolean core;

   private Brush(String name, Group group) {
      this.name = name;
      this.group = group;
   }

   Brush copy() {
      Brush b = new Brush(this.name, this.group);
      b.tip = this.tip;
      b.act = this.act;
      b.stamp = this.stamp;
      b.size = this.size;
      b.opacity = this.opacity;
      b.hard = this.hard;
      b.flow = this.flow;
      b.gap = this.gap;
      b.most = this.most;
      b.taper = this.taper;
      b.speed = this.speed;
      b.flat = this.flat;
      b.angle = this.angle;
      b.follow = this.follow;
      b.turn = this.turn;
      b.scatter = this.scatter;
      b.vary = this.vary;
      b.hue = this.hue;
      b.shade = this.shade;
      b.mix = this.mix;
      b.mode = this.mode;
      b.grain = this.grain;
      b.depth = this.depth;
      b.rim = this.rim;
      b.checks = this.checks;
      b.core = this.core;
      return b;
   }

   boolean paints() {
      return this.act == Act.PAINT || this.act == Act.PIXEL;
   }

   boolean many() {
      return this.hue > 0.0F || this.shade > 0.0F || this.mix > 0.0F || this.tip == Tip.STAMP;
   }

   static Brush of(String name) {
      for (Brush b : ALL) {
         if (b.name.equals(name)) {
            return b;
         }
      }

      return ALL.get(0);
   }

   static List<Brush> in(Group g) {
      return ALL.stream().filter(b -> b.group == g).toList();
   }

   private Brush is(float size, float opacity, float hard, float flow, float gap) {
      this.size = size;
      this.opacity = opacity;
      this.hard = hard;
      this.flow = flow;
      this.gap = gap;
      return this;
   }

   private Brush thin(float speed) {
      this.taper = true;
      this.speed = speed;
      return this;
   }

   private Brush flat(float flat, float angle, boolean follow) {
      this.flat = flat;
      this.angle = angle;
      this.follow = follow;
      return this;
   }

   private Brush grain(Grain g, float depth) {
      this.grain = g;
      this.depth = depth;
      return this;
   }

   private Brush tip(Tip t) {
      this.tip = t;
      return this;
   }

   private Brush most() {
      this.most = true;
      return this;
   }

   private Brush mode(Blend.Mode m) {
      this.mode = m;
      return this;
   }

   private Brush loose(float scatter, float vary, float turn) {
      this.scatter = scatter;
      this.vary = vary;
      this.turn = turn;
      return this;
   }

   private Brush color(float hue, float shade, float mix) {
      this.hue = hue;
      this.shade = shade;
      this.mix = mix;
      return this;
   }

   private static Brush add(String name, Group g) {
      Brush b = new Brush(name, g);
      ALL.add(b);
      return b;
   }

   private static Brush stamp(String name, Group g, String what, float size, float gap) {
      Brush b = add(name, g).tip(Tip.STAMP);
      b.stamp = what;
      b.size = size;
      b.gap = gap;
      return b;
   }

   private static Brush act(String name, Group g, Act a, float size, float strength) {
      Brush b = add(name, g);
      b.act = a;
      return b.is(size, strength, 0.2F, 1.0F, 0.12F);
   }

   static {
      add("Ink Pen", Group.PENS).is(9.0F, 1.0F, 1.0F, 1.0F, 0.05F).thin(0.45F);
      add("Soft Pen", Group.PENS).is(10.0F, 1.0F, 0.75F, 1.0F, 0.05F).thin(0.25F);
      add("Felt Tip", Group.PENS).is(12.0F, 1.0F, 1.0F, 1.0F, 0.05F);
      add("Fine Liner", Group.PENS).is(4.0F, 1.0F, 1.0F, 1.0F, 0.08F);
      add("Ballpoint", Group.PENS).is(4.0F, 0.85F, 0.8F, 0.7F, 0.12F).grain(Grain.PAPER, 0.5F).most();
      add("Brush Pen", Group.PENS).is(26.0F, 1.0F, 1.0F, 1.0F, 0.04F).thin(0.75F);
      add("Calligraphy", Group.PENS).is(26.0F, 1.0F, 1.0F, 1.0F, 0.03F).flat(0.18F, 45.0F, false);
      add("Ribbon", Group.PENS).is(34.0F, 1.0F, 1.0F, 1.0F, 0.02F).flat(0.06F, 0.0F, false);
      add("Rough Ink", Group.PENS).is(16.0F, 1.0F, 1.0F, 1.0F, 0.06F).thin(0.3F).grain(Grain.CHALK, 0.0F).loose(0.04F, 0.22F, 0.0F);

      add("Pencil", Group.PENCILS).is(6.0F, 0.9F, 0.55F, 0.55F, 0.1F).grain(Grain.PAPER, 1.5F).thin(0.2F).most();
      add("Soft Pencil", Group.PENCILS).is(16.0F, 0.85F, 0.25F, 0.5F, 0.08F).grain(Grain.PAPER, 1.1F).most();
      add("Colored Pencil", Group.PENCILS).is(10.0F, 0.9F, 0.4F, 0.35F, 0.12F).grain(Grain.PAPER, 1.3F).color(0.0F, 0.12F, 0.0F);
      add("Crayon", Group.PENCILS).is(22.0F, 1.0F, 0.8F, 0.55F, 0.1F).grain(Grain.CHALK, 1.4F).most();
      add("Chalk", Group.PENCILS).is(30.0F, 0.95F, 0.7F, 0.5F, 0.08F).grain(Grain.CHALK, 2.2F).most().loose(0.03F, 0.1F, 0.0F);
      add("Charcoal", Group.PENCILS).is(40.0F, 0.8F, 0.15F, 0.45F, 0.06F).grain(Grain.CANVAS, 1.3F).flat(0.45F, 30.0F, false).most();
      add("Pastel", Group.PENCILS).is(44.0F, 0.9F, 0.3F, 0.5F, 0.07F).grain(Grain.CHALK, 1.2F).color(0.0F, 0.08F, 0.0F);

      add("Round Brush", Group.PAINT).is(30.0F, 1.0F, 0.8F, 0.9F, 0.05F).thin(0.2F);
      add("Flat Brush", Group.PAINT).is(44.0F, 1.0F, 0.9F, 0.9F, 0.03F).flat(0.22F, 90.0F, true);
      add("Bristle Brush", Group.PAINT).is(46.0F, 1.0F, 1.0F, 0.85F, 0.03F).tip(Tip.BRISTLE).flat(1.0F, 0.0F, true).thin(0.0F);
      add("Dry Brush", Group.PAINT).is(52.0F, 0.95F, 1.0F, 0.4F, 0.03F).tip(Tip.BRISTLE).flat(1.0F, 0.0F, true).grain(Grain.CANVAS, 1.4F).most();
      add("Oil Paint", Group.PAINT).is(42.0F, 1.0F, 1.0F, 0.75F, 0.04F).tip(Tip.BRISTLE).flat(1.0F, 0.0F, true).color(0.0F, 0.07F, 0.45F);
      add("Gouache", Group.PAINT).is(38.0F, 1.0F, 0.9F, 0.7F, 0.05F).grain(Grain.CANVAS, 0.5F).color(0.0F, 0.03F, 0.15F);
      add("Sponge", Group.PAINT).is(80.0F, 0.9F, 1.0F, 0.6F, 0.3F).tip(Tip.SPONGE).loose(0.15F, 0.2F, 1.0F);
      add("Palette Knife", Group.PAINT).is(60.0F, 1.0F, 1.0F, 1.0F, 0.02F).flat(0.07F, 90.0F, true).color(0.0F, 0.05F, 0.55F);

      Brush b = add("Watercolor", Group.WATER).is(54.0F, 0.75F, 0.35F, 0.9F, 0.06F).grain(Grain.CLOUD, 0.0F).most();
      b.rim = true;
      b = add("Wet Watercolor", Group.WATER).is(90.0F, 0.6F, 0.1F, 0.9F, 0.06F).grain(Grain.CLOUD, 0.0F).most().loose(0.05F, 0.15F, 0.0F);
      b.rim = true;
      b = add("Watercolor Mix", Group.WATER).is(54.0F, 0.85F, 0.3F, 0.5F, 0.06F).grain(Grain.CLOUD, 0.0F).color(0.0F, 0.0F, 0.6F);
      b.rim = true;
      add("Ink Wash", Group.WATER).is(64.0F, 0.55F, 0.05F, 0.5F, 0.06F).grain(Grain.CLOUD, 0.8F).thin(0.3F);
      add("Blending Water", Group.WATER).is(50.0F, 0.9F, 0.1F, 0.4F, 0.06F).color(0.0F, 0.0F, 0.95F);

      add("Soft Airbrush", Group.AIR).is(120.0F, 0.8F, 0.0F, 0.1F, 0.07F);
      add("Airbrush", Group.AIR).is(70.0F, 1.0F, 0.1F, 0.22F, 0.07F);
      add("Spray Paint", Group.AIR).is(90.0F, 1.0F, 1.0F, 0.8F, 0.12F).tip(Tip.SPRAY);
      add("Fine Spray", Group.AIR).is(140.0F, 0.9F, 1.0F, 0.5F, 0.08F).tip(Tip.SPRAY);
      add("Splatter", Group.AIR).is(110.0F, 1.0F, 1.0F, 1.0F, 0.9F).tip(Tip.SPRAY).loose(0.5F, 0.8F, 0.0F);
      add("Grainy Cloud", Group.AIR).is(130.0F, 0.85F, 0.0F, 0.2F, 0.08F).grain(Grain.CLOUD, 0.9F);

      add("Marker", Group.MARKERS).is(30.0F, 0.75F, 0.95F, 1.0F, 0.05F).most().mode(Blend.Mode.MULTIPLY);
      add("Chisel Marker", Group.MARKERS).is(38.0F, 0.75F, 1.0F, 1.0F, 0.03F).flat(0.35F, 60.0F, false).most().mode(Blend.Mode.MULTIPLY);
      add("Highlighter", Group.MARKERS).is(44.0F, 0.45F, 1.0F, 1.0F, 0.03F).flat(0.3F, 90.0F, false).most().mode(Blend.Mode.MULTIPLY);
      add("Flat Color", Group.MARKERS).is(50.0F, 1.0F, 1.0F, 1.0F, 0.04F).most();

      add("Glow", Group.LIGHT).is(60.0F, 0.9F, 0.0F, 0.18F, 0.06F).mode(Blend.Mode.ADD);
      b = add("Neon", Group.LIGHT).is(40.0F, 1.0F, 0.0F, 1.0F, 0.04F).most();
      b.core = true;
      add("Light Beam", Group.LIGHT).is(90.0F, 0.7F, 0.0F, 0.3F, 0.03F).flat(0.3F, 90.0F, false).mode(Blend.Mode.SCREEN);
      stamp("Sparkles", Group.LIGHT, "spark", 40.0F, 0.8F).loose(0.9F, 0.8F, 0.1F).mode(Blend.Mode.ADD);
      stamp("Soft Lights", Group.LIGHT, "bokeh", 70.0F, 0.9F).loose(1.0F, 0.7F, 0.0F).color(0.06F, 0.1F, 0.0F).mode(Blend.Mode.SCREEN);

      stamp("Stars", Group.STAMPS, "star", 40.0F, 1.1F).loose(0.5F, 0.5F, 1.0F).color(0.04F, 0.06F, 0.0F);
      stamp("Hearts", Group.STAMPS, "heart", 40.0F, 1.1F).loose(0.4F, 0.5F, 0.15F).color(0.03F, 0.06F, 0.0F);
      stamp("Bubbles", Group.STAMPS, "bubble", 50.0F, 0.9F).loose(0.8F, 0.8F, 0.0F);
      stamp("Confetti", Group.STAMPS, "paper", 20.0F, 1.2F).loose(2.2F, 0.5F, 1.0F).color(1.0F, 0.1F, 0.0F);
      stamp("Notes", Group.STAMPS, "note", 46.0F, 1.2F).loose(0.6F, 0.4F, 0.1F);
      stamp("Blocks", Group.STAMPS, "block", 44.0F, 0.86F).color(0.0F, 0.08F, 0.0F);
      stamp("Chain", Group.STAMPS, "chain", 30.0F, 0.72F).follow = true;
      stamp("Rope", Group.STAMPS, "rope", 24.0F, 0.34F).follow = true;
      stamp("Stitches", Group.STAMPS, "stitch", 22.0F, 1.5F).follow = true;
      stamp("Dotted Line", Group.STAMPS, "dot", 14.0F, 1.8F);
      stamp("Lace", Group.STAMPS, "lace", 40.0F, 0.9F).follow = true;
      stamp("Footprints", Group.STAMPS, "paw", 36.0F, 1.5F).follow = true;

      stamp("Grass", Group.NATURE, "grass", 60.0F, 0.16F).loose(0.12F, 0.5F, 0.06F).color(0.03F, 0.16F, 0.0F);
      stamp("Leaves", Group.NATURE, "leaf", 44.0F, 0.5F).loose(0.7F, 0.5F, 1.0F).color(0.04F, 0.16F, 0.0F);
      stamp("Petals", Group.NATURE, "petal", 28.0F, 1.4F).loose(1.8F, 0.6F, 1.0F).color(0.02F, 0.08F, 0.0F);
      stamp("Flowers", Group.NATURE, "flower", 50.0F, 0.9F).loose(0.5F, 0.5F, 1.0F).color(0.05F, 0.08F, 0.0F);
      stamp("Snow", Group.NATURE, "snow", 22.0F, 1.3F).loose(2.4F, 0.8F, 1.0F);
      stamp("Rain", Group.NATURE, "rain", 60.0F, 0.7F).loose(1.6F, 0.6F, 0.0F);
      stamp("Cloud", Group.NATURE, "puff", 90.0F, 0.3F).loose(0.4F, 0.6F, 0.0F).is(90.0F, 0.9F, 1.0F, 0.5F, 0.3F);
      stamp("Smoke", Group.NATURE, "smoke", 110.0F, 0.24F).loose(0.3F, 0.5F, 1.0F).is(110.0F, 0.7F, 1.0F, 0.25F, 0.24F);
      stamp("Fur", Group.NATURE, "fur", 34.0F, 0.12F).loose(0.4F, 0.4F, 0.05F).color(0.0F, 0.14F, 0.0F).follow = true;
      stamp("Lightning", Group.NATURE, "bolt", 80.0F, 0.7F).loose(0.2F, 0.4F, 0.05F).mode(Blend.Mode.ADD).follow = true;

      b = add("Pixel", Group.PIXEL).is(1.0F, 1.0F, 1.0F, 1.0F, 0.0F);
      b.act = Act.PIXEL;
      b = add("Pixel Checks", Group.PIXEL).is(4.0F, 1.0F, 1.0F, 1.0F, 0.0F);
      b.act = Act.PIXEL;
      b.checks = true;
      b = add("Pixel Shade", Group.PIXEL).is(4.0F, 1.0F, 1.0F, 1.0F, 0.0F).color(0.0F, 0.1F, 0.0F);
      b.act = Act.PIXEL;

      act("Smudge", Group.SMUDGE, Act.SMUDGE, 46.0F, 0.75F);
      act("Finger", Group.SMUDGE, Act.SMUDGE, 60.0F, 0.95F).hard = 0.7F;
      act("Blur", Group.SMUDGE, Act.BLUR, 60.0F, 0.6F);
      act("Sharpen", Group.SMUDGE, Act.SHARPEN, 60.0F, 0.3F);
      act("Lighten", Group.SMUDGE, Act.LIGHTER, 70.0F, 0.25F);
      act("Darken", Group.SMUDGE, Act.DARKER, 70.0F, 0.25F);
      act("More Color", Group.SMUDGE, Act.VIVID, 70.0F, 0.3F);
      act("Less Color", Group.SMUDGE, Act.PALE, 70.0F, 0.3F);
      act("Censor", Group.SMUDGE, Act.MOSAIC, 70.0F, 1.0F).hard = 0.95F;

      act("Clone", Group.SMUDGE, Act.CLONE, 60.0F, 1.0F).hard = 0.7F;
      act("Push", Group.LIQUIFY, Act.PUSH, 130.0F, 0.8F).gap = 0.06F;
      act("Grow", Group.LIQUIFY, Act.GROW, 150.0F, 0.4F);
      act("Shrink", Group.LIQUIFY, Act.SHRINK, 150.0F, 0.4F);
      act("Twirl", Group.LIQUIFY, Act.TWIRL, 150.0F, 0.4F);
   }
}
