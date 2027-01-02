package dev.ossphone.draw;

import dev.ossphone.os.Aside;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** A picture that is being drawn: its layers, what is chosen of it, how all of it looks together, and the way back. */
final class Sheet {
   static final int MOST_SIDE = 2400;
   static final int MOST_PIXELS = 4_200_000;
   /** All layers together: what the game can spare. */
   private static final long MOST_LAYERED = 48_000_000L;
   private static final long MOST_UNDO = 72L << 20;
   private static final int MOST_STEPS = 80;

   private interface Step {
      Area swap();

      long bytes();
   }

   private record Named(String title, Step step) {
   }

   /** Layers that are seen, moved and made clear together. They lie one on the other, none beside them between. */
   static final class Folder {
      int id;
      String name = "";
      boolean visible = true;
      int opacity = 100;
      boolean open = true;

      Folder copy() {
         Folder f = new Folder();
         f.id = this.id;
         f.name = this.name;
         f.visible = this.visible;
         f.opacity = this.opacity;
         f.open = this.open;
         return f;
      }
   }

   int w;
   int h;
   List<Layer> layers = new ArrayList<>();
   List<Folder> folders = new ArrayList<>();
   int at;
   /** What is drawn goes on the layer's mask. */
   boolean onMask;
   /** Behind everything, as ARGB, or 0: the picture is see-through. */
   int paper;
   /** How much of each pixel is chosen, or null: all of it. */
   byte[] chosen;
   int chosenRev;
   private BufferedImage flat;
   private int[] flatPx;
   private BufferedImage half;
   private int[] halfPx;
   private final Deque<Named> before = new ArrayDeque<>();
   private final Deque<Named> after = new ArrayDeque<>();
   /** Goes up with everything that changes the picture. */
   int rev;
   /** In place of a layer's own pixels while something is tried out. */
   private Layer tried;
   private int[] triedPx;
   /** What is being drawn: one for all strokes, as it is large. */
   private Wet wet;
   private Layer settled;
   private final Area seen = new Area();
   /** More layers that are chosen besides the one that is drawn on. */
   final List<Layer> also = new ArrayList<>();
   /** What the next step is called, if it is not said by what does it. */
   private String title;

   Sheet(int w, int h, int paper) {
      this.paper = paper;
      this.size(w, h);
   }

   private void size(int w, int h) {
      this.w = w;
      this.h = h;
      this.flat = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      this.flatPx = Layer.pixels(this.flat);
      this.half = new BufferedImage(Math.max(1, w / 2), Math.max(1, h / 2), BufferedImage.TYPE_INT_RGB);
      this.halfPx = Layer.pixels(this.half);
      this.wet = null;
      this.low = null;
      this.high = null;
      this.settled = null;
   }

   Wet wet() {
      if (this.wet == null) {
         this.wet = new Wet(this.w, this.h);
      }

      return this.wet;
   }

   BufferedImage flat(boolean small) {
      return small ? this.half : this.flat;
   }

   /** What is drawn on: the layer that is chosen, or its mask. */
   Layer now() {
      Layer l = this.layer();
      return this.onMask && l.look.mask != null ? l.look.mask : l;
   }

   Layer layer() {
      return this.layers.get(this.at);
   }

   boolean masking() {
      return this.now() != this.layer();
   }

   Folder folder(int id) {
      for (Folder f : this.folders) {
         if (f.id == id) {
            return f;
         }
      }

      return null;
   }

   /** Masks are as large as layers. */
   int count() {
      int n = this.layers.size();
      for (Layer l : this.layers) {
         n += l.look.mask == null ? 0 : 1;
      }

      return n;
   }

   int most() {
      return most(this.w, this.h);
   }

   /** How many layers a picture of this size may have. Hardly any is full from edge to edge, and only what is drawn takes memory. */
   static int most(int w, int h) {
      return (int)Math.max(6L, Math.min(80L, MOST_LAYERED / ((long)w * h)));
   }

   int chosen(int i) {
      return this.chosen == null ? 255 : this.chosen[i] & 255;
   }

   // ------------------------------------------------------------ all layers together

   void redraw() {
      this.redraw(0, 0, this.w, this.h);
   }

   void redraw(Area a) {
      if (a != null && !a.empty()) {
         this.redraw(a.x0, a.y0, a.x1, a.y1);
      }
   }

   void redraw(int x0, int y0, int x1, int y1) {
      Area a = new Area(x0, y0, x1, y1).in(this.w, this.h);
      if (a.empty()) {
         return;
      }

      a = this.around(a);
      int ax = a.x0;
      int ay = a.y0;
      int by = a.y1;
      int n = a.x1 - ax;
      this.rev++;
      this.seen.add(a);
      this.stock(a);
      if ((long)n * (by - ay) * this.count() > 260_000L) {
         Aside.rows((by - ay + 15) / 16, r -> this.band(ax, n, ay + r * 16, Math.min(by, ay + r * 16 + 16)));
      } else {
         this.band(ax, n, ay, by);
      }

      // A smaller one as well: a large picture looks rough when it is made small while it is shown.
      int bx = a.x1;
      int hw = this.half.getWidth();
      for (int y = ay / 2; y < Math.min(this.half.getHeight(), (by + 1) / 2); y++) {
         int up = Math.min(this.h - 1, y * 2) * this.w;
         int down = Math.min(this.h - 1, y * 2 + 1) * this.w;
         for (int x = ax / 2; x < Math.min(hw, (bx + 1) / 2); x++) {
            int l = Math.min(this.w - 1, x * 2);
            int r = Math.min(this.w - 1, x * 2 + 1);
            int p = this.flatPx[up + l];
            int q = this.flatPx[up + r];
            int c = this.flatPx[down + l];
            int d = this.flatPx[down + r];
            int rb = (p & 0xFF00FF) + (q & 0xFF00FF) + (c & 0xFF00FF) + (d & 0xFF00FF) + 0x20002 >>> 2 & 0xFF00FF;
            int g = (p & 0xFF00) + (q & 0xFF00) + (c & 0xFF00) + (d & 0xFF00) + 0x200 >>> 2 & 0xFF00;
            this.halfPx[y * hw + x] = rb | g;
         }
      }
   }

