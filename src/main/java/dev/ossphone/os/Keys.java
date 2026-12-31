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

   /** What letters, digits and a few signs are called, in the order of {@link #SIGNS}; from the game at start. */
   private static final String SIGNS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ1234567890;,./ ";
   private static final int[] CODES = new int[SIGNS.length()];

   static {
      signs(4, 30, 39, 51, 54, 55, 56, 44);
   }

   /** The codes of A, 1, 0, the four signs and the space bar; the rest follow them. */
   public static void signs(int a, int one, int zero, int semicolon, int comma, int period, int slash, int space) {
      for (int i = 0; i < 26; i++) {
         CODES[i] = a + i;
      }

      for (int i = 0; i < 9; i++) {
         CODES[26 + i] = one + i;
      }

      System.arraycopy(new int[]{zero, semicolon, comma, period, slash, space}, 0, CODES, 35, 6);
   }

   /** The code of the key with this sign, or -1. */
   public static int of(char sign) {
      int i = SIGNS.indexOf(sign);
      return i < 0 ? -1 : CODES[i];
   }

   /** The sign on the key, or 0 if it has none that is known here. */
   public static char letter(int key) {
      for (int i = 0; i < CODES.length; i++) {
         if (CODES[i] == key) {
            return SIGNS.charAt(i);
         }
      }

      return 0;
   }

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
