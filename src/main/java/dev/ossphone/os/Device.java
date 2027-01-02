package dev.ossphone.os;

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

   /** What the weather of a place comes from: its name, its warmth (as the game counts it), if it rains there at all and if that is snow. */
   record Climate(String biome, float warm, boolean wet, boolean snows) {
      public static int temp(float warm, boolean night, boolean clear) {
         return Math.round(Math.max(-20.0F, Math.min(42.0F, -12.0F + warm * 30.0F))) + (night ? -4 : 0) + (clear ? 0 : -3);
      }

      /** The weather there now. {@code storm}: see {@link Device#storm}; 0 for another dimension. */
      public World at(World here, int storm, String dimension, int x, int y, int z) {
         String condition = storm == 0 || !this.wet ? "Clear" : storm == 2 ? "Thunder" : this.snows ? "Snow" : "Rain";
         return new World(condition, temp(this.warm, here.night(), condition.equals("Clear")), this.biome, dimension, here.dayTicks(), here.day(), x, y, z, here.yaw(), here.player());
      }
   }

   /** Null where the game has nothing loaded now. */
   default Climate climate(int x, int y, int z) {
      return null;
   }

   /** 0 no rain in this dimension, 1 rain, 2 thunder; it may still be dry where the player stands. */
   default int storm() {
      return 0;
   }

   /**
    * Top-down colors (ARGB) of the ground around (cx, cz), cols x rows cells of `scale` blocks each.
    * Ground the game has loaded is read as it is now, the rest from the saved map; ground never seen is 0.
    */
   int[] map(int cx, int cz, int cols, int rows, int scale);

   /** False while some of that ground still comes from the disk. */
   default boolean mapReady(int cx, int cz, int cols, int rows, int scale) {
      return true;
   }

   /** Goes up when more of the saved map was read, so {@link #map} is worth asking again. */
   default int mapRevision() {
      return 0;
   }

   /** Tells the world the player is in from every other one; null outside a world. */
   default String worldName() {
      return null;
   }

   /** Size on disk of this world's saved map. Reads the disk. */
   default long mapBytes() {
      return 0L;
   }

   /** Deletes this world's saved map. */
   default void forgetMap() {
   }

   /** A small live picture of what the player sees, or null. Called every frame while the camera is open. */
   BufferedImage viewfinder();

   /** For the camera app: the same, sharp enough for this zoom and more often. */
   default BufferedImage viewfinder(float zoom) {
      return this.viewfinder();
   }

   /** How far away things in the viewfinder are, or null; called again and again while it is wanted. */
   default dev.ossphone.camera.Lens.Depth depth() {
      return null;
   }

   /** The flash: never, when it is dark, always. */
   int FLASH_OFF = 0;
   int FLASH_AUTO = 1;
   int FLASH_ON = 2;

   /** A photo to take. {@code look} changes the finished picture. */
   record Shot(float zoom, int flash, boolean portrait, java.util.function.UnaryOperator<BufferedImage> look) {
   }

   /** Takes a photo of the game (without the phone and HUD); done gets the saved file, or null. */
   void takePhoto(Shot shot, Consumer<Path> done);

   /** Turns the view once along the horizon and puts the pictures together. */
   default void takePanorama(java.util.function.UnaryOperator<BufferedImage> look, Consumer<Path> done) {
      done.accept(null);
   }

   /** The next frame, as sharp as it is, without the phone (any thread). For many photos one after the other. */
   default void snap(Consumer<BufferedImage> done) {
   }

   /** Takes the pictures of a video. */
   interface Film {
      /**
       * Render thread: a picture for this time (nanoseconds) could be taken now, by a game that draws so many frames a
       * second. Who gets it when it is here, on a thread of its own; null: not this one.
       */
      Consumer<BufferedImage> next(long at, double pace);

      /** Pictures a second. */
      int fps();

      int width();

      int height();
   }

   /** The game's view goes there until it is set back to null. */
   default void film(Film to) {
   }

   /** The viewfinder with the time it shows, or null. */
   default dev.ossphone.camera.Shot viewShot() {
      return null;
   }

   /** Width / height of the photos takePhoto saves (3:4 upright, wider when the phone is sideways). */
   default void photoAspect(float aspect) {
   }

   /** Folder the Photos app shows (the game's screenshots). */
   Path photoDir();

   /** Folder for app data such as notes. */
   Path dataDir();

   void copy(String text);

   /** A page in the computer's own browser. */
   default void openLink(String url) {
   }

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

   /** The text on the computer's clipboard, maybe empty; {@code done} gets it on any thread, or is not called. */
   default void paste(java.util.function.Consumer<String> done) {
   }

   /**
    * Opens the computer's file picker for files of some kinds ("mp3", ...); {@code done} gets the chosen ones (any
    * thread), or is not called.
    */
   default void pickFiles(String label, String[] kinds, java.util.function.Consumer<java.util.List<Path>> done) {
   }

   /** The player's skin, laid out like every Minecraft skin (64 x 64); slim: with thin arms. */
   record Skin(BufferedImage image, boolean slim) {
   }

   /** The skin the player wears, or null while it is not known. The same object until it changes. */
   default Skin skin() {
      return null;
   }

   /** A picture of the game as the resource pack has it ("block/stone"), or null while it is not there. */
   default BufferedImage texture(String name) {
      return null;
   }

   /** So many pictures that were asked for with {@link #texture} are still being read. */
   default int texturesComing() {
      return 0;
   }

   /** A file of the game or of a resource pack ("font/unifont.zip"), or null. Reads it at once: not for the drawing thread. */
   default byte[] file(String name) {
      return null;
   }

   /** Plays one of the game's own sounds ("block.bell.use"), once. */
   default void sound(String name, float volume, float pitch) {
   }

   /**
    * The game's own music ("music.menu") or a piece of the mod's ("ossphone:pool.lobby_time") an app wants to hear, over and over: called again and again while it should play, and it
    * fades away soon after the last call. Null: none.
    */
   default void music(String name, float volume) {
   }

   /** Something arrived for this app: the sound the player chose for it, or a shake. Any thread. */
   default void alert(String app) {
   }

   /** A finger touched the screen. */
   default void tapped() {
   }

   /** Lets the player hear a tone (a few seconds of it) while choosing; null stops it. */
   default void hear(Tones.Tone tone, float volume) {
   }

   /** Do Not Disturb is on now. */
   default boolean quiet() {
      return false;
   }

   /** The player's health, to notice when something hurts them. */
   default float health() {
      return 20.0F;
   }

   /** False while the phone is only held up and the keys steer the player in the world. */
   default boolean usingPhone() {
      return true;
   }

   /** Turns the player's view by mouse movement in window pixels (camera aiming). */
   default void look(double dx, double dy) {
   }

   static Device get() {
      return Holder.device;
   }

   /** Opens the window in which the phone gets its case, stickers and strap. */
   default void decorate() {
   }

   /** Holds the phone out, with its screen to the others. */
   default void showScreen() {
   }

   /** Opens the window in which headphones are put on and fitted. */
   default void fitHeadphones() {
   }

   /** The key the player set for "answer", "hangup" or "reply", or null if none is set. */
   default String callKey(String what) {
      return null;
   }

   /** The next key pressed becomes the key for "answer", "hangup" or "reply" (Escape: no key). Null: not waiting any more. */
   default void askCallKey(String what) {
   }

   /** What {@link #askCallKey} waits for now, or null. */
   default String askedCallKey() {
      return null;
   }

   /** The game window's width over its height. */
   default float viewAspect() {
      return 16.0F / 9.0F;
   }

   /**
    * While on, the mouse is read as if the phone stood still where it is now: the phone may move while something on
    * its screen is dragged.
    */
   default void steadyMouse(boolean on) {
   }

   static void set(Device device) {
      Holder.device = device;
   }

   final class Holder {
      private static Device device = new DemoDevice();

      private Holder() {
      }
   }

   /** The picture of the player a friend would see in a video call, now; null until there is one. Asking keeps it going. */
   default BufferedImage callPicture() {
      return null;
   }
}
