package dev.ossphone.sport;

/** What is in the golf bag. Long clubs with little loft fly low and far and run on; short ones go up and stay where they land. */
public enum Club {
   DRIVER("Driver", "1W", 10.5, 215.0, 0.42, 1.14, "Longest of all, but only off the tee"),
   WOOD("3 Wood", "3W", 15.0, 190.0, 0.5, 1.09, "Long and safer, also off the fairway"),
   HYBRID("Hybrid", "4H", 21.0, 170.0, 0.58, 1.02, "Half wood, half iron: gets out of rough"),
   IRON5("5 Iron", "5i", 26.0, 150.0, 0.64, 0.97, "A low iron for long approaches"),
   IRON7("7 Iron", "7i", 33.0, 130.0, 0.72, 0.94, "The one to learn with"),
   IRON9("9 Iron", "9i", 41.0, 108.0, 0.8, 0.91, "High, and stops soon"),
   PITCH("Pitching wedge", "PW", 46.0, 90.0, 0.88, 0.9, "Short, high shots onto the green"),
   SAND("Sand wedge", "SW", 56.0, 62.0, 1.0, 0.89, "Gets under the ball: the way out of sand"),
   PUTTER("Putter", "PT", 3.0, 0.0, 0.0, 0.87, "Rolls the ball along the green");

   public final String label;
   public final String mark;
   /** Of the face, in degrees. */
   public final double loft;
   /** How far a full swing flies in still air, in metres. */
   public final double carry;
   /** Backspin, 0 to 1. */
   public final double spin;
   /** Of the shaft, in metres. */
   public final double length;
   public final String about;
   private double speed;

   Club(String label, String mark, double loft, double carry, double spin, double length, String about) {
      this.label = label;
      this.mark = mark;
      this.loft = loft;
      this.carry = carry;
      this.spin = spin;
      this.length = length;
      this.about = about;
   }

   public boolean wood() {
      return this.ordinal() <= HYBRID.ordinal();
   }

   /** How fast a full swing sends the ball off, so that it flies as far as it should. */
   double speed() {
      if (this.speed == 0.0 && this != PUTTER) {
         double lo = 5.0;
         double hi = 110.0;
         for (int i = 0; i < 30; i++) {
            double mid = (lo + hi) * 0.5;
            if (Golf.carry(this, mid) < this.carry) {
               lo = mid;
            } else {
               hi = mid;
            }
         }

         this.speed = (lo + hi) * 0.5;
      }

      return this.speed;
   }
}
