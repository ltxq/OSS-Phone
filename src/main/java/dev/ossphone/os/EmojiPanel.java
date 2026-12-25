package dev.ossphone.os;

import dev.ossphone.OssConfig;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.util.List;
import java.util.function.Consumer;

/** The emoji to choose from, where a phone has its keyboard. */
public final class EmojiPanel {
   public static final float HEIGHT = 372.0F;
   private static final int COLS = 8;
   private static final String[] TABS = {"🕘", "😀", "👋", "🐶", "🍔", "⚽", "🚗", "💡", "❤️"};
   private static final List<List<String>> SETS = List.of(
      list("😀 😃 😄 😁 😆 😅 😂 🤣 🥲 😊 😇 🙂 🙃 😉 😌 😍 🥰 😘 😗 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🤫 🤔 🤐 🤨 😐 😑 😶 😏 😒 🙄 😬 😴 😪 🤤 😷 🤒 🤕 🤢 🤮 🤧 🥵 🥶 🥴 😵 🤯 🤠 🥳 😎 🤓 🧐 😕 😟 🙁 😮 😯 😲 😳 🥺 😦 😨 😰 😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 🥱 😤 😡 😠 🤬 😈 👿 💀 💩 🤡 👹 👻 👽 👾 🤖 😺 😸 😹 😻 😼 🙀 😿"),
      list("👋 🤚 🖐️ ✋ 🖖 👌 🤌 🤏 ✌️ 🤞 🤟 🤘 🤙 👈 👉 👆 👇 ☝️ 👍 👎 ✊ 👊 🤛 🤜 👏 🙌 👐 🤲 🤝 🙏 ✍️ 💅 🤳 💪 👀 🧠 👅 👄 👶 🧒 👦 👧 🧑 👨 👩 🧓 👮 🥷 👷 🤴 👸 🧙 🧚 🧛 🧟 🙅 🙆 🙋 🤦 🤷 🏃 💃 🕺 👫 👑"),
      list("🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🙈 🙉 🙊 🐔 🐧 🐦 🐤 🦆 🦅 🦉 🦇 🐺 🐗 🐴 🦄 🐝 🐛 🦋 🐌 🐞 🐜 🕷️ 🦂 🐢 🐍 🦎 🐙 🦑 🦀 🐠 🐟 🐬 🐳 🦈 🐊 🐘 🐪 🐄 🐖 🐑 🐐 🌵 🌲 🌳 🌴 🌱 🍀 🍄 🌷 🌹 🌻 🌸 🌍 🌙 ⭐ 🌟 ☀️ ⛅ 🌧️ ⛈️ ❄️ 🔥 💧 🌊 🌈"),
      list("🍏 🍎 🍐 🍊 🍋 🍌 🍉 🍇 🍓 🍒 🍑 🥭 🍍 🥥 🥝 🍅 🥑 🥦 🌶️ 🌽 🥕 🥔 🍞 🥐 🧀 🥚 🍳 🥞 🥓 🍗 🍖 🍔 🍟 🍕 🌭 🌮 🌯 🥗 🍝 🍜 🍲 🍛 🍣 🍱 🍤 🍚 🍙 🍦 🍩 🍪 🎂 🍰 🍫 🍬 🍭 🍿 🥛 ☕ 🍵 🧋 🥤 🍺 🍻 🥂"),
      list("⚽ 🏀 🏈 ⚾ 🎾 🏐 🎱 🏓 🏸 🥊 🎣 🎿 🛹 🏹 🏆 🥇 🥈 🥉 🎮 🕹️ 🎲 🧩 ♟️ 🎯 🎳 🎨 🎬 🎤 🎧 🎵 🎶 🎸 🎹 🥁 🎺 🎻 🎉 🎊 🎁 🎈 🎃 🎄 🎆"),
      list("🚗 🚕 🚌 🚓 🚑 🚒 🚜 🏍️ 🚲 🚂 🚆 ✈️ 🚀 🛸 🚁 ⛵ 🚤 ⚓ 🏠 🏡 🏢 🏰 🏯 ⛺ 🌋 🗻 🏝️ 🏜️ 🌅 🌃 🗺️ 🧭 🚦 🚧"),
      list("💡 🔦 🕯️ 📱 💻 ⌨️ 📷 📹 📺 ⏰ ⌛ 🔋 🔌 💰 💎 ⛏️ 🪓 🔨 🔧 ⚒️ ⚔️ 🗡️ 🛡️ 🏹 💣 🧨 🧪 🔮 📦 📬 ✉️ 📖 📝 📌 📎 ✂️ 🔑 🔒 🔓 🚪 🛏️ 🧱 🪵 🪨 🧲 🪣 🧹"),
      list("❤️ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 💕 💞 💓 💗 💖 💘 💯 💢 💥 💫 💦 💨 💤 💬 💭 ✅ ❌ ❓ ❗ ⚠️ 🚫 ⭕ ➕ ➖ ♻️ 🔴 🟠 🟡 🟢 🔵 🟣 ⚫ ⚪ 🏁 🚩 🏴‍☠️ 🇹🇭")
   );
   private int tab = 1;
   private float scroll;

