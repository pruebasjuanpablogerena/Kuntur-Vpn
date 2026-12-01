package com.kuntur.proxy;

import java.io.ByteArrayOutputStream;
import java.io.BufferedInputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Proxy HTTP/HTTPS (CONNECT) y SOCKS5 en un solo puerto, para compartir la salida de la VPN
 * con otros dispositivos (zona Wi-Fi del teléfono o del PC).
 *
 * Seguridad:
 *  - Solo escucha en las direcciones indicadas (la de la zona Wi-Fi), nunca en 0.0.0.0.
 *  - Falla cerrado: si {@link Policy#egressAllowed()} dice que no hay VPN, NO abre conexiones.
 *    Así nunca se comparte la red del operador por error.
 *  - No deja alcanzar loopback, redes privadas ni link-local (evita usar el teléfono como puente
 *    hacia tu propia red o hacia servicios locales).
 *  - Límite de conexiones simultáneas, tiempos de espera y usuario/contraseña opcionales.
 *  - Los nombres se resuelven aquí, dentro de la VPN: no hay fuga de DNS de los clientes.
 */
public final class ProxyServer implements Closeable {

    /** Decisiones que toma la app. */
    public interface Policy {
        /** ¿Hay VPN activa? Se consulta antes de cada conexión nueva. */
        boolean egressAllowed();

        /** ¿Se permite este destino? (lista de anuncios, etc.). */
        boolean hostAllowed(String host);
    }

    public static final class Config {
        public final List<String> bindAddresses;
        public final int port;
        public final String username;   // null = sin contraseña
        public final String password;
        public int maxConnections = 256;
        public int connectTimeoutMs = 12_000;
        public int handshakeTimeoutMs = 15_000;
        public int idleTimeoutMs = 300_000;
        public boolean allowPrivateTargets = false;

        public Config(List<String> bindAddresses, int port, String username, String password) {
            this.bindAddresses = new ArrayList<>(bindAddresses);
            this.port = port;
            this.username = username;
            this.password = password;
        }
    }

    public static final class Stats {
        public final int activeConnections;
        public final long totalConnections;
        public final long blocked;
        public final long refusedNoVpn;
        public final long refusedOther;
        public final long bytesUp;
        public final long bytesDown;
        /** Dispositivos distintos que usaron el proxy en los últimos 2 minutos. */
        public final int devices;

        Stats(int a, long t, long b, long r, long o, long up, long down, int devices) {
            activeConnections = a; totalConnections = t; blocked = b; refusedNoVpn = r;
            refusedOther = o; bytesUp = up; bytesDown = down; this.devices = devices;
        }
    }

    public interface Listener {
        void onBlocked(String host);
    }

    private final Config cfg;
    private final Policy policy;
    private volatile Listener listener;
    private final ExecutorService pool = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "kuntur-proxy");
        t.setDaemon(true);
        return t;
    });
    private final List<ServerSocket> servers = new ArrayList<>();
    private volatile boolean running;

    private final AtomicInteger active = new AtomicInteger();
    private final AtomicLong total = new AtomicLong();
    private final AtomicLong blocked = new AtomicLong();
    private final AtomicLong refusedNoVpn = new AtomicLong();
    private final AtomicLong refusedOther = new AtomicLong();
    private final AtomicLong bytesUp = new AtomicLong();
    private final AtomicLong bytesDown = new AtomicLong();
    private final ConcurrentHashMap<String, Long> clients = new ConcurrentHashMap<>();

    public ProxyServer(Config cfg, Policy policy) {
        this.cfg = cfg;
        this.policy = policy;
    }

    public void setListener(Listener l) { this.listener = l; }

    /** Abre los puertos. Falla si no se pudo abrir ninguno. */
    public synchronized void start() throws IOException {
        if (running) return;
        IOException last = null;
        for (String addr : cfg.bindAddresses) {
            try {
                ServerSocket ss = new ServerSocket();
                ss.setReuseAddress(true);
                ss.bind(new InetSocketAddress(InetAddress.getByName(addr), cfg.port), 64);
                servers.add(ss);
            } catch (IOException e) {
                last = e;
            }
        }
        if (servers.isEmpty()) {
            throw last != null ? last : new IOException("No hay direcciones donde escuchar");
        }
        running = true;
        for (ServerSocket ss : servers) {
            Thread t = new Thread(() -> acceptLoop(ss), "kuntur-proxy-accept");
            t.setDaemon(true);
            t.start();
        }
    }

    public boolean isRunning() { return running; }

    /** Puerto real (útil cuando se pidió el 0). */
    public int boundPort() { return servers.isEmpty() ? -1 : servers.get(0).getLocalPort(); }

    public Stats stats() {
        long now = System.currentTimeMillis();
        clients.values().removeIf(t -> now - t > 120_000);
        return new Stats(active.get(), total.get(), blocked.get(), refusedNoVpn.get(),
                refusedOther.get(), bytesUp.get(), bytesDown.get(), clients.size());
    }

    @Override
    public synchronized void close() {
        running = false;
        for (ServerSocket ss : servers) {
            try { ss.close(); } catch (IOException ignored) { }
        }
        servers.clear();
        pool.shutdownNow();
    }

    // ------------------------------------------------------------------ aceptar

    private void acceptLoop(ServerSocket ss) {
        while (running) {
            Socket c;
            try {
                c = ss.accept();
            } catch (IOException e) {
                return;
            }
            if (active.get() >= cfg.maxConnections) {
                refusedOther.incrementAndGet();
                closeQuietly(c);
                continue;
            }
            active.incrementAndGet();
            total.incrementAndGet();
            clients.put(c.getInetAddress().getHostAddress(), System.currentTimeMillis());
            try {
                pool.execute(() -> {
                    try {
                        handle(c);
                    } catch (Exception ignored) {
                    } finally {
                        closeQuietly(c);
                        active.decrementAndGet();
                    }
                });
            } catch (RuntimeException e) { // pool cerrado
                active.decrementAndGet();
                closeQuietly(c);
            }
        }
    }

    private void handle(Socket c) throws IOException {
        c.setTcpNoDelay(true);
        c.setSoTimeout(cfg.handshakeTimeoutMs);
        InputStream in = new BufferedInputStream(c.getInputStream(), 16384);
        OutputStream out = c.getOutputStream();
        in.mark(1);
        int first = in.read();
        if (first < 0) return;
        in.reset();
        if (first == 0x05) socks5(c, in, out); else http(c, in, out);
    }

    // ------------------------------------------------------------------ destino

    private static final class Refusal extends Exception {
        final int kind; // 1 sin VPN, 2 bloqueado, 3 no permitido, 4 no se pudo conectar
        Refusal(int kind, String m) { super(m); this.kind = kind; }
    }

    private Socket openUpstream(String host, int port) throws Refusal {
        if (!policy.egressAllowed()) {
            refusedNoVpn.incrementAndGet();
            throw new Refusal(1, "sin VPN");
        }
        if (port < 1 || port > 65535 || port == 25) {
            refusedOther.incrementAndGet();
            throw new Refusal(3, "puerto no permitido");
        }
        String h = host.toLowerCase(Locale.ROOT);
        if (h.endsWith(".")) h = h.substring(0, h.length() - 1);
        if (h.isEmpty() || h.length() > 253) throw new Refusal(3, "nombre inválido");
        if (!policy.hostAllowed(h)) {
            blocked.incrementAndGet();
            Listener l = listener;
            if (l != null) l.onBlocked(h);
            throw new Refusal(2, "bloqueado");
        }
        InetAddress[] addrs;
        try {
            addrs = InetAddress.getAllByName(h);
        } catch (IOException e) {
            throw new Refusal(4, "no se resolvió el nombre");
        }
        Refusal lastErr = new Refusal(4, "sin respuesta");
        boolean anyAllowed = false;
        for (InetAddress a : addrs) {
            if (!cfg.allowPrivateTargets && isForbidden(a)) continue;
            anyAllowed = true;
            if (!policy.egressAllowed()) { // la VPN pudo caerse mientras se resolvía
                refusedNoVpn.incrementAndGet();
                throw new Refusal(1, "sin VPN");
            }
            Socket s = new Socket();
            try {
                s.connect(new InetSocketAddress(a, port), cfg.connectTimeoutMs);
                s.setTcpNoDelay(true);
                return s;
            } catch (IOException e) {
                closeQuietly(s);
                lastErr = new Refusal(4, "no se pudo conectar");
            }
        }
        if (!anyAllowed) {
            refusedOther.incrementAndGet();
            throw new Refusal(3, "destino no permitido");
        }
        throw lastErr;
    }

    /** Loopback, redes privadas, link-local, CGNAT, multicast y direcciones locales. */
    static boolean isForbidden(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress()
                || a.isSiteLocalAddress() || a.isMulticastAddress()) return true;
        byte[] b = a.getAddress();
        if (a instanceof Inet4Address) {
            int b0 = b[0] & 0xFF, b1 = b[1] & 0xFF;
            if (b0 == 100 && b1 >= 64 && b1 <= 127) return true; // 100.64.0.0/10
            if (b0 == 0) return true;
        } else if (a instanceof Inet6Address) {
            if ((b[0] & 0xFE) == 0xFC) return true; // fc00::/7
        }
        return false;
    }

    // ------------------------------------------------------------------ SOCKS5

    private void socks5(Socket c, InputStream in, OutputStream out) throws IOException {
        in.read(); // versión
        int n = in.read();
        if (n <= 0) return;
        byte[] methods = readFully(in, n);
        boolean needAuth = cfg.username != null;
        int want = needAuth ? 0x02 : 0x00;
        boolean ok = false;
        for (byte m : methods) if ((m & 0xFF) == want) ok = true;
        if (!ok) { out.write(new byte[]{5, (byte) 0xFF}); out.flush(); return; }
        out.write(new byte[]{5, (byte) want});
        out.flush();

        if (needAuth) {
            in.read(); // subversión
            int ul = in.read();
            byte[] u = readFully(in, ul);
            int pl = in.read();
            byte[] p = readFully(in, pl);
            boolean good = constantEquals(u, cfg.username.getBytes(StandardCharsets.UTF_8))
                    & constantEquals(p, cfg.password.getBytes(StandardCharsets.UTF_8));
            out.write(new byte[]{1, (byte) (good ? 0 : 1)});
            out.flush();
            if (!good) { refusedOther.incrementAndGet(); return; }
        }

        in.read(); // versión
        int cmd = in.read();
        in.read(); // reservado
        int atyp = in.read();
        String host;
        if (atyp == 1) {
            host = InetAddress.getByAddress(readFully(in, 4)).getHostAddress();
        } else if (atyp == 3) {
            int len = in.read();
            if (len <= 0) return;
            host = new String(readFully(in, len), StandardCharsets.US_ASCII);
        } else if (atyp == 4) {
            host = InetAddress.getByAddress(readFully(in, 16)).getHostAddress();
        } else {
            socksReply(out, 8);
            return;
        }
        int port = (in.read() << 8) | in.read();
        if (cmd != 1) { socksReply(out, 7); return; }

        Socket up;
        try {
            up = openUpstream(host, port);
        } catch (Refusal r) {
            socksReply(out, r.kind == 1 ? 3 : r.kind == 2 || r.kind == 3 ? 2 : 4);
            return;
        }
        try {
            socksReply(out, 0);
            pipe(c, in, out, up);
        } finally {
            closeQuietly(up);
        }
    }

    private static void socksReply(OutputStream out, int code) throws IOException {
        out.write(new byte[]{5, (byte) code, 0, 1, 0, 0, 0, 0, 0, 0});
        out.flush();
    }

    // ------------------------------------------------------------------ HTTP

    private void http(Socket c, InputStream in, OutputStream out) throws IOException {
        byte[] head = readHead(in);
        if (head == null) { httpError(out, 400, "Solicitud no válida"); return; }
        String text = new String(head, StandardCharsets.ISO_8859_1);
        String[] lines = text.split("\r\n");
        String[] rl = lines[0].split(" ");
        if (rl.length != 3) { httpError(out, 400, "Solicitud no válida"); return; }
        String method = rl[0], target = rl[1], version = rl[2];

        if (cfg.username != null && !authorized(lines)) {
            refusedOther.incrementAndGet();
            out.write(("HTTP/1.1 407 Proxy Authentication Required\r\n"
                    + "Proxy-Authenticate: Basic realm=\"Kuntur\"\r\n"
                    + "Content-Length: 0\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
            out.flush();
            return;
        }

        if (method.equalsIgnoreCase("CONNECT")) {
            String host;
            int port = 443;
            int idx = target.lastIndexOf(':');
            if (target.startsWith("[")) {
                int end = target.indexOf(']');
                if (end < 0) { httpError(out, 400, "Destino no válido"); return; }
                host = target.substring(1, end);
                if (target.length() > end + 2) port = parsePort(target.substring(end + 2));
            } else if (idx > 0) {
                host = target.substring(0, idx);
                port = parsePort(target.substring(idx + 1));
            } else {
                host = target;
            }
            Socket up;
            try {
                up = openUpstream(host, port);
            } catch (Refusal r) {
                httpRefusal(out, r);
                return;
            }
            try {
                out.write("HTTP/1.1 200 Connection Established\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));
                out.flush();
                pipe(c, in, out, up);
            } finally {
                closeQuietly(up);
            }
            return;
        }

        // Petición directa al proxy (no a otro sitio): página de estado y configuración automática
        if (target.startsWith("/")) {
            serveInfo(c, out, target);
            return;
        }

        // HTTP normal: el cliente manda la URL completa
        String lower = target.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://")) { httpError(out, 400, "Solo se admite http:// o CONNECT"); return; }
        String rest = target.substring(7);
        int slash = rest.indexOf('/');
        String hostPort = slash >= 0 ? rest.substring(0, slash) : rest;
        String path = slash >= 0 ? rest.substring(slash) : "/";
        if (hostPort.contains("@")) hostPort = hostPort.substring(hostPort.lastIndexOf('@') + 1);
        String host = hostPort;
        int port = 80;
        int colon = hostPort.lastIndexOf(':');
        if (hostPort.startsWith("[")) {
            int end = hostPort.indexOf(']');
            if (end < 0) { httpError(out, 400, "Destino no válido"); return; }
            host = hostPort.substring(1, end);
            if (hostPort.length() > end + 2) port = parsePort(hostPort.substring(end + 2));
        } else if (colon > 0) {
            host = hostPort.substring(0, colon);
            port = parsePort(hostPort.substring(colon + 1));
        }

        Socket up;
        try {
            up = openUpstream(host, port);
        } catch (Refusal r) {
            httpRefusal(out, r);
            return;
        }
        try {
            StringBuilder req = new StringBuilder();
            req.append(method).append(' ').append(path).append(' ').append(version).append("\r\n");
            boolean hasHost = false;
            for (int i = 1; i < lines.length; i++) {
                String l = lines[i];
                if (l.isEmpty()) continue;
                String name = l.substring(0, Math.max(0, l.indexOf(':'))).toLowerCase(Locale.ROOT);
                if (name.equals("proxy-connection") || name.equals("proxy-authorization")
                        || name.equals("connection") || name.equals("keep-alive")) continue;
                if (name.equals("host")) hasHost = true;
                req.append(l).append("\r\n");
            }
            if (!hasHost) req.append("Host: ").append(hostPort).append("\r\n");
            req.append("Connection: close\r\n\r\n");
            OutputStream upOut = up.getOutputStream();
            upOut.write(req.toString().getBytes(StandardCharsets.ISO_8859_1));
            upOut.flush();
            pipe(c, in, out, up);
        } finally {
            closeQuietly(up);
        }
    }

    /** "/" = página de estado; "/proxy.pac" = configuración automática del proxy. */
    private void serveInfo(Socket c, OutputStream out, String target) throws IOException {
        String path = target.contains("?") ? target.substring(0, target.indexOf('?')) : target;
        String ip = c.getLocalAddress().getHostAddress();
        int port = c.getLocalPort();
        String body;
        String type;
        if (path.equals("/proxy.pac")) {
            // Sin "DIRECT": si el proxy no responde, el dispositivo no sale por otra red.
            body = "function FindProxyForURL(url, host) { return \"PROXY " + ip + ":" + port + "\"; }\n";
            type = "application/x-ns-proxy-autoconfig";
        } else if (path.equals("/")) {
            boolean vpn = policy.egressAllowed();
            body = "<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width\">"
                    + "<title>Kuntur</title></head><body style=\"font-family:sans-serif;padding:24px\">"
                    + "<h2>Kuntur está activo</h2>"
                    + "<p>La red llega al teléfono. VPN: <b>" + (vpn ? "activa" : "SIN CONEXIÓN") + "</b>.</p>"
                    + "<p>Configura el proxy de este dispositivo: <b>" + ip + "</b> puerto <b>" + port + "</b><br>"
                    + "o usa la configuración automática: <b>http://" + ip + ":" + port + "/proxy.pac</b></p>"
                    + "</body></html>";
            type = "text/html; charset=utf-8";
        } else {
            httpError(out, 404, "Kuntur: página no encontrada.");
            return;
        }
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        out.write(("HTTP/1.1 200 OK\r\nContent-Type: " + type + "\r\nContent-Length: " + b.length
                + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
        out.write(b);
        out.flush();
    }

    private boolean authorized(String[] lines) {
        for (int i = 1; i < lines.length; i++) {
            String l = lines[i];
            if (l.toLowerCase(Locale.ROOT).startsWith("proxy-authorization:")) {
                String v = l.substring(l.indexOf(':') + 1).trim();
                if (v.regionMatches(true, 0, "Basic ", 0, 6)) {
                    try {
                        byte[] given = Base64.getDecoder().decode(v.substring(6).trim());
                        byte[] expected = (cfg.username + ":" + cfg.password).getBytes(StandardCharsets.UTF_8);
                        return constantEquals(given, expected);
                    } catch (IllegalArgumentException e) {
                        return false;
                    }
                }
            }
        }
        return false;
    }

    private void httpRefusal(OutputStream out, Refusal r) throws IOException {
        switch (r.kind) {
            case 1: httpError(out, 503, "Kuntur: la VPN no está activa. No se comparte internet sin VPN."); break;
            case 2: httpError(out, 403, "Kuntur: este sitio está bloqueado por tu lista de protección."); break;
            case 3: httpError(out, 403, "Kuntur: destino no permitido."); break;
            default: httpError(out, 502, "Kuntur: no se pudo conectar con el sitio."); break;
        }
    }

    private static void httpError(OutputStream out, int code, String msg) throws IOException {
        String reason = code == 400 ? "Bad Request" : code == 403 ? "Forbidden" : code == 404 ? "Not Found"
                : code == 502 ? "Bad Gateway" : "Service Unavailable";
        byte[] body = msg.getBytes(StandardCharsets.UTF_8);
        out.write(("HTTP/1.1 " + code + " " + reason + "\r\nContent-Type: text/plain; charset=utf-8\r\n"
                + "Content-Length: " + body.length + "\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.ISO_8859_1));
        out.write(body);
        out.flush();
    }

    private static int parsePort(String s) {
        try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return -1; }
    }

    /** Lee hasta CRLFCRLF (máx. 16 KB) byte a byte para no consumir el cuerpo. */
    private static byte[] readHead(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        int state = 0;
        while (bo.size() < 16384) {
            int b = in.read();
            if (b < 0) return null;
            bo.write(b);
            if (b == '\r' && (state == 0 || state == 2)) state++;
            else if (b == '\n' && (state == 1 || state == 3)) state++;
            else state = (b == '\r') ? 1 : 0;
            if (state == 4) {
                byte[] all = bo.toByteArray();
                return java.util.Arrays.copyOf(all, all.length - 4);
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ copiar datos

    private void pipe(Socket client, InputStream clientIn, OutputStream clientOut, Socket up) throws IOException {
        client.setSoTimeout(cfg.idleTimeoutMs);
        up.setSoTimeout(cfg.idleTimeoutMs);
        final InputStream upIn = up.getInputStream();
        final OutputStream upOut = up.getOutputStream();
        Thread down = new Thread(() -> {
            copy(upIn, clientOut, bytesDown);
            shutdownOutput(client);
        }, "kuntur-proxy-down");
        down.setDaemon(true);
        down.start();
        copy(clientIn, upOut, bytesUp);
        shutdownOutput(up);
        try {
            down.join(cfg.idleTimeoutMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void copy(InputStream in, OutputStream out, AtomicLong counter) {
        byte[] buf = new byte[16384];
        try {
            int n;
            while ((n = in.read(buf)) >= 0) {
                out.write(buf, 0, n);
                out.flush();
                counter.addAndGet(n);
            }
        } catch (SocketTimeoutException e) {
            // inactivo demasiado tiempo
        } catch (IOException e) {
            // el otro lado cerró
        }
    }

    private static void shutdownOutput(Socket s) {
        try { s.shutdownOutput(); } catch (IOException ignored) { }
    }

    private static byte[] readFully(InputStream in, int n) throws IOException {
        byte[] b = new byte[n];
        int off = 0;
        while (off < n) {
            int r = in.read(b, off, n - off);
            if (r < 0) throw new IOException("fin inesperado");
            off += r;
        }
        return b;
    }

    private static boolean constantEquals(byte[] a, byte[] b) {
        return MessageDigest.isEqual(a, b);
    }

    private static void closeQuietly(Socket s) {
        try { s.close(); } catch (IOException ignored) { }
    }
}