   /** What goes around the layers made anew where they changed; what has to be drawn because of that. */
   private Area around(Area a) {
      Area all = a;
      boolean full = a.x0 == 0 && a.y0 == 0 && a.x1 == this.w && a.y1 == this.h;
      for (Layer l : this.layers) {
         Style s = l.look.style;
         if (s == null || !s.any()) {
            l.around = null;
            l.aroundOf = null;
            continue;
         }

         Layer m = l.look.mask;
         int mask = m == null ? -1 : m.rev;
         if (l.around != null && l.aroundOf == s && l.aroundRev == l.rev && l.aroundMask == m && l.aroundMaskRev == mask) {
            continue;
         }

         boolean fresh = l.around == null || l.aroundOf != s || l.aroundMask != m;
         Area part = new Area(0, 0, this.w, this.h);
         if (!fresh && !full) {
            int r = s.reach();
            part = new Area(a.x0 - r, a.y0 - r, a.x1 + r, a.y1 + r).in(this.w, this.h);
         }

         if (l.around == null) {
            l.around = new Layer(this.w, this.h, "");
         }

         s.draw(l, l.around, part);
         l.aroundOf = s;
         l.aroundRev = l.rev;
         l.aroundMask = m;
         l.aroundMaskRev = mask;
         all = all.copy().add(part);
      }

      return all;
   }

   /** What a thread needs while it lays rows over each other. */
   private final class Desk {
      final int[] sum;
      final int[] group;
      final int[] cut;
      final int[] below;
      private java.util.Map<Adjust, int[]> known;

      Desk(int n) {
         this.sum = new int[n];
         this.group = new int[n];
         this.cut = new int[n];
         this.below = new int[n];
      }

      int[] known(Adjust a) {
         if (this.known == null) {
            this.known = new java.util.IdentityHashMap<>();
         }

         return this.known.computeIfAbsent(a, k -> new int[4096]);
      }
   }

   private void band(int x, int n, int y0, int y1) {
      Desk d = new Desk(n);
      for (int y = y0; y < y1; y++) {
         int out = y * this.w + x;
         if (this.low != null) {
            System.arraycopy(this.low, out, d.sum, 0, n);
         } else {
            java.util.Arrays.fill(d.sum, Blend.pre(this.paper));
         }

         this.run(this.low == null ? 0 : this.from, this.high == null ? this.layers.size() : this.until, x, y, n, d);
         if (this.high != null) {
            Blend.row(d.sum, 0, this.high, out, n, 255, Blend.Mode.NORMAL, false);
         }

         for (int i = 0; i < n; i++) {
            int c = d.sum[i];
            int a = c >>> 24;
            if (a < 255) {
               // Seen through: little squares.
               int q = (x + i >> 4 & 1) == (y >> 4 & 1) ? 0xFFFFFFFF : 0xFFD9DBE2;
               c = Blend.one(q, c, Blend.Mode.NORMAL, false);
            }

            this.flatPx[out + i] = c;
         }
      }
   }

   // What lies below and above the layers that are drawn on, already put together: in squares, each when it is needed.
   private int[] low;
   private boolean[] lowHas;
   private long lowKey;
   private int[] high;
   private boolean[] highHas;
   private long highKey;
   private int from;
   private int until;

   /** Only the layer that is drawn on changes from one moment to the next: the others are put together once. */
   private void stock(Area a) {
      int[] u = this.unit(this.at);
      this.from = u[0];
      this.until = u[1];
      if (this.heavy(0, this.from)) {
         long key = this.key(0, this.from);
         if (this.low == null || this.lowKey != key) {
            this.low = this.low == null ? new int[this.w * this.h] : this.low;
            this.lowHas = new boolean[this.squares()];
            this.lowKey = key;
         }

         this.fill(a, this.low, this.lowHas, 0, this.from, this.paper);
      } else {
         this.low = null;
      }

      if (this.heavy(this.until, this.layers.size()) && this.simple(this.until)) {
         long key = this.key(this.until, this.layers.size());
         if (this.high == null || this.highKey != key) {
            this.high = this.high == null ? new int[this.w * this.h] : this.high;
            this.highHas = new boolean[this.squares()];
            this.highKey = key;
         }

         this.fill(a, this.high, this.highHas, this.until, this.layers.size(), 0);
      } else {
         this.high = null;
      }
   }

   private int squares() {
      return ((this.w + Tiles.SIDE - 1) / Tiles.SIDE) * ((this.h + Tiles.SIDE - 1) / Tiles.SIDE);
   }

