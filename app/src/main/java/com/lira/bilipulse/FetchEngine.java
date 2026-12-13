package com.lira.bilipulse;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * FetchEngine —— BiliPulse 的数据层（纯 Java，无 UI）。
 *
 * 保留原 MainActivity 的全部抓取实现：内置 WebView 带着自己的 Cookie 容器
 * 真实访问 B 站 / 兽频道页面，页面渲染后由注入 JS 从 DOM 与页面全局状态
 * 抽取字段，再通过 Listener 回调给 Compose 界面。
 *
 * 与原版的区别只有一处：所有 UI 出口（原来的 window.BiliApp.* 注入调用）
 * 改成 Listener 的 Java 回调，界面层由 Jetpack Compose 接管。
 */
public class FetchEngine {

    /** 数据层到界面层的回调。全部在主线程触发。 */
    public interface Listener {
        void onPayload(String json, boolean partial);
        void onNotice(String text);
        void onProgress(String text);
        void onVideoDetail(String json);
        void onFsProgress(String text);
        void onFsPayload(String json);
        void onLoginState(boolean loggedIn);
        void onFsLoginState(boolean loggedIn);
        void onRequestLogin(boolean fursuit);
        void onRequestOpenUrl(String url);
    }

    private final Context ctx;
    private final Listener cb;

    private static final String HOME = "https://www.bilibili.com/";
    private static final int REQ_LOGIN = 1001;
    private static final int REQ_FS_LOGIN = 1002;

    // 数据源模式
    private static final int MODE_AUTO = 0;
    private static final int MODE_MEMBER = 1;
    private static final int MODE_SPACE = 2;
    private static final int MODE_API = 3;
    private static final String UA_DESKTOP =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36 Edg/126.0.0.0";

    private WebView probe;
    private int mode = MODE_AUTO;

