package dev.ossphone.gametest;

import dev.ossphone.OssPhone;
import dev.ossphone.comms.Comms;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.CommandSource;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

/** /osslink of OSS Link, with two games (platform/talk-server.sh with TESTS=StatusTest). */
public final class StatusTest extends ServerTest {
   @Override
   protected void phones() {
      Comms c = Comms.get();
      this.wait(200, () -> c.config() != null);
      this.ctx.runOnClient(mc -> c.wake());
      if (!this.first) {
         this.check("the server carries for the phones", this.until(20, c::throughServer));
         this.ctx.waitTicks(300);
         return;
      }

      this.check("connected itself", this.until(20, c::throughServer));
      this.has("alone", "working (running for", "Phones: 1 connected. 1 of 1 player has", "not yet, it takes two");
      this.wait(3000, () -> this.report().get(1).startsWith("Phones: 2"));
      this.has("two", "Phones: 2 connected. 2 of 2 players have", "Can be used now: yes, by 2 phones", "Errors: 0");
      this.ctx.runOnClient(mc -> mc.player.connection.sendCommand("osslink"));
      this.ctx.waitTicks(20);
      this.ctx.takeScreenshot("osslink-command");
      this.wait(1200, () -> this.report().get(1).startsWith("Phones: 1"));
      this.has("the other left", "Phones: 1 connected. 1 of 1 player has", "not yet");
   }

   private void has(String when, String... parts) {
      List<String> l = this.report();
      l.forEach(x -> OssPhone.LOGGER.info("[PHONETEST]   | {}", x));
      for (String p : parts) {
         this.check(when + ": " + p, String.join("\n", l).contains(p));
      }
   }

   private List<String> report() {
      List<String> l = new ArrayList<>();
      this.onServer(s -> s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSource(new CommandSource() {
         public void sendSystemMessage(Component c) { l.add(c.getString()); }
         public boolean acceptsSuccess() { return true; }
         public boolean acceptsFailure() { return true; }
         public boolean shouldInformAdmins() { return false; }
      }), "osslink"));
      while (l.size() < 2) {
         l.add("nothing");
      }

      return l;
   }

   /** The tests let the server run only while they wait. */
   private void onServer(java.util.function.Consumer<MinecraftServer> what) {
      java.util.concurrent.atomic.AtomicBoolean done = new java.util.concurrent.atomic.AtomicBoolean();
      this.ctx.runOnClient(mc -> mc.getSingleplayerServer().execute(() -> {
         what.accept(mc.getSingleplayerServer());
         done.set(true);
      }));
      this.until(10, done::get);
   }
}
