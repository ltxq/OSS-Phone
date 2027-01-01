package dev.ossphone.headphones;

/**
 * The headphones the player wears and how: kept in the settings file. Lengths are pixels of a skin (16 to a block), seen
 * from the player: x to their left, y up, z ahead.
 */
public final class HeadLook {
   public static final String NONE = "none";
   public static final String IN = "in";
   public static final String CLIP = "clip";
   public static final String OVER = "over";
   public static final String[] KINDS = {NONE, IN, CLIP, OVER};

   /** One ear. */
   public static final class Ear {
      public float up;
      public float front;
      public float out;
      public float tilt;
      public int bud;
      public int tip;

      Ear() {
      }

      Ear(float up, float front, float out, int bud, int tip) {
         this.up = up;
         this.front = front;
         this.out = out;
         this.bud = bud;
         this.tip = tip;
      }

      Ear copy() {
         Ear e = new Ear(this.up, this.front, this.out, this.bud, this.tip);
         e.tilt = this.tilt;
         return e;
      }
   }

   /** One kind of headphones as the player likes it. */
   public static final class Set {
      public boolean lock = true;
      public float size = 1.0F;
      public float band = 3.8F;
      public float rise;
      public float length = 1.0F;
      public int cord;
      public int part;
      /** Our mark is engraved in the discs or the cups. */
      public boolean mark = true;
      public Ear left;
      public Ear right;

      public Ear ear(boolean isLeft) {
         return isLeft ? this.left : this.right;
      }
   }

   /** Where the phone is put away. On an arm y counts from the shoulder, else from the neck. */
   public static final class Place {
      public String spot = "right";
      public float x;
      public float y = -15.0F;
      public float out;
      public float turn;
      public float tip;
      public float roll;
      public boolean face = true;
      public boolean leg = true;

      /** In a few words, for other players' phones. */
      public String told() {
         return this.spot + "," + tenth(this.x) + "," + tenth(this.y) + "," + tenth(this.out) + "," + tenth(this.turn) + "," + tenth(this.tip) + "," + tenth(this.roll) + "," + (this.face ? 1 : 0) + "," + (this.leg ? 1 : 0);
      }

      private static float tenth(float v) {
         return Math.round(v * 10.0F) / 10.0F;
      }

      /** Reads that, whoever wrote it; null if it is not one. */
      public static Place read(String text) {
         String[] s = text.length() > 90 ? new String[0] : text.split(",");
         if (s.length != 9 || !java.util.List.of(SPOTS).contains(s[0])) {
            return null;
         }

         HeadLook l = new HeadLook();
         Place p = l.phone;
         try {
            p.spot = s[0];
            p.x = Float.parseFloat(s[1]);
            p.y = Float.parseFloat(s[2]);
            p.out = Float.parseFloat(s[3]);
            p.turn = Float.parseFloat(s[4]);
            p.tip = Float.parseFloat(s[5]);
            p.roll = Float.parseFloat(s[6]);
            p.face = s[7].equals("1");
            p.leg = s[8].equals("1");
         } catch (NumberFormatException e) {
            return null;
         }

         return l.fixed().phone;
      }

      boolean onLeg() {
         return !this.spot.startsWith("arm") && this.y < -12.0F;
      }
   }

   public static final String[] SPOTS = {"front", "back", "right", "left", "armR", "armL"};

   public String kind = NONE;
   /** The cord and the headphones stay out of the head. */
   public boolean solid = true;
   /** The cord is put into the phone when music plays; without it there is no cord. */
   public boolean plug = true;
   /** How little the cord swings: 0 as it likes, 1 hardly. */
   public float stiff = 0.5F;
   public Place phone = new Place();
   public Set in = fresh(IN);
   public Set clip = fresh(CLIP);
   public Set over = fresh(OVER);
   /** Those the player kept, as {@link #toldSet} writes them; the newest first. */
   public java.util.List<String> saved = new java.util.ArrayList<>();
   public static final int MAX_SAVED = 9;

   /** All of it but what is saved, for undo. */
   String write() {
      HeadLook l = new HeadLook();
      l.take(this);
      l.saved = null;
      return new com.google.gson.Gson().toJson(l);
   }

   static HeadLook read(String text) {
      return new com.google.gson.Gson().fromJson(text, HeadLook.class).fixed();
   }

   /** Becomes as the other is, which is not used any more then. */
   void take(HeadLook o) {
      this.kind = o.kind;
      this.solid = o.solid;
      this.plug = o.plug;
      this.stiff = o.stiff;
      this.phone = o.phone;
      this.in = o.in;
      this.clip = o.clip;
      this.over = o.over;
   }

