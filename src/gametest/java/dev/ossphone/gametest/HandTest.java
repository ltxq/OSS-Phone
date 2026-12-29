package dev.ossphone.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.OssConfig;
import dev.ossphone.air.Air;
import dev.ossphone.comms.Comms;
import dev.ossphone.render.PhoneRenderer;
import java.lang.reflect.Constructor;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Phones in the hands of other players, and in this player's as seen from outside. */
public final class HandTest extends CallTest {
   /** Another player so many blocks before the eyes; turn 0: looks at us. */
   static RemotePlayer stand(Minecraft mc, UUID id, String name, double away, float turn) {
      RemotePlayer p = new RemotePlayer(mc.level, new GameProfile(id, name));
      double a = Math.toRadians(mc.player.getYRot());
      p.setId(-(id.hashCode() & 0xFFFFFF) - 1000);
      p.setPos(mc.player.getX() - Math.sin(a) * away, mc.player.getY(), mc.player.getZ() + Math.cos(a) * away);
      turn(p, mc.player.getYRot() + 180.0F + turn);
      mc.level.addEntity(p);
      return p;
   }

   static void turn(RemotePlayer p, float yaw) {
      p.setYRot(yaw);
      p.yRotO = yaw;
      p.setYHeadRot(yaw);
      p.yHeadRotO = yaw;
      p.setYBodyRot(yaw);
      p.yBodyRotO = yaw;
      p.setOldPosAndRot();
   }

   static void gone(Minecraft mc, UUID id) {
      mc.level.players().stream().filter(p -> p.getUUID().equals(id)).toList().forEach(p -> mc.level.removeEntity(p.getId(), net.minecraft.world.entity.Entity.RemovalReason.DISCARDED));
   }

   /** As if that player's phone had just said this. */
   @SuppressWarnings("unchecked")
   static void says(UUID who, Air.Held phone) {
      says(who, phone, null);
   }

   /** worn: their headphones, if they have any. */
   static void says(UUID who, Air.Held phone, Air.Worn worn) {
      try {
         Constructor<?> c = Class.forName("dev.ossphone.air.Air$HeldNow").getDeclaredConstructors()[0];
         c.setAccessible(true);
         ((Map<UUID, Object>)field(Air.class, Comms.get().air(), "held")).put(who, c.newInstance(phone, worn, 1L, System.currentTimeMillis()));
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException(e);
      }
   }

   private void lift(Minecraft mc, UUID who, double by) {
      mc.level.players().stream().filter(o -> o.getUUID().equals(who)).forEach(o -> o.setPos(o.getX(), o.getY() + by, o.getZ()));
   }

   private void look(String shot, UUID who, float turn, Air.Held phone) {
      this.ctx.runOnClient(mc -> {
         RemotePlayer p = (RemotePlayer)mc.level.players().stream().filter(o -> o.getUUID().equals(who)).findFirst().orElseThrow();
         turn(p, mc.player.getYRot() + 180.0F + turn);
         says(who, phone);
      });
      this.ctx.waitTicks(12);
      this.check(shot + ": still known", this.ctx.computeOnClient(mc -> java.util.Objects.equals(phone, Comms.get().air().heldBy(who))));
      this.shot(shot);
   }

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      UUID who = UUID.nameUUIDFromBytes("OfflinePlayer:Alex".getBytes(java.nio.charset.StandardCharsets.UTF_8));
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         context.runOnClient(mc -> {
            mc.player.setXRot(12.0F);
            // The surroundings are looked at twice a second, and there is nobody the server knows.
            stand(mc, who, "Alex", 2.0, 0.0F);
         });
         context.waitTicks(10);
         this.shot("hand_none");
         // Made up, so nobody of the player list is near, and nothing else starts the phone's page.
         context.runOnClient(mc -> Comms.get().wake());
         // Air forgets everybody when it starts in a world, which is as soon as the phone's page is there.
         this.check("Air has started", this.wait(600, () -> context.computeOnClient(mc -> field(Air.class, Comms.get().air(), "room") != null)));
         Air.Held right = new Air.Held(false, false, 0xFFC9CCD2, 0xFF3A5A8C);
         this.look("hand_front", who, 0.0F, right);
         this.look("hand_front_turned", who, 40.0F, right);
         this.look("hand_side", who, 90.0F, right);
         this.look("hand_other_side", who, -90.0F, right);
         this.look("hand_behind", who, 150.0F, right);
         // Lower down, to look over the shoulder at the screen.
         context.runOnClient(mc -> this.lift(mc, who, -0.7));
         this.look("hand_screen_left", who, 108.0F, right);
         this.look("hand_screen_right", who, -112.0F, right);
         context.runOnClient(mc -> this.lift(mc, who, 0.7));
         this.look("hand_left", who, -40.0F, new Air.Held(true, false, 0xFFC9CCD2, 0xFF8C3A3A));
         this.look("hand_sideways", who, 30.0F, new Air.Held(false, true, 0xFFC9CCD2, 0xFF3A5A8C));
         context.runOnClient(mc -> mc.level.players().stream().filter(o -> o.getUUID().equals(who)).findFirst().orElseThrow().setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD)));
         this.look("hand_sword", who, 40.0F, right);
         this.look("hand_away", who, 40.0F, null);
         context.runOnClient(mc -> gone(mc, who));
         this.key(InputConstants.KEY_Y, 30);
         context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
         context.waitTicks(15);
         this.shot("hand_me_front");
         context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
         context.waitTicks(5);
         this.shot("hand_me_back");
         context.runOnClient(mc -> {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            PhoneRenderer.os().goHome();
         });
         context.waitTicks(10);
         this.unlock();
         this.app("settings");
         context.waitTicks(20);
         this.tap(300.0F, 852.0F + 58.0F * 0.5F);
         context.waitTicks(6);
         this.key(InputConstants.KEY_Z, 30);
         this.shot("hand_setting");
         this.tap(300.0F, 160.0F + 58.0F * 3.0F + 74.0F + 58.0F * 1.5F);
         this.check("everyone near may see it", context.computeOnClient(mc -> OssConfig.get().shownTo() == 1));
         this.tap(300.0F, 160.0F + 58.0F * 3.0F + 74.0F + 58.0F * 0.5F);
         this.check("only friends again", context.computeOnClient(mc -> OssConfig.get().shownTo() == 0));
         context.runOnClient(mc -> PhoneRenderer.state().putAway());
      }
   }
}
