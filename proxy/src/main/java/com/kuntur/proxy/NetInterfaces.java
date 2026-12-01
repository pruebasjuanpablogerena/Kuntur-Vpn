package com.kuntur.proxy;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Busca las interfaces donde escuchar: la zona Wi-Fi del teléfono o del PC. */
public final class NetInterfaces {

    public static final class Found {
        public final String name;
        public final String ip;
        /** true si parece una zona Wi-Fi / USB / Bluetooth compartida. */
        public final boolean hotspotLike;

        public Found(String name, String ip, boolean hotspotLike) {
            this.name = name; this.ip = ip; this.hotspotLike = hotspotLike;
        }
    }

    private NetInterfaces() { }

    public static List<Found> candidates() {
        List<Found> out = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                String name = ni.getName() == null ? "" : ni.getName();
                String disp = ni.getDisplayName() == null ? name : ni.getDisplayName();
                String n = name.toLowerCase(Locale.ROOT);
                String d = disp.toLowerCase(Locale.ROOT);
                if (isMobileOrVpn(n, d)) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue;
                    String ip = a.getHostAddress();
                    out.add(new Found(disp.equals(name) ? name : name + " (" + disp + ")", ip, isHotspotLike(n, d, ip)));
                }
            }
        } catch (Exception ignored) {
        }
        out.sort(Comparator.comparing((Found f) -> !f.hotspotLike).thenComparing(f -> f.ip));
        return out;
    }

    static boolean isMobileOrVpn(String n, String d) {
        String[] bad = {"rmnet", "ccmni", "tun", "ppp", "clat", "v4-", "dummy", "ifb", "p2p-dev", "nlmon", "docker", "veth"};
        for (String b : bad) if (n.startsWith(b)) return true;
        String[] badDisp = {"tap-windows", "wintun", "openvpn", "wireguard", "hyper-v", "vmware", "virtualbox",
                "vethernet", "loopback", "bluetooth device"};
        for (String b : badDisp) if (d.contains(b)) return true;
        return false;
    }

    static boolean isHotspotLike(String n, String d, String ip) {
        if (n.startsWith("ap") || n.startsWith("swlan") || n.startsWith("wlan1") || n.startsWith("rndis")
                || n.startsWith("bt-pan") || n.startsWith("usb") || n.startsWith("softap")) return true;
        if (d.contains("local area connection*") || d.contains("wi-fi direct") || d.contains("microsoft wi-fi direct")) return true;
        // Zonas Wi-Fi típicas: Android 192.168.43.x / 192.168.x.1 / 10.x; Windows 192.168.137.1
        return ip.startsWith("192.168.43.") || ip.startsWith("192.168.137.") || ip.startsWith("192.168.49.");
    }
}
