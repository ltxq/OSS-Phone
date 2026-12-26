package dev.ossphone.os;

/**
 * Key codes the phone reacts to. Minecraft 26.3 sends SDL scancodes, 26.2 and older send GLFW key codes, so the
 * numbers are filled in from the game at start ({@code OssPhone}); the defaults are 26.3's.
 */
public final class Keys {
   public static int BACKSPACE = 42;
   public static int ENTER = 40;
   public static int KEYPAD_ENTER = 88;
   public static int SPACE = 44;
   public static int ESCAPE = 41;
   public static int LEFT = 80;
   public static int RIGHT = 79;
   public static int UP = 82;
   public static int DOWN = 81;
   public static int HOME = 74;
   public static int END = 77;
   public static int DELETE = 76;
   public static int F1 = 58;
   public static int F13 = 104;
   /** Ctrl (or Cmd) with C, X and A, while something is written. */
   public static final int COPY = -10;
   public static final int CUT = -11;
   public static final int ALL = -12;
   /** Added to an arrow, HOME or END: with Shift, which chooses text. */
   public static final int SHIFTED = 1 << 24;

   /** Sprint or sneak, for apps that ask for the walking keys ({@link PhoneApp#wantsKeys}). */
   public static final int DASH = -2;

   private Keys() {
   }

   /** The key's name on web pages, or null for one that pages do not get. */
   public static String name(int key) {
      return enter(key) ? "Enter" : key == BACKSPACE ? "Backspace" : key == LEFT ? "ArrowLeft" : key == RIGHT ? "ArrowRight"
         : key == UP ? "ArrowUp" : key == DOWN ? "ArrowDown" : null;
   }

   /** F1 to F12, and F13 to F24 of larger keyboards. */
   public static boolean function(int key) {
      return key >= F1 && key < F1 + 12 || key >= F13 && key < F13 + 12;
   }

   public static boolean enter(int key) {
      return key == ENTER || key == KEYPAD_ENTER;
   }
}
