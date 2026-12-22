package dev.ossphone;

import dev.ossphone.mc.Mc;
import dev.ossphone.os.Keys;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.game.GameDevice;
import dev.ossphone.os.Device;
import dev.ossphone.render.PhoneRenderer;
import dev.ossphone.tiktok.TikTokApp;
import dev.ossphone.ui.PhoneUiScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class OssPhone implements ClientModInitializer {
   public static final String ID = "ossphone";
   public static final Logger LOGGER = LoggerFactory.getLogger("ossphone");
   public static KeyMapping openKey;
   public static KeyMapping holdKey;
   /** Not set until the player chooses keys for them. */
   public static KeyMapping answerKey;
   public static KeyMapping hangUpKey;
   public static KeyMapping zoomKey;
   public static KeyMapping rotateKey;
   public static final GameDevice DEVICE = new GameDevice();

   @Override
   public void onInitializeClient() {
      OldNames.move();
      Keys.BACKSPACE = InputConstants.KEY_BACKSPACE;
      Keys.ENTER = InputConstants.KEY_RETURN;
      Keys.KEYPAD_ENTER = InputConstants.KEY_NUMPADENTER;
      Keys.SPACE = InputConstants.KEY_SPACE;
      Keys.ESCAPE = InputConstants.KEY_ESCAPE;
      Keys.LEFT = InputConstants.KEY_LEFT;
      Keys.RIGHT = InputConstants.KEY_RIGHT;
      Keys.UP = InputConstants.KEY_UP;
      Keys.DOWN = InputConstants.KEY_DOWN;
      openKey = Mc.key("key.ossphone.open", InputConstants.KEY_Y);
      holdKey = Mc.key("key.ossphone.hold", InputConstants.KEY_J);
      zoomKey = Mc.key("key.ossphone.zoom", InputConstants.KEY_Z);
      rotateKey = Mc.key("key.ossphone.rotate", InputConstants.KEY_R);
      answerKey = Mc.key("key.ossphone.answer", InputConstants.UNKNOWN.getValue());
      hangUpKey = Mc.key("key.ossphone.hangup", InputConstants.UNKNOWN.getValue());
      Device.set(DEVICE);
      dev.ossphone.os.icons.AppIcons.warm();
      ClientTickEvents.END_CLIENT_TICK.register(OssPhone::tick);
      Runtime.getRuntime().addShutdownHook(new Thread(() -> TikTokApp.get().shutdown(), "ossphone-shutdown"));
      Runtime.getRuntime().addShutdownHook(new Thread(() -> dev.ossphone.youtube.MeTube.get().shutdown(), "ossphone-metube-shutdown"));
      Runtime.getRuntime().addShutdownHook(new Thread(() -> dev.ossphone.music.MusicPlayer.get().close(), "ossphone-music-shutdown"));
      Runtime.getRuntime().addShutdownHook(new Thread(dev.ossphone.web.PageKeeper::closeAll, "ossphone-pages-shutdown"));
      Runtime.getRuntime().addShutdownHook(new Thread(DEVICE::closeMap, "ossphone-maps-shutdown"));
      LOGGER.info("OSS Phone ready");
   }

   /** Keys while no screen is open (the phone screen handles them itself while it is open). */
   private static void tick(Minecraft mc) {
      DEVICE.tick(mc);
      if (mc.player != null && dev.ossphone.os.icons.AppIcons.ahead()) {
         PhoneRenderer.os().warm();
      }

      try {
         dev.ossphone.comms.Comms.get().tick(mc);
      } catch (RuntimeException | LinkageError e) {
         LOGGER.warn("OSS Phone calls tick failed", e);
      }
      if (mc.level == null && PhoneRenderer.state().held()) {
         PhoneRenderer.state().putAway();
      }

      while (answerKey.consumeClick()) {
         dev.ossphone.comms.Comms.get().answer();
      }

      while (hangUpKey.consumeClick()) {
         dev.ossphone.comms.Comms.get().hangUp();
      }

      while (openKey.consumeClick()) {
         if (Mc.screen() == null) {
            if (PhoneRenderer.state().held()) {
               PhoneRenderer.state().putAway();
            } else {
               openPhone(mc);
            }
         }
      }

      while (holdKey.consumeClick()) {
         if (Mc.screen() == null && PhoneRenderer.state().held()) {
            openPhone(mc);
         }
      }

      while (rotateKey.consumeClick()) {
         if (Mc.screen() == null && PhoneRenderer.state().held()) {
            PhoneRenderer.os().toggleLandscape();
         }
      }

      while (zoomKey.consumeClick()) {
         if (Mc.screen() == null && PhoneRenderer.state().held()) {
            PhoneRenderer.state().toggleZoom();
         }
      }
   }

   public static void openPhone(Minecraft mc) {
      if (mc.level != null) {
         PhoneRenderer.state().raise();
         Mc.setScreen(new PhoneUiScreen());
      }
   }
}
