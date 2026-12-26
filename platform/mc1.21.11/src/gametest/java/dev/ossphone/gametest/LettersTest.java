package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.OssConfig;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import dev.ossphone.render.PhoneRenderer;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** The languages of the world on the phone, in its own letters and in Minecraft's (read from the running game). */
public final class LettersTest extends PhoneTest {
   private static final String[] PAIRS = {"過去", "ろう", "们说", "한국", "สว", "مر", "של", "नम", "ខម", "ქა", "አማ", "Пр", "Γε", "♪★"};

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getClientWorld().waitForChunksRender();
         this.key(InputConstants.KEY_Y, 40);
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.unlock();
         for (int font = 0; font < 2; font++) {
            int now = font;
            context.runOnClient(mc -> OssConfig.get().setFont(now));
            missing();
            context.waitTicks(80);
            String no = missing();
            this.check((font == 0 ? "the phone's" : "Minecraft's") + " letters have every language" + (no.isEmpty() ? "" : ", but not" + no), no.isEmpty());
            context.runOnClient(mc -> PhoneRenderer.os().notify("music", "過去に残る音 你们说", "한국어 Привет สวัสดี مرحبا"));
            context.waitTicks(30);
            this.shot("letters_" + font);
            context.waitTicks(100);
         }

         context.runOnClient(mc -> OssConfig.get().setFont(0));
      }
   }

   private static String missing() {
      StringBuilder no = new StringBuilder();
      for (Font f : new Font[]{PhoneOS.FONTS.regular(23.0F), PhoneOS.FONTS.thaiBold(29.0F)}) {
         for (String s : PAIRS) {
            int[] a = drawn(f, s.substring(0, 1));
            int[] b = drawn(f, s.substring(1));
            // The empty box looks the same for both.
            if (Arrays.equals(a, b) || Arrays.stream(a).allMatch(p -> (p & 0xFFFFFF) == 0)) {
               no.append(' ').append(s);
            }
         }
      }

      return no.toString();
   }

   private static int[] drawn(Font f, String s) {
      BufferedImage b = new BufferedImage(80, 70, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = b.createGraphics();
      Ui.quality(g);
      Ui.text(g, f, Color.WHITE, s, 10.0F, 45.0F);
      g.dispose();
      return ((DataBufferInt)b.getRaster().getDataBuffer()).getData();
   }
}
