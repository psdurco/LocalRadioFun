package br.com.psdurco.localradiofun;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.RouteInfo;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Botao "Fixar IP": pega o IPv4/prefixo/gateway/DNS atuais de Ethernet e Wi-Fi
 * e grava as configuracoes estaticas persistentes do Android (via root):
 *  - Ethernet: /data/misc/ethernet/ipconfig.txt (IpConfigStore, versao 3)
 *  - Wi-Fi: bloco <IpConfiguration> da rede atual no WifiConfigStore.xml
 * Se nao houver root ou nada puder ser gravado, nao mexe em nada e o aparelho
 * segue negociando DHCP. Configuracao salva entra em vigor no proximo boot;
 * quando o aparelho ja esta em IP fixo o botao apenas reafirma os valores.
 */
public final class NetworkFixer {
    private static final String TAG = "LRF-NetFix";

    private NetworkFixer() {
    }

    public static final class Result {
        public boolean ok;
        public boolean needReboot;
        public boolean noActive;
        public String summary = "";
    }

    private static final class IfaceCfg {
        String kind; // "eth" or "wifi"
        String iface;
        String ip;
        String gw;
        int prefix;
        List<String> dns = new ArrayList<String>();
    }

    private static final class Sh {
        int code;
        String out;
    }

    public static Result fix(Context ctx) {
        Result res = new Result();
        List<IfaceCfg> cfgs = collect(ctx);
        if (cfgs.isEmpty()) {
            Log.w(TAG, "nenhuma interface IPv4 ativa");
            res.noActive = true;
            return res;
        }
        List<String> fixedLabels = new ArrayList<String>();
        boolean needReboot = false;
        boolean anyOk = false;
        for (IfaceCfg c : cfgs) {
            boolean changed = false;
            boolean ok;
            if ("eth".equals(c.kind)) {
                changed = !isEthRuntimeStatic(c);
                ok = writeEthernet(ctx, c);
            } else {
                xmlResult wr = writeWifi(ctx, c);
                ok = wr.ok;
                changed = wr.changed;
                if (wr.fallbackDhcp) {
                    Log.i(TAG, "wifi sem configuracao estatica aplicavel; mantendo DHCP");
                }
            }
            if (ok) {
                anyOk = true;
                if ("eth".equals(c.kind)) {
                    fixedLabels.add("Ethernet · " + c.ip);
                } else {
                    String ssid = currentSsid(ctx);
                    fixedLabels.add("Wi-Fi" + (ssid != null && !ssid.isEmpty() ? " · " + ssid : "")
                            + " · " + c.ip);
                }
                if (changed) needReboot = true;
            } else {
                Log.w(TAG, "nao foi possivel fixar " + c.kind + " (" + c.iface + "); segue DHCP");
            }
        }
        if (!anyOk) {
            res.ok = false;
            res.summary = join(fixedLabels);
            return res;
        }
        res.ok = true;
        res.needReboot = needReboot;
        res.summary = join(fixedLabels);
        return res;
    }

