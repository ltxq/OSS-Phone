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

   private Keys() {
   }

   public static boolean enter(int key) {
      return key == ENTER || key == KEYPAD_ENTER;
   }
}
