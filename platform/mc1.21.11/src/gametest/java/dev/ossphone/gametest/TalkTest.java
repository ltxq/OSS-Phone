package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.OssPhone;
import dev.ossphone.air.Air;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.comms.Identity;
import dev.ossphone.render.PhoneRenderer;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.world.level.biome.BiomeManager;

/**
 * One half of two games that run at the same time on one computer, of different Minecraft versions (talk.sh starts
 * both): the players write, call and befriend each other, knowing only the ids a server without account checks gave.
 */
public class TalkTest extends CallTest {
   protected final String mine = System.getProperty("ossphone.talk", "");
   protected final boolean first = this.mine.equals("PhoneA");
   protected final String theirs = this.first ? "PhoneB" : "PhoneA";

   private Identity common;
   private java.nio.file.Path folder;

   /** Certificates like Mojang's, by a key made for this test (talk.sh); the game's own classes check them. */
   private static final class TestMojang implements dev.ossphone.comms.AccountProof {
      private final java.security.PrivateKey secret;
      private final net.minecraft.util.SignatureValidator check;

      TestMojang(String account) throws Exception {
         java.nio.file.Path home = java.nio.file.Path.of(System.getProperty("user.home"));
         java.security.KeyFactory rsa = java.security.KeyFactory.getInstance("RSA");
         this.secret = rsa.generatePrivate(new java.security.spec.PKCS8EncodedKeySpec(java.nio.file.Files.readAllBytes(home.resolve("mojang.der"))));
         java.security.PublicKey open = rsa.generatePublic(new java.security.spec.X509EncodedKeySpec(java.nio.file.Files.readAllBytes(home.resolve("mojang.pub"))));
         this.check = net.minecraft.util.SignatureValidator.from(open, "SHA1withRSA");
      }

      @Override
      public void mine(UUID me, String identityKey, java.util.function.Consumer<com.google.gson.JsonObject> done) {
         try {
            java.security.KeyPairGenerator g = java.security.KeyPairGenerator.getInstance("RSA");
            g.initialize(2048);
            java.security.KeyPair pair = g.generateKeyPair();
            java.time.Instant until = java.time.Instant.ofEpochMilli(System.currentTimeMillis() + 86_400_000L);
            byte[] key = pair.getPublic().getEncoded();
            java.security.Signature s = java.security.Signature.getInstance("SHA1withRSA");
            s.initSign(this.secret);
            s.update(java.nio.ByteBuffer.allocate(24 + key.length).putLong(me.getMostSignificantBits()).putLong(me.getLeastSignificantBits()).putLong(until.toEpochMilli()).put(key).array());
            done.accept(dev.ossphone.game.MojangAccount.make(pair.getPrivate(), new net.minecraft.world.entity.player.ProfilePublicKey.Data(until, pair.getPublic(), s.sign()), me, identityKey));
         } catch (Exception e) {
            throw new IllegalStateException(e);
         }
      }

      @Override
      public boolean check(com.google.gson.JsonObject proof, UUID id, String identityKey) {
         return dev.ossphone.game.MojangAccount.check(this.check, proof, id, identityKey);
      }
   }

   private static UUID byServer(String name) {
      return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
   }

   protected static Field open(String name) {
      try {
         Field f = Comms.class.getDeclaredField(name);
         f.setAccessible(true);
         return f;
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException(e);
      }
   }