   /** Puts on a kept one. Where the phone is worn stays, and so do the other kinds. */
   void wear(String text) {
      HeadLook o = readSet(text);
      if (o != null) {
         this.kind = o.kind;
         this.solid = o.solid;
         this.plug = o.plug;
         this.stiff = o.stiff;
         Ear a = o.set().left;
         Ear b = o.set().right;
         o.set().lock = a.up == b.up && a.front == b.front && a.out == b.out && a.tilt == b.tilt && a.bud == b.bud && a.tip == b.tip;
         if (o.over()) {
            this.over = o.over;
         } else if (o.clip()) {
            this.clip = o.clip;
         } else {
            this.in = o.in;
         }
      }
   }

   public static Set fresh(String kind) {
      Set s = new Set();
      Ear e = switch (kind) {
         case CLIP -> new Ear(3.9F, -0.2F, 0.0F, 0xCDD1D7, 0x1B1D21);
         case OVER -> new Ear(4.0F, 0.0F, 0.0F, 0xF4F5F7, 0x4A4F5A);
         default -> new Ear(3.5F, 0.0F, 0.1F, 0xF4F5F7, 0xC9CED6);
      };
      s.left = e;
      s.right = e.copy();
      s.cord = kind.equals(CLIP) ? 0x1F2126 : 0xF4F5F7;
      s.part = kind.equals(CLIP) ? 0xCFD5DC : 0xF4F5F7;
      return s;
   }

   public boolean worn() {
      return !this.kind.equals(NONE);
   }

   public boolean over() {
      return this.kind.equals(OVER);
   }

   public boolean clip() {
      return this.kind.equals(CLIP);
   }

   /** With our mark to be seen. */
   public boolean marked() {
      return (this.clip() || this.over()) && this.set().mark;
   }

   /** A kind with a cord. */
   public boolean corded() {
      return this.worn() && !this.over();
   }

   /** With its cord on. */
   public boolean wired() {
      return this.corded() && this.plug;
   }

   /** More than all this ever takes. */
   static final int LONGEST = 400;

   /** The kind they wear now in a few words, for the others. */
   String toldSet() {
      Set s = this.set();
      StringBuilder o = new StringBuilder(this.kind).append(',').append(this.solid ? 1 : 0).append(',').append(this.plug ? 1 : 0);
      for (float v : new float[]{this.stiff, s.size, s.band, s.rise, s.length}) {
         o.append(',').append(Math.round(v * 100.0F));
      }

      o.append(',').append(s.cord & 0xFFFFFF).append(',').append(s.part & 0xFFFFFF);
      for (Ear e : new Ear[]{s.left, s.right}) {
         for (float v : new float[]{e.up, e.front, e.out, e.tilt}) {
            o.append(',').append(Math.round(v * 100.0F));
         }

         o.append(',').append(e.bud & 0xFFFFFF).append(',').append(e.tip & 0xFFFFFF);
      }

      // Only said when it is missing: phones before 1.0.0 always show it, and looks kept by them stay as they are.
      return o.append(s.mark ? "" : ",0").toString();
   }

   /** Reads that, whoever wrote it; null if it is not one. */
   static HeadLook readSet(String text) {
      String[] f = text.split(",");
      if (f.length < 22 || f[0].equals(NONE) || !java.util.List.of(KINDS).contains(f[0])) {
         return null;
      }

      HeadLook l = new HeadLook();
      l.kind = f[0];
      l.solid = f[1].equals("1");
      l.plug = f[2].equals("1");
      Set s = l.set();
      s.mark = f.length < 23 || !f[22].equals("0");
      try {
         l.stiff = Integer.parseInt(f[3]) / 100.0F;
         s.size = Integer.parseInt(f[4]) / 100.0F;
         s.band = Integer.parseInt(f[5]) / 100.0F;
         s.rise = Integer.parseInt(f[6]) / 100.0F;
         s.length = Integer.parseInt(f[7]) / 100.0F;
         s.cord = Integer.parseInt(f[8]) & 0xFFFFFF;
         s.part = Integer.parseInt(f[9]) & 0xFFFFFF;
         for (int i = 0; i < 2; i++) {
            Ear e = s.ear(i == 0);
            int o = 10 + i * 6;
            e.up = Integer.parseInt(f[o]) / 100.0F;
            e.front = Integer.parseInt(f[o + 1]) / 100.0F;
            e.out = Integer.parseInt(f[o + 2]) / 100.0F;
            e.tilt = Integer.parseInt(f[o + 3]) / 100.0F;
            e.bud = Integer.parseInt(f[o + 4]) & 0xFFFFFF;
            e.tip = Integer.parseInt(f[o + 5]) & 0xFFFFFF;
         }
      } catch (NumberFormatException e) {
         return null;
      }

      return l.fixed();
   }

