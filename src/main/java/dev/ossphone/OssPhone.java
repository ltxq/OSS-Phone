package dev.ossphone;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.game.GameDevice;
import dev.ossphone.os.Device;
import dev.ossphone.render.PhoneRenderer;
import dev.ossphone.tiktok.TikTokApp;
import dev.ossphone.ui.PhoneUiScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class OssPhone implements ClientModInitializer {
   public static final String ID = "ossphone";
   public static final Logger LOGGER = LoggerFactory.getLogger("ossphone");
   private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(ID, "main"));
   // Keys are SDL scancodes in 26.x: Y = 28, J = 13, Z = 29.
   public static KeyMapping openKey;
   public static KeyMapping holdKey;
   public static KeyMapping zoomKey;
   public static KeyMapping rotateKey;
   private static final GameDevice DEVICE = new GameDevice();

   @Override
   public void onInitializeClient() {
      OldNames.move();
      openKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.ossphone.open", InputConstants.Type.KEYBOARD, 28, CATEGORY));
      holdKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.ossphone.hold", InputConstants.Type.KEYBOARD, 13, CATEGORY));
      zoomKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.ossphone.zoom", InputConstants.Type.KEYBOARD, 29, CATEGORY));
      rotateKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.ossphone.rotate", InputConstants.Type.KEYBOARD, 21, CATEGORY));
      Device.set(DEVICE);
      ClientTickEvents.END_CLIENT_TICK.register(OssPhone::tick);
      // Chat from other players drops down as a notification while the phone is out.
      net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> {
         Minecraft mc = Minecraft.getInstance();
         if (sender != null && mc.player != null && !sender.id().equals(mc.player.getUUID()) && PhoneRenderer.state().held()) {
            String text = signed != null ? signed.signedContent() : message.getString();
            PhoneRenderer.os().notify("chat", sender.name(), text);
         }
      });
      Runtime.getRuntime().addShutdownHook(new Thread(() -> TikTokApp.get().shutdown(), "ossphone-shutdown"));
      LOGGER.info("OSS Phone ready");
   }

   /** Keys while no screen is open (the phone screen handles them itself while it is open). */
   private static void tick(Minecraft mc) {
      DEVICE.tick(mc);
      try {
         dev.ossphone.comms.Comms.get().tick(mc);
      } catch (RuntimeException | LinkageError e) {
         LOGGER.warn("OSS Phone calls tick failed", e);
      }
      if (mc.level == null && PhoneRenderer.state().held()) {
         PhoneRenderer.state().putAway();
      }

      while (openKey.consumeClick()) {
         if (mc.gui.screen() == null) {
            if (PhoneRenderer.state().held()) {
               PhoneRenderer.state().putAway();
            } else {
               openPhone(mc);
            }
         }
      }

      while (holdKey.consumeClick()) {
         if (mc.gui.screen() == null && PhoneRenderer.state().held()) {
            openPhone(mc);
         }
      }

      while (rotateKey.consumeClick()) {
         if (mc.gui.screen() == null && PhoneRenderer.state().held()) {
            PhoneRenderer.os().toggleLandscape();
         }
      }

      while (zoomKey.consumeClick()) {
         if (mc.gui.screen() == null && PhoneRenderer.state().held()) {
            PhoneRenderer.state().toggleZoom();
         }
      }
   }

   public static void openPhone(Minecraft mc) {
      if (mc.level != null) {
         PhoneRenderer.state().raise();
         mc.gui.setScreen(new PhoneUiScreen());
      }
   }
}