   private void fill(Area a, int[] to, boolean[] has, int first, int last, int paper) {
      int across = (this.w + Tiles.SIDE - 1) / Tiles.SIDE;
      List<Integer> todo = new ArrayList<>();
      for (int ty = a.y0 / Tiles.SIDE; ty <= (a.y1 - 1) / Tiles.SIDE; ty++) {
         for (int tx = a.x0 / Tiles.SIDE; tx <= (a.x1 - 1) / Tiles.SIDE; tx++) {
            int i = ty * across + tx;
            if (!has[i]) {
               has[i] = true;
               todo.add(i);
            }
         }
      }

      java.util.function.IntConsumer one = k -> {
         int x = todo.get(k) % across * Tiles.SIDE;
         int y0 = todo.get(k) / across * Tiles.SIDE;
         int n = Math.min(Tiles.SIDE, this.w - x);
         Desk d = new Desk(n);
         for (int y = y0; y < Math.min(this.h, y0 + Tiles.SIDE); y++) {
            java.util.Arrays.fill(d.sum, Blend.pre(paper));
            this.run(first, last, x, y, n, d);
            System.arraycopy(d.sum, 0, to, y * this.w + x, n);
         }
      };
      if (todo.size() > 8) {
         Aside.rows(todo.size(), one);
      } else {
         for (int i = 0; i < todo.size(); i++) {
            one.accept(i);
         }
      }
   }

   /** The layers around this one that cannot be put together without it: its folder, or what is clipped to the same one. */
   private int[] unit(int i) {
      int id = this.layers.get(i).look.folder;
      int a = i;
      while (a > 0 && this.layers.get(a - 1).look.folder == id && (id != 0 || this.layers.get(a).look.clip)) {
         a--;
      }

      int b = i + 1;
      while (b < this.layers.size() && this.layers.get(b).look.folder == id && (id != 0 || this.layers.get(b).look.clip)) {
         b++;
      }

      return new int[]{a, b};
   }

   /** It is worth it to keep these together. */
   private boolean heavy(int first, int last) {
      int n = 0;
      for (int i = first; i < last; i++) {
         Layer.Look l = this.layers.get(i).look;
         n += !l.visible ? 0 : l.adjust != null || l.style != null || l.mask != null || l.mode != Blend.Mode.NORMAL ? 3 : 1;
      }

      return n > 2;
   }

   /** From here up, what lies below makes no difference: it can be put together by itself and laid on. */
   private boolean simple(int first) {
      for (int i = first; i < this.layers.size(); ) {
         int end = this.group(i, this.layers.size());
         Layer.Look l = this.layers.get(i).look;
         if (l.visible && (l.mode != Blend.Mode.NORMAL || l.adjust != null)) {
            return false;
         }

         i = end;
      }

      return true;
   }

   /** Changes with everything that changes how these layers look. */
   private long key(int first, int last) {
      long k = first * 31L + this.paper;
      for (int i = first; i < last; i++) {
         Layer l = this.layers.get(i);
         Layer.Look o = l.look;
         Folder f = this.folder(o.folder);
         int[] all = {
            System.identityHashCode(l), l.rev, o.visible ? 1 : 0, o.clip ? 1 : 0, o.opacity, o.mode.ordinal(), o.mask == null ? 0 : System.identityHashCode(o.mask), o.mask == null ? 0 : o.mask.rev,
            o.folder, f == null ? 0 : f.visible ? f.opacity + 1 : -1, System.identityHashCode(o.adjust), System.identityHashCode(o.style), l == this.tried || o.mask != null && o.mask == this.tried ? System.identityHashCode(this.triedPx) : 0
         };
         for (int v : all) {
            k = (k ^ v) * 0x100000001B3L;
            k ^= k >>> 29;
         }
      }

      return k;
   }

   /** Lays these layers over what is in {@code d.sum}. They begin and end where a folder does, or outside of one. */
   private void run(int first, int last, int x, int y, int n, Desk d) {
      for (int i = first; i < last; ) {
         int id = this.layers.get(i).look.folder;
         int end = Math.min(last, this.end(i));
         Folder f = id == 0 ? null : this.folder(id);
         if (f == null || f.visible && f.opacity >= 100) {
            this.stack(this.layers, i, end, x, y, n, d);
         } else if (f.visible && f.opacity > 0) {
            System.arraycopy(d.sum, 0, d.below, 0, n);
            this.stack(this.layers, i, end, x, y, n, d);
            int k = f.opacity * 255 / 100;
            for (int p = 0; p < n; p++) {
               d.sum[p] = Blend.lerp(d.below[p], d.sum[p], k);
            }
         }

         i = end;
      }
   }

   /** Where the folder of this layer ends, or for one without a folder where the next folder begins. */
   private int end(int i) {
      int id = this.layers.get(i).look.folder;
      int end = i + 1;
      while (end < this.layers.size() && this.layers.get(end).look.folder == id) {
         end++;
      }

      return end;
   }

   /** The layer after those that are clipped to this one. */
   private int group(int i, int last) {
      int end = i + 1;
      while (end < last && this.layers.get(end).look.clip && this.layers.get(end).look.folder == this.layers.get(i).look.folder) {
         end++;
      }

      return end;
   }

   /** One layer, without what its mask hides, and what goes around it. */
   private void lay(Layer l, int x, int y, int n, int[] to, int op, Blend.Mode mode, boolean atop, Desk d) {
      if (l.look.adjust != null) {
         this.tint(l, x, y, n, to, op, d);
         return;
      }

      if (l.around != null) {
         this.part(l.around, null, x, y, n, to, op, Blend.Mode.NORMAL, atop, d);
      }

      this.part(l, l.look.mask, x, y, n, to, op, mode, atop, d);
   }

