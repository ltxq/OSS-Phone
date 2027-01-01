package dev.ossphone.cases;

import java.util.ArrayList;
import java.util.List;

/** How a player's phone is dressed: the case, the stickers on it and the strap. Lengths are millimetres. */
public final class Look {
   public static final int MAX_STICKERS = 12;
   public static final int MAX_BEADS = 40;
   /** Different pictures of one's own on one strap. */
   public static final int MAX_OWN_BEADS = 3;
   private static final int LONGEST = 6000;
   private static final String STYLES = "nsb";

   /** n: no case, s: smooth, b: with corners that take a fall. */
   public char style = 'n';
   public int color = 0xFFFFFF;
   public int corner = 0xFFFFFF;
   /** 0 clear to 1 solid. */
   public float solid = 0.14F;
   public boolean matte;
   /** What is printed on the case, one of {@link Patterns#NAMES}, or "" for nothing; and its color. */
   public String pattern = "";
   public int ink = 0xFF8FB8;
   /** The corner with the ring, seen from the back: 1 right, -1 left. */
   public int loop = 1;
   /** The phone's own color (OssConfig). */
   public int phone;
   /** One of {@link Beads#STRAPS}, "own", or "" for none. */
   public String strap = "";
   public int[] cols = {0xF4EFE6, 0xE8B64C, 0xEF6F8E};
   public int cord = 0xEFE6D6;
   public float length = 66.0F;
   public float beadSize = 0.75F;
   /** How little the strap swings: 0 as it likes, 1 hardly. */
   public float stiff = 0.5F;
   public String name = "STEVE";
   /** The strap is round the wrist, else it hangs. */
   public boolean worn;
   /** The player's own string, or null if there never was one. */
   public List<Bead> own;
   public boolean repeat = true;
   public List<Sticker> stickers = new ArrayList<>();

   public static final class Bead {
      public String shape;
      public int color;
      public float size = 1.0F;
      /** What is on it: a letter, a picture ("p:cat", "i:..."), or "". */
      public String mark = "";

      public Bead(String shape, int color, float size, String mark) {
         this.shape = shape;
         this.color = color;
         this.size = size;
         this.mark = mark;
      }

      public Bead copy() {
         return new Bead(this.shape, this.color, this.size, this.mark);
      }
   }

   public static final class Sticker {
      /** "p:" and "v:" come with the phone, "t:rrggbb:text" is a text, "i:..." a picture of one's own. */
      public String art;
      /** From the middle of the back, seen from the back: right and up. */
      public float u;
      public float v;
      public float size;
      /** Clockwise, radians. */
      public float turn;
      public boolean under;
      public boolean edge;

      public Sticker(String art, float u, float v, float size, float turn, boolean under, boolean edge) {
         this.art = art;
         this.u = u;
         this.v = v;
         this.size = size;
         this.turn = turn;
         this.under = under;
         this.edge = edge;
      }

      public Sticker copy() {
         return new Sticker(this.art, this.u, this.v, this.size, this.turn, this.under, this.edge);
      }
   }

   public boolean cased() {
      return this.style != 'n';
   }

   public boolean patterned() {
      return this.cased() && !this.pattern.isEmpty();
   }

   public boolean strapped() {
      return this.cased() && !this.strap.isEmpty();
   }

   public boolean opaque() {
      return this.solid > 0.985F;
   }

   /** Nothing of all this: the bare phone. */
   public boolean plain() {
      return !this.cased() && this.stickers.isEmpty();
   }

   public Look copy() {
      Look l = new Look();
      l.style = this.style;
      l.color = this.color;
      l.corner = this.corner;
      l.solid = this.solid;
      l.matte = this.matte;
      l.pattern = this.pattern;
      l.ink = this.ink;
      l.loop = this.loop;
      l.phone = this.phone;
      l.strap = this.strap;
      l.cols = this.cols.clone();
      l.cord = this.cord;
      l.length = this.length;
      l.beadSize = this.beadSize;
      l.stiff = this.stiff;
      l.name = this.name;
      l.worn = this.worn;
      l.repeat = this.repeat;
      if (this.own != null) {
         l.own = new ArrayList<>();
         this.own.forEach(b -> l.own.add(b.copy()));
      }

      this.stickers.forEach(s -> l.stickers.add(s.copy()));
      return l;
   }

