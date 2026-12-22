package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.OssConfig;
import dev.ossphone.render.Hold.Way;
import dev.ossphone.render.PhoneRenderer;
import java.nio.file.Files;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** What the hand with the phone holds as well: a shield on the arm, other things behind the phone. */
public final class ItemTest extends PhoneTest {
   private TestSingleplayerContext world;

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext w = context.worldBuilder().create()) {
         this.world = w;
         w.getClientWorld().waitForChunksRender();
         w.getServer().runCommand("time set noon");
         this.look(20.0F, 5.0F);
         context.runOnClient(mc -> OssConfig.get().setHand(2));
         this.key(InputConstants.KEY_Y, 40);
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.unlock();
         this.key(InputConstants.KEY_J, 20);
         String tries = System.getProperty("ossphone.tries", "");
         for (String t : tries.isEmpty() ? new String[0] : tries.split("\\|")) {
            this.hold("offhand", t.contains("iout") ? "totem_of_undying" : "shield");
            this.tune(t.replace(',', '\n'));
            this.shot("try_" + t.replaceAll("[=,]", "_"));
         }

         this.tune("");
         for (String item : new String[]{"shield", "totem_of_undying", "torch", "diamond_sword", "stone", "trident", "spyglass", "bow", "lantern", "player_head", "bread", "oak_stairs"}) {
            this.hold("offhand", item);
            this.shot("left_" + item);
         }

         // Raised to block.
         this.hold("offhand", "shield");
         context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_RIGHT);
         for (int i = 1; i <= 3; i++) {
            context.waitTicks(1);
            this.shot("raising_" + i);
         }

         context.waitTicks(12);
         this.check("the shield blocks while the phone is held", context.computeOnClient(mc -> mc.player.isUsingItem()));
         this.shot("left_shield_blocking");
         context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_RIGHT);
         context.waitTicks(10);
         Object[][] ways = {{"tilt_out", new Way(0, 0, 20, 0, 0, 1)}, {"tilt_in", new Way(0, 0, -20, 0, 0, 1)}, {"high_small", new Way(-2, 2, 0, 0, 0, 0.8F)}, {"corner", new Way(0.3F, -0.3F, 0, 21, 0, 0.8F)}, {"big", new Way(-0.05F, 0, 0, 10, 0, 1.2F)}, {"all_c", new Way(-2, 2, 20, 25, -20, 1.2F)}};
         for (String item : new String[]{"shield", "totem_of_undying"}) {
            this.hold("offhand", item);
            for (Object[] way : ways) {
               context.runOnClient(mc -> OssConfig.get().setWay(false, (Way)way[1], false));
               context.waitTicks(14);
               this.shot("left_" + item + "_" + way[0]);
               if (item.equals("shield")) {
                  this.raised(way[0].toString());
               }
            }

            context.runOnClient(mc -> OssConfig.get().setWay(false, Way.USUAL, false));
            this.key(InputConstants.KEY_J, 10);
            this.app("camera");
            this.key(InputConstants.KEY_R, 40);
            this.shot("side_left_" + item);
            if (item.equals("shield")) {
               this.key(InputConstants.KEY_J, 10);
               this.raised("sideways");
               this.key(InputConstants.KEY_J, 10);
            }

            this.key(InputConstants.KEY_R, 30);
            context.runOnClient(mc -> PhoneRenderer.os().goHome());
            this.key(InputConstants.KEY_Z, 30);
            this.shot("zoomed_left_" + item);
            this.key(InputConstants.KEY_Z, 30);
            this.key(InputConstants.KEY_J, 10);
         }

         // The phone in the main hand, over what that hand holds; and the other hand as ever.
         context.runOnClient(mc -> OssConfig.get().setHand(1));
         this.hold("offhand", "shield");
         for (String item : new String[]{"shield", "diamond_sword", "stone", "totem_of_undying"}) {
            this.hold("mainhand", item);
            this.shot("right_" + item);
         }
      }
   }

   private void raised(String name) {
      this.ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_RIGHT);
      this.ctx.waitTicks(12);
      this.shot("raised_" + name);
      this.ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_RIGHT);
      this.ctx.waitTicks(10);
   }

   private void hold(String slot, String item) {
      this.world.getServer().runCommand("item replace entity @a weapon." + slot + " with " + item);
      this.ctx.waitTicks(12);
   }

   private void tune(String text) {
      try {
         Files.writeString(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("ossphone-tune.properties"), text);
      } catch (java.io.IOException e) {
         throw new java.io.UncheckedIOException(e);
      }

      this.ctx.waitTicks(16);
   }
}
