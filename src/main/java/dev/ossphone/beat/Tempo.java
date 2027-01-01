package dev.ossphone.beat;

/**
 * How fast a song runs at each of its moments: {@code from} until {@code start}, then evenly more or less until it is
 * {@code to} at {@code end}. Times of the song and real ones are both milliseconds.
 */
public record Tempo(double from, double to, double start, double end) {
   public static final Tempo PLAIN = of(1.0);

   public static Tempo of(double rate) {
      return new Tempo(rate, rate, 0.0, 0.0);
   }

   public boolean even() {
      return this.from == this.to || this.end <= this.start;
   }

   public double rate(double at) {
      return this.even() || at <= this.start ? this.from : at >= this.end ? this.to : this.from + this.slope() * (at - this.start);
   }

   private double slope() {
      return (this.to - this.from) / (this.end - this.start);
   }

   /** How long it takes from one moment of the song to a later one. */
   public double time(double a, double b) {
      if (this.even()) {
         return (b - a) / this.from;
      }

      return this.since(b) - this.since(a);
   }

   /** Real time since the change began. */
   private double since(double at) {
      if (at <= this.start) {
         return (at - this.start) / this.from;
      }

      // The speed grows with the place, so the place grows like interest.
      double until = Math.log(this.rate(Math.min(at, this.end)) / this.from) / this.slope();
      return at <= this.end ? until : until + (at - this.end) / this.to;
   }

   /** Where the song is so long after it was at {@code at}; less than 0: before. */
   public double after(double at, double ms) {
      if (this.even()) {
         return at + ms * this.from;
      }

      double t = this.since(at) + ms;
      double whole = this.since(this.end);
      return t <= 0.0 ? this.start + t * this.from
         : t >= whole ? this.end + (t - whole) * this.to
         : this.start + this.from / this.slope() * (Math.exp(this.slope() * t) - 1.0);
   }
}
