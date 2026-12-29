package dev.ossphone.gametest;

import dev.ossphone.air.Air;
import dev.ossphone.comms.Comms;
import dev.ossphone.headphones.HeadLook;
import dev.ossphone.headphones.Headphones;
import dev.ossphone.mc.Mc;
import dev.ossphone.render.Moves;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Films of how others take the phone from each place on their clothes and put it back. FILM: which, FPS: pictures a second. */
public final class ReachTest extends CallTest {
   private static final String ONLY = System.getenv("FILM");
   private static final int FPS = System.getenv("FPS") == null ? 60 : Integer.parseInt(System.getenv("FPS"));

   /** Somebody with the phone there: turned so far from us, the hand that holds it, in armor. */
   private record Who(String at, float turn, boolean left, boolean armor) {
      UUID id() {
         return UUID.nameUUIDFromBytes(("reach" + this).getBytes(java.nio.charset.StandardCharsets.UTF_8));
      }
   }

   private static String at(String spot, float x, float y) {
      return spot + "," + x + "," + y + ",0,0,0,0,1,1";
   }

   private void pictures(String name, double seconds, Runnable each) {
      for (int i = 0; i < seconds * FPS; i++) {
         this.ctx.runOnClient(mc -> each.run());
         this.ctx.takeScreenshot(String.format("film_%s_%03d", name, i));
         this.ctx.runOnClient(mc -> Moves.on(1.0 / FPS));
      }
   }

   /** What somebody's phone says about their headphones: as in Wearer. */
   private static String head(String kind, boolean music, int stiff, int bud) {
      String ear = switch (kind) {
         case "over" -> "400,0,0,0,";
         case "clip" -> "390,-20,0,0,";
         default -> "350,0,10,0,";
      } + bud + "," + 0x4A4F5A;
      return (music ? "1,1" : "0,0") + ",0,0," + kind + ",1,1," + stiff + ",100,380,0,100," + 0xF4F5F7 + "," + 0xCFD5DC + "," + ear + "," + ear;
   }