   private void part(Layer l, Layer mask, int x, int y, int n, int[] to, int op, Blend.Mode mode, boolean atop, Desk d) {
      if (l == this.tried) {
         this.part(this.triedPx, 0, 0, this.w, this.h, mask, x, y, n, to, op, mode, atop, d);
      } else {
         Layer.Held b = l.read();
         this.part(b.px(), b.x(), b.y(), b.w(), b.h(), mask, x, y, n, to, op, mode, atop, d);
      }
   }

   private void part(int[] px, int bx, int by, int bw, int bh, Layer mask, int x, int y, int n, int[] to, int op, Blend.Mode mode, boolean atop, Desk d) {
      int a = Math.max(x, bx);
      int b = Math.min(x + n, bx + bw);
      if (b <= a || y < by || y >= by + bh) {
         return;
      }

      int at = (y - by) * bw + a - bx;
      if (mask == null) {
         Blend.row(to, a - x, px, at, b - a, op, mode, atop);
      } else {
         System.arraycopy(px, at, d.cut, 0, b - a);
         this.hide(mask, a, y, b - a, d.cut);
         Blend.row(to, a - x, d.cut, 0, b - a, op, mode, atop);
      }
   }

   /** Takes away what a mask hides. */
   private void hide(Layer mask, int x, int y, int n, int[] row) {
      boolean full = mask == this.tried;
      Layer.Held b = full ? null : mask.read();
      int[] px = full ? this.triedPx : b.px();
      int bx = full ? 0 : b.x();
      int by = full ? 0 : b.y();
      int bw = full ? this.w : b.w();
      int bh = full ? this.h : b.h();
      if (y < by || y >= by + bh) {
         return;
      }

      int at = (y - by) * bw - bx;
      for (int i = Math.max(x, bx); i < Math.min(x + n, bx + bw); i++) {
         int k = px[at + i] >>> 24;
         if (k != 0) {
            row[i - x] = k == 255 ? 0 : Blend.scale(row[i - x], 255 - k);
         }
      }
   }

   /** Changes the colors of what is there already. */
   private void tint(Layer l, int x, int y, int n, int[] to, int op, Desk d) {
      Filter.One f = l.look.adjust.one();
      int[] known = d.known(l.look.adjust);
      if (l.look.mask != null) {
         java.util.Arrays.fill(d.cut, 0, n, 0xFF000000);
         this.hide(l.look.mask, x, y, n, d.cut);
      }

      for (int i = 0; i < n; i++) {
         int c = to[i];
         int k = l.look.mask == null ? op : Blend.mul(op, d.cut[i] >>> 24);
         if (c >>> 24 != 0 && k != 0) {
            int made = Adjust.of(f, c, known);
            to[i] = k == 255 ? made : Blend.lerp(c, made, k);
         }
      }
   }

   private void stack(List<Layer> all, int first, int last, int x, int y, int n, Desk d) {
      for (int i = first; i < last; ) {
         Layer base = all.get(i);
         int end = i + 1;
         boolean clips = false;
         while (end < last && all.get(end).look.clip) {
            clips |= all.get(end).look.visible;
            end++;
         }

         if (base.look.visible) {
            int op = base.look.opacity * 255 / 100;
            if (!clips || base.look.adjust != null) {
               this.lay(base, x, y, n, d.sum, op, base.look.mode, false, d);
            } else {
               if (base.around != null) {
                  this.part(base.around, null, x, y, n, d.sum, op, Blend.Mode.NORMAL, false, d);
               }

               java.util.Arrays.fill(d.group, 0, n, 0);
               this.part(base, base.look.mask, x, y, n, d.group, 255, Blend.Mode.NORMAL, false, d);
               for (int k = i + 1; k < end; k++) {
                  Layer c = all.get(k);
                  if (c.look.visible) {
                     this.lay(c, x, y, n, d.group, c.look.opacity * 255 / 100, c.look.mode, true, d);
                  }
               }

               Blend.row(d.sum, 0, d.group, 0, n, op, base.look.mode, false);
            }
         }

         i = end;
      }
   }

   private interface Rows {
      void of(int y, Desk d);
   }

   /** A whole picture, row by row: what is left in {@code d.sum}, which is empty before. */
   private int[] rows(int[] to, Rows r) {
      Aside.rows((this.h + 15) / 16, b -> {
         Desk d = new Desk(this.w);
         for (int y = b * 16; y < Math.min(this.h, b * 16 + 16); y++) {
            java.util.Arrays.fill(d.sum, 0);
            r.of(y, d);
            System.arraycopy(d.sum, 0, to, y * this.w, this.w);
         }
      });
      return to;
   }

   /** All of it as one picture. @param clear without the paper */
   BufferedImage whole(boolean clear) {
      BufferedImage out = Layer.picture(this.w, this.h);
      this.rows(Layer.pixels(out), (y, d) -> {
         java.util.Arrays.fill(d.sum, clear ? 0 : Blend.pre(this.paper));
         this.run(0, this.layers.size(), 0, y, this.w, d);
      });
      return out;
   }

   /** The lines the bucket stops at, or null if no layer is there for that. */
   int[] lines() {
      List<Layer> all = new ArrayList<>();
      this.layers.stream().filter(l -> l.look.lines && l.look.visible && l != this.layer()).forEach(all::add);
      return all.isEmpty() ? null : this.rows(new int[this.w * this.h], (y, d) -> all.forEach(l -> this.lay(l, 0, y, this.w, d.sum, 255, Blend.Mode.NORMAL, false, d)));
   }

