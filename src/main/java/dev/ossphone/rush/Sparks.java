package dev.ossphone.rush;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Small things that fly about for a moment: glitter, dust, crumbs of blocks. The pictures are the game's particles. */
final class Sparks {
   private static final int MOST = 700;
   private final List<Spark> all = new ArrayList<>();
   final Random random = new Random();

   static final class Spark {
      double x;
      double y;
      double z;
      double vx;
      double vy;
      double vz;
      double falls;
      /** Goes on ahead at this pace, whatever slows it. */
      double along;
      double slows;
      double age;
      double life;
      float size;
      float shade = 1.0F;
      /** One picture after the other over its life. */
      String[] pictures;
      /** A small piece of the picture instead of all of it: where it starts. */
      float u = -1.0F;
      float v;

      Spark speed(double x, double y, double z) {
         this.vx = x;
         this.vy = y;
         this.vz = z;
         return this;
      }

      Spark falls(double falls, double slows) {
         this.falls = falls;
         this.slows = slows;
         return this;
      }

      Spark along(double pace) {
         this.along = pace;
         return this;
      }

      Spark light(double shade) {
         this.shade = (float)shade;
         return this;
      }
   }

   double any(double most) {
      return (this.random.nextDouble() * 2.0 - 1.0) * most;
   }

   Spark add(double x, double y, double z, double size, double life, String... pictures) {
      Spark s = new Spark();
      s.x = x;
      s.y = y;
      s.z = z;
      s.size = (float)size;
      s.life = life;
      s.pictures = pictures;
      if (this.all.size() < MOST) {
         this.all.add(s);
      }

      return s;
   }

   Spark crumb(double x, double y, double z, double size, double life, String block) {
      Spark s = this.add(x, y, z, size, life, block);
      s.u = this.random.nextInt(4) * 0.25F;
      s.v = this.random.nextInt(4) * 0.25F;
      return s.falls(16.0, 0.6);
   }

   void clear() {
      this.all.clear();
   }

   int count() {
      return this.all.size();
   }

   void move(double dt) {
      for (Spark s : this.all) {
         s.age += dt;
         double k = Math.exp(-s.slows * dt);
         s.vx *= k;
         s.vy = s.vy * k - s.falls * dt;
         s.vz *= k;
         s.x += s.vx * dt;
         s.y += s.vy * dt;
         s.z += (s.vz + s.along) * dt;
         if (s.falls > 0.0 && s.y < s.size && s.vy < 0.0) {
            s.y = s.size;
            s.vy *= -0.25;
            s.vx *= 0.6;
            s.vz *= 0.6;
         }
      }

      this.all.removeIf(s -> s.age >= s.life);
   }

   interface Painter {
      void paint(Spark s, String picture);
   }

   void each(Painter painter) {
      for (Spark s : this.all) {
         painter.paint(s, s.pictures[Math.min(s.pictures.length - 1, (int)(s.age / s.life * s.pictures.length))]);
      }
   }
}