   /** The pictures of the player's own that can be seen, without "i:". */
   public List<String> pictures() {
      java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
      this.stickers.forEach(s -> own(s.art, out));
      if (this.own != null && this.strap.equals("own")) {
         this.own.forEach(b -> own(b.mark, out));
      }

      return new ArrayList<>(out);
   }

   private static void own(String art, java.util.Set<String> to) {
      if (art.startsWith("i:")) {
         to.add(art.substring(2));
      }
   }

   public static boolean picture(String mark) {
      return mark.length() > 2 && mark.charAt(1) == ':' && "pvi".indexOf(mark.charAt(0)) >= 0;
   }

   // ------------------------------------------------------------ as a line of text: for the file, undo and the others

   public String write() {
      StringBuilder s = new StringBuilder("1;").append(this.style).append(';').append(hex(this.color)).append(';').append(hex(this.corner)).append(';')
         .append(Math.round(this.solid * 100.0F)).append(';').append(this.matte ? 1 : 0).append(';').append(this.loop).append(';').append(this.phone).append(';')
         .append(this.strap).append(';').append(hex(this.cols[0])).append(',').append(hex(this.cols[1])).append(',').append(hex(this.cols[2])).append(';').append(hex(this.cord)).append(';')
         .append(Math.round(this.length)).append(';').append(Math.round(this.beadSize * 100.0F)).append(';').append(safe(this.name)).append(';').append(this.worn ? 1 : 0).append(';')
         .append(this.repeat ? 1 : 0).append(';');
      if (this.own != null) {
         s.append('+');
         for (Bead b : this.own) {
            s.append(b.shape).append(',').append(hex(b.color)).append(',').append(Math.round(b.size * 100.0F)).append(',').append(safe(b.mark)).append('|');
         }
      }

      s.append(';');
      for (Sticker q : this.stickers) {
         s.append(safe(q.art)).append(',').append(Math.round(q.u * 4.0F)).append(',').append(Math.round(q.v * 4.0F)).append(',').append(Math.round(q.size * 4.0F)).append(',')
            .append(Math.round(q.turn * 100.0F)).append(',').append((q.under ? 2 : 0) + (q.edge ? 1 : 0)).append('|');
      }

      s.append(';').append(Math.round(this.stiff * 100.0F));
      // Phones before 1.0.0 do not read on here; without a pattern it is the same as theirs.
      return this.pattern.isEmpty() ? s.toString() : s.append(';').append(this.pattern).append(';').append(hex(this.ink)).toString();
   }

   /** The same without what is not worn now: for the others. */
   public String told() {
      Look l = this;
      if (this.own != null && !this.strap.equals("own")) {
         l = this.copy();
         l.own = null;
      }

      return l.write();
   }