   /** The color of the picture there, without the squares; 0 if there is none. */
   int color(int x, int y, boolean all) {
      if (x < 0 || y < 0 || x >= this.w || y >= this.h) {
         return 0;
      }

      if (!all) {
         return Blend.plain(this.now().at(x, y));
      }

      Desk d = new Desk(1);
      d.sum[0] = Blend.pre(this.paper);
      this.run(0, this.layers.size(), x, y, 1, d);
      return Blend.plain(d.sum[0]);
   }

   /** Shows these pixels instead of the layer's own; null ends it. */
   void attempt(Layer l, int[] px) {
      this.tried = px == null ? null : l;
      this.triedPx = px;
      this.redraw();
   }

   /** Layers that are not drawn on give back the memory they do not need. */
   void settle() {
      Layer now = this.now();
      if (this.settled == now) {
         return;
      }

      this.settled = now;
      for (Layer l : this.layers) {
         for (Layer o : new Layer[]{l, l.look.mask, l.around}) {
            if (o != null && o != now && !(l.around == o && l == this.layer())) {
               o.rest();
            }
         }
      }
   }

   /** Nobody looks at it for now: everything that can be made anew is gone. */
   void calm() {
      this.low = null;
      this.high = null;
      this.wet = null;
      this.settled = null;
      for (Layer l : this.layers) {
         for (Layer o : new Layer[]{l, l.look.mask, l.around}) {
            if (o != null) {
               o.rest();
            }
         }
      }
   }

   /** Where the picture changed since this was asked last, or null if nothing did. */
   Area seen() {
      Area a = this.seen.empty() ? null : this.seen.copy();
      this.seen.clear();
      return a;
   }

   // ------------------------------------------------------------ back and forth

   /** What the next step is called in the list of steps; the first one to say it is right. */
   Sheet as(String title) {
      this.title = this.title == null ? title : this.title;
      return this;
   }

   private void push(Step s) {
      this.before.addLast(new Named(this.title == null ? "Change" : this.title, s));
      this.title = null;
      this.after.clear();
      this.trim();
   }

   private void trim() {
      long sum = 0L;
      for (Named s : this.before) {
         sum += s.step.bytes();
      }

      while (this.before.size() > 1 && (sum > MOST_UNDO || this.before.size() > MOST_STEPS)) {
         sum -= this.before.removeFirst().step.bytes();
      }
   }

   boolean canUndo() {
      return !this.before.isEmpty();
   }

   boolean canRedo() {
      return !this.after.isEmpty();
   }

   /** How many steps back there are. */
   int steps() {
      return this.before.size();
   }

   /** All steps that can be taken back, and behind them those that can be done again. */
   List<String> titles() {
      List<String> all = new ArrayList<>();
      this.before.forEach(s -> all.add(s.title));
      for (java.util.Iterator<Named> i = this.after.descendingIterator(); i.hasNext(); ) {
         all.add(i.next().title);
      }

      return all;
   }

   /** As it was after so many of them. */
   void to(int steps) {
      while (this.before.size() > steps && this.undo()) {
      }

      while (this.before.size() < steps && this.redo()) {
      }
   }

   boolean undo() {
      return this.go(this.before, this.after);
   }

   boolean redo() {
      return this.go(this.after, this.before);
   }

   private boolean go(Deque<Named> from, Deque<Named> to) {
      if (from.isEmpty()) {
         return false;
      }

      Named s = from.removeLast();
      Area a = s.step.swap();
      to.addLast(s);
      this.redraw(a);
      return true;
   }

   /** Something was drawn on a layer. What was written there is only a picture from now on. */
   void done(Tiles t) {
      this.done(t, null, null);
   }

   /** @param words what is written there now @param curve the line it is made of now */
   void done(Tiles t, Words words, Bezier curve) {
      if (t != null && !t.empty()) {
         this.done(List.of(t), List.<Object[]>of(new Object[]{words, curve}));
      }

      this.title = null;
   }

   /** Several layers were drawn on at once. @param made what is written on each now, and its line */
   void done(List<Tiles> all, List<Object[]> made) {
      Object[][] was = new Object[all.size()][];
      for (int i = 0; i < was.length; i++) {
         Layer l = all.get(i).layer;
         l.rev++;
         was[i] = new Object[]{l.look.words, l.look.curve};
         l.look.words = (Words)made.get(i)[0];
         l.look.curve = (Bezier)made.get(i)[1];
      }

      this.push(new Step() {
         @Override
         public Area swap() {
            Area a = new Area();
            for (int k = all.size() - 1; k >= 0; k--) {
               Tiles t = all.get(k);
               for (int i = 0; i < Sheet.this.layers.size(); i++) {
                  Layer l = Sheet.this.layers.get(i);
                  if (k == 0 && (l == t.layer || l.look.mask == t.layer)) {
                     Sheet.this.at = i;
                     Sheet.this.onMask = l != t.layer;
                  }
               }

               Object[] now = {t.layer.look.words, t.layer.look.curve};
               t.layer.look.words = (Words)was[k][0];
               t.layer.look.curve = (Bezier)was[k][1];
               was[k] = now;
               a.add(t.swap());
            }

            return a;
         }

         @Override
         public long bytes() {
            long n = 0L;
            for (Tiles t : all) {
               n += t.bytes();
            }

            return n;
         }
      });
   }

