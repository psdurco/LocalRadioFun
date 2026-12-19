package br.com.psdurco.localradiofun;

import android.content.Context;
import android.util.Base64;
import android.util.Log;

import org.json.JSONObject;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * Servidor HTTP local (ServerSocket puro, sem frameworks): serve a interface
 * web (assets/web) e a API JSON que controla a fila. Uso residencial.
 */
public final class HttpServer {
    private static final String TAG = "LRF-Http";
    private static final int MAX_BODY = 256 * 1024;

    public interface Api {
        String state();

        String browse(String path);

        String search(String q);

        String add(String body);

        String rescan();

        String wifi(String body);

        String skip();

        String time(String body);

        /** v0.10.0: configuracoes gerais (pasta de musicas do sorteio). */
        String settings(String body);

        /** Lista as vinhetas da pasta configurada (ou da pasta informada). */
        String jingles(String folder);

        // v0.8.0: login (Basic auth) e modo DJ
        boolean isAuthEnabled();

        boolean checkAuth(String user, String pass);

        String djList();

        String djSave(String body);

        String djDelete(String body);

        String djImport(String body);

        String djExport(String body);

        String djEnqueue(String body);

        // v0.8.0: volume do aparelho e "tocar agora"
        String volume(String body);

        String playnow(String body);
    }

    private final Context ctx;
    private final Api api;
    private final ExecutorService pool = Executors.newFixedThreadPool(8);
    private final Map<String, byte[]> assetCache = new HashMap<>();
    private ServerSocket server;
    private volatile boolean running;
    private int port = -1;

    public HttpServer(Context ctx, Api api) {
        this.ctx = ctx.getApplicationContext();
        this.api = api;
    }

