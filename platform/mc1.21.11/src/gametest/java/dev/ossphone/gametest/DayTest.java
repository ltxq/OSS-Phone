package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.maps.Places;
import dev.ossphone.os.Device;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Reminders;
import dev.ossphone.render.PhoneRenderer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Alarms, timers, the weather at a pin and the way to it, in a real world. */
public final class DayTest extends CallTest {
   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getClientWorld().waitForChunksRender();
         world.getServer().runCommand("time set 1000");
         this.look(20.0F, 5.0F);
         context.waitTicks(20);
         Places.Place near = context.computeOnClient(mc -> {
            Device.World w = Device.get().world();
            Places.Place p = new Places.Place("Iron farm", w.x() + 20, w.y(), w.z() + 14, w.dimension(), null);
            p.color = 5;
            p.sign = "pick";
            Places.add(p);
            return p;
         });
         // The game's own text, before any of the phone's: to compare the letters.
         world.getServer().runCommand("title @a actionbar \"first off: half of a farm\"");
         context.waitTicks(6);
         this.shot("day_letters");
         this.check("the weather at the pin is known: " + near.climate, near.climate != null);
         world.getServer().runCommand("weather rain");
         context.waitTicks(130);
         this.check("it rains in this dimension", context.computeOnClient(mc -> Device.get().storm()) == 1);
         context.runOnClient(mc -> Places.guide(near));
         context.waitTicks(4);
         this.shot("day_way");
         context.runOnClient(mc -> {
            Reminders.Alarm a = new Reminders.Alarm();
            a.game = true;
            a.hour = 19;
            a.label = "Go to bed";
            Reminders.alarms().add(a);
         });
         context.waitTicks(20);
         this.check("not yet", Reminders.alarms().get(0).on);
         world.getServer().runCommand("time set 13500");
         this.check("the alarm of the world's clock rings", this.wait(60, () -> !Reminders.alarms().get(0).on && Reminders.ringing()));
         context.waitTicks(4);
         this.shot("day_alarm");
         context.runOnClient(mc -> {
            Reminders.hush();
            Reminders.Timer t = new Reminders.Timer();
            t.total = 1500L;
            t.end = System.currentTimeMillis() + 1500L;
            t.running = true;
            Reminders.timers().add(t);
         });
         this.key(InputConstants.KEY_Y, 40);
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.unlock();
         this.check("the timer is over", this.wait(100, () -> Reminders.timers().get(0).done()));
         context.waitTicks(10);
         this.check("a banner on the phone in the hand", field(PhoneOS.class, PhoneRenderer.os(), "banner") != null);
         this.shot("day_timer");
         context.runOnClient(mc -> PhoneRenderer.os().openApp("weather"));
         context.waitTicks(40);
         this.shot("day_weather");
         world.getServer().runCommand("execute as @a at @s run tp @s ~19 ~ ~13");
         this.check("there: the way is over", this.wait(100, () -> Places.guide() == null));
         context.waitTicks(10);
         this.shot("day_there");
      }
   }
}
