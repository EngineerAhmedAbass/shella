package com.shella.alwan;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * A tiny WebSocket relay for a room on the local Wi-Fi, run by the phone that made the room.
 * It does what the online broker does for a room: it keeps the last state message and sends it to every phone
 * that connects, and passes each new message to everyone else. Plain Java, so it can be tested off the phone.
 */
final class LanServer {
    static final int PORT = 47321;
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int MAX_MESSAGE = 1 << 20;
    private static LanServer current;

    private final ServerSocket server;
    private final List<Client> clients = new ArrayList<Client>();
    private String retained = "";
    private volatile boolean closed;

    private LanServer(ServerSocket server) {
        this.server = server;
    }

    /** Starts the relay (replacing any earlier one). Returns the port, or -1 if it could not listen. */
    static synchronized int start() {
        stop();
        try {
            ServerSocket s = new ServerSocket();
            s.setReuseAddress(true);
            s.bind(new InetSocketAddress(PORT));
            current = new LanServer(s);
            current.acceptLoop();
            return PORT;
        } catch (IOException e) {
            return -1;
        }
    }

    static synchronized void stop() {
        if (current != null) current.close();
        current = null;
    }

    static synchronized boolean running() {
        return current != null && !current.closed;
    }

    private void acceptLoop() {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                while (!closed) {
                    try {
                        final Socket s = server.accept();
                        new Thread(new Runnable() {
                            @Override
                            public void run() {
                                serve(s);
                            }
                        }).start();
                    } catch (IOException e) {
                        if (closed) return;
                    }
                }
            }
        }, "lan-accept");
        t.setDaemon(true);
        t.start();
    }

    private void close() {
        closed = true;
        try {
            server.close();
        } catch (IOException ignored) {
        }
        List<Client> all;
        synchronized (clients) {
            all = new ArrayList<Client>(clients);
            clients.clear();
        }
        for (Client c : all) c.close();
    }

    private void serve(Socket s) {
        Client c = null;
        try {
            s.setTcpNoDelay(true);
            s.setSoTimeout(0);
            InputStream in = s.getInputStream();
            OutputStream out = s.getOutputStream();
            if (!handshake(in, out)) {
                s.close();
                return;
            }
            c = new Client(s, out);
            String first;
            synchronized (clients) {
                clients.add(c);
                first = retained;
            }
            c.send(first); // the current room state ("" if there is none yet)
            while (!closed) {
                String msg = readMessage(in, c);
                if (msg == null) break;
                List<Client> others;
                synchronized (clients) {
                    retained = msg;
                    others = new ArrayList<Client>(clients);
                }
                for (Client o : others) if (o != c) o.send(msg);
            }
        } catch (IOException ignored) {
        } finally {
            if (c != null) {
                synchronized (clients) {
                    clients.remove(c);
                }
                c.close();
            } else {
                try {
                    s.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static boolean handshake(InputStream in, OutputStream out) throws IOException {
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        int b, state = 0;
        while (state < 4) {
            b = in.read();
            if (b < 0 || head.size() > 8192) return false;
            head.write(b);
            state = (b == '\r' && (state == 0 || state == 2)) || (b == '\n' && (state == 1 || state == 3)) ? state + 1 : (b == '\r' ? 1 : 0);
        }
        String key = null;
        for (String line : new String(head.toByteArray(), UTF8).split("\r\n")) {
            int i = line.indexOf(':');
            if (i > 0 && line.substring(0, i).trim().equalsIgnoreCase("Sec-WebSocket-Key")) key = line.substring(i + 1).trim();
        }
        if (key == null) {
            out.write("HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\n\r\n".getBytes(UTF8));
            return false;
        }
        String accept;
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-1");
            accept = base64(sha.digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(UTF8)));
        } catch (Exception e) {
            return false;
        }
        out.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: "
                + accept + "\r\n\r\n").getBytes(UTF8));
        out.flush();
        return true;
    }

    /** Reads one whole text message (joining fragments, answering pings). Returns null when the phone hangs up. */
    private static String readMessage(InputStream in, Client c) throws IOException {
        ByteArrayOutputStream msg = new ByteArrayOutputStream();
        while (true) {
            int b0 = in.read(), b1 = in.read();
            if (b0 < 0 || b1 < 0) return null;
            boolean fin = (b0 & 0x80) != 0;
            int op = b0 & 0x0f;
            long len = b1 & 0x7f;
            if (len == 126) len = (readByte(in) << 8) | readByte(in);
            else if (len == 127) {
                len = 0;
                for (int i = 0; i < 8; i++) len = (len << 8) | readByte(in);
            }
            if (len > MAX_MESSAGE || msg.size() + len > MAX_MESSAGE) return null;
            byte[] mask = new byte[4];
            boolean masked = (b1 & 0x80) != 0;
            if (masked) readFully(in, mask);
            byte[] data = new byte[(int) len];
            readFully(in, data);
            if (masked) for (int i = 0; i < data.length; i++) data[i] ^= mask[i & 3];
            if (op == 8) return null;
            if (op == 9) {
                c.frame(0x8A, data);
                continue;
            }
            if (op == 10) continue;
            msg.write(data);
            if (fin) return new String(msg.toByteArray(), UTF8);
        }
    }

    private static int readByte(InputStream in) throws IOException {
        int b = in.read();
        if (b < 0) throw new IOException("eof");
        return b;
    }

    private static void readFully(InputStream in, byte[] buf) throws IOException {
        int off = 0;
        while (off < buf.length) {
            int n = in.read(buf, off, buf.length - off);
            if (n < 0) throw new IOException("eof");
            off += n;
        }
    }

    private static String base64(byte[] d) {
        String a = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < d.length; i += 3) {
            int n = (d[i] & 0xff) << 16 | (i + 1 < d.length ? (d[i + 1] & 0xff) << 8 : 0) | (i + 2 < d.length ? d[i + 2] & 0xff : 0);
            sb.append(a.charAt(n >> 18 & 63)).append(a.charAt(n >> 12 & 63));
            sb.append(i + 1 < d.length ? a.charAt(n >> 6 & 63) : '=').append(i + 2 < d.length ? a.charAt(n & 63) : '=');
        }
        return sb.toString();
    }

    private static final class Client {
        private final Socket socket;
        private final OutputStream out;

        Client(Socket socket, OutputStream out) {
            this.socket = socket;
            this.out = out;
        }

        void send(String text) {
            frame(0x81, text.getBytes(UTF8));
        }

        synchronized void frame(int head, byte[] data) {
            try {
                out.write(head);
                if (data.length < 126) out.write(data.length);
                else if (data.length < 65536) {
                    out.write(126);
                    out.write(data.length >> 8);
                    out.write(data.length & 0xff);
                } else {
                    out.write(127);
                    for (int i = 7; i >= 0; i--) out.write(i >= 4 ? 0 : (data.length >> (8 * i)) & 0xff);
                }
                out.write(data);
                out.flush();
            } catch (IOException e) {
                close();
            }
        }

        void close() {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    /** For testing on a computer: java LanServer runs the relay until killed. */
    public static void main(String[] args) throws Exception {
        System.out.println("lan relay on port " + start());
        Thread.sleep(Long.MAX_VALUE);
    }
}
