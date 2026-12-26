package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.render.PhoneRenderer;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** The home screen in the game: held, a widget added and changed, themes, and that nothing of it is lost; and the lock screen. */
public final class HomeTest extends CallTest {
   private void finger(float x, float y) {
      this.ctx.runOnClient(mc -> PhoneRenderer.os().press(x, y));
      this.ctx.waitTicks(2);
      this.ctx.runOnClient(mc -> PhoneRenderer.os().release(x, y));
      this.ctx.waitTicks(12);
   }

   private void pull(float x, float y, float x2, float y2) {
      this.ctx.runOnClient(mc -> PhoneRenderer.os().press(x, y));
      for (int i = 1; i <= 10; i++) {
         float k = i / 10.0F;
         this.ctx.waitTick();
         this.ctx.runOnClient(mc -> PhoneRenderer.os().drag(x + (x2 - x) * k, y + (y2 - y) * k));
      }

      this.ctx.waitTicks(2);
      this.ctx.runOnClient(mc -> PhoneRenderer.os().release(x2, y2));
      this.ctx.waitTicks(12);
   }

   /** The real mouse, wherever that is in the game's window. */
   private void mouse(float x, float y) {
      org.joml.Vector2f p = this.window(x, y);
      this.ctx.getInput().setCursorPos(p.x, p.y);
      this.ctx.waitTicks(3);
   }

   /** What is on the pages, in whatever order it is written down: what was dragged comes last. */
   private static String same(String state) {
      StringBuilder all = new StringBuilder();
      for (com.google.gson.JsonElement page : com.google.gson.JsonParser.parseString(state).getAsJsonObject().getAsJsonArray("pages")) {
         com.google.gson.JsonElement items = page.isJsonObject() && page.getAsJsonObject().has("items") ? page.getAsJsonObject().get("items") : page;
         all.append(items.getAsJsonArray().asList().stream().map(Object::toString).sorted().toList()).append('\n');
      }

      return all.toString().trim();
   }

   private int page() {
      return this.ctx.computeOnClient(mc -> {
         try {
            return (Integer)field(field(PhoneRenderer.os(), "grid"), "page");
         } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
         }
      });
   }

   private static Object field(Object of, String name) throws ReflectiveOperationException {
      Field f = of.getClass().getDeclaredField(name);
      f.setAccessible(true);
      return f.get(of);
   }

   /** The whole home screen as it is kept in the file. */
   private String state() {
      return this.ctx.computeOnClient(mc -> {
         try {
            Object s = field(field(PhoneRenderer.os(), "grid"), "state");
            Method write = Class.forName("dev.ossphone.os.HomeLayout").getDeclaredMethod("write", s.getClass());
            write.setAccessible(true);
            return (String)write.invoke(null, s);
         } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
         }
      });
   }

   private boolean is(String name) {
      return this.is("grid", name);
   }

   private boolean is(String screen, String name) {
      return this.ctx.computeOnClient(mc -> {
         try {
            return (Boolean)field(field(PhoneRenderer.os(), screen), name);
         } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
         }
      });
   }

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getClientWorld().waitForChunksRender();
         this.key(InputConstants.KEY_Y, 40);
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.unlock();
         this.key(InputConstants.KEY_Z, 30);
         context.waitTicks(30);
         this.shot("home_1");
         String first = this.state();
         this.check("the weather is where it was", first.contains("\"type\":\"weather\"") && first.contains("\"dock\":[\"store\",\"camera\",\"photos\",\"settings\"]"));
         context.runOnClient(mc -> PhoneRenderer.os().press(250.0F, 800.0F));
         context.waitTicks(14);
         context.runOnClient(mc -> PhoneRenderer.os().release(250.0F, 800.0F));
         context.waitTicks(10);
         this.check("held, it can be arranged", this.is("arranging"));
         this.shot("home_2_arranging");
         this.finger(70.0F, 40.0F);
         context.waitTicks(120);
         this.shot("home_3_gallery");
         this.finger(380.0F, 290.0F);
         context.waitTicks(40);
         String added = this.state();
         this.check("a widget was added", added.contains("\"type\":\"photo\""));
         this.shot("home_4_added");
         this.pull(70.0F, 380.0F, 193.0F, 752.0F);
         String moved = this.state();
         this.check("an app was moved", !moved.equals(added));
         this.finger(195.0F, 40.0F);
         this.check("and back", this.state().equals(added));
         this.finger(188.0F, 880.0F);
         context.waitTicks(100);
         this.shot("home_5_style");
         this.finger(24.0F + 2.0F * (PhoneOS.W - 193.0F) * 0.5F + 72.0F, 340.0F);
         context.waitTicks(50);
         this.check("another theme", this.state().contains("\"pack\":2"));
         this.shot("home_6_midnight");
         this.finger(195.0F, 40.0F);
         context.waitTicks(30);
         this.check("undone", this.state().equals(added));
         this.mouse(70.0F, 380.0F);
         context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
         context.waitTicks(2);
         this.mouse(300.0F, 390.0F);
         this.mouse(440.0F, 390.0F);
         context.waitTicks(25);
         this.check("carried near the edge the page stays", this.page() == 0);
         this.mouse(560.0F, 390.0F);
         this.check("carried over the edge the next page is there at once", this.page() == 1);
         this.shot("home_6b_over_the_edge");
         this.mouse(300.0F, 390.0F);
         this.mouse(-60.0F, 390.0F);
         this.check("and over the other edge the one before", this.page() == 0);
         this.mouse(70.0F, 380.0F);
         context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
         context.waitTicks(12);
         this.check("put back, all is as it was: " + same(added) + " / " + same(this.state()), same(this.state()).equals(same(added)));
         this.finger(PhoneOS.W - 84.0F, 40.0F);
         this.check("done", !this.is("arranging"));
         context.waitTicks(40);
         this.shot("home_7");
         boolean kept = context.computeOnClient(mc -> java.nio.file.Files.exists(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("ossphone-home.json")));
         this.check("it is in its file", kept);
         context.runOnClient(mc -> PhoneRenderer.os().lock());
         context.waitTicks(20);
         this.shot("lock_1");
         context.runOnClient(mc -> PhoneRenderer.os().press(250.0F, 700.0F));
         context.waitTicks(14);
         context.runOnClient(mc -> PhoneRenderer.os().release(250.0F, 700.0F));
         context.waitTicks(10);
         this.check("the lock screen can be arranged", this.is("lockGrid", "arranging"));
         this.finger(188.0F, 880.0F);
         context.waitTicks(80);
         this.shot("lock_2_style");
         this.finger(24.0F + 2.0F * (PhoneOS.W - 193.0F) * 0.5F + 72.0F, 340.0F);
         context.waitTicks(50);
         this.finger(PhoneOS.W - 84.0F, 40.0F);
         context.waitTicks(30);
         this.check("and is done", !this.is("lockGrid", "arranging") && context.computeOnClient(mc -> PhoneRenderer.os().locked()));
         this.shot("lock_3_tall");
         this.unlock();
         context.waitTicks(30);
         this.check("it still unlocks", !context.computeOnClient(mc -> PhoneRenderer.os().locked()));
         this.shot("lock_4_home");
      }
   }
}