   /** Others with headphones: they plug them in when the music starts, and out when it is over. */
   private void phones() {
      if (ONLY != null && !java.util.List.of(ONLY.split(",")).contains("phones")) {
         return;
      }

      String[] kinds = {"in", "clip", "over"};
      String[] at = {at("right", 0, -15), at("armL", 0, -3), at("front", 1.95F, -16)};
      UUID[] who = new UUID[3];
      this.ctx.runOnClient(mc -> {
         for (int i = 0; i < 3; i++) {
            who[i] = UUID.nameUUIDFromBytes(("phones" + i).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            this.stand(mc, who[i], i, 3, 20 - 20 * i);
         }
      });
      double[] t = {0.0};
      Runnable say = () -> {
         for (int i = 0; i < 3; i++) {
            Air.Held phone = new Air.Held(false, false, 0xFFC9CCD2, 0xFF3A5A8C, "", at[i]);
            HandTest.says(who[i], i == 2 && t[0] > 1.0 && t[0] < 3.2 ? phone : null, new Air.Worn(phone, head(kinds[i], t[0] > 0.4 && t[0] < 4.0, 50, i == 1 ? 0xCDD1D7 : 0xF4F5F7)));
         }
      };
      this.ctx.runOnClient(mc -> say.run());
      this.ctx.waitTicks(10);
      this.ctx.runOnClient(mc -> Moves.hold(true));
      this.pictures("phones", 7.0, () -> {
         t[0] += 1.0 / FPS;
         say.run();
      });
      this.ctx.runOnClient(mc -> {
         Moves.hold(false);
         for (UUID w : who) {
            HandTest.gone(mc, w);
         }
      });
   }

   /** Three who turn to and fro, with cord and strap at 0, 50 and 100% stiffness. */
   private void stiff() {
      if (ONLY != null && !java.util.List.of(ONLY.split(",")).contains("stiff")) {
         return;
      }

      UUID[] who = new UUID[3];
      RemotePlayer[] p = new RemotePlayer[3];
      String[] look = new String[3];
      this.ctx.runOnClient(mc -> {
         for (int i = 0; i < 3; i++) {
            who[i] = UUID.nameUUIDFromBytes(("stiff" + i).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            p[i] = this.stand(mc, who[i], i, 3, 0);
            dev.ossphone.cases.Look l = new dev.ossphone.cases.Look();
            l.style = 's';
            l.strap = "pearls";
            l.length = 100.0F;
            l.stiff = i * 0.5F;
            look[i] = l.told();
         }
      });
      float face = this.ctx.computeOnClient(mc -> mc.player.getYRot() + 180.0F);
      double[] t = {0.0};
      Runnable say = () -> {
         for (int i = 0; i < 3; i++) {
            Air.Held phone = new Air.Held(false, false, 0xFFC9CCD2, 0xFF3A5A8C, look[i], at("right", 0, -15));
            HandTest.says(who[i], phone, new Air.Worn(phone, head("in", true, i * 50, 0xF4F5F7)));
            double s = t[0] < 0.5 || t[0] > 3.6 ? 0.0 : Math.sin((t[0] - 0.5) * Math.PI * 2.0 / 1.03);
            HandTest.turn(p[i], face + 15.0F + (float)(38.0 * s));
         }
      };
      this.ctx.runOnClient(mc -> say.run());
      this.ctx.waitTicks(30);
      this.ctx.runOnClient(mc -> Moves.hold(true));
      this.pictures("stiff", 5.0, () -> {
         t[0] += 1.0 / FPS;
         say.run();
      });
      this.ctx.runOnClient(mc -> {
         Moves.hold(false);
         for (UUID w : who) {
            HandTest.gone(mc, w);
         }
      });
   }

   private RemotePlayer stand(net.minecraft.client.Minecraft mc, UUID who, int i, int of, float turn) {
      RemotePlayer p = HandTest.stand(mc, who, "P" + i, 5.0, turn);
      double a = Math.toRadians(mc.player.getYRot());
      double off = (i - (of - 1) * 0.5) * 1.75;
      p.setPos(p.getX() - Math.cos(a) * off, p.getY(), p.getZ() - Math.sin(a) * off);
      p.setOldPosAndRot();
      return p;
   }

   private void film(String name, Who... all) {
      if (ONLY != null && !java.util.List.of(ONLY.split(",")).contains(name)) {
         return;
      }

      this.ctx.runOnClient(mc -> {
         for (int i = 0; i < all.length; i++) {
            RemotePlayer p = HandTest.stand(mc, all[i].id(), "P" + i, 6.0, all[i].turn);
            double a = Math.toRadians(mc.player.getYRot());
            double off = (i - (all.length - 1) * 0.5) * 1.75;
            p.setPos(p.getX() - Math.cos(a) * off, p.getY(), p.getZ() - Math.sin(a) * off);
            p.setOldPosAndRot();
            if (all[i].armor) {
               p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
               p.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
            }
         }
      });
      this.ctx.waitTicks(10);
      this.ctx.runOnClient(mc -> Moves.hold(true));
      double[] t = {0.0};
      this.pictures(name, 3.4, () -> {
         t[0] += 1.0 / FPS;
         for (Who w : all) {
            HandTest.says(w.id(), t[0] < 1.8 ? new Air.Held(w.left, false, 0xFFC9CCD2, 0xFF3A5A8C, "", w.at) : null);
         }
      });
      this.ctx.runOnClient(mc -> {
         Moves.hold(false);
         for (Who w : all) {
            HandTest.gone(mc, w.id());
         }
      });
   }

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         this.look(20.0F, 6.0F);
         context.runOnClient(mc -> Comms.get().wake());
         this.check("Air has started", this.wait(600, () -> context.computeOnClient(mc -> field(Air.class, Comms.get().air(), "room") != null)));
         context.runOnClient(mc -> {
            mc.options.fov().set(38);
            Mc.toggleHud();
         });
         this.film("front", new Who(at("armR", 0, -3), 20, false, false), new Who(at("front", 1.5F, -7), 25, false, false), new Who(at("right", 0, -15), 35, false, false), new Who(at("right", 0, -19), 35, false, false));
         this.film("back", new Who(at("front", 1.95F, -16), -25, true, false), new Who(at("left", 0, -15), -20, false, false), new Who(at("back", 0, -6), 140, false, false), new Who(at("back", -1.9F, -14), 140, false, false));
         this.film("armor", new Who(at("armL", 0, -3), -20, false, true), new Who(at("right", 0, -19), 35, false, true), new Who(at("back", 0, -6), 140, false, true), new Who("", 25, false, true));
         this.phones();
         this.stiff();
         if (ONLY == null || ONLY.contains("mine")) {
            context.runOnClient(mc -> {
               HeadLook l = Headphones.look();
               l.kind = "in";
               l.plug = true;
               l.phone.spot = "right";
               l.phone.y = -15.0F;
               Headphones.tryOut(dev.ossphone.music.NowPlaying.State.OFF);
               mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            });
            context.waitTicks(30);
            context.runOnClient(mc -> {
               Moves.hold(true);
               Headphones.tryOut(dev.ossphone.music.NowPlaying.State.PLAYING);
            });
            this.pictures("mine", 4.2, () -> {
            });
            context.runOnClient(mc -> {
               Moves.hold(false);
               Headphones.look().kind = "none";
               Headphones.tryOut(null);
               mc.options.setCameraType(CameraType.FIRST_PERSON);
            });
         }
      }
   }
}