   /** Whatever somebody sent or a file says, within the limits; null if it is not a look at all. */
   public static Look read(String text) {
      if (text == null || text.length() > LONGEST) {
         return null;
      }

      try {
         String[] f = text.split(";", -1);
         if (f.length < 18 || !f[0].equals("1")) {
            return null;
         }

         Look l = new Look();
         l.style = STYLES.indexOf(f[1]) >= 0 && f[1].length() == 1 ? f[1].charAt(0) : 'n';
         l.color = rgb(f[2]);
         l.corner = rgb(f[3]);
         l.solid = within(f[4], 0, 100) / 100.0F;
         l.matte = f[5].equals("1");
         l.loop = f[6].equals("-1") ? -1 : 1;
         l.phone = Math.round(within(f[7], 0, 5));
         l.strap = f[8].equals("own") || Beads.STRAPS.containsKey(f[8]) ? f[8] : "";
         String[] c = f[9].split(",");
         for (int i = 0; i < 3; i++) {
            l.cols[i] = rgb(c[i]);
         }

         l.cord = rgb(f[10]);
         l.length = within(f[11], 60, 170);
         l.beadSize = within(f[12], 50, 130) / 100.0F;
         l.name = cut(plain(f[13]), 10);
         l.worn = f[14].equals("1");
         l.repeat = f[15].equals("1");
         if (f[16].startsWith("+")) {
            l.own = new ArrayList<>();
            java.util.Set<String> mine = new java.util.HashSet<>();
            for (String b : f[16].substring(1).split("\\|")) {
               String[] p = b.split(",", -1);
               if (p.length == 4 && l.own.size() < MAX_BEADS && Beads.SHAPES.containsKey(p[0])) {
                  String mark = plain(p[3]);
                  mark = known(mark) ? mark : Look.picture(mark) ? "" : first(mark);
                  if (mark.startsWith("i:") && mine.add(mark) && mine.size() > MAX_OWN_BEADS) {
                     mark = "";
                  }

                  l.own.add(new Bead(p[0], rgb(p[1]), within(p[2], 50, 150) / 100.0F, mark));
               }
            }
         } else if (l.strap.equals("own")) {
            l.strap = "";
         }

         for (String q : f[17].split("\\|")) {
            String[] p = q.split(",", -1);
            if (p.length == 6 && l.stickers.size() < MAX_STICKERS) {
               String art = plain(p[0]);
               if (known(art) || art.matches("(?s)t:[0-9a-f]{6}:.{1,40}")) {
                  int how = Math.round(within(p[5], 0, 3));
                  l.stickers.add(new Sticker(art, within(p[1], -160, 160) / 4.0F, within(p[2], -320, 320) / 4.0F, within(p[3], 32, 280) / 4.0F, within(p[4], -400, 400) / 100.0F, (how & 2) != 0, (how & 1) != 0));
               }
            }
         }

         // Not in those from before 0.9.0.
         if (f.length > 18) {
            l.stiff = within(f[18], 0, 100) / 100.0F;
         }

         if (f.length > 20 && Patterns.NAMES.containsKey(f[19])) {
            l.pattern = f[19];
            l.ink = rgb(f[20]);
         }

         return l;
      } catch (RuntimeException e) {
         return null;
      }
   }

   private static boolean known(String art) {
      return Art.comes(art) || art.matches("i:[0-9a-f]{16}");
   }

   private static float within(String s, float least, float most) {
      return Math.max(least, Math.min(most, Integer.parseInt(s)));
   }

   private static String hex(int rgb) {
      return String.format("%06x", rgb & 0xFFFFFF);
   }

   private static int rgb(String s) {
      return Integer.parseInt(s, 16) & 0xFFFFFF;
   }

   private static String safe(String s) {
      return s.replace("%", "%0").replace(";", "%1").replace(",", "%2").replace("|", "%3");
   }

   private static String plain(String s) {
      StringBuilder out = new StringBuilder();
      for (char c : s.replace("%3", "|").replace("%2", ",").replace("%1", ";").replace("%0", "%").toCharArray()) {
         if (c >= ' ' && c != 127) {
            out.append(c);
         }
      }

      return out.toString();
   }

   /** The letters as one sees them: a Thai letter with its vowel and tone is one. */
   public static List<String> letters(String s) {
      List<String> out = new ArrayList<>();
      java.text.BreakIterator it = java.text.BreakIterator.getCharacterInstance(java.util.Locale.ROOT);
      it.setText(s);
      int from = it.first();
      for (int to = it.next(); to != java.text.BreakIterator.DONE; from = to, to = it.next()) {
         String one = s.substring(from, to);
         if (!one.isBlank()) {
            out.add(one.length() > 8 ? one.substring(0, one.offsetByCodePoints(0, 1)) : one);
         }
      }

      return out;
   }

   private static String first(String s) {
      List<String> l = letters(s);
      return l.isEmpty() ? "" : l.get(0);
   }

   /** At most so many letters. */
   public static String cut(String s, int most) {
      java.text.BreakIterator it = java.text.BreakIterator.getCharacterInstance(java.util.Locale.ROOT);
      it.setText(s);
      int end = it.first();
      for (int i = 0; i < most; i++) {
         int next = it.next();
         if (next == java.text.BreakIterator.DONE) {
            return s;
         }

         end = next;
      }

      return s.substring(0, end);
   }
}