    /** Sobe o servidor na porta preferida ou nas 9 seguintes. Retorna a porta usada. */
    public int start(int preferredPort) {
        IOException last = null;
        for (int p = preferredPort; p < preferredPort + 10; p++) {
            try {
                ServerSocket ss = new ServerSocket();
                ss.setReuseAddress(true);
                ss.bind(new InetSocketAddress("0.0.0.0", p), 32);
                server = ss;
                port = p;
                break;
            } catch (IOException e) {
                last = e;
            }
        }
        if (server == null) {
            Log.e(TAG, "nao consegui abrir nenhuma porta a partir de " + preferredPort, last);
            return -1;
        }
        running = true;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                acceptLoop();
            }
        }, "lrf-http-accept");
        t.setDaemon(true);
        t.start();
        Log.i(TAG, "HTTP ouvindo em 0.0.0.0:" + port);
        return port;
    }

    public int getPort() {
        return port;
    }

    public void stop() {
        running = false;
        try {
            if (server != null) server.close();
        } catch (IOException ignored) {
        }
        pool.shutdownNow();
    }

    private void acceptLoop() {
        while (running) {
            try {
                final Socket s = server.accept();
                try {
                    pool.execute(new Runnable() {
                        @Override
                        public void run() {
                            handle(s);
                        }
                    });
                } catch (RejectedExecutionException e) {
                    closeQuietly(s);
                }
            } catch (IOException e) {
                if (running) Log.w(TAG, "accept: " + e.getMessage());
            }
        }
    }

    private void handle(Socket s) {
        try {
            s.setSoTimeout(15000);
            InputStream in = s.getInputStream();
            OutputStream out = new BufferedOutputStream(s.getOutputStream());

            ByteArrayOutputStream head = new ByteArrayOutputStream();
            int b;
            int tail = 0;
            while ((b = in.read()) != -1 && head.size() < 32768) {
                head.write(b);
                tail = (tail << 8) | (b & 0xFF);
                if (head.size() >= 4 && tail == 0x0D0A0D0A) break;
            }
            if (head.size() == 0) return;

            String headStr = new String(head.toByteArray(), "UTF-8");
            String[] lines = headStr.split("\r\n");
            String[] rl = lines[0].split(" ");
            if (rl.length < 2) {
                sendJson(out, 400, "{\"error\":\"bad request\"}");
                return;
            }
            String method = rl[0];
            String target = rl[1];
            int contentLength = 0;
            String authHeader = null;
            for (String h : lines) {
                int c = h.indexOf(':');
                if (c <= 0) continue;
                String hname = h.substring(0, c).trim();
                String hval = h.substring(c + 1).trim();
                if (hname.equalsIgnoreCase("content-length")) {
                    try {
                        contentLength = Integer.parseInt(hval);
                    } catch (NumberFormatException ignored) {
                    }
                } else if (hname.equalsIgnoreCase("authorization")) {
                    authHeader = hval;
                }
            }
            if (contentLength < 0 || contentLength > MAX_BODY) {
                sendJson(out, 413, "{\"error\":\"body too large\"}");
                return;
            }
            byte[] body = new byte[contentLength];
            int off = 0;
            while (off < contentLength) {
                int r = in.read(body, off, contentLength - off);
                if (r < 0) break;
                off += r;
            }
            String bodyStr = new String(body, 0, off, "UTF-8");

            String path = target;
            String query = "";
            int qm = target.indexOf('?');
            if (qm >= 0) {
                path = target.substring(0, qm);
                query = target.substring(qm + 1);
            }
            route(method, path, query, bodyStr, authHeader, out);
            out.flush();
        } catch (Exception e) {
            Log.w(TAG, "requisicao: " + e);
        } finally {
            closeQuietly(s);
        }
    }

    private void route(String method, String path, String query, String body, String authHeader,
                       OutputStream out)
            throws IOException {
        boolean get = "GET".equalsIgnoreCase(method);
        boolean post = "POST".equalsIgnoreCase(method);

        // Login opcional: quando habilitado, toda a API exige usuario e senha
        // (Basic auth). A pagina/HTML continuam publicos para exibir o login.
        if (path.startsWith("/api/") && api.isAuthEnabled()) {
            String[] creds = basicCreds(authHeader);
            if (creds == null || !api.checkAuth(creds[0], creds[1])) {
                sendUnauthorized(out);
                return;
            }
        }

        if (get && ("/".equals(path) || "/index.html".equals(path))) {
            serveAsset(out, "web/index.html", "text/html; charset=utf-8");
        } else if (get && "/app.css".equals(path)) {
            serveAsset(out, "web/app.css", "text/css; charset=utf-8");
        } else if (get && "/app.js".equals(path)) {
            serveAsset(out, "web/app.js", "application/javascript; charset=utf-8");
        } else if (get && ("/logo.png".equals(path) || "/favicon.ico".equals(path))) {
            serveAsset(out, "web/logo.png", "image/png");
        } else if (get && path.startsWith("/icons/")
                && path.matches("/icons/[A-Za-z0-9._-]+")) {
            String mime = path.endsWith(".svg") ? "image/svg+xml"
                    : path.endsWith(".png") ? "image/png" : null;
            if (mime == null) {
                sendJson(out, 404, "{\"error\":\"nao encontrado\"}");
                return;
            }
            try {
                serveAsset(out, "web" + path, mime);
            } catch (IOException e) {
                sendJson(out, 404, "{\"error\":\"nao encontrado\"}");
            }
        } else if (get && "/api/state".equals(path)) {
            sendJson(out, 200, api.state());
        } else if (get && "/api/browse".equals(path)) {
            sendJson(out, 200, api.browse(param(query, "path")));
        } else if (get && "/api/search".equals(path)) {
            sendJson(out, 200, api.search(param(query, "q")));
        } else if (get && "/api/jingles".equals(path)) {
            String f = param(query, "path");
            if (f.isEmpty()) f = param(query, "folder");
            sendJson(out, 200, api.jingles(f));
        } else if (post && "/api/add".equals(path)) {
            try {
                new JSONObject(body == null || body.isEmpty() ? "{}" : body);
            } catch (Exception e) {
                sendJson(out, 400, "{\"error\":\"json invalido\"}");
                return;
            }
            sendJson(out, 200, api.add(body));
        } else if (post && "/api/rescan".equals(path)) {
            sendJson(out, 200, api.rescan());
        } else if (post && "/api/wifi".equals(path)) {
            sendJson(out, 200, api.wifi(body));
        } else if (post && "/api/skip".equals(path)) {
            sendJson(out, 200, api.skip());
        } else if (post && "/api/time".equals(path)) {
            try {
                new JSONObject(body == null || body.isEmpty() ? "{}" : body);
            } catch (Exception e) {
                sendJson(out, 400, "{\"error\":\"json invalido\"}");
                return;
            }
            sendJson(out, 200, api.time(body));
        } else if (post && "/api/settings".equals(path)) {
            try {
                new JSONObject(body == null || body.isEmpty() ? "{}" : body);
            } catch (Exception e) {
                sendJson(out, 400, "{\"error\":\"json invalido\"}");
                return;
            }
            sendJson(out, 200, api.settings(body));
        } else if (get && "/api/dj/list".equals(path)) {
            sendJson(out, 200, api.djList());
        } else if (post && ("/api/volume".equals(path) || "/api/playnow".equals(path))) {
            try {
                new JSONObject(body == null || body.isEmpty() ? "{}" : body);
            } catch (Exception e) {
                sendJson(out, 400, "{\"error\":\"json invalido\"}");
                return;
            }
            if ("/api/volume".equals(path)) sendJson(out, 200, api.volume(body));
            else sendJson(out, 200, api.playnow(body));
        } else if (post && ("/api/dj/save".equals(path) || "/api/dj/delete".equals(path)
                || "/api/dj/import".equals(path) || "/api/dj/export".equals(path)
                || "/api/dj/enqueue".equals(path))) {
            try {
                new JSONObject(body == null || body.isEmpty() ? "{}" : body);
            } catch (Exception e) {
                sendJson(out, 400, "{\"error\":\"json invalido\"}");
                return;
            }
            if ("/api/dj/save".equals(path)) sendJson(out, 200, api.djSave(body));
            else if ("/api/dj/delete".equals(path)) sendJson(out, 200, api.djDelete(body));
            else if ("/api/dj/import".equals(path)) sendJson(out, 200, api.djImport(body));
            else if ("/api/dj/export".equals(path)) sendJson(out, 200, api.djExport(body));
            else sendJson(out, 200, api.djEnqueue(body));
        } else if ("/api/add".equals(path) || "/api/rescan".equals(path)
                || "/api/jingles".equals(path)
                || "/api/wifi".equals(path) || "/api/skip".equals(path)
                || "/api/time".equals(path) || "/api/settings".equals(path)
                || "/api/dj/save".equals(path)
                || "/api/dj/delete".equals(path) || "/api/dj/import".equals(path)
                || "/api/dj/export".equals(path) || "/api/dj/enqueue".equals(path)
                || "/api/volume".equals(path) || "/api/playnow".equals(path)) {
            sendJson(out, 405, "{\"error\":\"use POST\"}");
        } else {
            sendJson(out, 404, "{\"error\":\"nao encontrado\"}");
        }
    }

    /** Credenciais de um header "Authorization: Basic base64(user:pass)". */
    private static String[] basicCreds(String header) {
        if (header == null) return null;
        String h = header.trim();
        if (h.length() < 6 || !h.substring(0, 6).equalsIgnoreCase("basic ")) return null;
        try {
            String dec = new String(Base64.decode(h.substring(6).trim(), Base64.DEFAULT), "UTF-8");
            int c = dec.indexOf(':');
            if (c < 0) return null;
            return new String[]{dec.substring(0, c), dec.substring(c + 1)};
        } catch (Exception e) {
            return null;
        }
    }

    private static String param(String query, String name) {
        if (query == null || query.isEmpty()) return "";
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            String k = eq < 0 ? pair : pair.substring(0, eq);
            if (!k.equals(name)) continue;
            String v = eq < 0 ? "" : pair.substring(eq + 1);
            try {
                return URLDecoder.decode(v, "UTF-8");
            } catch (Exception e) {
                return v;
            }
        }
        return "";
    }

    private void serveAsset(OutputStream out, String name, String contentType) throws IOException {
        byte[] data = null;
        synchronized (assetCache) {
            data = assetCache.get(name);
        }
        if (data == null) {
            InputStream is = ctx.getAssets().open(name);
            try {
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                byte[] tmp = new byte[8192];
                int r;
                while ((r = is.read(tmp)) != -1) buf.write(tmp, 0, r);
                data = buf.toByteArray();
            } finally {
                try {
                    is.close();
                } catch (IOException ignored) {
                }
            }
            synchronized (assetCache) {
                assetCache.put(name, data);
            }
        }
        StringBuilder h = new StringBuilder();
        h.append("HTTP/1.1 200 OK\r\n");
        h.append("Content-Type: ").append(contentType).append("\r\n");
        h.append("Content-Length: ").append(data.length).append("\r\n");
        h.append("Cache-Control: no-store\r\n");
        h.append("Connection: close\r\n\r\n");
        out.write(h.toString().getBytes("UTF-8"));
        out.write(data);
    }

    private void sendJson(OutputStream out, int code, String json) throws IOException {
        byte[] data = (json == null ? "{}" : json).getBytes("UTF-8");
        StringBuilder h = new StringBuilder();
        h.append("HTTP/1.1 ").append(code).append(" ").append(codeText(code)).append("\r\n");
        h.append("Content-Type: application/json; charset=utf-8\r\n");
        h.append("Content-Length: ").append(data.length).append("\r\n");
        h.append("Cache-Control: no-store\r\n");
        h.append("Connection: close\r\n\r\n");
        out.write(h.toString().getBytes("UTF-8"));
        out.write(data);
    }

    private void sendUnauthorized(OutputStream out) throws IOException {
        byte[] data = "{\"error\":\"auth\"}".getBytes("UTF-8");
        StringBuilder h = new StringBuilder();
        h.append("HTTP/1.1 401 Unauthorized\r\n");
        h.append("WWW-Authenticate: Basic realm=\"LRF\"\r\n");
        h.append("Content-Type: application/json; charset=utf-8\r\n");
        h.append("Content-Length: ").append(data.length).append("\r\n");
        h.append("Cache-Control: no-store\r\n");
        h.append("Connection: close\r\n\r\n");
        out.write(h.toString().getBytes("UTF-8"));
        out.write(data);
    }

    private static String codeText(int code) {
        switch (code) {
            case 200: return "OK";
            case 400: return "Bad Request";
            case 401: return "Unauthorized";
            case 404: return "Not Found";
            case 405: return "Method Not Allowed";
            case 413: return "Payload Too Large";
            case 500: return "Internal Server Error";
            default: return "OK";
        }
    }

    private static void closeQuietly(Socket s) {
        try {
            s.close();
        } catch (IOException ignored) {
        }
    }
}