   private static List<String> list(String s) {
      return List.of(s.split(" "));
   }

   private List<String> shown() {
      return this.tab == 0 ? OssConfig.get().recentEmoji() : SETS.get(this.tab - 1);
   }

   public void opened() {
      this.scroll = 0.0F;
      this.tab = OssConfig.get().recentEmoji().isEmpty() ? 1 : 0;
   }

   public void scroll(double amount) {
      this.scroll -= (float)amount * 60.0F;
   }

   private float listTop;

   /** Which of them is under the mouse. */
   public int hover(float mx, float my) {
      float cell = (PhoneOS.W - 20.0F) / COLS;
      int column = (int)Math.floor((mx - 10.0F) / cell);
      return my < this.listTop || column < 0 || column >= COLS ? 0 : 1 + (int)Math.floor((my - this.listTop + this.scroll) / cell) * COLS + column;
   }

   public void render(Graphics2D g, PhoneOS os, Hits hits, float mx, float my, float top, Consumer<String> pick) {
      g.setColor(Ui.shade(0xFFEEEFF3, 0xFF1C1C1E));
      g.fillRect(0, (int)top, PhoneOS.W, PhoneOS.H - (int)top);
      // Nothing under the panel is hit through its gaps.
      hits.add(0.0F, top, PhoneOS.W, PhoneOS.H - top, () -> {
      });
      float tw = PhoneOS.W / (float)TABS.length;
      Font small = os.fonts.regular(24.0F);
      for (int i = 0; i < TABS.length; i++) {
         if (i == this.tab) {
            g.setColor(Ui.shade(0xFFD2D4DC, 0xFF48484C));
            g.fill(Ui.round(i * tw + 5.0F, top + 6.0F, tw - 10.0F, 44.0F, 14.0F));
         }

         Ui.center(g, small, Ui.SECONDARY, TABS[i], (i + 0.5F) * tw, top + 37.0F);
         int index = i;
         hits.add(i * tw, top, tw, 54.0F, () -> {
            this.tab = index;
            this.scroll = 0.0F;
         });
      }

      float listTop = top + 58.0F;
      this.listTop = listTop;
      float listEnd = PhoneOS.HOME_BAR_ZONE - 4.0F;
      float cell = (PhoneOS.W - 20.0F) / COLS;
      List<String> all = this.shown();
      float height = (all.size() + COLS - 1) / COLS * cell;
      this.scroll = Math.max(0.0F, Math.min(this.scroll, height - (listEnd - listTop)));
      java.awt.Shape clip = g.getClip();
      g.clip(new java.awt.geom.Rectangle2D.Float(0.0F, listTop, PhoneOS.W, listEnd - listTop));
      Font big = os.fonts.regular(36.0F);
      for (int i = 0; i < all.size(); i++) {
         float x = 10.0F + i % COLS * cell;
         float y = listTop - this.scroll + i / COLS * cell;
         if (y > listEnd || y + cell < listTop) {
            continue;
         }

         if (mx >= x && mx < x + cell && my >= Math.max(y, listTop) && my < y + cell) {
            g.setColor(Ui.shade(0xFFDADCE4, 0xFF3A3A3E));
            g.fill(Ui.round(x + 2.0F, y + 2.0F, cell - 4.0F, cell - 4.0F, 14.0F));
         }

         String e = all.get(i);
         Ui.center(g, big, Ui.LABEL, e, x + cell * 0.5F, y + cell * 0.5F + 13.0F);
         float hitY = Math.max(y, listTop);
         hits.add(x, hitY, cell, Math.min(y + cell, listEnd) - hitY, () -> {
            OssConfig.get().usedEmoji(e);
            pick.accept(e);
         });
      }

      g.setClip(clip);
      if (all.isEmpty()) {
         Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "The ones you use show up here.", PhoneOS.W * 0.5F, listTop + 110.0F);
      }
   }
}
