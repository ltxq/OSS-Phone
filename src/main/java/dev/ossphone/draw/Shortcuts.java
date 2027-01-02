package dev.ossphone.draw;

import dev.ossphone.os.Keys;
import java.util.HashMap;
import java.util.Map;

/** Which keys do what while drawing. They are kept by what is written on them, as their codes differ between versions of the game. */
final class Shortcuts {
   enum Part {
      TOOLS("Tools"), COLOR("Brush and Color"), SELECT("Selection"), VIEW("View"), LAYERS("Layers"), HOLD("While Held");

      final String title;

      Part(String title) {
         this.title = title;
      }
   }

   enum Act {
      BRUSH(Part.TOOLS, "Brush", "B", "B"), ERASER(Part.TOOLS, "Eraser", "E", "E"), FILL(Part.TOOLS, "Fill", "F", "G"), GRADIENT(Part.TOOLS, "Gradient", "G", "Shift+G"), PICK(Part.TOOLS, "Pick Color", "I", "I"),
      SELECT(Part.TOOLS, "Select", "S", "M"), MOVE(Part.TOOLS, "Move", "V", "V"), SHAPE(Part.TOOLS, "Shapes", "U", "U"), PEN(Part.TOOLS, "Curve Pen", "P", "P"), TEXT(Part.TOOLS, "Text", "Y", "Shift+T"), HAND(Part.TOOLS, "Hand", "H", "H"),
      UNDO(Part.COLOR, "Undo", "Q", "Ctrl+Z"), REDO(Part.COLOR, "Redo", "R", "Ctrl+Shift+Z"), SWAP(Part.COLOR, "Swap Colors", "X", "X"), SMALLER(Part.COLOR, "Smaller Brush", ",", "["), LARGER(Part.COLOR, "Larger Brush", ".", "]"),
      DELETE(Part.SELECT, "Delete What Is Chosen", "Delete", "Delete"), NONE(Part.SELECT, "Choose Nothing", "D", "Ctrl+D"), INVERT(Part.SELECT, "Choose the Rest", "C", "Ctrl+Shift+I"),
      BARE(Part.VIEW, "Hide All Bars", "Tab", "Tab"), FULL(Part.VIEW, "Full Screen", "Enter", "F"), ONE(Part.VIEW, "100%", "1", "Ctrl+1"), FIT(Part.VIEW, "Whole Picture", "0", "Ctrl+0"), CLOSER(Part.VIEW, "Closer", "=", "Ctrl+="),
      FARTHER(Part.VIEW, "Farther", "-", "Ctrl+-"), LEFT(Part.VIEW, "Turn Left", "4", "4"), RIGHT(Part.VIEW, "Turn Right", "6", "6"), UPRIGHT(Part.VIEW, "Upright", "5", "5"), RING(Part.VIEW, "Ring of Tools", "W", "W"),
      NEW(Part.LAYERS, "New Layer", "N", "Ctrl+Shift+N"), ABOVE(Part.LAYERS, "Layer Above", "PageUp", "PageUp"), BELOW(Part.LAYERS, "Layer Below", "PageDown", "PageDown"), EYE(Part.LAYERS, "Show or Hide the Layer", "O", "O"),
      PAN(Part.HOLD, "Move the View", "Space", "Space"), TWIST(Part.HOLD, "Turn the View", "T", "T"), ADD(Part.HOLD, "Add to the Selection", "Shift", "Shift"), AWAY(Part.HOLD, "Take from the Selection", "Alt", "Alt");

      final Part part;
      final String title;
      private final String app;
      private final String pc;

      Act(Part part, String title, String app, String pc) {
         this.part = part;
         this.title = title;
         this.app = app;
         this.pc = pc;
      }

      boolean held() {
         return this.part == Part.HOLD;
      }
   }

   static final String[] RIGHT = {"Ring of Tools", "Pick Color", "Nothing"};
   static final String[] MIDDLE = {"Move the View", "Turn the View", "Zoom"};
   static final String[] WHEEL = {"Zoom", "Brush Size", "Move the View"};

   /** Only what is not as in the app's own set. */
   Map<String, String> keys = new HashMap<>();
   boolean computer;
   int right;
   int middle;
   int wheel;
   private transient boolean shift;
   private transient boolean control;
   private transient boolean alt;

   /** What comes from a file may be anything. */
   void tidy() {
      this.keys = this.keys == null ? new HashMap<>() : this.keys;
      this.keys.values().removeIf(v -> v == null || v.length() > 30);
      this.right = Math.floorMod(this.right, 3);
      this.middle = Math.floorMod(this.middle, 3);
      this.wheel = Math.floorMod(this.wheel, 3);
   }

   /** As on a computer's drawing programs, or the app's own. */
   void all(boolean computer) {
      this.keys.clear();
      this.computer = computer;
   }

   /** What is to be pressed, like Ctrl+Z; empty if there is none. */
   String of(Act a) {
      String own = this.keys.get(a.name());
      return own != null ? own : this.computer ? a.pc : a.app;
   }

   Act taken(String keys, Act but) {
      for (Act a : Act.values()) {
         if (a != but && !keys.isEmpty() && this.of(a).equals(keys)) {
            return a;
         }
      }

      return null;
   }

   /** Returns what had these keys before: it has the other ones now. */
   Act set(Act a, String keys) {
      Act other = this.taken(keys, a);
      if (other != null) {
         // What is only held has no use for two keys at once.
         String was = this.of(a);
         this.keys.put(other.name(), other.held() && was.contains("+") ? "" : was);
      }

      this.keys.put(a.name(), keys);
      return other;
   }

   // ------------------------------------------------------------ what is pressed now

   private static boolean one(int[] of, int key) {
      return of[0] == key || of[1] == key;
   }

   static boolean modifier(int key) {
      return one(Keys.SHIFT, key) || one(Keys.CONTROL, key) || one(Keys.ALT, key);
   }

   void down(int key, boolean on) {
      this.shift = one(Keys.SHIFT, key) ? on : this.shift;
      this.control = one(Keys.CONTROL, key) ? on : this.control;
      this.alt = one(Keys.ALT, key) ? on : this.alt;
   }

   void letGo() {
      this.shift = false;
      this.control = false;
      this.alt = false;
   }

   boolean any() {
      return this.shift || this.control || this.alt;
   }

   /** Something is done by this key alone. */
   boolean alone(String name) {
      for (Act a : Act.values()) {
         if (this.of(a).equals(name)) {
            return true;
         }
      }

      return false;
   }

   /** Something is done by this key together with others. */
   boolean combined(String name) {
      for (Act a : Act.values()) {
         String k = this.of(a);
         if (k.endsWith("+" + name) || k.startsWith(name + "+") || k.contains("+" + name + "+")) {
            return true;
         }
      }

      return false;
   }

   boolean control() {
      return this.control;
   }

   /** This key with what is held along with it; null if it has no name. */
   String said(int key) {
      String name = Keys.label(key);
      return name == null || modifier(key) ? name : (this.control ? "Ctrl+" : "") + (this.alt ? "Alt+" : "") + (this.shift ? "Shift+" : "") + name;
   }

   /** What this key does now, or null. */
   Act act(int key) {
      String said = this.said(key);
      if (said == null) {
         return null;
      }

      for (Act a : Act.values()) {
         if (!a.held() && this.of(a).equals(said)) {
            return a;
         }
      }

      String name = Keys.label(key);
      for (Act a : Act.values()) {
         if (a.held() && !this.control && this.of(a).equals(name)) {
            return a;
         }
      }

      // Alt or Shift are held for the selection and mean nothing else then.
      return null;
   }
}
