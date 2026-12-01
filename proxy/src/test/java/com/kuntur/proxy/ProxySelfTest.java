package com.kuntur.proxy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Pruebas con sockets reales en loopback. Se ejecutan con JUnit (ProxyTest) o con main(). */
public final class ProxySelfTest {

    static void check(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    /** Servidor de eco: devuelve lo que recibe. */
    static ServerSocket echoServer() throws IOException {
        ServerSocket ss = new ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(() -> {
            while (!ss.isClosed()) {
                try {
                    Socket s = ss.accept();
                    new Thread(() -> {
                        try (Socket c = s) {
                            InputStream in = c.getInputStream();
                            OutputStream out = c.getOutputStream();
                            byte[] b = new byte[1024];
                            int n;
                            while ((n = in.read(b)) >= 0) { out.write(b, 0, n); out.flush(); }
                        } catch (IOException ignored) { }
                    }).start();
                } catch (IOException e) { return; }
            }
        });
        t.setDaemon(true);
        t.start();
        return ss;
    }

    /** Servidor HTTP mínimo que guarda la petición recibida. */
    static ServerSocket httpServer(AtomicReference<String> seen) throws IOException {
        ServerSocket ss = new ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(() -> {
            while (!ss.isClosed()) {
                try (Socket s = ss.accept()) {
                    InputStream in = s.getInputStream();
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    int state = 0;
                    while (true) {
                        int b = in.read();
                        if (b < 0) break;
                        bo.write(b);
                        if (b == '\r' && (state == 0 || state == 2)) state++;
                        else if (b == '\n' && (state == 1 || state == 3)) state++;
                        else state = b == '\r' ? 1 : 0;
                        if (state == 4) break;
                    }
                    seen.set(bo.toString("ISO-8859-1"));
                    String body = "hola desde el servidor";
                    s.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Length: " + body.length()
                            + "\r\nConnection: close\r\n\r\n" + body).getBytes(StandardCharsets.ISO_8859_1));
                } catch (IOException e) { return; }
            }
        });
        t.setDaemon(true);
        t.start();
        return ss;
    }

    static final class TestPolicy implements ProxyServer.Policy {
        volatile boolean vpn = true;
        volatile String blockedHost = "blocked.test";
        public boolean egressAllowed() { return vpn; }
        public boolean hostAllowed(String h) { return !h.equals(blockedHost); }
    }

    static ProxyServer start(TestPolicy p, String user, String pass, boolean allowPrivate) throws IOException {
        ProxyServer.Config c = new ProxyServer.Config(List.of("127.0.0.1"), 0, user, pass);
        c.allowPrivateTargets = allowPrivate;
        c.connectTimeoutMs = 2000;
        ProxyServer s = new ProxyServer(c, p);
        s.start();
        return s;
    }

    static byte[] readN(InputStream in, int n) throws IOException {
        byte[] b = new byte[n];
        int off = 0;
        while (off < n) {
            int r = in.read(b, off, n - off);
            if (r < 0) throw new IOException("EOF");
            off += r;
        }
        return b;
    }

    /** Lee una respuesta HTTP completa hasta que se cierra la conexión. */
    static String readAll(Socket s) throws IOException {
        s.setSoTimeout(4000);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[4096];
        int n;
        try {
            while ((n = s.getInputStream().read(b)) >= 0) bo.write(b, 0, n);
        } catch (java.net.SocketTimeoutException ignored) { }
        return bo.toString("UTF-8");
    }

    // SOCKS5 sin contraseña: devuelve el código de respuesta del CONNECT
    static int socksConnect(Socket s, String host, int port, byte[] methodsAndAuth) throws IOException {
        OutputStream out = s.getOutputStream();
        InputStream in = s.getInputStream();
        out.write(new byte[]{5, 1, 0});
        byte[] r = readN(in, 2);
        check(r[0] == 5 && r[1] == 0, "método sin auth aceptado");
        byte[] h = host.getBytes(StandardCharsets.US_ASCII);
        ByteArrayOutputStream req = new ByteArrayOutputStream();
        req.write(new byte[]{5, 1, 0, 3, (byte) h.length});
        req.write(h);
        req.write(new byte[]{(byte) (port >> 8), (byte) port});
        out.write(req.toByteArray());
        out.flush();
        byte[] rep = readN(in, 10);
        return rep[1];
    }

    public static void runAll() throws Exception {
        ServerSocket echo = echoServer();
        AtomicReference<String> seen = new AtomicReference<>();
        ServerSocket web = httpServer(seen);
        TestPolicy policy = new TestPolicy();

        // 1) SOCKS5 llega al destino y devuelve datos
        try (ProxyServer px = start(policy, null, null, true)) {
            try (Socket s = new Socket("127.0.0.1", px.boundPort())) {
                check(socksConnect(s, "127.0.0.1", echo.getLocalPort(), null) == 0, "SOCKS5 CONNECT ok");
                s.getOutputStream().write("hola".getBytes());
                check(new String(readN(s.getInputStream(), 4)).equals("hola"), "SOCKS5 eco");
            }
            // 2) HTTP CONNECT (HTTPS) llega al destino
            try (Socket s = new Socket("127.0.0.1", px.boundPort())) {
                String t = "127.0.0.1:" + echo.getLocalPort();
                s.getOutputStream().write(("CONNECT " + t + " HTTP/1.1\r\nHost: " + t + "\r\n\r\n").getBytes());
                String line = new String(readN(s.getInputStream(), 39)); // "HTTP/1.1 200 Connection Established\r\n\r\n"
                check(line.startsWith("HTTP/1.1 200"), "CONNECT 200: " + line);
                s.getOutputStream().write("mundo".getBytes());
                check(new String(readN(s.getInputStream(), 5)).equals("mundo"), "CONNECT eco");
            }
            // 3) HTTP normal: reescribe la petición y quita cabeceras de proxy
            try (Socket s = new Socket("127.0.0.1", px.boundPort())) {
                String url = "http://127.0.0.1:" + web.getLocalPort() + "/ruta?x=1";
                s.getOutputStream().write(("GET " + url + " HTTP/1.1\r\nHost: 127.0.0.1\r\n"
                        + "Proxy-Connection: keep-alive\r\nProxy-Authorization: Basic abc\r\nUser-Agent: t\r\n\r\n").getBytes());
                String resp = readAll(s);
                check(resp.contains("200 OK") && resp.contains("hola desde el servidor"), "HTTP respuesta reenviada: " + resp);
                String req = seen.get();
                check(req.startsWith("GET /ruta?x=1 HTTP/1.1"), "línea de petición en forma de ruta: " + req);
                check(!req.toLowerCase().contains("proxy-"), "sin cabeceras proxy: " + req);
                check(req.contains("Connection: close"), "Connection: close");
            }
            // 4) dominio bloqueado
            try (Socket s = new Socket("127.0.0.1", px.boundPort())) {
                check(socksConnect(s, "blocked.test", 80, null) == 2, "SOCKS5 bloqueado = 2");
            }
            try (Socket s = new Socket("127.0.0.1", px.boundPort())) {
                s.getOutputStream().write("CONNECT blocked.test:443 HTTP/1.1\r\n\r\n".getBytes());
                check(readAll(s).startsWith("HTTP/1.1 403"), "HTTP bloqueado = 403");
            }
            check(px.stats().blocked == 2, "contador de bloqueos");
            check(px.stats().devices == 1, "un dispositivo distinto (127.0.0.1) detectado: " + px.stats().devices);
            check(px.stats().bytesUp > 0 && px.stats().bytesDown > 0, "contadores de bytes");
        }

        // 4b) Página de estado, configuración automática (PAC) y prueba desde el propio equipo
        try (ProxyServer px = start(policy, null, null, true)) {
            try (Socket s = new Socket("127.0.0.1", px.boundPort())) {
                s.getOutputStream().write("GET /proxy.pac HTTP/1.1\r\nHost: x\r\n\r\n".getBytes());
                String r = readAll(s);
                check(r.startsWith("HTTP/1.1 200") && r.contains("application/x-ns-proxy-autoconfig"), "PAC servido: " + r);
                check(r.contains("PROXY 127.0.0.1:" + px.boundPort()) && !r.contains("DIRECT"), "PAC sin DIRECT: " + r);
            }
            try (Socket s = new Socket("127.0.0.1", px.boundPort())) {
                s.getOutputStream().write("GET / HTTP/1.1\r\nHost: x\r\n\r\n".getBytes());
                String r = readAll(s);
                check(r.startsWith("HTTP/1.1 200") && r.contains("Kuntur está activo") && r.contains("activa"), "página de estado: " + r);
            }
            try (Socket s = new Socket("127.0.0.1", px.boundPort())) {
                s.getOutputStream().write("GET /secreto HTTP/1.1\r\n\r\n".getBytes());
                check(readAll(s).startsWith("HTTP/1.1 404"), "ruta desconocida = 404");
            }
            String body = ProxyCheck.fetch("127.0.0.1", px.boundPort(), null, null, "http://127.0.0.1:" + web.getLocalPort() + "/x", 3000);
            check(body.equals("hola desde el servidor"), "prueba desde el propio equipo: " + body);
            policy.vpn = false;
            try {
                ProxyCheck.fetch("127.0.0.1", px.boundPort(), null, null, "http://127.0.0.1:" + web.getLocalPort() + "/x", 3000);
                check(false, "debía fallar sin VPN");
            } catch (IOException e) {
                check(e.getMessage().contains("503"), "sin VPN la prueba falla con 503: " + e.getMessage());
            }
            policy.vpn = true;
        }

        // 5) FALLA CERRADO: sin VPN no se abre ninguna conexión
        try (ProxyServer px = start(policy, null, null, true)) {
            policy.vpn = false;
            try (Socket s = new Socket("127.0.0.1", px.boundPort())) {
                check(socksConnect(s, "127.0.0.1", echo.getLocalPort(), null) == 3, "SOCKS5 sin VPN = red inalcanzable");
            }
            try (Socket s = new Socket("127.0.0.1", px.boundPort())) {
                String t = "127.0.0.1:" + echo.getLocalPort();
                s.getOutputStream().write(("CONNECT " + t + " HTTP/1.1\r\n\r\n").getBytes());
                check(readAll(s).startsWith("HTTP/1.1 503"), "HTTP sin VPN = 503");
            }
            check(px.stats().refusedNoVpn == 2, "contador sin VPN");
            policy.vpn = true;
        }

        // 6) No se puede usar el proxy para llegar a loopback / redes privadas
        try (ProxyServer px = start(policy, null, null, false)) {
            try (Socket s = new Socket("127.0.0.1", px.boundPort())) {
                check(socksConnect(s, "127.0.0.1", echo.getLocalPort(), null) == 2, "loopback prohibido");
            }
            try (Socket s = new Socket("127.0.0.1", px.boundPort())) {
                check(socksConnect(s, "192.168.1.10", 80, null) == 2, "red privada prohibida");
            }
            try (Socket s = new Socket("127.0.0.1", px.boundPort())) {
                s.getOutputStream().write("CONNECT 10.0.0.5:443 HTTP/1.1\r\n\r\n".getBytes());
                check(readAll(s).startsWith("HTTP/1.1 403"), "HTTP a red privada = 403");
            }
        }

        // 7) Contraseña: SOCKS5 y HTTP
        try (ProxyServer px = start(policy, "kun", "s3cret", true)) {
            try (Socket s = new Socket("127.0.0.1", px.boundPort())) {
                OutputStream out = s.getOutputStream();
                out.write(new byte[]{5, 1, 2});
                check(Arrays.equals(readN(s.getInputStream(), 2), new byte[]{5, 2}), "SOCKS pide contraseña");
                ByteArrayOutputStream a = new ByteArrayOutputStream();
                a.write(new byte[]{1, 3}); a.write("kun".getBytes()); a.write(new byte[]{6}); a.write("mala12".getBytes());
                out.write(a.toByteArray());
                check(readN(s.getInputStream(), 2)[1] != 0, "SOCKS contraseña mala rechazada");
            }
            try (Socket s = new Socket("127.0.0.1", px.boundPort())) {
                OutputStream out = s.getOutputStream();
                out.write(new byte[]{5, 1, 2});
                readN(s.getInputStream(), 2);
                ByteArrayOutputStream a = new ByteArrayOutputStream();
                a.write(new byte[]{1, 3}); a.write("kun".getBytes()); a.write(new byte[]{6}); a.write("s3cret".getBytes());
                out.write(a.toByteArray());
                check(readN(s.getInputStream(), 2)[1] == 0, "SOCKS contraseña buena aceptada");
            }
            try (Socket s = new Socket("127.0.0.1", px.boundPort())) {
                String t = "127.0.0.1:" + echo.getLocalPort();
                s.getOutputStream().write(("CONNECT " + t + " HTTP/1.1\r\n\r\n").getBytes());
                check(readAll(s).startsWith("HTTP/1.1 407"), "HTTP sin credenciales = 407");
            }
            try (Socket s = new Socket("127.0.0.1", px.boundPort())) {
                String t = "127.0.0.1:" + echo.getLocalPort();
                String cred = Base64.getEncoder().encodeToString("kun:s3cret".getBytes());
                s.getOutputStream().write(("CONNECT " + t + " HTTP/1.1\r\nProxy-Authorization: Basic " + cred + "\r\n\r\n").getBytes());
                check(new String(readN(s.getInputStream(), 39)).startsWith("HTTP/1.1 200"), "HTTP con credenciales = 200");
            }
        }

        // 8) Límite de conexiones
        {
            ProxyServer.Config c = new ProxyServer.Config(List.of("127.0.0.1"), 0, null, null);
            c.maxConnections = 2;
            c.allowPrivateTargets = true;
            try (ProxyServer px = new ProxyServer(c, policy)) {
                px.start();
                Socket a = new Socket("127.0.0.1", px.boundPort());
                Socket b = new Socket("127.0.0.1", px.boundPort());
                Thread.sleep(200);
                Socket x = new Socket("127.0.0.1", px.boundPort());
                x.setSoTimeout(2000);
                check(x.getInputStream().read() == -1, "la 3.ª conexión se cierra");
                check(px.stats().refusedOther >= 1, "contador de rechazos");
                a.close(); b.close(); x.close();
            }
        }

        // 9) Detección de destinos prohibidos
        check(ProxyServer.isForbidden(InetAddress.getByName("10.1.2.3")), "10/8");
        check(ProxyServer.isForbidden(InetAddress.getByName("172.16.0.1")), "172.16/12");
        check(ProxyServer.isForbidden(InetAddress.getByName("100.64.1.1")), "CGNAT");
        check(ProxyServer.isForbidden(InetAddress.getByName("169.254.1.1")), "link-local");
        check(ProxyServer.isForbidden(InetAddress.getByName("fd00::1")), "ULA");
        check(!ProxyServer.isForbidden(InetAddress.getByName("8.8.8.8")), "público permitido");

        echo.close();
        web.close();
    }

    public static void main(String[] args) throws Exception {
        runAll();
        System.out.println("TODAS LAS PRUEBAS DEL PROXY PASARON");
    }
}
