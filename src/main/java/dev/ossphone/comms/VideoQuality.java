package dev.ossphone.comms;

import dev.ossphone.OssConfig;

/** How sharp video calls are: the picture we send, and how large we take in the other side's. */
public enum VideoQuality {
   LOW("Low", 288, 512, 350_000, 15),
   MEDIUM("Medium", 432, 768, 1_200_000, 20),
   /** As sharp as the phone's screen can show. */
   HIGH("High", 576, 1024, 3_000_000, 24);

   public final String label;
   public final int w;
   public final int h;
   /** The most the picture may use of the network, in bits a second; a slow line gets less by itself. */
   final int rate;
   /** Pictures a second. */
   public final int fps;

   VideoQuality(String label, int w, int h, int rate, int fps) {
      this.label = label;
      this.w = w;
      this.h = h;
      this.rate = rate;
      this.fps = fps;
   }

   /** Milliseconds from one picture to the next. */
   public long gap() {
      return 1000L / this.fps;
   }

   /** The one after this, from the last back to the first. */
   public VideoQuality next() {
      return values()[(this.ordinal() + 1) % values().length];
   }

   public static VideoQuality now() {
      return values()[OssConfig.get().callQuality()];
   }
}
