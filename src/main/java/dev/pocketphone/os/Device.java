package dev.pocketphone.os;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * What the phone can learn about the game world, and the camera. The game sets the real one; offline
 * (tests, previews) a demo device answers with made-up data.
 */
public interface Device {
   /** In-game weather and place. dayTicks: 0..24000, 0 = sunrise. */
   record World(
      String condition, int tempC, String biome, String dimension, long dayTicks, long day, int x, int y, int z, float yaw, String player
   ) {
      public boolean night() {
         return this.dayTicks >= 12800L && this.dayTicks < 23200L;
      }

      /** In-game time as "HH:mm" with 6:00 at sunrise. */
      public String clock() {
         long t = (this.dayTicks + 6000L) % 24000L;
         return String.format("%02d:%02d", t / 1000L, t % 1000L * 60L / 1000L);
      }
   }

   World world();

   /**
    * Top-down colors (ARGB) of the ground around (cx, cz), cols x rows cells of `scale` blocks each.
    * Unloaded ground is 0.
    */
   int[] map(int cx, int cz, int cols, int rows, int scale);

   /** A small live picture of what the player sees, or null. Called every frame while the camera is open. */
   BufferedImage viewfinder();

   /** Takes a photo of the game (without the phone and HUD); done gets the saved file, or null. */
   void takePhoto(float zoom, Consumer<Path> done);

   /** Width / height of the photos takePhoto saves (3:4 upright, wider when the phone is sideways). */
   default void photoAspect(float aspect) {
   }

   /** Folder the Photos app shows (the game's screenshots). */
   Path photoDir();

   /** Folder for app data such as notes. */
   Path dataDir();

   void copy(String text);

   /** Front camera: call every frame while wanted; it switches back on its own once calls stop. */
   default void requestSelfie() {
   }

   /** True while the game view is the front (selfie) view. */
   default boolean selfieActive() {
      return false;
   }

   /** Opens the computer's file picker for an image; {@code done} gets the chosen file (any thread), or is not called. */
   default void pickImage(java.util.function.Consumer<Path> done) {
   }

   /** Turns the player's view by mouse movement in window pixels (camera aiming). */
   default void look(double dx, double dy) {
   }

   static Device get() {
      return Holder.device;
   }

   static void set(Device device) {
      Holder.device = device;
   }

   final class Holder {
      private static Device device = new DemoDevice();

      private Holder() {
      }
   }
}