   /** Everything but what is drawn. */
   private final class State {
      final int w = Sheet.this.w;
      final int h = Sheet.this.h;
      final int at = Sheet.this.at;
      final int paper = Sheet.this.paper;
      final byte[] chosen = Sheet.this.chosen;
      final List<Layer> layers = new ArrayList<>(Sheet.this.layers);
      final List<Layer.Look> looks = new ArrayList<>();
      final List<Folder> folders = new ArrayList<>();

      State() {
         this.layers.forEach(l -> this.looks.add(l.look.copy()));
         Sheet.this.folders.forEach(f -> this.folders.add(f.copy()));
      }

      void set() {
         Sheet s = Sheet.this;
         if (s.w != this.w || s.h != this.h) {
            s.size(this.w, this.h);
         }

         s.layers = new ArrayList<>(this.layers);
         for (int i = 0; i < this.looks.size(); i++) {
            s.layers.get(i).look = this.looks.get(i).copy();
         }

         s.folders = new ArrayList<>();
         this.folders.forEach(f -> s.folders.add(f.copy()));
         s.at = this.at;
         s.also.clear();
         s.settled = null;
         s.paper = this.paper;
         s.chosen = this.chosen;
         s.chosenRev++;
      }
   }

   /** Anything that is not drawing: more or other layers, their looks, the size, what is chosen. */
   void change(Runnable what) {
      State was = new State();
      int w = this.w;
      int h = this.h;
      what.run();
      this.tidy();
      if (this.w != w || this.h != h) {
         this.size(this.w, this.h);
      }

      this.at = Math.max(0, Math.min(this.layers.size() - 1, this.at));
      this.also.removeIf(l -> !this.layers.contains(l));
      this.settled = null;
      this.chosenRev++;
      long extra = 0L;
      for (int i = 0; i < was.layers.size(); i++) {
         Layer l = was.layers.get(i);
         Layer m = was.looks.get(i).mask;
         boolean there = this.layers.contains(l);
         extra += there ? 0L : l.bytes();
         extra += m == null || there && l.look.mask == m ? 0L : m.bytes();
      }

      long bytes = 2000L + extra + (was.chosen == this.chosen || was.chosen == null ? 0L : was.chosen.length);
      this.push(new Step() {
         private State other = was;

         @Override
         public Area swap() {
            State now = new State();
            this.other.set();
            this.other = now;
            return new Area(0, 0, Sheet.this.w, Sheet.this.h);
         }

         @Override
         public long bytes() {
            return bytes;
         }
      });
      this.redraw();
   }

   /** The step that was taken last counts no more, as it is done anew (a slider that is still being pulled). */
   void forget() {
      if (!this.before.isEmpty()) {
         this.before.removeLast();
      }
   }

   // ------------------------------------------------------------ layers

   boolean room() {
      return this.room(1);
   }

   boolean room(int more) {
      return this.count() + more <= this.most();
   }

   /** It lies in the folder of the one it is put on. */
   void add(Layer l, int where) {
      l.look.folder = this.layer().look.folder;
      this.as("New Layer");
      this.change(() -> {
         this.layers.add(where, l);
         this.at = where;
         this.onMask = false;
      });
   }

   void remove() {
      this.as("Delete Layer");
      this.change(() -> {
         int id = this.layer().look.folder;
         this.layers.remove(this.at);
         // The one below, if it is not in another folder than the one that is gone.
         if (this.at > 0 && (this.at >= this.layers.size() || this.layers.get(this.at).look.folder != id || this.layers.get(this.at - 1).look.folder == id)) {
            this.at--;
         }

         this.filled();
      });
   }

   private void filled() {
      this.onMask = false;
      if (this.layers.isEmpty()) {
         this.layers.add(new Layer(this.w, this.h, "1"));
      }

      this.at = Math.max(0, Math.min(this.layers.size() - 1, this.at));
   }

   boolean canMove(int by) {
      int to = this.at + by;
      return this.layer().look.folder != 0 || to >= 0 && to < this.layers.size();
   }

   /** One up or down. At the rim of a folder it goes out of it, or into it, before it passes anything. */
   void move(int by) {
      if (!this.canMove(by)) {
         return;
      }

      int to = this.at + by;
      int mine = this.layer().look.folder;
      int next = to >= 0 && to < this.layers.size() ? this.layers.get(to).look.folder : 0;
      this.as("Order");
      this.change(() -> {
         if (mine != 0 && (to < 0 || to >= this.layers.size() || next != mine)) {
            this.layer().look.folder = 0;
         } else if (mine == 0 && next != 0) {
            this.layer().look.folder = next;
         } else {
            Layer l = this.layers.remove(this.at);
            this.layers.add(to, l);
            this.at = to;
         }
      });
   }

   // ------------------------------------------------------------ folders

   /** Folders without anything in them are gone, and nothing lies in one that is not there or torn in two. */
   void tidy() {
      java.util.Set<Integer> seen = new java.util.HashSet<>();
      int last = 0;
      for (Layer l : this.layers) {
         int id = l.look.folder;
         if (id != 0 && (this.folder(id) == null || id != last && !seen.add(id))) {
            l.look.folder = 0;
         }

         last = l.look.folder;
      }

      this.folders.removeIf(f -> !seen.contains(f.id));
   }

