package dev.ossphone.draw;

/** A rectangle that grows; the far ends do not belong to it. */
final class Area {
   int x0 = Integer.MAX_VALUE;
   int y0 = Integer.MAX_VALUE;
   int x1 = Integer.MIN_VALUE;
   int y1 = Integer.MIN_VALUE;

   Area() {
   }

   Area(int x0, int y0, int x1, int y1) {
      this.add(x0, y0, x1, y1);
   }

   boolean empty() {
      return this.x1 <= this.x0 || this.y1 <= this.y0;
   }

   Area add(int x0, int y0, int x1, int y1) {
      if (x1 > x0 && y1 > y0) {
         this.x0 = Math.min(this.x0, x0);
         this.y0 = Math.min(this.y0, y0);
         this.x1 = Math.max(this.x1, x1);
         this.y1 = Math.max(this.y1, y1);
      }

      return this;
   }

   Area add(Area a) {
      return this.add(a.x0, a.y0, a.x1, a.y1);
   }

   Area in(int w, int h) {
      this.x0 = Math.max(0, this.x0);
      this.y0 = Math.max(0, this.y0);
      this.x1 = Math.min(w, this.x1);
      this.y1 = Math.min(h, this.y1);
      return this;
   }

   void clear() {
      this.x0 = Integer.MAX_VALUE;
      this.y0 = Integer.MAX_VALUE;
      this.x1 = Integer.MIN_VALUE;
      this.y1 = Integer.MIN_VALUE;
   }

   Area copy() {
      return new Area().add(this);
   }
}
