package dev.ossphone.render;

import dev.ossphone.air.Glimpse;
import dev.ossphone.cases.Dress;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.minecraft.resources.Identifier;

/** The screens that other players hold out, on the graphics card. Render thread. */
final class OtherScreens {
   private static final long KEPT_NANOS = 5_000_000_000L;

   private static final class One {
      CaseRender.Skin skin;
      long number = -1L;
      long seen;
   }

   private static final Map<UUID, One> ALL = new HashMap<>();

   private OtherScreens() {
   }

   /** The picture of that screen, or null if there is none yet. */
   static Identifier of(UUID who, Glimpse.Seen now) {
      long nanos = System.nanoTime();
      for (Iterator<Map.Entry<UUID, One>> i = ALL.entrySet().iterator(); i.hasNext(); ) {
         Map.Entry<UUID, One> e = i.next();
         if (!e.getKey().equals(who) && nanos - e.getValue().seen > KEPT_NANOS) {
            e.getValue().skin.drop();
            i.remove();
         }
      }

      if (now == null) {
         return null;
      }

      One o = ALL.computeIfAbsent(who, u -> new One());
      if (o.skin == null) {
         o.skin = new CaseRender.Skin("shown_" + who.toString().replace("-", ""));
      }

      o.seen = nanos;
      if (o.number != now.number()) {
         o.number = now.number();
         o.skin.put(new Dress.Sheet(now.w(), now.h(), now.levels()));
      }

      return o.skin.id;
   }
}
