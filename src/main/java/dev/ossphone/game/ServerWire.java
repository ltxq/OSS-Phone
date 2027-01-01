package dev.ossphone.game;

import dev.ossphone.comms.ServerLine;
import dev.ossphone.mc.Mc;
import java.util.function.Consumer;
//? if >=1.21 {
import java.util.function.Supplier;
//?}
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
//? if >=1.21 {
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
//?} else {
/*import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
*///?}
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
//? if >=1.21 {
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
//?}
import net.minecraft.resources.Identifier;

/** The channel of OSS Link, a mod or plugin that a server may have. Without it none of this does anything. */
public final class ServerWire {
   //? if >=1.21 {
   private static final CustomPacketPayload.Type<CustomPacketPayload> TYPE = new CustomPacketPayload.Type<>(Mc.id(ServerLine.CHANNEL));

   /** OSS Link in the same game (a world opened to friends) has a class like this one: both take whatever gives bytes. */
   private record Bytes(byte[] data) implements CustomPacketPayload, Supplier<byte[]> {
      @Override
      public byte[] get() {
         return this.data;
      }

      @Override
      public Type<CustomPacketPayload> type() {
         return TYPE;
      }
   }

   private static final StreamCodec<FriendlyByteBuf, CustomPacketPayload> CODEC = new StreamCodec<>() {
      @Override
      public CustomPacketPayload decode(FriendlyByteBuf buf) {
         byte[] b = new byte[buf.readableBytes()];
         buf.readBytes(b);
         return new Bytes(b);
      }

      @Override
      public void encode(FriendlyByteBuf buf, CustomPacketPayload p) {
         buf.writeBytes((byte[])((Supplier<?>)p).get());
      }
   };
   //?} else {
   /*private static final Identifier TYPE = Mc.id(ServerLine.CHANNEL);
   *///?}

   private ServerWire() {
   }

   /** Once, when the game starts. */
   public static void register(Consumer<byte[]> came, Runnable joined) {
      //? if >=1.21 {
      register(Mc.packetsToServer());
      register(Mc.packetsToClient());
      ClientPlayNetworking.registerGlobalReceiver(TYPE, (p, context) -> came.accept((byte[])((Supplier<?>)p).get()));
      //?} else {
      /*ClientPlayNetworking.registerGlobalReceiver(TYPE, (mc, handler, buf, sender) -> {
         byte[] b = new byte[buf.readableBytes()];
         buf.readBytes(b);
         // As later versions do it.
         mc.execute(() -> came.accept(b));
      });
      *///?}
      ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> joined.run());
   }

   //? if >=1.21 {
   private static void register(PayloadTypeRegistry<RegistryFriendlyByteBuf> kind) {
      try {
         kind.register(TYPE, CODEC);
      } catch (IllegalArgumentException e) {
         // OSS Link is in this game too and was first.
      }
   }
   //?}

   /** The server we are on has it. */
   public static boolean here(Minecraft mc) {
      return mc.player != null && mc.getConnection() != null && ClientPlayNetworking.canSend(TYPE);
   }

   /** The address by which we reach the server; null in a world of our own. */
   public static java.net.InetAddress address() {
      var c = Minecraft.getInstance().getConnection();
      return c != null && c.getConnection().getRemoteAddress() instanceof java.net.InetSocketAddress a ? a.getAddress() : null;
   }

   /** From any thread. */
   public static void send(byte[] frame) {
      try {
         //? if >=1.21 {
         ClientPlayNetworking.send(new Bytes(frame));
         //?} else {
         /*FriendlyByteBuf buf = PacketByteBufs.create();
         buf.writeBytes(frame);
         ClientPlayNetworking.send(TYPE, buf);
         *///?}
      } catch (IllegalStateException e) {
         // Just left the server.
      }
   }
}
