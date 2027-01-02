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
   public static int TAB = 43;
   public static int PAGE_UP = 75;
   public static int PAGE_DOWN = 78;
   /** Left and right. */
   public static int[] SHIFT = {225, 229};
   public static int[] CONTROL = {224, 228};
   public static int[] ALT = {226, 230};
   public static int F1 = 58;
   public static int F13 = 104;
   /** Ctrl (or Cmd) with C, X and A, while something is written. */
   public static final int COPY = -10;
   public static final int CUT = -11;
   public static final int ALL = -12;
   /** Ctrl (or Cmd) with Z, Y, B, I and U. */
   public static final int UNDO = -13;
   public static final int REDO = -14;
   public static final int BOLD = -15;
   public static final int ITALIC = -16;
   public static final int UNDERLINE = -17;
   /** Added to an arrow, HOME or END: with Shift, which chooses text. */
   public static final int SHIFTED = 1 << 24;

   /** Sprint or sneak, for apps that ask for the walking keys ({@link PhoneApp#wantsKeys}). */
   public static final int DASH = -2;

   /** What letters, digits and a few signs are called, in the order of {@link #SIGNS}; from the game at start. */
   private static final String SIGNS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ1234567890;,./ []-=";
   private static final int[] CODES = new int[SIGNS.length()];

   static {
      signs(4, 30, 39, 51, 54, 55, 56, 44);
      more(47, 48, 45, 46);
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

   /** The codes of [ ] - and =. */
   public static void more(int open, int close, int minus, int equals) {
      System.arraycopy(new int[]{open, close, minus, equals}, 0, CODES, 41, 4);
   }

   private static boolean one(int[] of, int key) {
      return of[0] == key || of[1] == key;
   }

   /** What is written on the key, for lists of shortcuts and to keep them: the codes differ from version to version. Or null. */
   public static String label(int key) {
      char c = letter(key);
      return c == ' ' ? "Space" : c != 0 ? String.valueOf(c) : key == TAB ? "Tab" : enter(key) ? "Enter" : key == DELETE ? "Delete" : key == PAGE_UP ? "PageUp" : key == PAGE_DOWN ? "PageDown"
         : key == HOME ? "Home" : key == END ? "End" : key == LEFT ? "Left" : key == RIGHT ? "Right" : key == UP ? "Up" : key == DOWN ? "Down"
         : one(SHIFT, key) ? "Shift" : one(CONTROL, key) ? "Ctrl" : one(ALT, key) ? "Alt" : null;
   }

   /** All keys that have a {@link #label}, and BACKSPACE. */
   public static int[] labelled() {
      int[] others = {TAB, ENTER, KEYPAD_ENTER, DELETE, PAGE_UP, PAGE_DOWN, HOME, END, LEFT, RIGHT, UP, DOWN, SHIFT[0], SHIFT[1], CONTROL[0], CONTROL[1], ALT[0], ALT[1], BACKSPACE};
      int[] all = java.util.Arrays.copyOf(CODES, CODES.length + others.length);
      System.arraycopy(others, 0, all, CODES.length, others.length);
      return all;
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
