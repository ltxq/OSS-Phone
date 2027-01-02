package dev.ossphone.note;

import java.util.ArrayList;
import java.util.List;

/** One note, as it is kept. What an older version of the phone wrote has only the first five. */
public final class Note {
   /** How a part of the text looks, or what stands in the place of an {@link Page#THING}. Never changed, only replaced. */
   public record Mark(int from, int to, String kind, String value) {
      Mark at(int from, int to) {
         return new Mark(from, to, this.kind, this.value);
      }
   }

   public String text = "";
   public long edited = System.currentTimeMillis();
   public boolean pinned;
   public String folder;
   /** When it was deleted, or 0. */
   public long gone;
   public long made;
   public List<Mark> marks;
   /** See {@link Papers}. */
   public int paper;
   public int lines;
   /** When the player is to be told of it, or 0. */
   public long remind;
   /** A locked note: its text and marks, sealed with the password; {@link #text} is empty then. */
   public String sealed;
   /** The first line of a locked note: it can be read without the password. */
   public String title;

   public static Note of(String text) {
      Note n = new Note();
      n.text = text;
      n.made = n.edited;
      return n;
   }

   public List<Mark> marks() {
      return this.marks == null ? List.of() : this.marks;
   }

   public boolean locked() {
      return this.sealed != null;
   }

   Note copy() {
      Note n = of(this.text);
      n.folder = this.folder;
      n.marks = new ArrayList<>(this.marks());
      n.paper = this.paper;
      n.lines = this.lines;
      return n;
   }

   /** Only what can be drawn: the file may have been changed by hand. */
   boolean mend() {
      if (this.text == null) {
         this.text = "";
      }

      int n = this.text.length();
      if (this.marks != null) {
         this.marks = new ArrayList<>(this.marks.stream().filter(m -> m != null && m.kind != null && m.from >= 0 && m.from <= m.to && m.to <= n).toList());
      }

      this.paper = Math.max(0, Math.min(Papers.COUNT - 1, this.paper));
      this.lines = Math.max(0, Math.min(3, this.lines));
      this.made = this.made == 0L ? this.edited : this.made;
      return true;
   }
}