   public Set set() {
      return this.over() ? this.over : this.clip() ? this.clip : this.in;
   }

   // ------------------------------------------------------------ limits

   public float[] limits(String what) {
      Set s = this.set();
      return switch (what) {
         case "up" -> this.over() ? new float[]{2.4F * s.size, 6.0F} : this.clip() ? new float[]{1.5F * s.size, 5.9F} : new float[]{0.5F, 7.5F};
         case "front" -> this.over() ? new float[]{-1.8F, 1.8F} : this.clip() ? new float[]{-2.2F, 2.0F} : new float[]{-3.6F, 3.6F};
         case "out" -> new float[]{this.solid ? 0.0F : -1.5F, 1.5F};
         case "tilt" -> this.over() ? new float[]{-30.0F, 30.0F} : this.clip() ? new float[]{-40.0F, 40.0F} : new float[]{-60.0F, 60.0F};
         case "size" -> this.over() ? new float[]{0.8F, 1.2F} : this.clip() ? new float[]{0.75F, 1.3F} : new float[]{0.6F, 1.8F};
         case "band" -> new float[]{2.2F, 5.0F};
         case "rise" -> new float[]{this.solid ? 0.0F : -2.0F, 3.0F};
         default -> new float[]{0.8F, 1.5F};
      };
   }

   /** How far across and how high the phone may lie on a side of the player: least and most of x, then of y. */
   public static float[] room(String spot) {
      return switch (spot) {
         case "front", "back" -> new float[]{-2.9F, 2.9F, -21.0F, -2.8F};
         case "armR", "armL" -> new float[]{-1.2F, 1.2F, -7.5F, -0.5F};
         default -> new float[]{-1.2F, 1.2F, -21.0F, -14.8F};
      };
   }

   public static float[] start(String spot) {
      return switch (spot) {
         case "front" -> new float[]{1.95F, -16.0F};
         case "back" -> new float[]{0.0F, -6.0F};
         case "armR", "armL" -> new float[]{0.0F, -3.0F};
         default -> new float[]{0.0F, -15.0F};
      };
   }

   private float in(String what, float v) {
      float[] l = this.limits(what);
      return clamp(v, l[0], l[1], (l[0] + l[1]) * 0.5F);
   }

   static float clamp(float v, float least, float most, float usual) {
      return Float.isFinite(v) ? Math.max(least, Math.min(most, v)) : usual;
   }

   /** Whatever a settings file says, made usable. */
   public HeadLook fixed() {
      String now = this.kind;
      if (this.phone == null) {
         this.phone = new Place();
      }

      this.stiff = clamp(this.stiff, 0.0F, 1.0F, 0.5F);
      Place p = this.phone;
      if (p.spot == null || !java.util.List.of(SPOTS).contains(p.spot)) {
         p.spot = "right";
      }

      float[] r = room(p.spot);
      float[] start = start(p.spot);
      p.x = clamp(p.x, r[0], r[1], start[0]);
      p.y = clamp(p.y, r[2], r[3], start[1]);
      p.out = clamp(p.out, 0.0F, 3.0F, 0.0F);
      p.turn = clamp(p.turn, -180.0F, 180.0F, 0.0F);
      p.tip = clamp(p.tip, -90.0F, 90.0F, 0.0F);
      p.roll = clamp(p.roll, -90.0F, 90.0F, 0.0F);
      for (String k : new String[]{IN, CLIP, OVER}) {
         Set s = k.equals(IN) ? this.in : k.equals(CLIP) ? this.clip : this.over;
         if (s == null || s.left == null || s.right == null) {
            s = fresh(k);
            if (k.equals(IN)) {
               this.in = s;
            } else if (k.equals(CLIP)) {
               this.clip = s;
            } else {
               this.over = s;
            }
         }

         this.kind = k;
         s.size = this.in("size", s.size);
         s.band = this.in("band", s.band);
         s.rise = this.in("rise", s.rise);
         s.length = this.in("length", s.length);
         for (Ear e : new Ear[]{s.left, s.right}) {
            e.up = this.in("up", e.up);
            e.front = this.in("front", e.front);
            e.out = this.in("out", e.out);
            e.tilt = this.in("tilt", e.tilt);
         }
      }

      this.kind = now != null && java.util.List.of(KINDS).contains(now) ? now : NONE;
      java.util.List<String> kept = new java.util.ArrayList<>();
      if (this.saved != null) {
         this.saved.stream().filter(s -> s != null && s.length() <= LONGEST && readSet(s) != null).limit(MAX_SAVED).forEach(kept::add);
      }

      this.saved = kept;
      return this;
   }
}
