package dev.ossphone.comms;

import dev.ossphone.OssConfig;

/** How sharp video calls are: the picture we send, and how large we take in the other side's. */
public enum VideoQuality {
   LOW("Low", 288, 512, 350_000, 0.65F, 720),
   MEDIUM("Medium", 432, 768, 900_000, 0.75F, 720),
   /** As sharp as the phone's screen can show. */
   HIGH("High", 576, 1024, 2_500_000, 0.88F, 1080);

   public final String label;
   public final int w;
   public final int h;
   /** The most the picture may use of the network, in bits a second; a slow line gets less by itself. */
   final int rate;
   /** Of the pictures handed to the browser. */
   final float jpeg;
   /** How tall the game's view is kept for the back camera. */
   public final int view;

   VideoQuality(String label, int w, int h, int rate, float jpeg, int view) {
      this.label = label;
      this.w = w;
      this.h = h;
      this.rate = rate;
      this.jpeg = jpeg;
      this.view = view;
   }

   public static VideoQuality now() {
      return values()[OssConfig.get().callQuality()];
   }
}