    // 兽频道（Fursuit.TV）
    private boolean fsEnabled = false;
    private String fsUser = "LiraOnEverywhere";
    private int fsMode = 0;          // 0 自动 / 1 接口 / 2 页面
    private int fsSession = 0;
    private WebView fsProbe;
    private long fsLoginCheckedAt = 0;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final LruCache<String, byte[]> imgCache = new LruCache<String, byte[]>(12 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, byte[] value) {
            return value.length;
        }
    };

    private String mid = "2";
    private boolean probeReady = false;
    private boolean warming = false;
    private int session = 0;
    private String pendingSpace = null;
    private FrameLayout hostView;

    // 一次刷新里各数据源的结果
    private JSONObject statPayload = null;
    private JSONObject domPayload = null;
    private int pendingParts = 0;
    private boolean pageFailed = false;

    public FetchEngine(Context ctx, Listener cb) {
        this.ctx = ctx;
        this.cb = cb;
        createProbe();
        android.content.SharedPreferences sp = ctx.getSharedPreferences("bp", Context.MODE_PRIVATE);
        mode = sp.getInt("mode", MODE_AUTO);
        fsEnabled = sp.getBoolean("fs_enabled", false);
        fsUser = sp.getString("fs_user", "LiraOnEverywhere");
        fsMode = sp.getInt("fs_mode", 0);
        warmUpBrowser();
    }

    /**
     * 抓取专用 WebView：宽视口 + 由 Compose 以 alpha 0 挂载。
     * 视口必须足够宽，否则 B 站空间页会切到窄屏布局，桌面版 DOM 选择器就抓不到卡片。
     */
    @SuppressLint("SetJavaScriptEnabled")
    private void createProbe() {
        probe = new WebView(ctx);
        probe.setClickable(false);
        probe.setFocusable(false);
        WebSettings ps = probe.getSettings();
        ps.setJavaScriptEnabled(true);
        ps.setDomStorageEnabled(true);
        ps.setDatabaseEnabled(true);
        ps.setUserAgentString(UA_DESKTOP);
        ps.setLoadsImagesAutomatically(false);
        ps.setBlockNetworkImage(false);
        ps.setCacheMode(WebSettings.LOAD_DEFAULT);
        if (Build.VERSION.SDK_INT >= 21) {
            ps.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        }
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(probe, true);

        probe.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void deliver(String json) {
                if (json == null) return;
                main.post(() -> {
                    try {
                        JSONObject obj = new JSONObject(json);
                        JSONArray arr = obj.optJSONArray("videos");
                        if (arr != null && arr.length() > 0) {
                            obj.put("pageUrl", "inline-fetch");
                            domPayload = obj;
                            maybeFinish(session);
                        }
                    } catch (Exception ignored) {
                    }
                });
            }
        }, "BiliProbe");

        probe.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                onProbePageFinished(url);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, android.webkit.WebResourceError error) {
                if (request.isForMainFrame()) pageFailed = true;
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                if (request.isForMainFrame() && response != null && response.getStatusCode() >= 400) {
                    pageFailed = true;
                }
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return intercept(request.getUrl().toString());
            }
        });
    }

    /** Compose 提供的隐藏宿主容器：抓取 WebView 都挂在这里，1×1、alpha 0，不影响界面。 */
    public void attachHost(FrameLayout host) {
        this.hostView = host;
        try {
            if (probe != null && probe.getParent() == null) {
                host.addView(probe, new FrameLayout.LayoutParams(probeWidthPx(), probeHeightPx()));
            }
        } catch (Exception ignored) {
        }
    }

    public int probeWidthPx() {
        float dpr = ctx.getResources().getDisplayMetrics().density;
        return Math.min(3200, Math.max(1080, (int) (1180 * dpr)));
    }

    public int probeHeightPx() {
        float dpr = ctx.getResources().getDisplayMetrics().density;
        return Math.min(3000, Math.max(1600, (int) (900 * dpr)));
    }

    public String getMid() {
        return mid;
    }

    /** 从登录页 / 系统返回后刷新登录态。 */
    public void notifyResume() {
        cb.onLoginState(isLoggedIn());
    }

    public void onLoginReturned(boolean fursuitSite) {
        if (!fursuitSite) {
            cb.onLoginState(isLoggedIn());
            if (isLoggedIn()) main.postDelayed(() -> refresh(mid), 400);
        } else {
            cb.onFsLoginState(true);
            main.postDelayed(() -> refreshFsInternal(null), 400);
        }
    }

    // ---------------- Compose 界面入口 ----------------
    private Api apiInstance;

    public Api api() {
        if (apiInstance == null) apiInstance = new Api();
        return apiInstance;
    }

    public interface LoginHandler {
        void go(boolean fursuit);
    }

    private LoginHandler loginHandler;

    public void setLoginHandler(LoginHandler h) {
        this.loginHandler = h;
    }

    public void requestLogin(boolean fursuit) {
        if (loginHandler != null) loginHandler.go(fursuit);
        else cb.onRequestLogin(fursuit);
    }

    public Intent loginIntent(boolean fursuit) {
        Intent it = new Intent(ctx, LoginActivity.class);
        if (fursuit) {
            it.putExtra(LoginActivity.EXTRA_URL, "https://fursuit.tv/login");
            it.putExtra(LoginActivity.EXTRA_TITLE, "兽频道登录");
            it.putExtra(LoginActivity.EXTRA_WEBSITE, "fursuit");
        }
        return it;
    }

    public void release() {
        try {
            if (probe != null) {
                probe.loadUrl("about:blank");
                probe.destroy();
                probe = null;
            }
        } catch (Exception ignored) {
        }
        try {
            if (fsProbe != null) {
                fsProbe.loadUrl("about:blank");
                fsProbe.destroy();
                fsProbe = null;
            }
        } catch (Exception ignored) {
        }
    }

    /** 打开外部链接（UI 层负责真正 startActivity）。 */
    public void openExternal(String url) {
        cb.onRequestOpenUrl(url);
    }

    /** 图片代理：B 站图床有 referer 校验，必须带页面来源取图。 */
    public byte[] imageBytes(String url) {
        try {
            byte[] hit = imgCache.get(url);
            if (hit != null) return hit;
            byte[] b = loadImage(url);
            if (b != null) imgCache.put(url, b);
            return b;
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------
    // 内置浏览器预热：先浏览一次首页，拿到 buvid3 等反爬 Cookie
    // ------------------------------------------------------------------
    /** 反爬指纹（buvid3）是否已在 Cookie 里 */
    private boolean hasBuvid() {
        try {
            String c = CookieManager.getInstance().getCookie("https://www.bilibili.com");
            if (c == null) c = CookieManager.getInstance().getCookie(".bilibili.com");
            return c != null && c.contains("buvid3=");
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 直接向 B 站要设备指纹（x/frontend/finger/spi 会下发 b_3 / b_4），
     * 写进 CookieManager 的 buvid3 / buvid4，再补一个 b_nut。
     * 这样不依赖「真开一次首页」或「去设置里点一次登录」才能拿到数据。
     */
    private void ensureFingerprint(Runnable then) {
        if (isLoggedIn() || hasBuvid()) {
            then.run();
            return;
        }
        new Thread(() -> {
            String b3 = null, b4 = null;
            try {
                JSONObject o = new JSONObject(get("https://api.bilibili.com/x/frontend/finger/spi",
                        "https://www.bilibili.com/"));
                JSONObject d = o.optJSONObject("data");
                if (d != null) {
                    b3 = d.optString("b_3", "");
                    b4 = d.optString("b_4", "");
                }
            } catch (Exception ignored) {
            }
            final String f3 = b3, f4 = b4;
            main.post(() -> {
                try {
                    if (f3 != null && !f3.isEmpty()) {
                        CookieManager.getInstance().setCookie("https://www.bilibili.com",
                                "buvid3=" + f3 + "; path=/; domain=.bilibili.com; max-age=31536000");
                        CookieManager.getInstance().setCookie("https://api.bilibili.com",
                                "buvid3=" + f3 + "; path=/; domain=.bilibili.com; max-age=31536000");
                    }
                    if (f4 != null && !f4.isEmpty()) {
                        CookieManager.getInstance().setCookie("https://www.bilibili.com",
                                "buvid4=" + f4 + "; path=/; domain=.bilibili.com; max-age=31536000");
                    }
                    CookieManager.getInstance().setCookie("https://www.bilibili.com",
                            "b_nut=" + (System.currentTimeMillis() / 1000) + "; path=/; domain=.bilibili.com");
                    CookieManager.getInstance().flush();
                } catch (Exception ignored) {
                }
                then.run();
            });
        }).start();
    }

    private void warmUpBrowser() {
        if (warming || probeReady) return;
        // 已登录 / 已有指纹，直接可用
        if (isLoggedIn() || hasBuvid()) {
            probeReady = true;
            cooling();
            return;
        }
        warming = true;
        emitProgress("正在获取 B 站设备指纹…");
        ensureFingerprint(() -> {
            if (hasBuvid()) {
                cooling();
                return;
            }
            // 指纹接口没给，退回老办法：真开一次首页
            probe.loadUrl(HOME);
            // 硬超时放宽到 12s：必须让首页真正跑完，抢跑会拿到登录墙
            main.postDelayed(() -> {
                cooling();
            }, 12000);
        });
    }

    /** 预热收尾：置就绪并放行排队中的空间页 */
    private void cooling() {
        boolean wasWarming = warming;
        warming = false;
        probeReady = true;
        if (wasWarming) emitProgress("预热完成");
        if (pendingSpace != null) {
            String u = pendingSpace;
            pendingSpace = null;
            probe.loadUrl(u);
        }
    }

    // ------------------------------------------------------------------
    // 抓取主流程
    // ------------------------------------------------------------------
    private void refresh(String newMid) {
        if (newMid != null && newMid.matches("\\d{1,20}")) {
            mid = newMid;
            try {
                ctx.getSharedPreferences("bp", Context.MODE_PRIVATE).edit().putString("mid", mid).apply();
            } catch (Exception ignored) {
            }
        }
        final int mySession = ++session;
        statPayload = null;
        domPayload = null;
        pendingParts = 2;
        pageFailed = false;
        final int myMode = mode;

        emitProgress("正在唤醒内置浏览器…");

        // A. HTTP 侧：公开数值接口（同样走内置浏览器的 Cookie 容器）
        new Thread(() -> {
            JSONObject stat = new JSONObject();
            try {
                JSONObject rel = new JSONObject(get("https://api.bilibili.com/x/relation/stat?vmid=" + mid,
                        "https://space.bilibili.com/" + mid));
                if (rel.optInt("code") == 0) {
                    JSONObject d = rel.getJSONObject("data");
                    stat.put("fans", d.optLong("follower"));
                    stat.put("following", d.optLong("following"));
                }
            } catch (Exception ignored) {
            }
            try {
                JSONObject nav = new JSONObject(get("https://api.bilibili.com/x/space/navnum?mid=" + mid,
                        "https://space.bilibili.com/" + mid));
                if (nav.optInt("code") == 0) {
                    JSONObject d = nav.getJSONObject("data");
                    stat.put("archiveCount", d.optLong("video"));
                    JSONObject ch = d.optJSONObject("channel");
                    if (ch != null) stat.put("series", ch.optLong("master"));
                }
            } catch (Exception ignored) {
            }
            try {
                JSONObject up = new JSONObject(get("https://api.bilibili.com/x/space/upstat?mid=" + mid,
                        "https://space.bilibili.com/" + mid));
                if (up.optInt("code") == 0) {
                    JSONObject d = up.optJSONObject("data");
                    if (d != null) {
                        JSONObject arch = d.optJSONObject("archive");
                        if (arch != null) {
                            stat.put("views", arch.optLong("view"));
                            stat.put("danmaku", arch.optLong("danmaku"));
                        }
                        JSONObject likes = d.optJSONObject("likes");
                        if (likes != null) stat.put("likes", likes.optLong("likes"));
                    }
                }
            } catch (Exception ignored) {
            }
            try {
                JSONObject card = new JSONObject(get("https://api.bilibili.com/x/web-interface/card?mid=" + mid,
                        "https://space.bilibili.com/" + mid));
                if (card.optInt("code") == 0) {
                    JSONObject d = card.getJSONObject("data");
                    JSONObject c = d.optJSONObject("card");
                    if (c != null) {
                        stat.put("name", c.optString("name"));
                        stat.put("face", c.optString("face"));
                        stat.put("sign", c.optString("sign"));
                        stat.put("level", c.optInt("level"));
                        stat.put("fans", c.optLong("fans", stat.optLong("fans")));
                    }
                }
            } catch (Exception ignored) {
            }
            main.post(() -> {
                if (mySession != session) return;
                statPayload = stat;
                maybeFinish(mySession);
            });
        }).start();

        // B0. 创作中心：登录且是本人账号时最稳，优先走这条
        if (myMode == MODE_MEMBER || myMode == MODE_AUTO) {
            if (!isLoggedIn()) {
                if (myMode == MODE_MEMBER) {
                    main.post(() -> {
                        if (mySession != session) return;
                        emitNotice("创作中心需要先登录 B 站，且只能读取本人账号");
                        session++;
                        push(merge(), true);
                    });
                }
            } else {
                new Thread(() -> {
                    final JSONObject m = fetchMemberList(mid);
                    if (m != null) {
                        main.post(() -> {
                            if (mySession != session) return;
                            domPayload = m;
                            maybeFinish(mySession);
                        });
                    } else if (myMode == MODE_MEMBER) {
                        main.post(() -> {
                            if (mySession != session) return;
                            emitNotice("创作中心没有返回稿件：确认登录的是本人账号，或换用「空间页」模式");
                            session++;
                            push(merge(), true);
                        });
                    }
                }).start();
            }
        }

        // B1. 接口模式：不渲染页面，直接请求投稿列表接口
        if (myMode == MODE_API) {
            emitProgress("正在直接请求投稿接口…");
            new Thread(() -> {
                final JSONObject api = fetchSpaceApi(mid);
                main.post(() -> {
                    if (mySession != session) return;
                    domPayload = api != null ? api : new JSONObject();
                    try {
                        if (api == null) domPayload.put("reason", "接口没有返回数据");
                    } catch (Exception ignored) {
                    }
                    maybeFinish(mySession);
                });
            }).start();
        }

        // B. 页面侧：真实打开 UP 主空间，等页面渲染完再抓 DOM
        final String spaceUrl = "https://space.bilibili.com/" + mid + "/video";
        if (myMode == MODE_SPACE || myMode == MODE_AUTO) {
        emitProgress("正在加载空间页 " + spaceUrl);

        if (!probeReady) {
            // 预热在跑，排队等它放行；这里只留一个更晚的保险，绝不抢先加载
            pendingSpace = spaceUrl;
            if (!warming) warmUpBrowser();
            main.postDelayed(() -> {
                if (mySession != session) return;
                if (pendingSpace != null) {
                    String u = pendingSpace;
                    pendingSpace = null;
                    probe.loadUrl(u);
                }
            }, 13000);
        } else {
            probe.loadUrl(spaceUrl);
        }
        } else if (myMode == MODE_MEMBER) {
            emitProgress("正在通过创作中心读取稿件…");
        }

        // 兜底超时：25 秒还没齐，就把已有的先给出去
        main.postDelayed(() -> {
            if (mySession == session && (statPayload == null || domPayload == null)) {
                session++;
                emitNotice("列表没读全：点右上角刷新重试，或先登录 B 站");
                JSONObject merged = merge();
                push(merged, true);
            }
        }, 15000);
    }

    private void onProbePageFinished(String url) {
        if (url == null) return;
        if (!url.contains("space.bilibili.com")) {
            if (url.contains("passport.bilibili.com") || url.contains("/login")) {
                // 不再要求用户去设置里手动登录：立刻改走投稿接口补列表
                emitProgress("空间页被拦截，正在改用接口获取列表…");
                final int s2 = session;
                new Thread(() -> {
                    final JSONObject api = fetchSpaceApi(mid);
                    main.post(() -> {
                        if (s2 != session) return;
                        if (api != null && domPayload == null) {
                            domPayload = api;
                            emitNotice("空间页被拦截，已改用接口取到列表");
                            maybeFinish(s2);
                        } else if (domPayload == null) {
                            emitNotice("空间页被拦截且接口无数据：账号可能被风控，稍后再试");
                        }
                    });
                }).start();
            }
            // 预热首页完成：拿到 buvid3 后可以进空间页了
            if (url.contains("bilibili.com")) cooling();
            return;
        }
        emitProgress("页面已加载，正在抽取数据…");
        final int mySession = session;
        main.postDelayed(() -> {
            if (mySession != session) return;
            probe.evaluateJavascript(EXTRACT_JS, value -> {
                JSONObject parsed = null;
                try {
                    String raw = value;
                    if (raw != null && raw.length() > 1) {
                        // evaluateJavascript 返回的是 JSON 编码过的字符串
                        Object decoded = new JSONArray("[" + raw + "]").get(0);
                        if (decoded instanceof String) raw = (String) decoded;
                        parsed = new JSONObject(raw);
                    }
                } catch (Exception e) {
                    parsed = null;
                }
                final JSONObject dom = parsed == null ? new JSONObject() : parsed;
                try {
                    dom.put("pageUrl", url);
                    dom.put("failed", pageFailed);
                } catch (Exception ignored) {
                }

                JSONArray vids = dom.optJSONArray("videos");
                if (vids != null && vids.length() > 0) {
                    domPayload = dom;
                    maybeFinish(mySession);
                    return;
                }

                // DOM 里没有卡片（未登录 / 风控 / 懒加载）：让页面自己再请求一次投稿接口
                emitProgress("页面结构未命中，尝试页面内接口…");
                try {
                    probe.evaluateJavascript(FETCH_JS.replace("__MID__", mid), null);
                } catch (Exception ignored) {
                }

                main.postDelayed(() -> {
                    if (mySession != session) return;
                    if (domPayload == null) {
                        domPayload = dom;
                        maybeFinish(mySession);
                    }
                }, 5200);
            });
        }, 2600);
    }

    private void maybeFinish(int mySession) {
        if (mySession != session) return;
        if (statPayload == null || domPayload == null) return;
        session++;
        push(merge(), false);
    }

    private JSONObject merge() {
        JSONObject out = new JSONObject();
        try {
            out.put("mid", mid);
            out.put("fetchedAt", System.currentTimeMillis());
            JSONObject stat = statPayload == null ? new JSONObject() : statPayload;
            JSONObject dom = domPayload == null ? new JSONObject() : domPayload;

            // 用户信息：接口优先，DOM 兜底
            String name = stat.optString("name", "");
            if (name.isEmpty()) name = dom.optString("name", "");
            String face = stat.optString("face", "");
            if (face.isEmpty()) face = dom.optString("face", "");
            String sign = stat.optString("sign", "");
            if (sign.isEmpty()) sign = dom.optString("sign", "");
            int level = stat.optInt("level", dom.optInt("level", 0));

            out.put("name", name);
            out.put("face", normalizeUrl(face));
            out.put("sign", sign);
            out.put("level", level);
            out.put("fans", stat.has("fans") ? stat.optLong("fans") : dom.optLong("fans", 0));
            out.put("following", stat.optLong("following", dom.optLong("following", 0)));
            out.put("archiveCount", stat.optLong("archiveCount", dom.optLong("archiveCount", 0)));
            out.put("views", stat.optLong("views", 0));
            out.put("likes", stat.optLong("likes", 0));
            out.put("danmaku", stat.optLong("danmaku", 0));

            JSONArray vids = dom.optJSONArray("videos");
            if (vids == null) vids = new JSONArray();
            out.put("videos", vids);
            out.put("videoSource", dom.optString("source", ""));
            out.put("failed", dom.optBoolean("failed", false));
            out.put("pageUrl", dom.optString("pageUrl", ""));
            out.put("loggedIn", isLoggedIn());
        } catch (Exception ignored) {
        }
        return out;
    }

    private void push(JSONObject payload, boolean partial) {
        try {
            payload.put("partial", partial);
        } catch (Exception ignored) {
        }
        final String json = payload.toString();
        main.post(() -> cb.onPayload(json, partial));
    }

    private void emitNotice(String text) {
        if (text == null) return;
        main.post(() -> cb.onNotice(text));
    }

    private void emitProgress(String text) {
        if (text == null) return;
        main.post(() -> cb.onProgress(text));
    }

    public boolean isLoggedIn() {
        String c = CookieManager.getInstance().getCookie("https://api.bilibili.com");
        return c != null && (c.contains("SESSDATA=") || c.contains("DedeUserID="));
    }

    // ------------------------------------------------------------------
    // HTTP
    // ------------------------------------------------------------------
    private String get(String url, String referer) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", UA_DESKTOP);
        c.setRequestProperty("Accept", "application/json, text/plain, */*");
        c.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9");
        if (referer != null) c.setRequestProperty("Referer", referer);
        String origin = originOf(url);
        if (origin != null) c.setRequestProperty("Origin", origin);
        String cookie = cookieOf(url);
        if (cookie != null && !cookie.isEmpty()) c.setRequestProperty("Cookie", cookie);
        InputStream in = c.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        c.disconnect();
        return new String(bo.toByteArray(), "UTF-8");
    }

    private String cookieOf(String url) {
        try {
            android.net.Uri u = android.net.Uri.parse(url);
            String base = u.getScheme() + "://" + u.getHost();
            String c = CookieManager.getInstance().getCookie(base);
            if (c != null && c.contains("SESSDATA=")) {
                try {
                    ctx.getSharedPreferences("bp", Context.MODE_PRIVATE).edit()
                            .putString("bili_cookie", c).apply();
                } catch (Exception ignored) {
                }
            }
            if (c == null || c.isEmpty()) c = CookieManager.getInstance().getCookie(base.replace("api.", "www."));
            if (c == null || c.isEmpty()) c = CookieManager.getInstance().getCookie("https://" + u.getHost());
            return c;
        } catch (Exception e) {
            return null;
        }
    }

    private String originOf(String url) {
        try {
            android.net.Uri u = android.net.Uri.parse(url);
            String h = u.getHost();
            if (h == null) return null;
            if (h.contains("fursuit.tv")) return "https://fursuit.tv";
            if (h.contains("bilibili.com")) return "https://www.bilibili.com";
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------
    // 图片代理：B 站图床校验 Referer，这里统一补头并做两级缓存
    // ------------------------------------------------------------------
    private WebResourceResponse intercept(String url) {
        if (url == null) return null;
        boolean isBiliImg = url.contains("hdslb.com") || url.contains("biliimg.com")
                || url.contains("bilivideo.com/bfs") || url.contains("fursuit.tv");
        if (!isBiliImg) return null;
        byte[] data = imgCache.get(url);
        if (data == null) {
            data = loadImage(url);
            if (data != null) imgCache.put(url, data);
        }
        if (data == null) return null;
        String mime = url.contains(".png") ? "image/png"
                : url.contains(".webp") ? "image/webp"
                : url.contains(".gif") ? "image/gif" : "image/jpeg";
        Map<String, String> headers = new HashMap<>();
        headers.put("Access-Control-Allow-Origin", "*");
        headers.put("Cache-Control", "max-age=86400");
        return new WebResourceResponse(mime, "utf-8", 200, "OK", headers,
                new ByteArrayInputStream(data));
    }

    private byte[] loadImage(String url) {
        String fixed = fixImgUrl(url);
        if (fixed == null) return null;
        byte[] data = loadImageOnce(fixed);
        int at = fixed.indexOf('@');
        if (data == null && at > 0) {
            data = loadImageOnce(fixed.substring(0, at));
        }
        if (data == null && fixed.contains("hdslb")) {
            data = loadImageOnce(fixed.replace("https://", "http://"));
        }
        return data;
    }

    /** 把各种脏 URL 归一：file:// 前缀、// 协议相对、http 明文、https:http 双前缀。 */
    private static String fixImgUrl(String u) {
        if (u == null) return null;
        String s = u.trim();
        if (s.startsWith("file://") && s.length() > 7) {
            s = s.substring(7);
            if (s.startsWith("/")) s = s.substring(1);
            if (!s.startsWith("http")) s = "https://" + s;
        }
        if (s.startsWith("https:http")) s = s.substring(6);
        if (s.startsWith("//")) s = "https:" + s;
        if (s.startsWith("http://")) s = "https://" + s.substring(7);
        if (!s.startsWith("https://")) return null;
        int q = s.indexOf('?');
        String base = q >= 0 ? s.substring(0, q) : s;
        String tail = q >= 0 ? s.substring(q) : "";
        if (base.endsWith(".avif")) base = base.substring(0, base.length() - 5) + ".webp";
        return base + tail;
    }

    private byte[] loadImageOnce(String url) {
        File cacheDir = new File(ctx.getCacheDir(), "img");
        if (!cacheDir.exists()) cacheDir.mkdirs();
        File f = new File(cacheDir, md5(url));
        if (f.exists() && f.length() > 512) {
            try {
                return readAll(new java.io.FileInputStream(f));
            } catch (Exception ignored) {
            }
        }
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(12000);
            c.setReadTimeout(20000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", UA_DESKTOP);
            c.setRequestProperty("Referer",
                    url.contains("fursuit.tv") ? "https://fursuit.tv/" : "https://www.bilibili.com/");
            c.setRequestProperty("Accept", "image/webp,image/apng,image/*,*/*;q=0.8");
            if (c.getResponseCode() >= 400) {
                c.disconnect();
                return null;
            }
            byte[] data = readAll(c.getInputStream());
            c.disconnect();
            if (data == null || data.length < 512) return null;
            try {
                FileOutputStream fo = new FileOutputStream(f);
                fo.write(data);
                fo.close();
            } catch (Exception ignored) {
            }
            return data;
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return bo.toByteArray();
    }

    private static String md5(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] d = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(s.hashCode());
        }
    }

    private static String normalizeUrl(String u) {
        if (u == null) return "";
        if (u.startsWith("//")) return "https:" + u;
        return u;
    }

    // ------------------------------------------------------------------
    // JsBridge
    // ------------------------------------------------------------------
    public class Api {
        @JavascriptInterface
        public String bootstrap() {
            JSONObject o = new JSONObject();
            try {
                o.put("mid", mid);
                o.put("loggedIn", isLoggedIn());
                o.put("version", "2.3.4-beta4");
                o.put("mode", getMode());
                o.put("fsEnabled", fsEnabled);
                o.put("fsUser", fsUser);
                o.put("fsMode", getFsMode());
                o.put("fsLoggedIn", fsLoggedIn());
            } catch (Exception ignored) {
            }
            return o.toString();
        }

        @JavascriptInterface
        public void refresh(String newMid) {
            main.post(() -> refresh(newMid));
        }

        @JavascriptInterface
        public void setMid(String newMid) {
            if (newMid != null && newMid.matches("\\d{1,20}")) {
                mid = newMid;
                try {
                    ctx.getSharedPreferences("bp", Context.MODE_PRIVATE).edit().putString("mid", mid).apply();
                } catch (Exception ignored) {
                }
            }
        }

        /** 刷新当前 UP（不带参数，避免界面传了空串导致刷错人）。 */
        @JavascriptInterface
        public void refresh() {
            main.post(() -> refresh((String) null));
        }

        @JavascriptInterface
        public void openLogin() {
            main.post(() -> cb.onRequestLogin(false));
        }

        @JavascriptInterface
        public void openUrl(String url) {
            if (url == null) return;
            main.post(() -> openExternal(url));
        }

        /** 单个视频的详细数据（播放/点赞/投币/收藏/弹幕/评论/转粉），异步回传。 */
        @JavascriptInterface
        public void videoStat(final String bvid) {
            if (bvid == null || bvid.length() < 4) return;
            main.post(() -> new Thread(() -> {
                String json = buildVideoJson(bvid);
                main.post(() -> cb.onVideoDetail(json));
            }).start());
        }

        @JavascriptInterface
        public void setMode(String m) {
            int v = MODE_AUTO;
            if ("member".equals(m)) v = MODE_MEMBER;
            else if ("space".equals(m)) v = MODE_SPACE;
            else if ("api".equals(m)) v = MODE_API;
            mode = v;
            try {
                ctx.getSharedPreferences("bp", Context.MODE_PRIVATE).edit().putInt("mode", v).apply();
            } catch (Exception ignored) {
            }
        }

        @JavascriptInterface
        public void setFsEnabled(boolean on) {
            fsEnabled = on;
            try {
                ctx.getSharedPreferences("bp", Context.MODE_PRIVATE).edit().putBoolean("fs_enabled", on).apply();
            } catch (Exception ignored) {
            }
            if (on) refreshFsInternal(null);
        }

        @JavascriptInterface
        public void setFsUser(String u) {
            if (u == null) return;
            fsUser = u.trim();
            try {
                ctx.getSharedPreferences("bp", Context.MODE_PRIVATE).edit().putString("fs_user", fsUser).apply();
            } catch (Exception ignored) {
            }
            if (fsEnabled) refreshFsInternal(null);
        }

        @JavascriptInterface
        public void setFsMode(String m) {
            int v = 0;
            if ("api".equals(m)) v = 1;
            else if ("web".equals(m)) v = 2;
            fsMode = v;
            try {
                ctx.getSharedPreferences("bp", Context.MODE_PRIVATE).edit().putInt("fs_mode", v).apply();
            } catch (Exception ignored) {
            }
        }

        @JavascriptInterface
        public String getFsMode() {
            return fsMode == 1 ? "api" : fsMode == 2 ? "web" : "auto";
        }

        @JavascriptInterface
        public void refreshFs(String u) {
            refreshFsInternal(u);
        }

        @JavascriptInterface
        public String fsState() {
            JSONObject o = new JSONObject();
            try {
                o.put("enabled", fsEnabled);
                o.put("user", fsUser);
                o.put("mode", getFsMode());
                o.put("loggedIn", fsLoggedIn());
            } catch (Exception ignored) {
            }
            return o.toString();
        }

        @JavascriptInterface
        public void openFsLogin() {
            main.post(() -> cb.onRequestLogin(true));
        }

        @JavascriptInterface
        public String getMode() {
            return mode == MODE_MEMBER ? "member" : mode == MODE_SPACE ? "space"
                    : mode == MODE_API ? "api" : "auto";
        }

        @JavascriptInterface
        public String cookieState() {
            return isLoggedIn() ? "1" : "0";
        }
    }

    // ------------------------------------------------------------------
    // 数据源：创作中心稿件列表 / 投稿列表接口
    // ------------------------------------------------------------------
    /** 登录账号的 UID（Cookie 里的 DedeUserID）。 */
    private String loginMid() {
        try {
            String c = CookieManager.getInstance().getCookie("https://api.bilibili.com");
            if (c == null) return null;
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("DedeUserID=(\\d+)").matcher(c);
            return m.find() ? m.group(1) : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** 创作中心稿件列表，只有本人账号才有数据。 */
    private JSONObject fetchMemberList(String targetMid) {
        try {
            String lm = loginMid();
            if (lm == null || !lm.equals(targetMid)) return null;
            String raw = get("https://member.bilibili.com/x/web/archives?status=is_pubing,pubed,not_pubed"
                            + "&pn=1&ps=10&order=pubdate&coop=1&interactive=1",
                    "https://member.bilibili.com/platform/upload-manager/article");
            JSONObject j = new JSONObject(raw);
            if (j.optInt("code") != 0) return null;
            JSONObject d = j.optJSONObject("data");
            if (d == null) return null;
            JSONArray arcs = d.optJSONArray("arc_audits");
            if (arcs == null || arcs.length() == 0) return null;

            JSONArray vids = new JSONArray();
            for (int i = 0; i < arcs.length() && vids.length() < 10; i++) {
                JSONObject item = arcs.optJSONObject(i);
                if (item == null) continue;
                JSONObject a = item.optJSONObject("Archive");
                if (a == null) a = item;
                String bvid = a.optString("bvid", "");
                if (bvid.isEmpty()) continue;
                JSONObject st = a.optJSONObject("stat");
                JSONObject v = new JSONObject();
                v.put("bvid", bvid);
                v.put("title", a.optString("title", ""));
                v.put("pic", normalizeUrl(a.optString("cover", "")));
                v.put("duration", secToClock(a.optInt("duration", 0)));
                long ct = a.optLong("ctime", a.optLong("ptime", 0));
                if (ct > 0) {
                    java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("MM-dd");
                    v.put("date", f.format(new java.util.Date(ct * 1000)));
                } else {
                    v.put("date", "");
                }
                long pv = 0L, dm = 0L;
                if (st != null) {
                    pv = st.optLong("view", st.optLong("play", 0L));
                    dm = st.optLong("danmaku", st.optLong("video_review", 0L));
                }
                if (pv == 0L) pv = a.optLong("view", a.optLong("play", 0L));
                if (dm == 0L) dm = a.optLong("danmaku", a.optLong("video_review", 0L));
                v.put("play", String.valueOf(pv));
                v.put("danmaku", String.valueOf(dm));
                v.put("url", "https://www.bilibili.com/video/" + bvid);
                vids.put(v);
            }
            if (vids.length() == 0) return null;
            JSONObject out = new JSONObject();
            out.put("ok", true);
            out.put("source", "member");
            out.put("videos", vids);
            JSONObject page = d.optJSONObject("page");
            if (page != null) out.put("archiveCount", page.optLong("total", 0));
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    /** 直接请求空间投稿列表接口（Java 侧，不带页面上下文）。 */
    private JSONObject fetchSpaceApi(String targetMid) {
        try {
            String raw = get("https://api.bilibili.com/x/space/arc/search?mid=" + targetMid
                            + "&ps=10&pn=1&order=pubdate",
                    "https://space.bilibili.com/" + targetMid + "/video");
            JSONObject j = new JSONObject(raw);
            if (j.optInt("code") != 0) return null;
            JSONObject d = j.optJSONObject("data");
            if (d == null) return null;
            JSONObject list = d.optJSONObject("list");
            JSONArray vl = list == null ? null : list.optJSONArray("vlist");
            if (vl == null || vl.length() == 0) return null;
            JSONArray vids = new JSONArray();
            for (int i = 0; i < vl.length() && i < 10; i++) {
                JSONObject x = vl.optJSONObject(i);
                if (x == null) continue;
                JSONObject v = new JSONObject();
                v.put("bvid", x.optString("bvid", ""));
                v.put("title", x.optString("title", ""));
                v.put("pic", normalizeUrl(x.optString("pic", "")));
                v.put("duration", secToClock(x.optInt("length", 0)));
                long ct = x.optLong("created", 0);
                if (ct > 0) {
                    java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("MM-dd");
                    v.put("date", f.format(new java.util.Date(ct * 1000)));
                } else {
                    v.put("date", "");
                }
                v.put("play", String.valueOf(x.optLong("play", 0)));
                v.put("danmaku", String.valueOf(x.optLong("video_review", 0)));
                v.put("url", "https://www.bilibili.com/video/" + v.optString("bvid"));
                vids.put(v);
            }
            JSONObject out = new JSONObject();
            out.put("ok", true);
            out.put("source", "space-api");
            out.put("videos", vids);
            JSONObject pg = d.optJSONObject("page");
            if (pg != null) out.put("archiveCount", pg.optLong("count", 0));
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    private static String secToClock(int sec) {
        if (sec <= 0) return "";
        int h = sec / 3600, m = (sec % 3600) / 60, s = sec % 60;
        if (h > 0) return String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(java.util.Locale.US, "%02d:%02d", m, s);
    }


    // ==================================================================
    // 兽频道（Fursuit.TV）：/api/users、/api/today/users、/api/relationships
    // ==================================================================
    private static final String FS_API = "https://api.fursuit.tv/api";
    private static final String FS_REF = "https://fursuit.tv/";

    private void refreshFsInternal(String newUser) {
        if (newUser != null) {
            String t = newUser.trim();
            if (t.length() > 0) {
                fsUser = t;
                try {
                    ctx.getSharedPreferences("bp", Context.MODE_PRIVATE).edit().putString("fs_user", t).apply();
                } catch (Exception ignored) {
                }
            }
        }
        if (!fsEnabled) return;
        final int myS = ++fsSession;
        final String u = fsUser;
        main.post(() -> cb.onFsProgress("正在读取兽频道…"));
        if (fsMode == 2) {
            loadFsPage(u, myS);
            return;
        }
        new Thread(() -> {
            final JSONObject out = fetchFsApi(u);
            main.post(() -> {
                if (myS != fsSession) return;
                if (out != null) {
                    pushFs(out, false);
                } else if (fsMode == 0) {
                    loadFsPage(u, myS);
                } else {
                    pushFs(fsErrorPayload("接口没有返回数据：确认用户名，或换成「页面」模式"), true);
                }
            });
        }).start();
    }

    private JSONObject fsErrorPayload(String msg) {
        JSONObject o = new JSONObject();
        try {
            o.put("ok", false);
            o.put("msg", msg);
            o.put("username", fsUser);
            o.put("fetchedAt", System.currentTimeMillis());
        } catch (Exception ignored) {
        }
        return o;
    }

    private JSONObject fetchFsApi(String user) {
        try {
            JSONObject ur = new JSONObject(get(FS_API + "/users/" + android.net.Uri.encode(user), FS_REF));
            if (!ur.optBoolean("success", false)) return null;
            JSONObject p = ur.optJSONObject("user");
            if (p == null) return null;
            JSONObject tj = null, rj = null;
            try {
                tj = new JSONObject(get(FS_API + "/today/users/" + android.net.Uri.encode(user)
                        + "?platform=web&limit=30", FS_REF));
            } catch (Exception ignored) {
            }
            long uid = p.optLong("id", 0);
            if (uid > 0) {
                try {
                    rj = new JSONObject(get(FS_API + "/relationships/user/" + uid, FS_REF));
                } catch (Exception ignored) {
                }
            }
            return buildFsPayload(p, tj, rj, "api");
        } catch (Exception e) {
            return null;
        }
    }

    private JSONObject buildFsPayload(JSONObject p, JSONObject tj, JSONObject rj, String src) {
        JSONObject out = new JSONObject();
        try {
            out.put("ok", true);
            out.put("source", src);
            out.put("username", p.optString("username", ""));
            out.put("nickname", p.optString("nickname", ""));
            out.put("avatar", normalizeUrl(p.optString("avatar_url", "")));
            out.put("banner", normalizeUrl(p.optString("page_banner", "")));
            out.put("species", p.optString("fursuit_species", ""));
            out.put("location", p.optString("location", ""));
            out.put("intro", p.optString("introduction", ""));
            out.put("level", p.optInt("platform_level", 0));
            out.put("views", p.optLong("view_count", 0));
            out.put("likes", p.optLong("like_count", 0));
            out.put("userId", p.optLong("id", 0));
            String joined = p.optString("created_at", "");
            out.put("joinedAt", joined.length() >= 10 ? joined.substring(0, 10) : joined);

            long relCount = 0;
            JSONArray relArr = rj == null ? null : rj.optJSONArray("relationships");
            if (relArr != null) relCount = relArr.length();
            out.put("relationships", relCount);

            JSONArray chars = p.optJSONArray("characters");
            JSONArray cs = new JSONArray();
            if (chars != null) {
                for (int i = 0; i < chars.length(); i++) {
                    JSONObject c = chars.optJSONObject(i);
                    if (c == null) continue;
                    JSONObject o = new JSONObject();
                    o.put("name", c.optString("name", ""));
                    o.put("species", c.optString("species", ""));
                    o.put("gender", c.optString("gender", ""));
                    JSONArray imgs = c.optJSONArray("images");
                    o.put("img", imgs != null && imgs.length() > 0 ? normalizeUrl(imgs.optString(0, "")) : "");
                    cs.put(o);
                }
            }
            out.put("characters", cs);

            JSONObject data = tj == null ? null : tj.optJSONObject("data");
            JSONArray todays = data == null ? null : data.optJSONArray("todays");
            JSONArray ts = new JSONArray();
            long sumViews = 0, sumPaws = 0;
            if (todays != null) {
                for (int i = 0; i < todays.length(); i++) {
                    JSONObject t = todays.optJSONObject(i);
                    if (t == null) continue;
                    JSONObject o = new JSONObject();
                    o.put("id", t.optLong("id", 0));
                    o.put("date", t.optString("publish_date", ""));
                    String cap = t.optString("caption_suffix", "");
                    if (cap.isEmpty()) cap = t.optString("caption", "");
                    o.put("caption", cap);
                    String cover = "";
                    JSONArray urls = t.optJSONArray("image_urls");
                    if (urls != null && urls.length() > 0) cover = urls.optString(0, "");
                    if (cover.isEmpty()) {
                        JSONArray imgs = t.optJSONArray("images");
                        if (imgs != null && imgs.length() > 0) {
                            JSONObject im = imgs.optJSONObject(0);
                            if (im != null) cover = im.optString("url", "");
                        }
                    }
                    o.put("cover", normalizeUrl(cover));
                    long v = t.optLong("view_count", 0);
                    long pw = t.optLong("paw_count", 0);
                    o.put("views", v);
                    o.put("paws", pw);
                    o.put("comments", t.optLong("comment_count", 0));
                    o.put("images", t.optInt("image_count", 1));
                    o.put("url", "https://fursuit.tv/@" + p.optString("username", "") + "/today/" + t.optLong("id", 0));
                    sumViews += v;
                    sumPaws += pw;
                    ts.put(o);
                }
            }
            out.put("today", ts);
            out.put("todayCount", ts.length());
            out.put("hasMore", data != null && data.optBoolean("has_more", false));
            out.put("todayViews", sumViews);
            out.put("todayPaws", sumPaws);
            out.put("fetchedAt", System.currentTimeMillis());
        } catch (Exception ignored) {
        }
        return out;
    }

    private void pushFs(JSONObject payload, boolean partial) {
        try {
            payload.put("partial", partial);
        } catch (Exception ignored) {
        }
        final String fsJson = payload.toString();
        main.post(() -> cb.onFsPayload(fsJson));
    }

    private void loadFsPage(String user, int myS) {
        main.post(() -> cb.onFsProgress("正在通过内置浏览器读取兽频道…"));
        main.post(() -> {
            try {
                if (fsProbe == null) buildFsProbe();
                fsProbe.loadUrl("https://fursuit.tv/@" + user);
            } catch (Exception e) {
                pushFs(fsErrorPayload("内置浏览器启动失败：" + e.getMessage()), true);
            }
        });
        main.postDelayed(() -> {
            if (myS == fsSession) {
                pushFs(fsErrorPayload("读取超时：兽频道页面没有在 20 秒内返回数据"), true);
            }
        }, 20000);
    }

    private void buildFsProbe() {
        fsProbe = new WebView(ctx);
        WebSettings ps = fsProbe.getSettings();
        ps.setJavaScriptEnabled(true);
        ps.setDomStorageEnabled(true);
        ps.setDatabaseEnabled(true);
        ps.setUserAgentString(UA_DESKTOP);
        ps.setLoadsImagesAutomatically(false);
        ps.setBlockNetworkImage(true);
        ps.setCacheMode(WebSettings.LOAD_DEFAULT);
        if (Build.VERSION.SDK_INT >= 21) {
            ps.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(fsProbe, true);

        fsProbe.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void deliver(String json) {
                if (json == null) return;
                main.post(() -> {
                    try {
                        JSONObject o = new JSONObject(json);
                        if (!"fs".equals(o.optString("kind"))) return;
                        JSONObject pr = o.optJSONObject("p");
                        JSONObject p = pr == null ? null : pr.optJSONObject("user");
                        if (p == null) {
                            pushFs(fsErrorPayload(o.optString("error", "兽频道页面没有返回数据")), true);
                            return;
                        }
                        JSONObject out = buildFsPayload(p, o.optJSONObject("t"), o.optJSONObject("r"), "web");
                        fsSession++;
                        pushFs(out, false);
                    } catch (Exception ignored) {
                    }
                });
            }
        }, "FsProbe");

        fsProbe.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                if (url == null || !url.contains("fursuit.tv")) return;
                final String user = fsUser;
                main.postDelayed(() -> {
                    try {
                        fsProbe.evaluateJavascript(FS_FETCH_JS.replace("__USER__", user), null);
                    } catch (Exception ignored) {
                    }
                }, 1800);
            }
        });

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                (int) (1180 * ctx.getResources().getDisplayMetrics().density),
                (int) (900 * ctx.getResources().getDisplayMetrics().density));
        fsProbe.setAlpha(0.02f);
        if (hostView != null && fsProbe.getParent() == null) hostView.addView(fsProbe, lp);
    }

    private static final String FS_FETCH_JS =
            "(function(){"
            + "var u='__USER__';"
            + "function send(o){try{if(window.FsProbe)window.FsProbe.deliver(JSON.stringify(o));}catch(e){}}"
            + "var opt={credentials:'include'};"
            + "Promise.all(["
            + "fetch('https://api.fursuit.tv/api/users/'+u,opt).then(function(r){return r.json()}).catch(function(){return null}),"
            + "fetch('https://api.fursuit.tv/api/today/users/'+u+'?platform=web&limit=30',opt).then(function(r){return r.json()}).catch(function(){return null})"
            + "]).then(function(a){"
            + "var p=(a[0]&&a[0].user)||null;"
            + "if(!p){send({kind:'fs',error:'页面接口没有返回用户数据'});return;}"
            + "fetch('https://api.fursuit.tv/api/relationships/user/'+p.id,opt)"
            + ".then(function(r){return r.json()}).catch(function(){return null})"
            + ".then(function(rel){send({kind:'fs',p:a[0],t:a[1],r:rel});});"
            + "}).catch(function(e){send({kind:'fs',error:String(e)});});"
            + "})();";

    private boolean fsLoggedIn() {
        try {
            String c = CookieManager.getInstance().getCookie("https://fursuit.tv");
            if (c == null || c.isEmpty()) return false;
            return c.contains("token") || c.contains("session") || c.contains("jwt")
                    || c.contains("auth") || c.contains("sid");
        } catch (Exception e) {
            return false;
        }
    }

    // ------------------------------------------------------------------
    // 单个视频详情：走 web-interface/view，登录后再试创作中心的转粉数据
    // ------------------------------------------------------------------
    private String buildVideoJson(String bvid) {
        JSONObject out = new JSONObject();
        try {
            out.put("ok", false);
            out.put("bvid", bvid);
            String raw = get("https://api.bilibili.com/x/web-interface/view?bvid=" + bvid,
                    "https://www.bilibili.com/video/" + bvid);
            JSONObject j = new JSONObject(raw);
            if (j.optInt("code") != 0) {
                out.put("msg", j.optString("message", "读取失败"));
                return out.toString();
            }
            JSONObject d = j.optJSONObject("data");
            if (d == null) {
                out.put("msg", "无数据");
                return out.toString();
            }
            out.put("ok", true);
            out.put("title", d.optString("title"));
            out.put("pic", d.optString("pic"));
            out.put("desc", d.optString("desc"));
            out.put("pubdate", d.optLong("pubdate"));
            out.put("duration", d.optInt("duration"));
            out.put("tname", d.optString("tname"));
            out.put("aid", d.optLong("aid"));
            JSONObject owner = d.optJSONObject("owner");
            if (owner != null) out.put("owner", owner.optString("name"));
            JSONObject st = d.optJSONObject("stat");
            if (st != null) {
                out.put("view", st.optLong("view"));
                out.put("danmaku", st.optLong("danmaku"));
                out.put("reply", st.optLong("reply"));
                out.put("favorite", st.optLong("favorite"));
                out.put("coin", st.optLong("coin"));
                out.put("share", st.optLong("share"));
                out.put("like", st.optLong("like"));
            }
            // 转粉只有创作中心有，且要求是当前账号自己的稿件；拿不到就留空
            long aid = out.optLong("aid", 0);
            if (aid > 0 && isLoggedIn()) {
                try {
                    String m = get("https://member.bilibili.com/x/web/data/v2/archive/stat?aid=" + aid + "&type=1",
                            "https://member.bilibili.com/");
                    JSONObject mj = new JSONObject(m);
                    if (mj.optInt("code") == 0) {
                        JSONObject md = mj.optJSONObject("data");
                        long fans = findNum(md, "fans", 0);
                        if (fans > 0) out.put("fansIncr", fans);
                    }
                } catch (Exception ignored) {
                }
            }
        } catch (Exception e) {
            try {
                out.put("msg", "网络异常：" + e.getClass().getSimpleName());
            } catch (Exception ignored) {
            }
        }
        return out.toString();
    }

    /** 在任意层级里找名字带关键字的第一个数字，用于兼容创作中心不断变化的返回结构。 */
    private static long findNum(JSONObject o, String keyPart, int depth) {
        if (o == null || depth > 3) return 0;
        java.util.Iterator<String> it = o.keys();
        java.util.ArrayList<String> keys = new java.util.ArrayList<>();
        while (it.hasNext()) keys.add(it.next());
        for (String k : keys) {
            if (k.toLowerCase().contains(keyPart)) {
                Object v = o.opt(k);
                if (v instanceof Number) return ((Number) v).longValue();
                try {
                    long n = Long.parseLong(String.valueOf(v));
                    if (n > 0) return n;
                } catch (Exception ignored) {
                }
            }
        }
        for (String k : keys) {
            Object v = o.opt(k);
            if (v instanceof JSONObject) {
                long r = findNum((JSONObject) v, keyPart, depth + 1);
                if (r > 0) return r;
            }
        }
        return 0;
    }

    // ------------------------------------------------------------------
    // 注入到 B 站空间页的抽取脚本
    // ------------------------------------------------------------------
    private static final String EXTRACT_JS =
            "(function(){try{"
            + "var out={ok:true,source:'space-dom',videos:[],name:'',face:'',sign:'',level:0,archiveCount:0};"
            + "function txt(el){return el?((el.textContent||'').replace(/\\s+/g,' ').trim()):'';}"
            + "function abs(u){if(!u)return '';u=String(u).trim();"
            + "if(u.indexOf('https:http')===0)u=u.slice(6);"
            + "if(u.indexOf('//')===0)return 'https:'+u;"
            + "if(u.indexOf('http://')===0)return 'https://'+u.slice(7);"
            + "if(u.indexOf('data:')===0||u.indexOf('blob:')===0)return '';"
            + "return u;}"
            + "function pickImg(card){var im=card.querySelectorAll('img');"
            + "for(var i=0;i<im.length;i++){var a=abs(im[i].getAttribute('data-src')||im[i].getAttribute('src')||'');if(a&&a.indexOf('hdslb')>-1)return a;}"
            + "for(var j=0;j<im.length;j++){var b=abs(im[j].getAttribute('data-src')||im[j].getAttribute('src')||'');if(b)return b;}"
            + "return '';}"
            + "function toDur(s){s=String(s||'').trim();var m=s.match(/(\\d{1,2}:\\d{2}(?::\\d{2})?)/);return m?m[1]:s;}"
            + "try{var st=window.__INITIAL_STATE__||null;"
            + "if(st){var u=st.user||null;if(u){out.name=u.name||out.name;out.face=abs(u.face||'');out.sign=u.sign||'';out.level=(u.level_info&&u.level_info.current)||u.level||0;}}}catch(e){}"
            + "if(!out.name){out.name=txt(document.querySelector('#h-name,.nickname,.h-name,.up-name'));}"
            + "if(!out.face){var hi=document.querySelector('.h-avatar img,#h-avatar img,.avatar img');if(hi)out.face=abs(hi.getAttribute('src')||hi.getAttribute('data-src')||'');}"
            + "if(!out.sign){out.sign=txt(document.querySelector('.h-sign,#h-sign'));}"
            + "var links=document.querySelectorAll('a[href*=\"/video/BV\"]');"
            + "var seen={};var list=[];"
            + "for(var i=0;i<links.length;i++){var a=links[i];var m=(a.href||'').match(/\\/video\\/(BV[0-9A-Za-z]+)/);"
            + "if(!m)continue;var bv=m[1];if(seen[bv])continue;"
            + "var card=a.closest('.bili-video-card,.small-item,.video-card,.items__item,.video-item,li')||a.parentElement;if(!card)continue;"
            + "var title=txt(card.querySelector('.bili-video-card__info--tit,.title,h3'))||a.getAttribute('title')||txt(a);"
            + "if(!title||title.length<2)continue;"
            + "var play='',danmaku='';"
            + "var spans=card.querySelectorAll('.bili-video-card__stats span,.bili-video-card__stats--item span');"
            + "for(var si=0;si<spans.length;si++){var ti=spans[si].getAttribute('title')||'';"
            + "var tx=txt(spans[si]);if(!tx)continue;"
            + "if(/弹幕|评论|danmaku/i.test(ti)){if(!danmaku)danmaku=tx;}"
            + "else if(/播放|观看|play/i.test(ti)){if(!play)play=tx;}"
            + "else if(/点赞|liked?/i.test(ti)){continue;}"
            + "else if(!play&&si===0)play=tx;else if(!danmaku&&si===1)danmaku=tx;}"
            + "if(!play||!danmaku){var rawAll=txt(card).replace(/[·]/g,' ');"
            + "var nums=rawAll.match(/(\\d+(?:\\.\\d+)?\\s*[万亿]?)/g)||[];"
            + "var kv=[];for(var ni=0;ni<nums.length;ni++){var q=nums[ni].replace(/\\s/g,'');if(/^\\d{1,2}:\\d{2}/.test(q))continue;if(q)kv.push(q);}"
            + "if(!play&&kv.length>0)play=kv[0];if(!danmaku&&kv.length>1)danmaku=kv[1];}"
            + "if(!play){var pm=txt(card).match(/([0-9]+(?:\\.[0-9]+)?万?)\\s*(?:播放|观看)/);if(pm)play=pm[1];}"
            + "var dur=toDur(txt(card.querySelector('.bili-video-card__stats__duration,.length,.duration')));"
            + "var date=txt(card.querySelector('.bili-video-card__info--date,.time,.date')).replace(/^·\\s*/,'');"
            + "seen[bv]=1;list.push({bvid:bv,title:title,pic:pickImg(card),play:play,danmaku:danmaku,duration:dur,date:date,url:'https://www.bilibili.com/video/'+bv});"
            + "if(list.length>=10)break;}"
            + "out.videos=list;"
            + "if(!out.videos.length){try{var st2=window.__INITIAL_STATE__;"
            + "function findV(o,d){if(!o||d>5)return null;"
            + "if(Object.prototype.toString.call(o)==='[object Array]'){if(o.length&&o[0]&&o[0].bvid)return o;"
            + "for(var i=0;i<o.length;i++){var r=findV(o[i],d+1);if(r)return r;}return null;}"
            + "if(o.vlist&&o.vlist.length)return o.vlist;"
            + "for(var k in o){try{var r2=findV(o[k],d+1);if(r2)return r2;}catch(e){}}return null;}"
            + "var vl=findV(st2,0);"
            + "if(vl){for(var n=0;n<vl.length&&out.videos.length<10;n++){var x=vl[n];"
            + "out.videos.push({bvid:x.bvid,title:x.title,pic:abs(x.pic),play:String(x.play||''),danmaku:String(x.video_review||''),duration:toDur(x.length),date:'',url:'https://www.bilibili.com/video/'+x.bvid});}"
            + "out.source='initial-state';}}catch(e){}}"
            + "var cntEl=document.querySelector('.nav-statistics__item-num,.n-statistics .n-data-v');"
            + "if(cntEl){var c=parseInt(txt(cntEl).replace(/[^0-9]/g,''),10);if(!isNaN(c))out.archiveCount=c;}"
            + "if(!out.videos.length){out.ok=false;out.reason=(document.body?document.body.innerText.slice(0,200):'empty');}"
            + "return JSON.stringify(out);"
            + "}catch(e){return JSON.stringify({ok:false,reason:String(e),videos:[]});}})();";

    /**
     * DOM 抽取失败时的兜底：在空间页的页面上下文里直接请求投稿列表接口。
     * 因为请求发自 space.bilibili.com 本身，会自动携带该浏览器的完整 Cookie。
     */
    private static final String FETCH_JS =
            "(function(){var mid='__MID__';"
            + "function abs(u){if(!u)return '';u=String(u).trim();"
            + "if(u.indexOf('https:http')===0)u=u.slice(6);"
            + "if(u.indexOf('//')===0)return 'https:'+u;"
            + "if(u.indexOf('http://')===0)return 'https://'+u.slice(7);return u;}"
            + "function dur(s){s=String(s||'');var p=s.split(':');if(p.length===2){return (p[0].length<2?'0'+p[0]:p[0])+':'+p[1];}return s;}"
            + "function dt(ts){if(!ts)return '';var d=new Date(ts*1000);if(isNaN(d.getTime()))return '';return (d.getMonth()+1)+'-'+d.getDate();}"
            + "function send(o){try{if(window.BiliProbe)window.BiliProbe.deliver(JSON.stringify(o));}catch(e){}}"
            + "var out={ok:false,source:'space-api',videos:[],name:'',face:'',sign:'',level:0,archiveCount:0};"
            + "try{var st=window.__INITIAL_STATE__;if(st&&st.user){out.name=st.user.name||'';out.face=abs(st.user.face||'');out.sign=st.user.sign||'';}}catch(e){}"
            + "fetch('https://api.bilibili.com/x/space/arc/search?mid='+mid+'&ps=10&pn=1&order=pubdate',{credentials:'include'})"
            + ".then(function(r){return r.json()})"
            + ".then(function(j){"
            + "if(j&&j.code===0&&j.data&&j.data.list&&j.data.list.vlist){"
            + "var v=j.data.list.vlist;out.ok=true;"
            + "for(var i=0;i<v.length&&i<10;i++){var x=v[i];"
            + "out.videos.push({bvid:x.bvid,title:x.title,pic:abs(x.pic),play:String(x.play||''),danmaku:String(x.video_review||''),duration:dur(x.length),date:dt(x.created),url:'https://www.bilibili.com/video/'+x.bvid});}"
            + "if(j.data.page&&j.data.page.count)out.archiveCount=j.data.page.count;"
            + "send(out);}else{out.reason='code-'+((j&&j.code)||'?');send(out);}"
            + "}).catch(function(e){out.reason=String(e);send(out);});"
            + "})();";
}
