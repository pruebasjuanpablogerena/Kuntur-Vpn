package com.kuntur.proxy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Prueba el proxy desde el propio teléfono, como lo haría otro dispositivo. */
public final class ProxyCheck {
    private ProxyCheck() { }

    /** Pide una URL http:// a través del proxy y devuelve el cuerpo. Falla si la respuesta no es 200. */
    public static String fetch(String proxyHost, int port, String user, String pass, String url, int timeoutMs)
            throws IOException {
        String rest = url.startsWith("http://") ? url.substring(7) : url;
        int slash = rest.indexOf('/');
        String host = slash >= 0 ? rest.substring(0, slash) : rest;
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(proxyHost, port), timeoutMs);
            s.setSoTimeout(timeoutMs);
            String auth = user == null ? "" : "Proxy-Authorization: Basic "
                    + Base64.getEncoder().encodeToString((user + ":" + pass).getBytes(StandardCharsets.UTF_8)) + "\r\n";
            s.getOutputStream().write(("GET " + url + " HTTP/1.1\r\nHost: " + host + "\r\n" + auth
                    + "Connection: close\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
            s.getOutputStream().flush();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            InputStream in = s.getInputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) >= 0 && bo.size() < 65536) bo.write(buf, 0, n);
            String resp = bo.toString("UTF-8");
            int eol = resp.indexOf("\r\n");
            String status = eol > 0 ? resp.substring(0, eol) : resp;
            if (!status.contains(" 200")) {
                String body = resp.contains("\r\n\r\n") ? resp.substring(resp.indexOf("\r\n\r\n") + 4).trim() : "";
                throw new IOException(status + (body.isEmpty() ? "" : " — " + body));
            }
            int split = resp.indexOf("\r\n\r\n");
            return split < 0 ? "" : resp.substring(split + 4).trim();
        }
    }

    /** IP pública con la que sale el proxy (api.ipify.org por HTTP). */
    public static String fetchIp(String proxyHost, int port, String user, String pass, int timeoutMs) throws IOException {
        return fetch(proxyHost, port, user, pass, "http://api.ipify.org/", timeoutMs);
    }
}
