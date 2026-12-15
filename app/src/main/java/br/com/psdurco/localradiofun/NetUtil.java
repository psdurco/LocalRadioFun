package br.com.psdurco.localradiofun;

import android.util.Log;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Enumeration;

/** Finds the device LAN IPv4 address for the QR Code URL. */
public final class NetUtil {
    private static final String TAG = "LRF-Net";

    public static final class NetInfo {
        public final String ip;
        public final String iface;
        public final boolean ethernet;
        public final boolean wifi;

        NetInfo(String ip, String iface, boolean ethernet, boolean wifi) {
            this.ip = ip;
            this.iface = iface;
            this.ethernet = ethernet;
            this.wifi = wifi;
        }

        public String type() {
            if (ethernet) return "ethernet";
            if (wifi) return "wifi";
            return "other";
        }
    }

    private NetUtil() {
    }

    /**
     * Returns the LAN IPv4 address. When cableOnly is true, Wi-Fi interfaces
     * are ignored so the station only advertises the Ethernet address. With
     * cableOnly false, Ethernet is preferred over Wi-Fi when both exist.
     */
    public static NetInfo findLan(boolean cableOnly) {
        NetInfo best = null;
        int bestScore = -1;
        try {
            Enumeration<NetworkInterface> ifs = NetworkInterface.getNetworkInterfaces();
            if (ifs == null) return null;
            while (ifs.hasMoreElements()) {
                NetworkInterface ni = ifs.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                String name = ni.getName();
                boolean eth = name.startsWith("eth") || name.startsWith("en");
                boolean wlan = name.startsWith("wlan") || name.startsWith("wl");
                if (cableOnly && !eth) continue;
                int score;
                if (eth) score = 3;
                else if (wlan) score = 2;
                else score = 1;
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress a = addrs.nextElement();
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()
                            && a.isSiteLocalAddress()) {
                        if (score > bestScore) {
                            bestScore = score;
                            best = new NetInfo(a.getHostAddress(), name, eth, wlan);
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "falha ao descobrir IP", e);
        }
        return best;
    }
}
