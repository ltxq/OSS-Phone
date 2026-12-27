package dev.ossphone.mc.input;

//? if <1.21.9 {
/*import net.minecraft.util.Util;

/^* Up to 1.21.8 the game has no class for a key that was pressed: this one has what the later one has, as far as it is used here. ^/
public record KeyEvent(int key, int scancode, int modifiers) {
   private static final int SHIFT = 1;
   private static final int CONTROL = 2;
   private static final int ALT = 4;
   private static final int SUPER = 8;

   public boolean hasShiftDown() {
      return (this.modifiers & SHIFT) != 0;
   }

   public boolean hasAltDown() {
      return (this.modifiers & ALT) != 0;
   }

   /^* On a Mac the command key. ^/
   public boolean hasControlDown() {
      return (this.modifiers & (Util.getPlatform() == Util.OS.OSX ? SUPER : CONTROL)) != 0;
   }

   private boolean with(char letter) {
      return this.key == letter && this.hasControlDown() && !this.hasShiftDown() && !this.hasAltDown();
   }

   public boolean isSelectAll() {
      return this.with('A');
   }

   public boolean isCopy() {
      return this.with('C');
   }

   public boolean isPaste() {
      return this.with('V');
   }

   public boolean isCut() {
      return this.with('X');
   }
}
*///?}
