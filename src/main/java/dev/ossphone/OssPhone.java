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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class OssPhone implements ClientModInitializer {
   public static final String ID = "ossphone";
   public static final Logger LOGGER = LoggerFactory.getLogger("ossphone");
   public static KeyMapping openKey;
   public static KeyMapping holdKey;
   /** Not set until the player chooses a key for it. */
   public static KeyMapping answerKey;
   public static KeyMapping backKey;
   public static KeyMapping showKey;
   public static KeyMapping lockKey;
   public static KeyMapping hangUpKey;
   /** Answers the message that just came in, right in its notification. */
   public static KeyMapping replyKey;
   public static KeyMapping zoomKey;
   public static KeyMapping rotateKey;
   /** The open app into the whole window, and back. */
   public static KeyMapping fullKey;
   private static GameDevice device;

   /** What the phone knows of the game. From the start of the game on. */
   public static GameDevice device() {
      return device;
   }

   @Override
   public void onInitializeClient() {
      // Before anything of the phone is read: whoever makes the phone reads its settings, and would save them over these.
      OldNames.move();
      Backup.here().apply();
      device = new GameDevice();
      java.nio.file.Path game = net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir();
      Troubles.get().open(game.resolve("ossphone").resolve("troubles.json"), game.resolve("crash-reports"));
      TroubleTap.listen();
      Runtime.getRuntime().addShutdownHook(new Thread(Troubles.get()::save, "ossphone-troubles-shutdown"));
      Keys.BACKSPACE = InputConstants.KEY_BACKSPACE;
      Keys.ENTER = InputConstants.KEY_RETURN;
      Keys.F1 = InputConstants.KEY_F1;
      Keys.F13 = InputConstants.KEY_F13;
      Keys.KEYPAD_ENTER = InputConstants.KEY_NUMPADENTER;
      Keys.SPACE = InputConstants.KEY_SPACE;
      Keys.ESCAPE = InputConstants.KEY_ESCAPE;
      Keys.LEFT = InputConstants.KEY_LEFT;
      Keys.RIGHT = InputConstants.KEY_RIGHT;
      Keys.UP = InputConstants.KEY_UP;
      Keys.DOWN = InputConstants.KEY_DOWN;
      Keys.HOME = InputConstants.KEY_HOME;
      Keys.END = InputConstants.KEY_END;
      Keys.DELETE = InputConstants.KEY_DELETE;
      Keys.TAB = InputConstants.KEY_TAB;
      Keys.PAGE_UP = InputConstants.KEY_PAGEUP;
      Keys.PAGE_DOWN = InputConstants.KEY_PAGEDOWN;
      Keys.SHIFT = new int[]{InputConstants.KEY_LSHIFT, InputConstants.KEY_RSHIFT};
      Keys.CONTROL = new int[]{InputConstants.KEY_LCONTROL, InputConstants.KEY_RCONTROL};
      Keys.ALT = new int[]{InputConstants.KEY_LALT, InputConstants.KEY_RALT};
      Keys.more(InputConstants.KEY_LBRACKET, InputConstants.KEY_RBRACKET, InputConstants.KEY_MINUS, InputConstants.KEY_EQUALS);
      Keys.signs(InputConstants.KEY_A, InputConstants.KEY_1, InputConstants.KEY_0, InputConstants.KEY_SEMICOLON, InputConstants.KEY_COMMA, InputConstants.KEY_PERIOD, InputConstants.KEY_SLASH, InputConstants.KEY_SPACE);
      openKey = Mc.key("key.ossphone.open", InputConstants.KEY_Y);
      holdKey = Mc.key("key.ossphone.hold", InputConstants.KEY_J);
      zoomKey = Mc.key("key.ossphone.zoom", InputConstants.KEY_Z);
      rotateKey = Mc.key("key.ossphone.rotate", InputConstants.KEY_R);
      fullKey = Mc.key("key.ossphone.full", InputConstants.KEY_F);
      backKey = Mc.key("key.ossphone.back", InputConstants.UNKNOWN.getValue());
      showKey = Mc.key("key.ossphone.show", InputConstants.KEY_U);
      lockKey = Mc.key("key.ossphone.lock", InputConstants.UNKNOWN.getValue());
      answerKey = Mc.key("key.ossphone.answer", InputConstants.UNKNOWN.getValue());
      hangUpKey = Mc.key("key.ossphone.hangup", InputConstants.KEY_H);
      replyKey = Mc.key("key.ossphone.reply", InputConstants.KEY_RETURN);
      Device.set(device);
      OssConfig.get().meet();
      dev.ossphone.os.icons.AppIcons.warm();
      ClientTickEvents.END_CLIENT_TICK.register(OssPhone::tick);
      dev.ossphone.game.ServerWire.register(b -> dev.ossphone.comms.Comms.get().fromServer(b), () -> dev.ossphone.comms.Comms.get().joinedServer());
      Runtime.getRuntime().addShutdownHook(new Thread(() -> TikTokApp.get().shutdown(), "ossphone-shutdown"));
      Runtime.getRuntime().addShutdownHook(new Thread(() -> dev.ossphone.youtube.MeTube.get().shutdown(), "ossphone-metube-shutdown"));
      Runtime.getRuntime().addShutdownHook(new Thread(() -> dev.ossphone.music.MusicPlayer.get().close(), "ossphone-music-shutdown"));
      Runtime.getRuntime().addShutdownHook(new Thread(dev.ossphone.web.PageKeeper::closeAll, "ossphone-pages-shutdown"));
      Runtime.getRuntime().addShutdownHook(new Thread(device::closeMap, "ossphone-maps-shutdown"));
      LOGGER.info("OSS Phone ready");
   }

   /** Keys while no screen is open (the phone screen handles them itself while it is open). */
   private static int ticks;

   /**
    * Up to 0.7.5 there was no key to hang up, and the game keeps "none" in its options. While one plays the phone's red
    * button can be seen but not clicked, so everybody gets the key once, unless H does something else already.
    */
   private static void hangUpKeyOnce(Minecraft mc) {
      if (keysLooked) {
         return;
      }

      keysLooked = true;
      if (!OssConfig.get().firstHangUpKey()) {
         return;
      }

      InputConstants.Key h = hangUpKey.getDefaultKey();
      for (KeyMapping k : mc.options.keyMappings) {
         // The game's own debug keys only count together with F3.
         if (k.saveString().equals(h.getName()) && !k.getName().startsWith("key.debug.")) {
            return;
         }
      }

      if (hangUpKey.isUnbound()) {
         hangUpKey.setKey(h);
         KeyMapping.resetMapping();
         mc.options.save();
      }
   }

   private static boolean keysLooked;

   private static void tick(Minecraft mc) {
      hangUpKeyOnce(mc);
      dev.ossphone.os.Lang.follow(OssConfig.get().language(), mc.options.languageCode);
      device.tick(mc);
      // Also while the phone is away: its Chrome closes after a rest.
      dev.ossphone.translate.ChromeTranslator.get().tick();
      dev.ossphone.headphones.Headphones.tick(mc);
      if (mc.player != null && dev.ossphone.os.icons.AppIcons.ahead()) {
         PhoneRenderer.os().warm();
      }

      if (mc.player != null && ++ticks % 5 == 0) {
         dev.ossphone.os.Reminders.gameTick(dev.ossphone.game.ScreenAlerts::remind);
         dev.ossphone.maps.Places.tick(dev.ossphone.game.ScreenAlerts::remind);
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

      while (replyKey.consumeClick()) {
         if (Mc.screen() == null) {
            if (dev.ossphone.game.ScreenAlerts.canReply()) {
               Mc.setScreen(new dev.ossphone.ui.ReplyScreen());
            } else if (PhoneRenderer.state().held() && PhoneRenderer.os().canReply()) {
               openPhone(mc);
               PhoneRenderer.os().post(PhoneRenderer.os()::reply);
            }
         }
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
            PhoneRenderer.os().post(PhoneRenderer.os()::toggleLandscape);
         }
      }

      while (backKey.consumeClick()) {
         if (Mc.screen() == null && PhoneRenderer.state().held()) {
            PhoneRenderer.turnOver();
         }
      }

      while (showKey.consumeClick()) {
         if (Mc.screen() == null) {
            dev.ossphone.render.Showing.toggle(mc);
         }
      }

      dev.ossphone.render.Showing.tick();
      while (zoomKey.consumeClick()) {
         if (Mc.screen() == null && PhoneRenderer.state().held() && !dev.ossphone.render.Showing.on()) {
            PhoneRenderer.state().toggleZoom();
         }
      }
   }

   public static void openPhone(Minecraft mc) {
      if (mc.level != null) {
         PhoneRenderer.state().raise();
         if (!PhoneRenderer.selfieView() && !mc.options.getCameraType().isFirstPerson()) {
            // The phone is clicked on in the hand, which is not seen from outside.
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
         }

         if (Mc.hudHidden()) {
            Mc.toggleHud();
         }

         Mc.setScreen(new PhoneUiScreen());
      }
   }
}
