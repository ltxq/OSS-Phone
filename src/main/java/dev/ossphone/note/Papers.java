package dev.ossphone.note;

import dev.ossphone.os.Ui;
import java.awt.Color;

/** What a note is written on, and the colors to write and to mark with: by day and by night. */
public final class Papers {
   public static final String[] NAMES = {"White", "Yellow", "Pink", "Green", "Blue", "Purple", "Brown", "Gray"};
   public static final int COUNT = NAMES.length;
   public static final String[] LINES = {"Blank", "Ruled", "Grid", "Dotted"};
   private static final Color[] PAPER = {
      Ui.PAGE, Ui.shade(0xFFFFF8DC, 0xFF2A2510), Ui.shade(0xFFFFEDF1, 0xFF2E171D), Ui.shade(0xFFEAF7E8, 0xFF13261A),
      Ui.shade(0xFFE8F3FD, 0xFF122230), Ui.shade(0xFFF2EDFC, 0xFF221A30), Ui.shade(0xFFF4EADC, 0xFF2A2018), Ui.shade(0xFFEFEFF2, 0xFF1C1C1E)
   };
   /** On a card of the list, where the paper itself would be too pale to tell. */
   private static final Color[] DOT = {
      null, new Color(246, 200, 62), new Color(244, 122, 150), new Color(94, 190, 110),
      new Color(88, 160, 236), new Color(158, 124, 228), new Color(178, 136, 92), new Color(142, 142, 147)
   };
   public static final int INKS = 7;
   private static final Color[] INK = {
      Ui.shade(0xFFD92D20, 0xFFFF6B60), Ui.shade(0xFFC2570C, 0xFFFFA94D), Ui.shade(0xFF1E8A3C, 0xFF5BD67C), Ui.shade(0xFF0A66D6, 0xFF5AA9FF),
      Ui.shade(0xFF7A3FD0, 0xFFBE94FF), Ui.shade(0xFFC2256E, 0xFFFF7DB2), Ui.shade(0xFF7C7C82, 0xFF9C9CA2)
   };
   public static final int MARKERS = 5;
   private static final Color[] MARKER = {
      Ui.shade(0xFFFFE873, 0xFF6B5A00), Ui.shade(0xFFB9F2B4, 0xFF1F5A2A), Ui.shade(0xFFB5E0FF, 0xFF164A72), Ui.shade(0xFFFFC7DA, 0xFF6B2340), Ui.shade(0xFFFFD2A1, 0xFF6A3C0C)
   };

   private Papers() {
   }

   public static Color paper(int i) {
      return PAPER[i];
   }

   public static Color dot(int i) {
      return DOT[i];
   }

   public static Color ink(int i) {
      return INK[Math.floorMod(i, INKS)];
   }

   public static Color marker(int i) {
      return MARKER[Math.floorMod(i, MARKERS)];
   }
}
