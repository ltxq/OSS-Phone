package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.OssPhone;
import dev.ossphone.air.Air;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.render.PhoneRenderer;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

/**
 * Two games (platform/talk-server.sh): PhoneA opens its world to others and has OSS Link, PhoneB joins it. The phones
 * have no signaling server at all, so whatever arrives went through the game's server.
 */
public class ServerTest extends TalkTest {
   private static final String ADDRESS = "127.0.0.1:25599";

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      if (this.first) {
         try (TestSingleplayerContext world = context.worldBuilder().create()) {
            context.runOnClient(ServerTest::publish);
            this.phones();
         }
      } else {
         context.runOnClient(ServerTest::rename);
         for (int i = 0; i < 30 && !context.computeOnClient(mc -> mc.player != null); i++) {
            context.runOnClient(mc -> ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(ADDRESS), new ServerData("test", ADDRESS, ServerData.Type.OTHER), false, null));
            this.until(8, () -> Minecraft.getInstance().player != null);
         }

         this.phones();
         context.runOnClient(mc -> mc.disconnectFromWorld(net.minecraft.network.chat.Component.literal("done")));
         context.waitTicks(20);
      }
   }

   /** Fabric's tests call every player Player0, and a server takes a name only once. */
   private static void rename(Minecraft mc) {
      try {
         java.lang.reflect.Field f = Minecraft.class.getDeclaredField("user");
         f.setAccessible(true);
         f.set(mc, new net.minecraft.client.User("PhoneB", UUID.nameUUIDFromBytes("account PhoneB".getBytes()), "none", java.util.Optional.empty(), java.util.Optional.empty()));
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException(e);
      }
   }

   /** The call differs between versions. */
   private static void publish(Minecraft mc) {
      mc.getSingleplayerServer().setUsesAuthentication(false);
      for (Method m : mc.getSingleplayerServer().getClass().getMethods()) {
         Class<?>[] p = m.getParameterTypes();
         if (m.getName().equals("publishServer") && (p.length == 3 || p.length == 4)) {
            try {
               Object[] all = p[0].getEnumConstants();
               Object scope = all[all.length - 1];
               if (p.length == 4) {
                  // 26.2 also asks for the game mode.
                  m.invoke(mc.getSingleplayerServer(), scope, mc.getSingleplayerServer().getDefaultGameType(), true, 25599);
               } else {
                  m.invoke(mc.getSingleplayerServer(), scope, true, 25599);
               }

               OssPhone.LOGGER.info("[PHONETEST] open to others: {} of {}", all[all.length - 1], List.of(all));
               return;
            } catch (ReflectiveOperationException e) {
               throw new IllegalStateException(e);
            }
         }
      }

      throw new IllegalStateException("publishServer");
   }

   protected UUID them() {
      return this.ctx.computeOnClient(mc -> mc.getConnection() == null ? null : mc.getConnection().getOnlinePlayers().stream()
         .filter(p -> !p.getProfile().id().equals(mc.player.getUUID())).map(p -> p.getProfile().id()).findFirst().orElse(null));
   }

   protected void phones() {
      this.wait(3000, () -> this.them() != null);
      UUID other = this.them();
      this.check("the other player is here: " + other, other != null);
      if (other == null) {
         return;
      }

      Comms c = Comms.get();
      this.wait(200, () -> c.config() != null);
      this.ctx.runOnClient(mc -> {
         c.config().hosts.clear();
         Comms.Config.Host none = new Comms.Config.Host();
         none.host = "127.0.0.1";
         none.port = 9;
         none.secure = false;
         c.config().hosts.add(none);
         c.wake();
      });
      this.check("the server carries for the phones", this.until(60, c::throughServer));
      this.check("the phone is online, with no other server", this.until(20, () -> c.net() == Comms.Net.ONLINE && c.netHost().equals("this server")));
      this.key(InputConstants.KEY_Y, 40);
      this.ctx.runOnClient(mc -> PhoneRenderer.os().goHome());
      this.unlock();

      // Air: who stands close by, with their real surroundings.
      this.ctx.runOnClient(mc -> c.air().setOpen(true));
      this.check("Air sees them", this.until(60, () -> c.air().seen().stream().anyMatch(s -> s.id() != null)));
      if (this.first) {
         this.ctx.waitTicks(40);
         this.ctx.runOnClient(mc -> c.air().addFriend(c.air().seen().get(0).air()));
      } else {
         this.check("asked to be friends", this.until(60, () -> !c.air().asks().isEmpty()));
         this.ctx.runOnClient(mc -> c.air().answer(c.air().asks().get(0), true));
      }

      this.check("friends", this.until(60, () -> c.air().seen().stream().anyMatch(Air.Seen::friend)));
      this.ctx.waitTicks(60);
      this.ctx.runOnClient(mc -> c.air().setOpen(false));

      // Messages, to the id the server knows them by.
      this.ctx.runOnClient(mc -> {
         c.store().ensure(other, this.theirs);
         c.send(other, "hello from " + this.mine);
      });
      this.check("their message is here", this.until(60, () -> c.store().messages(other).stream().anyMatch(m -> !m.mine && m.text.equals("hello from " + this.theirs))));
      this.check("mine has arrived", this.until(40, () -> c.store().messages(other).stream().anyMatch(m -> m.mine && m.status == CommsStore.DELIVERED)));
      this.check("they are one contact, not two", this.ctx.computeOnClient(mc -> c.store().contacts().size() == 1));
      this.check("both know who the other is", this.ctx.computeOnClient(mc -> c.store().contact(other) != null && c.store().contact(other).key != null));
      this.photo(c, other);
      this.pool(c, other);
      this.tennis(c, other);
      this.call(c, other);
      this.ctx.runOnClient(mc -> PhoneRenderer.state().putAway());
      this.ctx.waitTicks(20);
      if (this.first) {
         this.check("told when they leave the server", this.until(60, () -> !((java.util.Map<?, ?>)get(c, "sessions")).containsKey(c.store().now(other))));
      }
   }

   protected static Object get(Object of, String name) {
      try {
         return open(name).get(of);
      } catch (IllegalAccessException e) {
         throw new IllegalStateException(e);
      }
   }

   /** A picture of some hundred KB, both ways at once. */
   private void photo(Comms c, UUID other) {
      try {
         java.awt.image.BufferedImage p = new java.awt.image.BufferedImage(900, 900, java.awt.image.BufferedImage.TYPE_INT_RGB);
         java.util.Random r = new java.util.Random(this.first ? 1 : 2);
         for (int i = 0; i < 810000; i++) {
            p.setRGB(i % 900, i / 900, r.nextInt(0x404040) + 0x606060);
         }

         Path file = Files.createTempFile("ossphone", ".png");
         javax.imageio.ImageIO.write(p, "png", file.toFile());
         long at = System.currentTimeMillis();
         this.ctx.runOnClient(mc -> c.sendPhoto(other, file, () -> this.check("the picture could be read", false)));
         this.check("the picture arrives", this.until(60, () -> c.store().messages(other).stream().anyMatch(m -> m.mine && m.photo != null && m.status == CommsStore.DELIVERED)));
         OssPhone.LOGGER.info("[PHONETEST] the picture took {} ms", System.currentTimeMillis() - at);
         this.check("and theirs", this.until(60, () -> c.store().messages(other).stream().anyMatch(m -> !m.mine && m.photo != null)));
      } catch (java.io.IOException e) {
         throw new java.io.UncheckedIOException(e);
      }
   }

   /** Voice still goes from computer to computer and needs the signaling server: without it the call ends and says so. */
   private void call(Comms c, UUID other) {
      if (this.first) {
         this.ctx.runOnClient(mc -> c.call(other));
         this.check("a call that can't be placed ends by itself", this.until(40, () -> c.callState() == Comms.CallState.IDLE));
      }
   }
}
