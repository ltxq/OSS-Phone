package dev.ossphone.rush;

/** The Warden's body, box by box as the game has it. */
final class Warden extends Joints {
   Warden(Raster r) {
      super(r);
      this.dot = 0.05F;
      this.pictureW = 128.0F;
      this.pictureH = 128.0F;
   }

   /**
    * @param skin its picture, spots what shines on it, heart its beating heart (each 128 wide)
    * @param beat how bright the heart is
    */
   void draw(Tex skin, Tex spots, Tex heart, float beat, Hunter h, float x, float y, float z) {
      this.x = x;
      this.y = y;
      this.z = z;
      this.body(skin, h, 0.0F);
      this.glow = 1.7F;
      this.body(spots, h, 0.06F);
      this.glow = 0.5F + beat * 1.5F;
      this.body(heart, h, 0.09F);
      this.glow = 0.0F;
   }

   private void body(Tex t, Hunter h, float grow) {
      float[] ground = then(shift(0.0F, h.bob, 0.0F), yaw(h.turn));
      float[] body = then(ground, then(shift(0.0F, 21.0F, 0.0F), then(roll(h.sway), pitch(h.lean))));
      this.at = body;
      this.box(t, 0, 0, 18, 21, 11, -9.0F, -8.0F, grow, -1.5F);
      this.at = then(body, shift(7.0F, 2.0F, 4.1F + grow));
      this.box(t, 90, 11, 9, 21, 0, -7.0F, -10.0F, 0.0F, 0.0F);
      this.at = then(body, shift(-7.0F, 2.0F, 4.1F + grow));
      this.mirror = true;
      this.box(t, 90, 11, 9, 21, 0, -2.0F, -10.0F, 0.0F, 0.0F);
      this.mirror = false;
      float[] head = then(body, then(shift(h.shake, 13.0F, 0.0F), then(yaw(h.look), pitch(h.head))));
      this.at = head;
      this.box(t, 0, 32, 16, 16, 10, -8.0F, 0.0F, grow, 0.0F);
      this.at = then(head, then(shift(8.0F, 12.0F, 0.0F), yaw(h.tendrils)));
      this.box(t, 52, 32, 16, 16, 0, 0.0F, -3.0F, 0.0F, 0.0F);
      this.at = then(head, then(shift(-8.0F, 12.0F, 0.0F), yaw(-h.tendrils)));
      this.box(t, 58, 0, 16, 16, 0, -16.0F, -3.0F, 0.0F, 0.0F);
      this.at = then(body, then(shift(13.0F, 13.0F, -1.0F), then(roll(h.out), pitch(h.armR))));
      this.box(t, 44, 50, 8, 28, 8, -4.0F, -28.0F, grow, 0.0F);
      this.at = then(body, then(shift(-13.0F, 13.0F, -1.0F), then(roll(-h.out), pitch(h.armL))));
      this.box(t, 0, 58, 8, 28, 8, -4.0F, -28.0F, grow, 0.0F);
      this.at = then(ground, then(shift(5.9F, 13.0F, 0.0F), pitch(h.legR)));
      this.box(t, 76, 48, 6, 13, 6, -2.9F, -13.0F, grow, 0.0F);
      this.at = then(ground, then(shift(-5.9F, 13.0F, 0.0F), pitch(h.legL)));
      this.box(t, 76, 76, 6, 13, 6, -3.1F, -13.0F, grow, 0.0F);
   }
}
