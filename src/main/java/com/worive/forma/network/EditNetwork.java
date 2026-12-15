package com.worive.forma.network;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.INetHandler;
import net.minecraft.network.NetHandlerPlayServer;

import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import io.netty.buffer.ByteBuf;

/** Framing for the legacy Forge plugin channel, which caps client packets at 32766 bytes. */
public final class EditNetwork {

    public static final String CHANNEL = "forma-edit-2";
    public static final int OPEN = 0, BUILD = 1, STOP = 2, PROPERTIES = 3;
    public static final int READY = 4, RESULT = 5, PROGRESS = 6, SNAPSHOT = 7, ERROR = 8;
    public static final int VIEWS = 9;
    private static final int FRAGMENT = 24 * 1024;
    private static final int MAX_BYTES = 8 * 1024 * 1024;
    private static final long TRANSFER_TIMEOUT = TimeUnit.SECONDS.toNanos(10);
    private static SimpleNetworkWrapper channel;

    private EditNetwork() {}

    public static void register(BiConsumer<NetHandlerPlayServer, Frame> server) {
        channel = NetworkRegistry.INSTANCE.newSimpleChannel(CHANNEL);
        channel.registerMessage((message, context) -> {
            server.accept(context.getServerHandler(), message);
            return null;
        }, Frame.class, 0, Side.SERVER);
    }

    public static void registerClient(BiConsumer<INetHandler, Frame> client) {
        channel.registerMessage((message, context) -> {
            client.accept(context.netHandler, message);
            return null;
        }, Frame.class, 0, Side.CLIENT);
    }

    public static void sendToServer(int type, int session, int request, byte[] payload) {
        send(type, session, request, payload, channel::sendToServer);
    }

    public static void sendTo(EntityPlayerMP player, int type, int session, int request, byte[] payload) {
        send(type, session, request, payload, frame -> channel.sendTo(frame, player));
    }

    private static void send(int type, int session, int request, byte[] payload, Consumer<Frame> send) {
        for (int offset = 0;; offset += FRAGMENT) {
            int end = Math.min(offset + FRAGMENT, payload.length);
            send.accept(
                new Frame(type, session, request, payload.length, offset, Arrays.copyOfRange(payload, offset, end)));
            if (end == payload.length) return;
        }
    }

    @FunctionalInterface
    public interface Encode {

        void write(DataOutputStream out) throws IOException;
    }

    public static byte[] encode(Encode encode) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        encode.write(new DataOutputStream(new OutputStream() {

            @Override
            public void write(int value) throws IOException {
                reserve(1);
                buffer.write(value);
            }

            @Override
            public void write(byte[] values, int offset, int length) throws IOException {
                reserve(length);
                buffer.write(values, offset, length);
            }

            private void reserve(int length) throws IOException {
                if (length > MAX_BYTES - buffer.size())
                    throw new IOException("Edit exceeds the network transfer limit");
            }
        }));
        return buffer.toByteArray();
    }

    public static final class Frame implements IMessage {

        public int type;
        public int session;
        public int request;
        private int total;
        private int offset;
        private byte[] data;

        public Frame() {}

        private Frame(int type, int session, int request, int total, int offset, byte[] data) {
            this.type = type;
            this.session = session;
            this.request = request;
            this.total = total;
            this.offset = offset;
            this.data = data;
        }

        public boolean valid() {
            return data != null;
        }

        @Override
        public void fromBytes(ByteBuf buffer) {
            if (buffer.readableBytes() < 17 || buffer.readableBytes() > 17 + FRAGMENT) return;
            type = buffer.readUnsignedByte();
            session = buffer.readInt();
            request = buffer.readInt();
            total = buffer.readInt();
            offset = buffer.readInt();
            int length = buffer.readableBytes();
            if (total < 0 || total > MAX_BYTES
                || offset < 0
                || offset > total
                || offset % FRAGMENT != 0
                || length != Math.min(FRAGMENT, total - offset)
                || total > 0 && length == 0) return;
            data = new byte[length];
            buffer.readBytes(data);
        }

        @Override
        public void toBytes(ByteBuf buffer) {
            buffer.writeByte(type)
                .writeInt(session)
                .writeInt(request)
                .writeInt(total)
                .writeInt(offset)
                .writeBytes(data);
        }
    }

    /** One ordered transfer per connection. Call on the receiving game thread. */
    public static final class Transfer {

        private Frame first;
        private ByteArrayOutputStream bytes;
        private long started;

        public DataInputStream accept(Frame frame) {
            if (!frame.valid()) return null;
            expire();
            if (frame.offset == 0) {
                first = frame;
                bytes = new ByteArrayOutputStream();
                started = System.nanoTime();
            }
            if (first == null || first.session != frame.session
                || first.request != frame.request
                || first.type != frame.type
                || first.total != frame.total
                || bytes.size() != frame.offset) return null;
            bytes.write(frame.data, 0, frame.data.length);
            if (bytes.size() != frame.total) return null;
            byte[] data = frame.offset == 0 ? frame.data : bytes.toByteArray();
            first = null;
            bytes = null;
            return new DataInputStream(new ByteArrayInputStream(data));
        }

        public void expire() {
            if (first != null && System.nanoTime() - started >= TRANSFER_TIMEOUT) {
                first = null;
                bytes = null;
            }
        }
    }
}