   protected boolean until(int seconds, BooleanSupplier what) {
      return this.wait(seconds * 20, () -> this.ctx.computeOnClient(mc -> what.getAsBoolean()));
   }

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      UUID other = byServer(this.theirs);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         this.key(InputConstants.KEY_Y, 40);
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.unlock();
         Comms c = Comms.get();
         dev.ossphone.comms.Comms.get().wake();
         this.check("the phone is online", this.until(40, () -> c.net() == Comms.Net.ONLINE));
         this.check("the same world is the same place in every version: " + Long.toHexString(BiomeManager.obfuscateSeed(1234L)), true);
         context.runOnClient(mc -> {
            try {
               Identity me = (Identity)open("identity").get(c);
               UUID real = (UUID)open("me").get(c);
               OssPhone.LOGGER.info("[PHONETEST] my account {}, on the server {}", real, byServer(this.mine));
               Method js = Comms.class.getDeclaredMethod("js", String.class, Object[].class);
               js.setAccessible(true);
               String at = "pocketphone-" + byServer(this.mine).toString().replace("-", "");
               com.google.gson.JsonObject note = Comms.movedNote(me, byServer(this.mine), real);
               open("shownNote").set(c, note);
               open("accounts").set(c, new TestMojang(open("me").get(c).toString()));
               open("myProof").set(c, null);
               // It must not come by itself (that is tried now and then) before this test asks for it.
               open("proofWait").set(c, 3_600_000L);
               open("proofAt").set(c, System.currentTimeMillis());
               if (!this.first) {
                  // As if this game folder had a key of its own, from before keys were common to all folders.
                  this.common = (Identity)open("identity").get(c);
                  java.nio.file.Path old = java.nio.file.Files.createTempDirectory("ossphone-talk").resolve("identity.json");
                  this.folder = old;
                  open("identity").set(c, Identity.load(old));
                  me = (Identity)open("identity").get(c);
                  note = Comms.movedNote(me, byServer(this.mine), real);
                  open("shownNote").set(c, note);
               }

               js.invoke(c, "pp.alias", new Object[]{at, note});
               c.store().ensure(other, this.theirs);
            } catch (Exception e) {
               throw new IllegalStateException(e);
            }
         });
         // The other game may still be loading; what is written waits for it.
         context.runOnClient(mc -> c.send(other, "hello from " + this.mine));
         boolean came = this.wait(900, () -> this.ctx.computeOnClient(mc -> {
            c.reach(other);
            return c.store().messages(other).stream().anyMatch(m -> !m.mine && m.text.equals("hello from " + this.theirs));
         }));
         this.check("their message is here", came);
         this.check("mine has arrived", this.until(40, () -> c.store().messages(other).stream().anyMatch(m -> m.mine && m.status == CommsStore.DELIVERED)));
         this.check("they are one contact, not two", context.computeOnClient(mc -> c.store().contacts().size() == 1 && !c.store().now(other).equals(other)));

         this.friends(c, other);
         // Before B may have gone on to its other folder.
         String key = context.computeOnClient(mc -> c.store().contact(other).key);
         this.hand(c, other);
         this.otherFolder(c, other, key);
         this.account(c, other);
         this.pool(c, other);
         this.tennis(c, other);

         if (this.first) {
            context.waitTicks(100);
            context.runOnClient(mc -> c.call(other));
            this.check("the call is answered", this.until(40, () -> c.callState() == Comms.CallState.ACTIVE));
            context.waitTicks(80);
            context.runOnClient(mc -> c.hangUp());
         } else {
            this.check("the phone rings", this.until(60, () -> c.callState() == Comms.CallState.RINGING));
            context.waitTicks(20);
            context.runOnClient(mc -> c.answer());
            this.check("the call is on", this.until(30, () -> c.callState() == Comms.CallState.ACTIVE));
            this.check("and ends when they hang up", this.until(30, () -> c.callState() == Comms.CallState.IDLE));
         }

