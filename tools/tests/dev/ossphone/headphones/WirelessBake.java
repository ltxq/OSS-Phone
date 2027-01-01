package dev.ossphone.headphones;

import java.io.File;
import javax.imageio.ImageIO;

/** Makes the menu's picture of the wireless headphones from the very pieces that are worn in the world. Run it after changing HeadShapes. */
public final class WirelessBake {
   public static void main(String[] args) throws Exception {
      ImageIO.write(ModelPictures.wireless(0xFF0000, 0x800000, 0x00FF00, 0x0000FF).bake(256), "png", new File("src/main/resources/assets/ossphone/headphones/over.png"));
      System.exit(0);
   }
}