   /** The layer that is chosen lies in a new folder. */
   Folder fold(String name) {
      Folder f = new Folder();
      for (Folder o : this.folders) {
         f.id = Math.max(f.id, o.id);
      }

      f.id++;
      f.name = name;
      List<Layer> all = this.picked();
      this.as("New Folder");
      this.change(() -> {
         this.folders.add(f);
         if (all.size() > 1) {
            // All that are chosen go in, on the place of the topmost.
            Layer now = this.layer();
            int top = this.layers.indexOf(all.get(all.size() - 1)) + 1 - all.size();
            this.layers.removeAll(all);
            this.layers.addAll(top, all);
            this.at = this.layers.indexOf(now);
         }

         all.forEach(l -> l.look.folder = f.id);
      });
      return f;
   }

   /** The layer that is chosen leaves its folder and lies on top of it. */
   void out() {
      Layer l = this.layer();
      int end = this.run(l.look.folder)[1] - 1;
      this.as("Order");
      this.change(() -> {
         this.layers.remove(l);
         this.layers.add(end, l);
         l.look.folder = 0;
         this.at = end;
      });
   }

   /** From where to where the layers of a folder are. */
   int[] run(int id) {
      int a = 0;
      while (a < this.layers.size() && this.layers.get(a).look.folder != id) {
         a++;
      }

      return new int[]{a, a < this.layers.size() ? this.end(a) : a};
   }

   boolean canMove(Folder f, int by) {
      int[] r = this.run(f.id);
      return by > 0 ? r[1] < this.layers.size() : r[0] > 0;
   }

   /** The whole folder past the next layer, or the next folder. */
   void move(Folder f, int by) {
      if (!this.canMove(f, by)) {
         return;
      }

      int[] r = this.run(f.id);
      int next = this.layers.get(by > 0 ? r[1] : r[0] - 1).look.folder;
      int[] o = next != 0 ? this.run(next) : by > 0 ? new int[]{r[1], r[1] + 1} : new int[]{r[0] - 1, r[0]};
      this.as("Order");
      this.change(() -> {
         Layer now = this.layer();
         List<Layer> mine = new ArrayList<>(this.layers.subList(r[0], r[1]));
         this.layers.removeAll(mine);
         this.layers.addAll(by > 0 ? o[1] - mine.size() : o[0], mine);
         this.at = this.layers.indexOf(now);
      });
   }

   /** The folder goes, what was in it stays. */
   void unfold(Folder f) {
      this.as("Unpack Folder");
      this.change(() -> this.layers.forEach(l -> l.look.folder = l.look.folder == f.id ? 0 : l.look.folder));
   }

   void remove(Folder f) {
      int[] r = this.run(f.id);
      this.as("Delete Folder");
      this.change(() -> {
         this.layers.subList(r[0], r[1]).clear();
         this.at = r[0] - 1;
         this.filled();
      });
   }

   /** One layer of all that is in it. */
   void merge(Folder f) {
      int[] r = this.run(f.id);
      Layer one = new Layer(this.w, this.h, f.name);
      one.look.opacity = f.opacity;
      one.look.visible = f.visible;
      this.rows(one.px(), (y, d) -> this.stack(this.layers, r[0], r[1], 0, y, this.w, d));
      this.as("Merge");
      this.change(() -> {
         this.layers.subList(r[0], r[1]).clear();
         this.layers.add(r[0], one);
         this.at = r[0];
         this.onMask = false;
      });
   }

   // ------------------------------------------------------------ masks

   /** What is not chosen now is hidden; without a choice nothing is, and it is drawn on from now on. */
   void mask() {
      Layer m = new Layer(this.w, this.h, "");
      if (this.chosen != null) {
         int[] px = m.px();
         for (int i = 0; i < px.length; i++) {
            px[i] = 255 - (this.chosen[i] & 255) << 24;
         }
      }

      this.as("Mask");
      this.change(() -> {
         this.layer().look.mask = m;
         this.onMask = true;
         this.chosen = null;
      });
   }

   void turnMask() {
      Layer was = this.layer().look.mask;
      Layer m = new Layer(this.w, this.h, "");
      int[] px = m.px();
      int[] old = was.px();
      for (int i = 0; i < px.length; i++) {
         px[i] = 255 - (old[i] >>> 24) << 24;
      }

      this.as("Mask");
      this.change(() -> this.layer().look.mask = m);
   }

   /** @param keep what it hides is gone for good; otherwise it is seen again */
   void unmask(boolean keep) {
      Layer l = this.layer();
      this.as("Mask");
      if (!keep || l.look.adjust != null) {
         this.change(() -> l.look.mask = null);
         return;
      }

      Layer n = new Layer(this.w, this.h, l.look.name);
      System.arraycopy(l.seen(), 0, n.px(), 0, this.w * this.h);
      n.look = l.look.copy();
      n.look.mask = null;
      n.look.plain();
      this.change(() -> this.layers.set(this.at, n));
   }

   boolean canMerge() {
      return this.at > 0 && this.layers.get(this.at - 1).look.folder == this.layer().look.folder && this.layers.get(this.at - 1).look.adjust == null;
   }

