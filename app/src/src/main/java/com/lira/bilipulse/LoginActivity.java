package com.lira.bilipulse;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 内置浏览器的“登录标签页”。
 *
 * 用桌面 UA 请求 passport 的 PC 版登录页（移动版没有扫码二维码），
 * 与主界面的探针 WebView 共用同一个 Cookie 容器，扫码一次即可长期复用。
 */
public class LoginActivity extends Activity {

    /** 外部指定要打开的登录页：站点名、URL、Cookie 检测方式。 */
    public static final String EXTRA_URL = "login_url";
    public static final String EXTRA_TITLE = "login_title";
    public static final String EXTRA_WEBSITE = "login_site"; // bili | fursuit

    /** 与探针完全一致的桌面标识，避免风控看到两套指纹。 */
    private static final String UA_DESKTOP =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36 Edg/126.0.0.0";

    private static final String LOGIN_URL = "https://passport.bilibili.com/login";

    private WebView web;
    private boolean finished;
    private String loginUrl = LOGIN_URL;
    private String loginTitle = "哔哩哔哩登录";
    private String website = "bili";
    private long lastCheck;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            boot();
        } catch (Throwable t) {
            // 内置 WebView 出任何问题都不让整个 App 闪退，直接在页面上报出来
            showFailure(t);
        }
    }

    private void boot() {
        if (getIntent() != null) {
            String u = getIntent().getStringExtra(EXTRA_URL);
            String t = getIntent().getStringExtra(EXTRA_TITLE);
            String w = getIntent().getStringExtra(EXTRA_WEBSITE);
            if (u != null && !u.isEmpty()) loginUrl = u;
            if (t != null && !t.isEmpty()) loginTitle = t;
            if (w != null && !w.isEmpty()) website = w;
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#F3F3F3"));
        setContentView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 系统栏配色必须放在 setContentView 之后：onCreate 里 decor 还没建好，
        // Android 11+ 的 getInsetsController() 此时是 null，直接调会 NPE 闪退。
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        getWindow().setStatusBarColor(Color.parseColor("#FBFBFB"));
        if (Build.VERSION.SDK_INT >= 30) {
            android.view.WindowInsetsController ic = getWindow().getInsetsController();
            if (ic != null) {
                ic.setSystemBarsAppearance(
                        android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
                        android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
            }
        } else if (Build.VERSION.SDK_INT >= 23) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }

        root.addView(buildBar(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.WHITE);
        root.addView(frame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setUserAgentString(UA_DESKTOP);
        s.setLoadsImagesAutomatically(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setTextZoom(100);
        if (Build.VERSION.SDK_INT >= 21) {
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        }
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return false;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                try {
                    checkLogin();
                } catch (Throwable ignored) {
                }
            }
        });

        frame.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        web.loadUrl(loginUrl);
    }

    /** 失败兜底：把原因写成可读文本，方便截图反馈，而不是闪退。 */
    private void showFailure(Throwable t) {
        try {
            StringBuilder sb = new StringBuilder();
            sb.append(t.getClass().getSimpleName()).append(": ").append(t.getMessage()).append("\n\n");
            StackTraceElement[] st = t.getStackTrace();
            for (int i = 0; i < st.length && i < 6; i++) sb.append("    at ").append(st[i]).append("\n");
            android.widget.ScrollView sv = new android.widget.ScrollView(this);
            TextView tv = new TextView(this);
            tv.setText(sb.toString());
            tv.setTextSize(12);
            tv.setTextColor(Color.parseColor("#E4000000"));
            tv.setPadding(dp(16), dp(16), dp(16), dp(16));
            tv.setTextIsSelectable(true);
            sv.addView(tv);
            new android.app.AlertDialog.Builder(this)
                    .setTitle("登录页打不开")
                    .setView(sv)
                    .setPositiveButton("关闭", (d, w) -> finish())
                    .setCancelable(false)
                    .show();
        } catch (Throwable ignored) {
            Toast.makeText(this, "登录页打不开，已记录原因", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    /** 顶部一条 WinUI 风格的工具条：标题 + 缩放 + 完成。 */
    private View buildBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Color.parseColor("#FBFBFB"));
        bar.setPadding(dp(16), 0, dp(12), 0);

        TextView title = new TextView(this);
        title.setText(loginTitle);
        title.setTextSize(14);
        title.setTextColor(Color.parseColor("#E4000000"));
        title.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        bar.addView(chip("－", 40, v -> zoom(false)));
        bar.addView(chip("＋", 40, v -> zoom(true)));
        bar.addView(chip("完成", 56, v -> {
            checkLogin();
            setResult(RESULT_OK);
            finish();
        }));
        return bar;
    }

    private TextView chip(String label, int widthDp, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(13);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(Color.parseColor("#E4000000"));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.WHITE);
        g.setCornerRadius(dp(4));
        g.setStroke(Math.max(1, dp(1)), Color.parseColor("#14000000"));
        t.setBackground(g);
        t.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(widthDp), dp(30));
        lp.leftMargin = dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    private void zoom(boolean in) {
        if (web == null) return;
        if (in) {
            web.zoomIn();
        } else {
            web.zoomOut();
        }
    }

    /** B 站看 SESSDATA；兽频道问一次 /api/auth/me。 */
    private void checkLogin() {
        if (finished) return;
        if ("fursuit".equals(website)) {
            if (System.currentTimeMillis() - lastCheck < 1500) return;
            lastCheck = System.currentTimeMillis();
            new Thread(() -> {
                boolean ok = false;
                try {
                    java.net.HttpURLConnection c = (java.net.HttpURLConnection)
                            new java.net.URL("https://api.fursuit.tv/api/auth/me").openConnection();
                    c.setConnectTimeout(8000);
                    c.setReadTimeout(8000);
                    c.setRequestProperty("User-Agent", UA_DESKTOP);
                    c.setRequestProperty("Referer", "https://fursuit.tv/");
                    c.setRequestProperty("Origin", "https://fursuit.tv");
                    String ck = CookieManager.getInstance().getCookie("https://fursuit.tv");
                    if (ck != null && !ck.isEmpty()) c.setRequestProperty("Cookie", ck);
                    ok = c.getResponseCode() == 200;
                    java.io.InputStream in = ok ? c.getInputStream() : c.getErrorStream();
                    if (in != null) {
                        byte[] b = new byte[4096];
                        int n = in.read(b);
                        String body = n > 0 ? new String(b, 0, n, "UTF-8") : "";
                        ok = ok && body.contains("\"success\":true");
                        in.close();
                    }
                    c.disconnect();
                } catch (Exception ignored) {
                }
                final boolean done = ok;
                runOnUiThread(() -> {
                    if (done && !finished) {
                        finished = true;
                        Toast.makeText(this, "已登录兽频道，正在重新读取数据", Toast.LENGTH_SHORT).show();
                        setResult(RESULT_OK);
                        finish();
                    }
                });
            }).start();
            return;
        }
        String c = CookieManager.getInstance().getCookie("https://api.bilibili.com");
        if (c != null && c.contains("SESSDATA=")) {
            finished = true;
            Toast.makeText(this, "已登录 B 站，正在重新读取数据", Toast.LENGTH_SHORT).show();
            setResult(RESULT_OK);
            finish();
        }
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }
}