         context.waitTicks(40);
         context.runOnClient(mc -> {
            if (PhoneRenderer.state().held()) {
               PhoneRenderer.state().putAway();
            }
         });
      }
   }

   /** The surroundings as Air gets them, with the other player in them, for so long or until this happens. */
   private boolean near(Comms c, UUID other, Air.Held phone, int seconds, BooleanSupplier what) {
      Field ticks = open("airTicks");
      Air.Scene scene = new Air.Scene("same place", byServer(this.mine), phone != null, phone, List.of(new Air.Near(other, this.theirs)));
      for (int i = 0; i < seconds * 20; i++) {
         boolean look = i % 10 == 0;
         boolean there = this.ctx.computeOnClient(mc -> {
            try {
               ticks.setInt(c, 1);
            } catch (IllegalAccessException e) {
               throw new IllegalStateException(e);
            }

            if (look) {
               c.air().tick(scene);
            }

            return what.getAsBoolean();
         });
         if (there) {
            return true;
         }

         this.ctx.waitTick();
      }

      return false;
   }

   private static boolean same(Air.Held a, Air.Held b) {
      return b != null && a.left() == b.left() && a.sideways() == b.sideways() && a.frame() == b.frame() && a.back() == b.back();
   }

   /** A case with a picture of one's own that is about as big as they get. */
   private String dressed() {
      try {
         java.awt.image.BufferedImage p = new java.awt.image.BufferedImage(160, 160, java.awt.image.BufferedImage.TYPE_INT_RGB);
         java.util.Random r = new java.util.Random(this.first ? 1 : 2);
         for (int i = 0; i < 25600; i++) {
            int g = 60 + r.nextInt(70);
            p.setRGB(i % 160, i / 160, this.first ? 0xFF0000 | g << 8 | g : 0x0000FF | g << 16 | g << 8);
         }

         java.nio.file.Path file = java.nio.file.Files.createTempFile("ossphone", ".png");
         javax.imageio.ImageIO.write(p, "png", file.toFile());
         String id = dev.ossphone.cases.MyPictures.add(file);
         java.nio.file.Files.delete(file);
         OssPhone.LOGGER.info("[PHONETEST] own picture: {} bytes", dev.ossphone.cases.MyPictures.bytes(id).length);
         return "1;b;ffffff;ff8fb8;14;0;1;3;pearls;f4efe6,e8b64c,ef6f8e;efe6d6;66;75;STEVE;0;1;;i:" + id + ",0,0,200,0,1|p:heart,-68,-120,88,20,1|";
      } catch (java.io.IOException e) {
         throw new java.io.UncheckedIOException(e);
      }
   }

   /** Each sees the phone in the other's hand: A holds it upright in the left hand, B sideways in the right. */
   private void hand(Comms c, UUID other) {
      Air air = c.air();
      this.ctx.runOnClient(mc -> {
         air.setOpen(false);
         HandTest.stand(mc, other, this.theirs, 2.5, 0.0F);
      });
      Air.Held mineHeld = new Air.Held(this.first, !this.first, this.first ? 0xFF112233 : 0xFFAABBCC, 0xFF445566, this.dressed());
      Air.Held theirHeld = new Air.Held(!this.first, this.first, this.first ? 0xFFAABBCC : 0xFF112233, 0xFF445566);
      this.check("the phone in their hand is seen, as they hold it", this.near(c, other, mineHeld, 40, () -> same(theirHeld, air.heldBy(other))));
      this.check("and the picture of their own on its case arrives", this.near(c, other, mineHeld, 90, () -> {
         Air.Held h = air.heldBy(other);
         dev.ossphone.cases.Look look = h == null ? null : dev.ossphone.cases.Look.read(h.look());
         return look != null && look.pictures().size() == 1 && !dev.ossphone.cases.MyPictures.mine().contains(look.pictures().get(0)) && dev.ossphone.cases.MyPictures.has(look.pictures().get(0));
      }));
      // The other one may still be waiting for ours.
      this.near(c, other, mineHeld, 20, () -> false);
      this.shot("hand_other");
      if (this.first) {
         // Away with it; the other one still holds theirs.
         this.near(c, other, null, 12, () -> false);
         this.check("theirs is still out", same(theirHeld, air.heldBy(other)));
         this.ctx.runOnClient(mc -> dev.ossphone.OssConfig.get().setShownTo(2));
         this.near(c, other, mineHeld, 10, () -> false);
         this.ctx.runOnClient(mc -> dev.ossphone.OssConfig.get().setShownTo(0));
         this.near(c, other, null, 2, () -> false);
      } else {
         this.check("gone when they put it away", this.near(c, other, mineHeld, 12, () -> air.heldBy(other) == null));
         this.check("and nobody sees it when they don't want that", !this.near(c, other, mineHeld, 16, () -> air.heldBy(other) != null));
         // A must be done here before this one goes on: what follows starts with how things are now.
         this.near(c, other, mineHeld, 8, () -> false);
      }

      this.ctx.runOnClient(mc -> HandTest.gone(mc, other));
   }

   /** PhoneB goes on from another game folder, with the key all folders have in common. */
   private void otherFolder(Comms c, UUID other, String before) {
      CommsStore store = c.store();
      if (this.first) {
         this.check("a friend who plays from another game folder is still the same friend", this.until(60, () -> {
            c.reach(other);
            return !before.equals(store.contact(other).key) && store.contact(other).newKey == null
               && store.messages(other).stream().anyMatch(m -> !m.mine && m.text.equals("from my other version"));
         }));
      } else {
         this.ctx.waitTicks(60);
         this.ctx.runOnClient(mc -> {
            try {
               UUID real = (UUID)open("me").get(c);
               Identity now = Identity.load(this.folder, dev.ossphone.tiktok.web.WebEngineOptions.defaultDataDir().resolveSibling("OssPhone").resolve("Keys"), real);
               this.check("the key is the one of all folders", now.publicKey().equals(this.common.publicKey()) && now.before() != null);
               open("identity").set(c, now);
               open("shownNote").set(c, Comms.movedNote(now, byServer(this.mine), real));
               Method js = Comms.class.getDeclaredMethod("js", String.class, Object[].class);
               js.setAccessible(true);
               js.invoke(c, "pp.verified", new Object[]{"pocketphone-" + store.now(other).toString().replace("-", ""), false});
               ((java.util.Map<?, ?>)open("sessions").get(c)).clear();
            } catch (Exception e) {
               throw new IllegalStateException(e);
            }

            c.send(other, "from my other version");
         });
         this.check("they still take what I write", this.until(60, () -> {
            c.reach(other);
            return store.messages(other).stream().filter(m -> m.mine).allMatch(m -> m.status == CommsStore.DELIVERED);
         }));
      }
   }

   /** The certificate comes when the phones have long been talking, and was made by the other version of the game. */
   private void account(Comms c, UUID other) {
      this.check("not verified without a certificate", this.ctx.computeOnClient(mc -> !c.store().contact(other).account));
      this.ctx.waitTicks(60);
      this.ctx.runOnClient(mc -> {
         try {
            Method prove = Comms.class.getDeclaredMethod("prove");
            prove.setAccessible(true);
            prove.invoke(c);
         } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
         }
      });
      this.check("verified as soon as the certificate is there", this.until(40, () -> c.store().contact(other).account));
   }

   private static String table(dev.ossphone.pool.Game g) {
      StringBuilder s = new StringBuilder();
      for (dev.ossphone.pool.Ball b : g.balls()) {
         s.append(b.out ? "-" : b.x + "," + b.y).append(' ');
      }

      return Integer.toHexString(s.toString().hashCode());
   }

   /** Tennis is played live: the phones know how far apart they are, and see the other one run. */
   protected void tennis(Comms c, UUID other) {
      dev.ossphone.sport.Sports sports = c.sports();
      this.ctx.runOnClient(mc -> {
         PhoneRenderer.os().setInstalled("sports", true);
         PhoneRenderer.os().openApp("sports");
      });
      if (this.first) {
         this.ctx.waitTicks(40);
         this.ctx.runOnClient(mc -> sports.ask(other, dev.ossphone.sport.Sport.TENNIS));
      } else {
         this.check("asked for tennis", this.until(60, () -> sports.askerName() != null));
         this.ctx.runOnClient(mc -> sports.answer(true));
      }

      this.check("tennis is on", this.until(60, () -> sports.match() instanceof dev.ossphone.sport.Tennis));
      if (!(sports.match() instanceof dev.ossphone.sport.Tennis t)) {
         return;
      }

      this.check("the time between the phones is known", this.until(20, () -> sports.trip() >= 0));
      // Past how it is played.
      this.ctx.waitTicks(30);
      this.tap(256.0F, 780.0F);
      this.ctx.waitTicks(20);
      double least = 9.0;
      double most = -9.0;
      int hits = 0;
      for (int i = 0; i < 300; i++) {
         boolean left = i / 12 % 2 == 0;
         boolean serve = i % 10 == 0;
         // The keys, as the player holds them. Nobody runs before the serve.
         this.ctx.runOnClient(mc -> {
            PhoneRenderer.os().held(dev.ossphone.os.Keys.LEFT, left);
            PhoneRenderer.os().held(dev.ossphone.os.Keys.RIGHT, !left);
            if (serve && t.phase != dev.ossphone.sport.Tennis.Phase.RALLY && t.server() == 0) {
               PhoneRenderer.os().held(dev.ossphone.os.Keys.SPACE, true);
            }
         });
         this.ctx.waitTick();
         if (this.ctx.computeOnClient(mc -> t.phase == dev.ossphone.sport.Tennis.Phase.RALLY)) {
            hits++;
            double x = this.ctx.computeOnClient(mc -> t.men[1].x);
            least = Math.min(least, x);
            most = Math.max(most, x);
         }
      }

      this.check("the ball was in play (" + hits + " ticks)", hits > 15);
      OssPhone.LOGGER.info("[PHONETEST] tennis: {} ms apart, the friend ran {} m", sports.trip(), Math.round((most - least) * 100.0) / 100.0);
      this.check("the friend is seen running", most - least > 0.7);
      this.shot("tennis_friend");
      this.ctx.runOnClient(mc -> PhoneRenderer.os().held(dev.ossphone.os.Keys.RIGHT, false));
      if (this.first) {
         this.ctx.waitTicks(60);
         this.ctx.runOnClient(mc -> sports.leave());
      } else {
         this.check("they left tennis", this.until(40, sports::friendLeft));
         this.ctx.runOnClient(mc -> sports.leave());
      }

      this.ctx.runOnClient(mc -> PhoneRenderer.os().goHome());
   }

   /** A few shots of pool: each phone works out the other's shots by itself and must come to the very same table. */
   protected void pool(Comms c, UUID other) {
      dev.ossphone.pool.Pool pool = c.pool();
      if (this.first) {
         this.ctx.runOnClient(mc -> pool.ask(other));
      } else {
         this.check("asked for a game of pool", this.until(60, () -> pool.askerName() != null));
         this.ctx.runOnClient(mc -> pool.answer(true));
      }

      this.check("a game of pool is on", this.until(60, () -> pool.game() != null && !pool.starting()));
      this.ctx.runOnClient(mc -> {
         PhoneRenderer.os().setInstalled("pool", true);
         PhoneRenderer.os().openApp("pool");
      });
      int moves = 0;
      String was = "";
      dev.ossphone.pool.Game.Phase before = null;
      long shotAt = System.currentTimeMillis();
      int mine = 0;
      int theirs = 0;
      while (moves < 6 && System.currentTimeMillis() - shotAt < 40_000L) {
         this.ctx.waitTick();
         dev.ossphone.pool.Game g = pool.game();
         if (g == null) {
            break;
         }

         dev.ossphone.pool.Game.Phase now = this.ctx.computeOnClient(mc -> g.phase);
         boolean rolled = before == dev.ossphone.pool.Game.Phase.ROLL && now != before;
         before = now;
         if (rolled) {
            moves++;
            // WAIT: what this phone worked out, before the other one has said it.
            OssPhone.LOGGER.info("[POOL] {} {} {}", moves, this.ctx.computeOnClient(mc -> table(g)), now);
            shotAt = System.currentTimeMillis();
         } else if (now == dev.ossphone.pool.Game.Phase.AIM && moves < 6 && System.currentTimeMillis() - shotAt > 1500L && g.mine()) {
            this.ctx.runOnClient(mc -> {
               g.power = g.broken ? 0.45 : 1.0;
               pool.shoot();
            });
            mine++;
            before = dev.ossphone.pool.Game.Phase.ROLL;
         } else if (now == dev.ossphone.pool.Game.Phase.ROLL && g.turn != g.me) {
            theirs++;
         }
      }

      OssPhone.LOGGER.info("[PHONETEST] pool: {} shots of mine", mine);
      this.check("six shots were played, some of them theirs", moves == 6 && theirs > 0);
      this.shot("pool_friend");
      this.ctx.waitTicks(60);
      if (this.first) {
         this.ctx.runOnClient(mc -> pool.leave());
      } else {
         this.check("they left the game", this.until(30, pool::friendLeft));
         this.ctx.runOnClient(mc -> pool.leave());
      }

      this.ctx.runOnClient(mc -> PhoneRenderer.os().goHome());
   }

   /** Air, with the two standing next to each other (which two single-player worlds can't show). */
   private void friends(Comms c, UUID other) {
      Air air = c.air();
      Air.Scene scene = new Air.Scene("same place", byServer(this.mine), true, List.of(new Air.Near(other, this.theirs)));
      Field ticks = open("airTicks");
      this.ctx.runOnClient(mc -> {
         c.store().remove(other);
         air.setOpen(true);
      });
      boolean asked = false;
      boolean friends = false;
      boolean seen = false;
      for (int i = 0; i < 1000 && !friends; i++) {
         boolean look = i % 10 == 0;
         this.ctx.runOnClient(mc -> {
            try {
               // Keeps the real surroundings (nobody) out of it.
               ticks.setInt(c, 1);
            } catch (IllegalAccessException e) {
               throw new IllegalStateException(e);
            }

            if (look) {
               air.tick(scene);
            }
         });
         this.ctx.waitTick();
         if (look) {
            List<Air.Seen> near = air.seen();
            seen |= !near.isEmpty() && near.get(0).id() != null;
            if (this.first && seen && !asked) {
               asked = true;
               this.ctx.runOnClient(mc -> air.addFriend(near.get(0).air()));
            } else if (!this.first && !air.asks().isEmpty()) {
               this.ctx.runOnClient(mc -> air.answer(air.asks().get(0), true));
            }

            friends = !near.isEmpty() && near.get(0).friend();
         }
      }

      // Long enough for the answer to leave.
      for (int i = 0; i < 60; i++) {
         this.ctx.runOnClient(mc -> {
            try {
               ticks.setInt(c, 1);
            } catch (IllegalAccessException e) {
               throw new IllegalStateException(e);
            }
         });
         this.ctx.waitTick();
      }

      this.check("Air sees them", seen);
      this.check("they are friends now", friends);
   }
}