   /** The layer and the one below become one. */
   void mergeDown() {
      if (!this.canMerge()) {
         return;
      }

      Layer top = this.layer();
      Layer low = this.layers.get(this.at - 1);
      Layer both = new Layer(this.w, this.h, low.look.name);
      both.look = low.look.copy();
      both.look.opacity = 100;
      both.look.mask = null;
      both.look.style = null;
      both.look.visible = low.look.visible || top.look.visible;
      both.look.plain();
      this.rows(both.px(), (y, d) -> {
         if (low.look.visible) {
            this.lay(low, 0, y, this.w, d.sum, low.look.opacity * 255 / 100, Blend.Mode.NORMAL, false, d);
         }

         if (top.look.visible) {
            this.lay(top, 0, y, this.w, d.sum, top.look.opacity * 255 / 100, top.look.mode, top.look.clip && !low.look.clip, d);
         }
      });
      this.as("Merge");
      this.change(() -> {
         this.layers.remove(this.at);
         this.layers.set(this.at - 1, both);
         this.at--;
         this.onMask = false;
      });
   }

   void mergeAll() {
      Layer all = new Layer(this.w, this.h, "1");
      this.rows(all.px(), (y, d) -> this.run(0, this.layers.size(), 0, y, this.w, d));
      this.as("Merge");
      this.change(() -> {
         this.layers.clear();
         this.layers.add(all);
         this.at = 0;
      });
   }

   /** Every layer made anew for a picture of another size or turned. @param put draws the old one onto the new one */
   void remake(int nw, int nh, boolean smooth, java.awt.geom.AffineTransform put) {
      List<Layer> fresh = new ArrayList<>();
      for (Layer l : this.layers) {
         Layer n = remade(l, nw, nh, smooth, put);
         n.look = l.look.copy();
         n.look.mask = l.look.mask == null ? null : remade(l.look.mask, nw, nh, smooth, put);
         n.look.words = l.look.words == null ? null : l.look.words.put(put);
         n.look.curve = l.look.curve == null ? null : l.look.curve.put(put);
         fresh.add(n);
      }

      this.as("Canvas");
      this.change(() -> {
         this.layers = fresh;
         this.w = nw;
         this.h = nh;
         this.chosen = null;
      });
   }

   private static Layer remade(Layer l, int nw, int nh, boolean smooth, java.awt.geom.AffineTransform put) {
      Layer n = new Layer(nw, nh, l.look.name);
      if (l.empty()) {
         return n;
      }

      java.awt.Graphics2D g = n.image().createGraphics();
      g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, smooth ? java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR : java.awt.RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
      BufferedImage from = l.image();
      java.awt.geom.AffineTransform t = new java.awt.geom.AffineTransform(put);
      // Much smaller: by halves, or thin lines are lost.
      while (smooth && Math.hypot(t.getScaleX(), t.getShearY()) < 0.5 && from.getWidth() > 2 && from.getHeight() > 2) {
         BufferedImage s = Layer.picture(from.getWidth() / 2, from.getHeight() / 2);
         java.awt.Graphics2D q = s.createGraphics();
         q.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         q.drawImage(from, 0, 0, s.getWidth(), s.getHeight(), null);
         q.dispose();
         t.scale((double)from.getWidth() / s.getWidth(), (double)from.getHeight() / s.getHeight());
         from = s;
      }

      g.drawImage(from, t, null);
      g.dispose();
      l.rest();
      n.rest();
      return n;
   }

   void choose(byte[] what) {
      this.as(what == null ? "Nothing Selected" : "Select");
      this.change(() -> this.chosen = what);
   }

   // ------------------------------------------------------------ several layers at once

   /** The layer that is drawn on and those that are chosen with it, from the lowest up. */
   List<Layer> picked() {
      List<Layer> all = new ArrayList<>();
      for (Layer l : this.layers) {
         if (l == this.layer() || this.also.contains(l)) {
            all.add(l);
         }
      }

      return all;
   }

   void removePicked() {
      List<Layer> all = this.picked();
      this.as("Delete Layer");
      this.change(() -> {
         int low = this.layers.indexOf(all.get(0));
         this.layers.removeAll(all);
         this.at = low - 1;
         this.filled();
      });
   }

   /** Those that are chosen become one, where the topmost of them lies. */
   void mergePicked() {
      List<Layer> all = this.picked();
      Layer top = all.get(all.size() - 1);
      Layer one = new Layer(this.w, this.h, top.look.name);
      one.look.folder = top.look.folder;
      one.look.label = top.look.label;
      this.rows(one.px(), (y, d) -> this.stack(all, 0, all.size(), 0, y, this.w, d));
      this.as("Merge");
      this.change(() -> {
         this.layers.set(this.layers.indexOf(top), one);
         this.layers.removeAll(all);
         this.at = this.layers.indexOf(one);
         this.onMask = false;
      });
   }

   /**
    * Puts layers somewhere else, in the order they have.
    * @param on the layer they lie on then, or null: at the very bottom @param folder the folder they are in then, or 0
    */
   void put(List<Layer> what, Layer on, int folder) {
      if (what.contains(on)) {
         return;
      }

      List<Layer> mine = new ArrayList<>(this.layers);
      mine.retainAll(what);
      List<Layer> now = new ArrayList<>(this.layers);
      now.removeAll(mine);
      now.addAll(now.indexOf(on) + 1, mine);
      if (now.equals(this.layers) && mine.stream().allMatch(l -> l.look.folder == folder)) {
         return;
      }

      this.as("Order");
      this.change(() -> {
         Layer at = this.layer();
         this.layers = now;
         mine.forEach(l -> l.look.folder = folder);
         this.at = now.indexOf(at);
      });
   }

   /** The same for a whole folder. */
   void put(Folder f, Layer on) {
      int[] r = this.run(f.id);
      this.put(new ArrayList<>(this.layers.subList(r[0], r[1])), on, f.id);
   }
}
