package dev.ossphone.comms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Who is writing in which chat. It is said again and again while somebody writes, so that nobody seems to write for ever. Any thread. */
public final class Typing {
   static final long SAY_MS = 3_000L;
   static final long STAYS_MS = 7_000L;
   private static final int MOST = 64;

   private record Who(UUID chat, UUID who) {
   }

   private final Map<Who, Long> until = new HashMap<>();
   private UUID mine;
   private long saidAt;

   /** Something was written, or ({@code on} false) taken away or sent. True if the others have to be told now. */
   synchronized boolean write(UUID chat, boolean on, long now) {
      if (!on) {
         boolean told = chat.equals(this.mine);
         this.mine = null;
         return told;
      }

      if (chat.equals(this.mine) && now - this.saidAt < SAY_MS) {
         return false;
      }

      this.mine = chat;
      this.saidAt = now;
      return true;
   }

   synchronized void heard(UUID chat, UUID who, boolean on, long now) {
      Who w = new Who(chat, who);
      if (!on) {
         this.until.remove(w);
      } else if (this.until.size() < MOST || this.until.containsKey(w)) {
         this.until.put(w, now + STAYS_MS);
      }
   }

   public synchronized List<UUID> in(UUID chat, long now) {
      List<UUID> all = new ArrayList<>();
      for (Iterator<Map.Entry<Who, Long>> i = this.until.entrySet().iterator(); i.hasNext();) {
         Map.Entry<Who, Long> e = i.next();
         if (e.getValue() <= now) {
            i.remove();
         } else if (e.getKey().chat.equals(chat)) {
            all.add(e.getKey().who);
         }
      }

      return all;
   }
}