    private static List<IfaceCfg> collect(Context ctx) {
        List<IfaceCfg> out = new ArrayList<IfaceCfg>();
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx
                    .getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return out;
            Network[] nets = cm.getAllNetworks();
            if (nets == null) return out;
            boolean gotEth = false, gotWifi = false;
            for (Network n : nets) {
                NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                LinkProperties lp = cm.getLinkProperties(n);
                if (nc == null || lp == null) continue;
                String kind = null;
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) kind = "eth";
                else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) kind = "wifi";
                if (kind == null) continue;
                if ("eth".equals(kind) && gotEth) continue;
                if ("wifi".equals(kind) && gotWifi) continue;
                String ip = null;
                int prefix = -1;
                for (LinkAddress la : lp.getLinkAddresses()) {
                    if (la.getAddress() instanceof Inet4Address) {
                        ip = la.getAddress().getHostAddress();
                        prefix = la.getPrefixLength();
                        break;
                    }
                }
                if (ip == null || prefix < 0) continue;
                String gw = null;
                for (RouteInfo r : lp.getRoutes()) {
                    if (r.isDefaultRoute() && r.getGateway() instanceof Inet4Address) {
                        gw = r.getGateway().getHostAddress();
                        break;
                    }
                }
                if (gw == null) continue;
                IfaceCfg c = new IfaceCfg();
                c.kind = kind;
                c.iface = lp.getInterfaceName();
                c.ip = ip;
                c.prefix = prefix;
                c.gw = gw;
                for (InetAddress d : lp.getDnsServers()) {
                    if (d instanceof Inet4Address && !d.isLoopbackAddress()) {
                        c.dns.add(d.getHostAddress());
                    }
                }
                if (c.dns.isEmpty()) c.dns.add(gw);
                out.add(c);
                if ("eth".equals(kind)) gotEth = true;
                else gotWifi = true;
            }
        } catch (Exception e) {
            Log.w(TAG, "collect: " + e);
        }
        return out;
    }

    private static boolean isEthRuntimeStatic(IfaceCfg c) {
        Sh r = su("dumpsys ethernet 2>/dev/null | grep -m1 'IP assignment'");
        if (r.out == null) return false;
        return r.out.contains("STATIC") && r.out.contains(c.iface);
    }

    private static boolean writeEthernet(Context ctx, IfaceCfg c) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bos);
            out.writeInt(3); // IPCONFIG_FILE_VERSION
            writeEthConfig(out, "0", c);
            if (!"0".equals(c.iface) && c.iface != null) writeEthConfig(out, c.iface, c);
            out.flush();
            byte[] data = bos.toByteArray();
            File tmp = new File(ctx.getCacheDir(), "lrf_eth_ipconfig.bin");
            FileOutputStream fos = new FileOutputStream(tmp);
            fos.write(data);
            fos.close();
            String script = "mkdir -p /data/misc/ethernet && "
                    + "if [ -f /data/misc/ethernet/ipconfig.txt ]; then "
                    + "cp /data/misc/ethernet/ipconfig.txt /data/local/tmp/lrf_ipconfig.bak 2>/dev/null; fi; "
                    + "cp '" + tmp.getAbsolutePath() + "' /data/misc/ethernet/ipconfig.txt && "
                    + "chown system:system /data/misc/ethernet/ipconfig.txt && "
                    + "chmod 600 /data/misc/ethernet/ipconfig.txt && "
                    + "{ chcon u:object_r:system_data_file:s0 /data/misc/ethernet/ipconfig.txt 2>/dev/null || true; }";
            Sh r = su(script);
            boolean ok = (r.code == 0);
            tmp.delete();
            if (!ok) Log.w(TAG, "eth write rc=" + r.code + " " + r.out);
            return ok;
        } catch (Exception e) {
            Log.w(TAG, "eth write: " + e);
            return false;
        }
    }

    private static void writeEthConfig(DataOutputStream out, String key, IfaceCfg c) throws Exception {
        out.writeUTF("ipAssignment");
        out.writeUTF("STATIC");
        out.writeUTF("linkAddress");
        out.writeUTF(c.ip);
        out.writeInt(c.prefix);
        out.writeUTF("gateway");
        out.writeInt(0);
        out.writeInt(1);
        out.writeUTF(c.gw);
        for (String d : c.dns) {
            out.writeUTF("dns");
            out.writeUTF(d);
        }
        out.writeUTF("proxySettings");
        out.writeUTF("NONE");
        out.writeUTF("id");
        out.writeUTF(key);
        out.writeUTF("eos");
    }

    private static final class xmlResult {
        boolean ok;
        boolean changed;
        boolean fallbackDhcp;
    }

    private static String currentSsid(Context ctx) {
        try {
            WifiManager wm = (WifiManager) ctx.getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                WifiInfo wi = wm.getConnectionInfo();
                if (wi != null && wi.getSSID() != null) {
                    String s = wi.getSSID().replace("\"", "");
                    if (!s.isEmpty() && !s.equals("<unknown ssid>")) return s;
                }
            }
        } catch (Exception ignored) {
        }
        try {
            Sh r = su("dumpsys wifi 2>/dev/null | grep -m1 'mWifiInfo SSID:'");
            if (r.out != null && r.out.contains("SSID:")) {
                String s = r.out.substring(r.out.indexOf("SSID:") + 5);
                int comma = s.indexOf(',');
                if (comma >= 0) s = s.substring(0, comma);
                s = s.trim().replace("\"", "");
                if (!s.isEmpty() && !s.equals("<unknown ssid>")) return s;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static String xmlEsc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static xmlResult writeWifi(Context ctx, IfaceCfg c) {
        xmlResult res = new xmlResult();
        try {
            Sh cat = su("cat /data/misc/wifi/WifiConfigStore.xml 2>/dev/null");
            String xml = cat.out;
            if (xml == null || !xml.contains("<NetworkList>") || !xml.contains("<Network>")) {
                res.fallbackDhcp = true;
                return res;
            }
            Matcher m = Pattern.compile("<Network>.*?</Network>", Pattern.DOTALL).matcher(xml);
            List<int[]> spans = new ArrayList<int[]>();
            List<String> blocks = new ArrayList<String>();
            while (m.find()) {
                spans.add(new int[]{m.start(), m.end()});
                blocks.add(m.group());
            }
            if (blocks.isEmpty()) {
                res.fallbackDhcp = true;
                return res;
            }
            String ssid = currentSsid(ctx);
            int chosen = -1;
            if (ssid != null && !ssid.isEmpty()) {
                String quoted = "&quot;" + xmlEsc(ssid) + "&quot;";
                for (int i = 0; i < blocks.size(); i++) {
                    if (blocks.get(i).contains("name=\"SSID\">" + quoted + "<")) {
                        chosen = i;
                        break;
                    }
                }
            }
            if (chosen < 0 && blocks.size() == 1) chosen = 0;
            if (chosen < 0) {
                Log.i(TAG, "wifi: rede atual nao localizada no store (ssid=" + ssid + ")");
                res.fallbackDhcp = true;
                return res;
            }
            String block = blocks.get(chosen);
            boolean wasStatic = block.contains("<string name=\"IpAssignment\">STATIC</string>");
            StringBuilder ic = new StringBuilder();
            ic.append("<IpConfiguration>\n");
            ic.append("<string name=\"IpAssignment\">STATIC</string>\n");
            ic.append("<string name=\"LinkAddress\">").append(xmlEsc(c.ip)).append("</string>\n");
            ic.append("<int name=\"LinkPrefixLength\" value=\"").append(c.prefix).append("\" />\n");
            ic.append("<string name=\"GatewayAddress\">").append(xmlEsc(c.gw)).append("</string>\n");
            ic.append("<string-array name=\"DNSServers\" num=\"").append(c.dns.size()).append("\">\n");
            for (String d : c.dns) {
                ic.append("<item value=\"").append(xmlEsc(d)).append("\" />\n");
            }
            ic.append("</string-array>\n");
            ic.append("<string name=\"ProxySettings\">NONE</string>\n");
            ic.append("</IpConfiguration>");
            String newBlock = block;
            Matcher ipm = Pattern.compile("<IpConfiguration>.*?</IpConfiguration>", Pattern.DOTALL)
                    .matcher(newBlock);
            if (ipm.find()) {
                newBlock = newBlock.substring(0, ipm.start()) + ic.toString() + newBlock.substring(ipm.end());
            } else {
                int close = newBlock.lastIndexOf("</Network>");
                newBlock = newBlock.substring(0, close) + ic.toString() + "\n" + newBlock.substring(close);
            }
            int[] sp = spans.get(chosen);
            String newXml = xml.substring(0, sp[0]) + newBlock + xml.substring(sp[1]);
            if (newXml.equals(xml) && wasStatic) {
                res.ok = true;
                res.changed = false;
                return res;
            }
            File tmp = new File(ctx.getCacheDir(), "lrf_wifi_store.xml");
            FileOutputStream fos = new FileOutputStream(tmp);
            fos.write(newXml.getBytes("UTF-8"));
            fos.close();
            String script = "if [ -f /data/misc/wifi/WifiConfigStore.xml ]; then "
                    + "cp /data/misc/wifi/WifiConfigStore.xml /data/local/tmp/lrf_wifi_store.bak 2>/dev/null; fi; "
                    + "cp '" + tmp.getAbsolutePath() + "' /data/misc/wifi/WifiConfigStore.xml && "
                    + "chown system:system /data/misc/wifi/WifiConfigStore.xml && "
                    + "chmod 600 /data/misc/wifi/WifiConfigStore.xml && "
                    + "{ chcon u:object_r:wifi_data_file:s0 /data/misc/wifi/WifiConfigStore.xml 2>/dev/null || true; }";
            Sh wr = su(script);
            boolean ok = (wr.code == 0);
            tmp.delete();
            if (!ok) {
                Log.w(TAG, "wifi write rc=" + wr.code + " " + wr.out);
                res.fallbackDhcp = true;
                return res;
            }
            res.ok = true;
            res.changed = !wasStatic;
            return res;
        } catch (Exception e) {
            Log.w(TAG, "wifi write: " + e);
            res.fallbackDhcp = true;
            return res;
        }
    }

    private static Sh su(String script) {
        Sh r = new Sh();
        String[][] variants = new String[][]{
                {"su", "0", "sh", "-c", script},
                {"su", "-c", script}
        };
        for (String[] cmd : variants) {
            Process p = null;
            try {
                p = Runtime.getRuntime().exec(cmd);
                StringBuilder sb = new StringBuilder();
                java.io.InputStream is = p.getInputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = is.read(buf)) > 0) sb.append(new String(buf, 0, n));
                java.io.InputStream es = p.getErrorStream();
                while ((n = es.read(buf)) > 0) sb.append(new String(buf, 0, n));
                r.code = p.waitFor();
                r.out = sb.toString();
                if (r.code == 0) return r;
            } catch (Exception e) {
                Log.w(TAG, "su: " + e);
            } finally {
                if (p != null) p.destroy();
            }
        }
        if (r.out == null) r.out = "";
        return r;
    }

    private static String join(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) sb.append(" | ");
            sb.append(parts.get(i));
        }
        return sb.toString();
    }
}
