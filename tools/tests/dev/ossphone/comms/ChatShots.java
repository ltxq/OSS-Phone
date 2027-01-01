package dev.ossphone.comms;

import dev.ossphone.Offline;
import dev.ossphone.OssConfig;
import dev.ossphone.os.PhoneOS;
import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/** Pictures of the chats, to look at: a group, an answer, somebody who writes. Argument: a folder and a language. */
public final class ChatShots {
   private static void set(Object of, String name, Object to) throws Exception {
      Field f = Comms.class.getDeclaredField(name);
      f.setAccessible(true);
      f.set(of, to);
   }

   public static void main(String[] args) throws Exception {
      File out = new File(args[0]);
      out.mkdirs();
      Offline.home();
      OssConfig.get().setLanguage(args.length > 1 ? args[1] : "en");
      dev.ossphone.os.Lang.use(args.length > 1 ? args[1] : "en");
      Path dir = Files.createTempDirectory("ossphone-shots");
      Comms c = Comms.get();
      UUID me = UUID.randomUUID();
      UUID ada = UUID.nameUUIDFromBytes("a".getBytes());
      UUID bob = UUID.nameUUIDFromBytes("b2".getBytes());
      CommsStore store = new CommsStore(dir);
      store.befriend(ada, "Ada");
      store.befriend(bob, "BobTheMiner");
      Identity identity = Identity.load(dir.resolve("identity.json"));
      store.setKey(ada, identity.publicKey(), true);
      store.setKey(bob, identity.publicKey(), true);
      set(c, "me", me);
      set(c, "myName", "Me");
      set(c, "identity", identity);
      Class<?> host = Class.forName("dev.ossphone.comms.Comms$GroupsHost");
      var make = host.getDeclaredConstructor(Comms.class);
      make.setAccessible(true);
      Groups groups = new Groups((Groups.Host)make.newInstance(c), dir.resolve("groups.json"));
      Class<?> chatHost = Class.forName("dev.ossphone.comms.Comms$GroupChatHost");
      var makeChat = chatHost.getDeclaredConstructor(Comms.class);
      makeChat.setAccessible(true);
      set(c, "groups", groups);
      set(c, "groupChat", new GroupChat((GroupChat.Host)makeChat.newInstance(c), dir.resolve("groupchat.json")));
      set(c, "store", store);
      Groups.Group g = groups.create("นักขุดเพชร", List.of(ada, bob));
      g.members.forEach(m -> m.in = true);
      UUID room = c.groupRoom(g);
      long t = System.currentTimeMillis() - 600_000L;
      String[][] said = {{"a", "ใครอยู่บ้าง ไปลงเหมืองกัน"}, {"a", "เจอถ้ำใหญ่มากแถวบ้าน"}, {"b", "On my way, wait for me at the portal please!"}, {"m", "เอาคบไฟไปด้วยนะ"}, {"b", "👍"}};
      CommsStore.Message first = null;
      for (int i = 0; i < said.length; i++) {
         if (said[i][0].equals("m")) {
            CommsStore.Message m = store.addAnswer(room, said[i][1], CommsStore.Quote.to(first));
            m.at = t + i * 1000;
            store.sentTo(room, m.id, 2);
            store.arrived(room, m.id, ada.toString());
         } else {
            CommsStore.Message m = new CommsStore.Message();
            m.id = "00112233445566a" + i;
            m.from = (said[i][0].equals("a") ? ada : bob).toString();
            m.text = said[i][1];
            m.at = t + i * 1000;
            store.addToRoom(room, m);
            first = first == null ? m : first;
         }
      }

      CommsStore.Message re = new CommsStore.Message();
      re.id = "00112233445566ff";
      re.from = ada.toString();
      re.text = "มีแล้ว 3 สแตก";
      re.at = t + 9000;
      re.re = CommsStore.Quote.of(store.messages(room).get(3).id, true, me.toString(), "เอาคบไฟไปด้วยนะ");
      store.addToRoom(room, re);
      store.markInRoom(room, first.id, ada.toString(), bob.toString(), me.toString(), "🔥", t);
      store.markInRoom(room, first.id, ada.toString(), me.toString(), me.toString(), "🔥", t);
      store.addTheirs(ada, "aa112233445566ff", "see you tomorrow", t, null, null);
      Field ty = Comms.class.getDeclaredField("typing");
      ty.setAccessible(true);
      ((Typing)ty.get(c)).heard(room, bob, true, System.currentTimeMillis());
      PhoneOS os = Offline.phone();
      os.openApp("messages");
      Offline.shot(os, out, "list");
      dev.ossphone.os.apps.MessagesApp.openThread(room);
      Offline.shot(os, out, "group");
      Object app = Offline.app(os);
      var answer = app.getClass().getDeclaredMethod("answer", CommsStore.Quote.class);
      answer.setAccessible(true);
      answer.invoke(app, CommsStore.Quote.to(first));
      os.typed("กำลังไป รอแป๊บ");
      Offline.shot(os, out, "answer");
      // A new one comes: a strip of how it moves.
      CommsStore.Message n = new CommsStore.Message();
      n.id = "00112233445566ee";
      n.from = bob.toString();
      n.text = "มาถึงแล้ว!";
      n.at = System.currentTimeMillis();
      store.addToRoom(room, n);
      Offline.save(Offline.film(os, 7, 0.05).getSubimage(0, 250, 7 * 256, 240), out, "film");
      dev.ossphone.os.apps.MessagesApp.openThread(ada);
      Offline.shot(os, out, "friend");
      System.exit(0);
   }
}
