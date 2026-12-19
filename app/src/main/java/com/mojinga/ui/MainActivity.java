package com.mojinga.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.app.SearchManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import android.webkit.WebBackForwardList;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.MimeTypeMap;
import android.webkit.URLUtil;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.ProgressBar;

import com.mojinga.R;
import com.mojinga.engine.Engine;
import com.mojinga.search.Meta;

import java.io.ByteArrayInputStream;
import java.net.URISyntaxException;

public final class MainActivity extends Activity {

    private WebView web;
    private EditText address;
    private TextView tabCount;
    private FrameLayout stage;
    private FrameLayout switcher;
    private LinearLayout switcherGrid;
    private final java.util.List<WebView> tabs = new java.util.ArrayList<>();
    private final java.util.Map<WebView, Bitmap> shots = new java.util.HashMap<>();
    private final java.util.Map<WebView, String> hosts = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<WebView, WebView> under = new java.util.HashMap<>();
    private final java.util.Map<WebView, Siblings> groups = new java.util.HashMap<>();
    private final java.util.Map<WebView, String> heading = new java.util.HashMap<>();

    private final java.util.Set<WebView> dying = new java.util.HashSet<>();
    private WebView leaving;

    private static final class Siblings {
        WebView origin;
        final java.util.Map<String, WebView> byTab = new java.util.HashMap<>();
    }
    private final java.util.Map<WebView, String> certBad = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<WebView, java.util.concurrent.atomic.AtomicInteger> blockedOn = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<WebView, java.util.concurrent.atomic.AtomicInteger> requestsOn = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<WebView, long[]> timing = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<WebView, Shield> shields = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Set<WebView> lateShield = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());
    private final java.util.Map<WebView, java.util.ArrayDeque<String>> siteLog = new java.util.concurrent.ConcurrentHashMap<>();
    private final String passKey = Long.toHexString(new java.security.SecureRandom().nextLong() & Long.MAX_VALUE);
    private Guard guard;
    private final java.util.Set<String> guardPass = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final java.util.Map<WebView, java.util.Set<String>> refused = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<WebView, String> stoppedJump = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Set<WebView> settled = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private volatile long lastTouch;
    private volatile String consentJs;
    private final java.util.Set<WebView> consentSent = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final java.util.Map<WebView, String> consentDone = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long CONSENT_LOOK_MS = 4000;
    private static final String CHALLENGE_CHECK = "(function(){var t=(document.title||'').toLowerCase();"
            + "if(/just a moment|bir dakika|attention required|checking your browser|verify you are human|ddos-guard|please wait|one more step/.test(t))return 1;"
            + "return document.querySelector('script[src*=\"challenges.cloudflare.com\"],iframe[src*=\"challenges.cloudflare.com\"],#challenge-form,#challenge-running,#challenge-stage,.cf-turnstile,"
            + "iframe[src*=\"hcaptcha.com\"],iframe[src*=\"recaptcha\"],script[src*=\"ddos-guard\"]')?1:0;})()";
    private static final String CONSENT_RESULT = "(function(){var s=window.autoconsentStandalone;if(!s)return '';"
            + "for(var i=0;i<s.messages.length;i++){var m=s.messages[i];"
            + "if(m.type==='optOutResult'&&m.result)return m.cmp||'?';"
            + "if(m.type==='autoconsentDone')return m.cmp||'?';}return '';})()";
    private static final long JUMP_GRACE_MS = 1500;
    private static final long DOWNLOAD_GRACE_MS = 5000;
    private static final java.util.regex.Pattern RISKY_FILE = java.util.regex.Pattern.compile(
            "\\.(apk|apks|xapk|apkm|exe|msi|bat|cmd|scr|com|pif|vbs|js|jse|jar|dex|sh|ps1|dmg|pkg|deb|bin|run|hta|lnk)$",
            java.util.regex.Pattern.CASE_INSENSITIVE);
    private ImageButton more;
    private LinearLayout topBar;
    private final java.util.Set<WebView> painted = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private WebView revealFor;
    private Runnable reveal;
    private LinearLayout findBar;
    private EditText findInput;
    private TextView findCount;
    private final java.util.Set<WebView> desktop = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private final java.util.Set<WebView> translated = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private int translateSeq;
    private static final String TRANSLATE_URL = "https://translate.googleapis.com/translate_a/t?client=gtx&sl=auto&tl=";
    private static final String TRANSLATE_COLLECT = "(function(){var skip={SCRIPT:1,STYLE:1,NOSCRIPT:1,TEXTAREA:1,CODE:1,PRE:1,svg:1,SVG:1,MATH:1,TEMPLATE:1,SELECT:1,OPTION:1,KBD:1,SAMP:1};function ok(n){for(var p=n.parentNode;p&&p.nodeType===1;p=p.parentNode){if(skip[p.nodeName]||p.isContentEditable||p.getAttribute('translate')==='no'||p.classList.contains('notranslate'))return false;}return true;}var root=document.body||document.documentElement,w=document.createTreeWalker(root,NodeFilter.SHOW_TEXT),nodes=[],out=[],total=0;while(w.nextNode()){var n=w.currentNode,t=n.nodeValue.trim();if(t.length<2||!/\\p{L}/u.test(t)||!ok(n))continue;if(total+t.length>100000)break;total+=t.length;nodes.push(n);out.push(t);}window.__mjA=function(i,arr){var d=document.createElement('textarea');for(var k=0;k<arr.length;k++){var n=nodes[i+k];if(!n||arr[k]==null)continue;d.innerHTML=arr[k];var v=n.nodeValue;n.nodeValue=v.match(/^\\s*/)[0]+d.value+v.match(/\\s*$/)[0];}};return out;})()";
    private static final String DESKTOP_VIEWPORT = "(function(){var w=1024,d=document,m=d.querySelector('meta[name=viewport]');"
            + "if(!m){if(!d.head)return;m=d.createElement('meta');m.name='viewport';d.head.appendChild(m);}"
            + "var c='width='+w+', initial-scale='+(screen.width/w);if(m.getAttribute('content')!==c)m.setAttribute('content',c);})()";
    private ImageButton badge;
    private ProgressBar progress;
    private FrameLayout root;
    private View fullscreen;
    private WebChromeClient.CustomViewCallback fullscreenDone;
    private Meta meta;
    private Local local;
    private Scout scout;
    private Prefs prefs;
    private TasteStore tasteStore;
    private com.mojinga.search.Taste taste;
    private java.util.List<String> pickKeys;
    private long pickAt;
    private boolean loading;
    private Blocker blocker;
    private ImageView puller;
    private ObjectAnimator spin;
    private boolean pulling;
    private boolean refreshing;
    private float pullStart;
    private float pullDistance;
    private volatile String verifyBack;
    private String verifyHost;
    private String verifyReady;
    private String verifyEngine;
    private final Handler verifyLoop = new Handler(Looper.getMainLooper());
    private static final int PULL_HIDE = 48;
    private static final int PULL_MAX = 120;
    private static final int PULL_TRIGGER = 80;
    private static final int PULL_REST = 20;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (com.mojinga.Dev.ON && !getSharedPreferences("mojinga", MODE_PRIVATE).getBoolean("dev_on", true)) Jank.ON = false;
        if (com.mojinga.Dev.ON) {
            if (Jank.ON) com.mojinga.search.Trace.sink = Jank::mark;
            android.os.HandlerThread metrics = new android.os.HandlerThread("frame-metrics");
            metrics.start();
            getWindow().addOnFrameMetricsAvailableListener((w, m, dropped) -> {
                if (!Jank.ON) return;
                long total = m.getMetric(android.view.FrameMetrics.TOTAL_DURATION) / 1_000_000;
                if (total < 100) return;
                Jank.mark("metrics total " + total
                        + " delay " + m.getMetric(android.view.FrameMetrics.UNKNOWN_DELAY_DURATION) / 1_000_000
                        + " input " + m.getMetric(android.view.FrameMetrics.INPUT_HANDLING_DURATION) / 1_000_000
                        + " anim " + m.getMetric(android.view.FrameMetrics.ANIMATION_DURATION) / 1_000_000
                        + " layout " + m.getMetric(android.view.FrameMetrics.LAYOUT_MEASURE_DURATION) / 1_000_000
                        + " draw " + m.getMetric(android.view.FrameMetrics.DRAW_DURATION) / 1_000_000
                        + " sync " + m.getMetric(android.view.FrameMetrics.SYNC_DURATION) / 1_000_000
                        + " gpu-cmd " + m.getMetric(android.view.FrameMetrics.COMMAND_ISSUE_DURATION) / 1_000_000
                        + " swap " + m.getMetric(android.view.FrameMetrics.SWAP_BUFFERS_DURATION) / 1_000_000
                        + " dropped " + dropped);
            }, new android.os.Handler(metrics.getLooper()));
        }
        Jank.begin();
        Jank.mark("lifecycle onCreate");
        prefs = Jank.timed("prefs", () -> new Prefs(this));
        tasteStore = new TasteStore(this);
        new Thread(() -> {
            taste = tasteStore.load();
            applyTaste();
        }, "taste").start();
        meta = Jank.timed("engines", () -> new Meta(Engine.all()));
        Engine.safeOff = !prefs.safeOn();
        Jank.timed("safe cookies", this::applySafeCookies);
        blocker = Jank.timed("blocker", () -> new Blocker(this));
        new Thread(() -> {
            try {
                com.mojinga.search.Ranker.loadAdultSites(getAssets().open("adult_sites.bin"));
            } catch (java.io.IOException ignored) {
            }
        }, "adult-sites").start();
        Jank.timed("build ui", this::buildUi);
        scout = Jank.timed("scout", () -> new Scout(this, root, blocker));
        local = Jank.timed("local", () -> new Local(this, meta, scout, prefs));
        boolean metered = local.metered();
        String lang = java.util.Locale.getDefault().getLanguage();
        java.util.List<String> langs = new java.util.ArrayList<>(java.util.Arrays.asList(lang, "en"));
        if (lang.equals("en")) langs.remove(1);
        if (Engine.safeOff) langs.add("adult");
        new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            com.mojinga.engine.SmallWeb.refresh(getFilesDir(), metered, langs);
        }, "small-web").start();
        guard = Jank.timed("guard", () -> new Guard(this));
        Jank.timed("guard start", () -> guard.start(local.metered()));
        com.mojinga.search.Ranker.danger = guard::bad;
        new Thread(() -> {
            try (java.io.InputStream in = getAssets().open("autoconsent.js")) {
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[65536];
                for (int k; (k = in.read(buf)) > 0; ) out.write(buf, 0, k);
                consentJs = out.toString("UTF-8");
            } catch (java.io.IOException ignored) {
            }
        }, "consent").start();
        Jank.memLog(this, this::memLine);
        Jank.mark("wipe begin");
        Wipe.all(this, web, () -> {
            Jank.mark("wipe done");
            applySafeCookies();
            warmEngines();
        }, true);
        if (!Jank.timed("handle intent", () -> handle(getIntent()))) {
            Jank.mark("home page load");
            web.loadUrl(Local.BASE);
            address.requestFocus();
            getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handle(intent);
    }

    private boolean handle(Intent intent) {
        if (intent == null) return false;
        if (Intent.ACTION_WEB_SEARCH.equals(intent.getAction())) {
            String q = intent.getStringExtra(SearchManager.QUERY);
            if (q != null && !q.trim().isEmpty()) {
                go(Local.searchUrl(q, null));
                return true;
            }
        }
        if (Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            String cur = web.getUrl();
            if (cur != null && !cur.equals(Local.BASE) && !cur.startsWith("about:")) newTab(null);
            go(intent.getData().toString());
            return true;
        }
        return false;
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private ImageButton iconButton(int icon, int label) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(icon);
        b.setContentDescription(getString(label));
        b.setBackground(roundRipple());
        b.setImageTintList(ColorStateList.valueOf(getColor(R.color.text)));
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        return b;
    }

    private void buildUi() {
        root = new FrameLayout(this);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);

        LinearLayout bar = new LinearLayout(this);
        topBar = bar;
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(getColor(R.color.panel));
        bar.setPadding(dp(8), dp(6), dp(4), dp(6));

        LinearLayout field = new LinearLayout(this);
        field.setOrientation(LinearLayout.HORIZONTAL);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setBackgroundResource(R.drawable.field);
        field.setPadding(dp(6), 0, 0, 0);
        badge = new ImageButton(this);
        badge.setImageResource(R.drawable.ic_globe);
        badge.setContentDescription(getString(R.string.menu));
        badge.setBackground(roundRipple());
        badge.setScaleType(ImageView.ScaleType.FIT_CENTER);
        badge.setPadding(dp(7), dp(7), dp(7), dp(7));
        field.addView(badge, new LinearLayout.LayoutParams(dp(36), dp(36)));

        address = new EditText(this);
        address.setBackground(null);
        address.setHint(R.string.hint);
        address.setHintTextColor(getColor(R.color.dim));
        address.setTextColor(getColor(R.color.text));
        address.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        address.setSingleLine(true);
        address.setSelectAllOnFocus(true);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        address.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        address.setPadding(dp(8), 0, dp(16), 0);
        field.addView(address, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        bar.addView(field, new LinearLayout.LayoutParams(0, dp(44), 1));
        address.setOnFocusChangeListener((v, focused) -> {
            if (focused && local != null) local.warm();
        });
        address.addTextChangedListener(new android.text.TextWatcher() {
            private final Runnable fire = () -> {
                if (address.hasFocus() && local != null) {
                    String t = address.getText().toString();
                    new Thread(() -> local.prefetch(t), "prefetch").start();
                }
            };
            private final Runnable fireFull = () -> {
                if (address.hasFocus() && local != null) {
                    String t = address.getText().toString();
                    new Thread(() -> local.prefetchJob(t, com.mojinga.search.Job.Tab.WEB), "prefetch").start();
                }
            };

            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                address.removeCallbacks(fire);
                address.removeCallbacks(fireFull);
                if (address.hasFocus()) {
                    address.postDelayed(fire, 350);
                    address.postDelayed(fireFull, 800);
                }
            }
        });
        address.setOnEditorActionListener((v, id, ev) -> {
            boolean enter = ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    && ev.getAction() == KeyEvent.ACTION_DOWN;
            if (id == EditorInfo.IME_ACTION_GO || enter) {
                String url = Omnibox.resolve(address.getText().toString());
                if (url != null) go(url);
                return true;
            }
            return false;
        });

        FrameLayout tabsButton = new FrameLayout(this);
        tabsButton.setBackground(roundRipple());
        tabsButton.setContentDescription(getString(R.string.tabs));
        tabCount = new TextView(this);
        tabCount.setGravity(Gravity.CENTER);
        tabCount.setTextColor(getColor(R.color.text));
        tabCount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tabCount.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tabCount.setIncludeFontPadding(false);
        GradientDrawable box = new GradientDrawable();
        box.setCornerRadius(dp(5));
        box.setStroke(dp(2), getColor(R.color.text));
        tabCount.setBackground(box);
        tabsButton.addView(tabCount, new FrameLayout.LayoutParams(dp(21), dp(21), Gravity.CENTER));
        tabsButton.setOnClickListener(v -> openSwitcher());
        bar.addView(tabsButton, new LinearLayout.LayoutParams(dp(44), dp(44)));

        more = iconButton(R.drawable.ic_ellipsis_vertical, R.string.menu);
        more.setOnClickListener(this::showMenu);
        bar.addView(more);
        badge.setOnClickListener(v -> {
            String cur = web.getUrl();
            if (cur == null || cur.startsWith("about:") || Local.owns(Uri.parse(cur))) return;
            showSiteInfo();
        });
        badge.setOnLongClickListener(v -> {
            String cur = web.getUrl();
            if (cur == null || cur.startsWith("about:") || Local.owns(Uri.parse(cur))) return false;
            saveSiteLog();
            return true;
        });

        column.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        column.addView(buildFindBar(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(ColorStateList.valueOf(getColor(R.color.accent)));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(getColor(R.color.panel)));
        progress.setVisibility(View.INVISIBLE);
        column.addView(progress, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)));

        stage = new FrameLayout(this);
        puller = new ImageView(this);
        puller.setImageResource(R.drawable.ic_rotate_cw);
        puller.setImageTintList(ColorStateList.valueOf(getColor(R.color.accent)));
        GradientDrawable disc = new GradientDrawable();
        disc.setShape(GradientDrawable.OVAL);
        disc.setColor(getColor(R.color.menu));
        disc.setStroke(dp(1), getColor(R.color.menu_line));
        puller.setBackground(disc);
        puller.setPadding(dp(10), dp(10), dp(10), dp(10));
        puller.setElevation(dp(6));
        puller.setAlpha(0f);
        puller.setTranslationY(-dp(PULL_HIDE));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        stage.addView(puller, plp);
        newTab(null);
        column.addView(stage, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        root.addView(column);
        setContentView(root);
    }

    private LinearLayout buildFindBar() {
        findBar = new LinearLayout(this);
        findBar.setOrientation(LinearLayout.HORIZONTAL);
        findBar.setGravity(Gravity.CENTER_VERTICAL);
        findBar.setBackgroundColor(getColor(R.color.panel));
        findBar.setPadding(dp(8), dp(6), dp(4), dp(6));
        findBar.setVisibility(View.GONE);

        LinearLayout field = new LinearLayout(this);
        field.setOrientation(LinearLayout.HORIZONTAL);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setBackgroundResource(R.drawable.field);
        field.setPadding(dp(14), 0, dp(14), 0);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_text_search);
        icon.setImageTintList(ColorStateList.valueOf(getColor(R.color.dim)));
        field.addView(icon, new LinearLayout.LayoutParams(dp(20), dp(20)));

        findInput = new EditText(this);
        findInput.setBackground(null);
        findInput.setHint(R.string.find_in_page);
        findInput.setHintTextColor(getColor(R.color.dim));
        findInput.setTextColor(getColor(R.color.text));
        findInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        findInput.setSingleLine(true);
        findInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        findInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        findInput.setPadding(dp(10), 0, dp(8), 0);
        field.addView(findInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));

        findCount = new TextView(this);
        findCount.setTextColor(getColor(R.color.dim));
        findCount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        findCount.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        field.addView(findCount, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        findBar.addView(field, new LinearLayout.LayoutParams(0, dp(44), 1));

        findInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                if (findBar.getVisibility() != View.VISIBLE) return;
                String q = s.toString();
                if (q.isEmpty()) {
                    web.clearMatches();
                    findCount.setText("");
                } else {
                    web.findAllAsync(q);
                }
            }
        });
        findInput.setOnEditorActionListener((v, id, ev) -> {
            boolean enter = ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    && ev.getAction() == KeyEvent.ACTION_DOWN;
            if (id == EditorInfo.IME_ACTION_SEARCH || enter) {
                findStep(true);
                return true;
            }
            return false;
        });

        ImageButton prev = iconButton(R.drawable.ic_chevron_up, R.string.find_prev);
        prev.setOnClickListener(v -> findStep(false));
        findBar.addView(prev);
        ImageButton next = iconButton(R.drawable.ic_chevron_down, R.string.find_next);
        next.setOnClickListener(v -> findStep(true));
        findBar.addView(next);
        ImageButton close = iconButton(R.drawable.ic_x, R.string.find_close);
        close.setOnClickListener(v -> closeFind());
        findBar.addView(close);
        return findBar;
    }

    private void findStep(boolean forward) {
        if (findInput.getText().length() == 0) return;
        hideFindKeyboard();
        web.findNext(forward);
    }

    private boolean finding() {
        return findBar != null && findBar.getVisibility() == View.VISIBLE;
    }

    private void openFind() {
        hideKeyboard();
        topBar.setVisibility(View.GONE);
        findBar.setVisibility(View.VISIBLE);
        findInput.requestFocus();
        findInput.selectAll();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        findInput.post(() -> imm.showSoftInput(findInput, InputMethodManager.SHOW_IMPLICIT));
        if (findInput.getText().length() > 0) web.findAllAsync(findInput.getText().toString());
    }

    private void closeFind() {
        if (!finding()) return;
        hideFindKeyboard();
        web.clearMatches();
        findCount.setText("");
        findBar.setVisibility(View.GONE);
        topBar.setVisibility(View.VISIBLE);
        web.requestFocus();
    }

    private void hideFindKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        imm.hideSoftInputFromWindow(findInput.getWindowToken(), 0);
        findInput.clearFocus();
    }

    private void translatePage() {
        WebView w = web;
        int seq = ++translateSeq;
        android.widget.Toast.makeText(this, R.string.translating, android.widget.Toast.LENGTH_SHORT).show();
        w.evaluateJavascript(TRANSLATE_COLLECT, value -> {
            java.util.List<String> texts = new java.util.ArrayList<>();
            try {
                for (Object o : com.grack.nanojson.JsonParser.array().from(value)) texts.add(String.valueOf(o));
            } catch (com.grack.nanojson.JsonParserException | RuntimeException e) {
                texts.clear();
            }
            if (texts.isEmpty() || w != web) {
                translateFailed(w);
                return;
            }
            translated.add(w);
            String lang = java.util.Locale.getDefault().getLanguage();
            new Thread(() -> runTranslation(w, seq, texts, lang), "translate").start();
        });
    }

    private void runTranslation(WebView w, int seq, java.util.List<String> texts, String lang) {
        com.mojinga.search.Http http = new com.mojinga.search.Http(null, 15000);
        java.util.Map<String, String> headers = new java.util.HashMap<>();
        headers.put("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8");
        int i = 0;
        while (i < texts.size()) {
            if (seq != translateSeq || !translated.contains(w)) return;
            int start = i;
            int chars = 0;
            StringBuilder body = new StringBuilder();
            while (i < texts.size() && i - start < 100 && (i == start || chars + texts.get(i).length() < 4000)) {
                String t = texts.get(i++);
                chars += t.length();
                String safe = t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
                try {
                    body.append(body.length() == 0 ? "" : "&").append("q=").append(java.net.URLEncoder.encode(safe, "UTF-8"));
                } catch (java.io.UnsupportedEncodingException e) {
                    return;
                }
            }
            java.util.List<String> got = new java.util.ArrayList<>();
            try {
                com.grack.nanojson.JsonArray top = com.grack.nanojson.JsonParser.array()
                        .from(http.post(TRANSLATE_URL + lang, headers, body.toString()));
                if (i - start == 1 && top.size() == 2 && top.get(0) instanceof String) {
                    got.add(top.getString(0));
                } else {
                    for (Object o : top) {
                        if (o instanceof com.grack.nanojson.JsonArray) got.add(((com.grack.nanojson.JsonArray) o).getString(0));
                        else got.add(o == null ? null : String.valueOf(o));
                    }
                }
            } catch (java.io.IOException | com.grack.nanojson.JsonParserException | RuntimeException e) {
                if (start == 0) runOnUiThread(() -> translateFailed(w));
                return;
            }
            String js = "window.__mjA&&__mjA(" + start + "," + com.grack.nanojson.JsonWriter.string(got) + ")";
            runOnUiThread(() -> {
                if (seq == translateSeq && translated.contains(w)) w.evaluateJavascript(js, null);
            });
        }
    }

    private void translateFailed(WebView w) {
        translated.remove(w);
        android.widget.Toast.makeText(this, R.string.translate_fail, android.widget.Toast.LENGTH_SHORT).show();
    }

    private String mobileUa() {
        return WebSettings.getDefaultUserAgent(this).replace("; wv", "").replaceAll(" Version/\\d+\\.\\d+", "");
    }

    private String desktopUa() {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("Chrome/([\\d.]+)").matcher(mobileUa());
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/"
                + (m.find() ? m.group(1) : "131.0.0.0") + " Safari/537.36";
    }

    private void setDesktop(WebView w, boolean on) {
        if (on) desktop.add(w);
        else desktop.remove(w);
        WebSettings s = w.getSettings();
        s.setUserAgentString(on ? desktopUa() : mobileUa());
        s.setUseWideViewPort(on);
        s.setLoadWithOverviewMode(on);
    }

    private WebView newTab(String url) {
        WebView w = Jank.view(this, "tab");
        w.setBackgroundColor(getColor(R.color.bg));
        setupWeb(w);
        setupPull(w);
        tabs.add(w);
        show(w);
        if (url != null) open(w, url);
        return w;
    }

    private void show(WebView w) {
        if (web == w) return;
        if (pickKeys != null && isResults(w.getUrl())) settlePick();
        closeFind();
        WebView old = web;
        boolean typing = address.hasFocus();
        if (old != null) capture(old);
        web = w;
        dying.remove(w);
        leaving = old;
        if (w.getParent() instanceof ViewGroup) ((ViewGroup) w.getParent()).removeView(w);
        stage.addView(w, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        if (!typing) w.requestFocus();
        w.onResume();
        if (old != null) {
            boolean[] gone = {false};
            Runnable drop = () -> {
                if (gone[0]) return;
                gone[0] = true;
                if (revealFor == w) {
                    revealFor = null;
                    reveal = null;
                }
                if (leaving == old) leaving = null;
                if (old != web) {
                    old.onPause();
                    stage.removeView(old);
                    if (dying.remove(old)) old.destroy();
                }
            };
            Runnable settle = () -> w.postVisualStateCallback(0, new WebView.VisualStateCallback() {
                @Override
                public void onComplete(long id) {
                    w.postOnAnimation(() -> w.postOnAnimation(drop));
                }
            });
            if (painted.contains(w)) {
                settle.run();
                stage.postDelayed(drop, 500);
            } else {
                revealFor = w;
                reveal = settle;
                stage.postDelayed(drop, 3000);
            }
        }
        loading = false;
        progress.setVisibility(View.INVISIBLE);
        showAddress(w.getUrl());
        tabCount.setText(tabs.size() > 99 ? ":D" : String.valueOf(tabs.size()));
    }

    private static boolean isResults(String url) {
        if (url == null) return false;
        Uri u = Uri.parse(url);
        return Local.owns(u) && "/search".equals(u.getPath());
    }

    private void applyTaste() {
        com.mojinga.search.Taste t = taste;
        com.mojinga.search.Taste.active = t != null && !prefs.safeOn() ? t : null;
    }

    private void notePick(String page, String target) {
        if (com.mojinga.search.Taste.active == null) return;
        settlePick();
        long at = System.currentTimeMillis();
        new Thread(() -> {
            com.mojinga.search.Taste t = com.mojinga.search.Taste.active;
            java.util.List<String> keys = local.picked(page, target);
            if (t == null || keys.isEmpty()) return;
            t.credit(keys, com.mojinga.search.Taste.OPEN, at);
            t.saw(Uri.parse(target).getHost(), at);
            runOnUiThread(() -> {
                pickKeys = keys;
                pickAt = at;
            });
            tasteStore.save(t);
        }, "taste-pick").start();
    }

    private void settlePick() {
        java.util.List<String> keys = pickKeys;
        com.mojinga.search.Taste t = com.mojinga.search.Taste.active;
        pickKeys = null;
        if (keys == null || t == null) return;
        long now = System.currentTimeMillis();
        long stayed = now - pickAt;
        if (stayed >= com.mojinga.search.Taste.STAY_MS) t.credit(keys, com.mojinga.search.Taste.STAY, now);
        new Thread(() -> tasteStore.save(t), "taste-save").start();
    }

    private void openOver(WebView parent, String url) {
        notePick(parent.getUrl(), url);
        int at = tabs.indexOf(parent);
        if (at < 0) {
            open(parent, url);
            return;
        }
        WebView c = new WebView(this);
        c.setBackgroundColor(Color.WHITE);
        setupWeb(c);
        setupPull(c);
        tabs.set(at, c);
        under.put(c, parent);
        heading.put(c, url);
        show(c);
        open(c, url);
    }

    private boolean canGoUp() {
        Siblings g = groups.get(web);
        return web.canGoBack() || under.containsKey(web) || g != null && g.origin != web;
    }

    private static String tabOf(Uri u) {
        String t = u.getQueryParameter("tab");
        return t == null || t.isEmpty() ? "web" : t;
    }

    private final java.util.Set<WebView> waitContent = new java.util.HashSet<>();
    private static final String CONTENT_JS = "(function(){var l=document.getElementById('list');return !!(l&&l.firstElementChild)})()";

    private void runReveal(WebView view) {
        if (view != revealFor || reveal == null) return;
        Runnable r = reveal;
        revealFor = null;
        reveal = null;
        r.run();
    }

    private void awaitContent(WebView view, int tries) {
        if (view != revealFor) return;
        view.evaluateJavascript(CONTENT_JS, v -> {
            if ("true".equals(v) || tries >= 12) runReveal(view);
            else view.postDelayed(() -> awaitContent(view, tries + 1), 100);
        });
    }

    private boolean switchTab(WebView cur, String url) {
        Uri a = Uri.parse(cur.getUrl());
        Uri b = Uri.parse(url);
        String q = b.getQueryParameter("q");
        if (q == null || !q.equals(a.getQueryParameter("q"))) {
            dropGroup(cur);
            return false;
        }
        String from = tabOf(a);
        String to = tabOf(b);
        int at = tabs.indexOf(cur);
        if (from.equals(to) || at < 0) return false;
        Siblings g = groups.get(cur);
        if (g == null) {
            g = new Siblings();
            g.origin = cur;
            groups.put(cur, g);
        }
        g.byTab.put(from, cur);
        WebView next = g.byTab.get(to);
        if (next != null) {
            Uri n = next.getUrl() == null ? null : Uri.parse(next.getUrl());
            if (n == null || !q.equals(n.getQueryParameter("q")) || !to.equals(tabOf(n))) {
                g.byTab.remove(to);
                groups.remove(next);
                destroyView(next);
                next = null;
            }
        }
        boolean fresh = next == null;
        if (fresh) {
            next = Jank.view(this, "next");
            next.setBackgroundColor(getColor(R.color.bg));
            setupWeb(next);
            setupPull(next);
            g.byTab.put(to, next);
            groups.put(next, g);
        }
        tabs.set(at, next);
        if (fresh) {
            waitContent.add(next);
            heading.put(next, url);
        }
        show(next);
        if (fresh) open(next, url);
        return true;
    }

    private void dropGroup(WebView keep) {
        Siblings g = groups.remove(keep);
        if (g == null) return;
        for (WebView v : g.byTab.values()) {
            if (v == keep) continue;
            groups.remove(v);
            if (!tabs.contains(v) && !under.containsValue(v)) destroyView(v);
        }
    }

    private void destroyView(WebView v) {
        waitContent.remove(v);
        forgetView(v);
        if (v == leaving && v.getParent() == stage) {
            dying.add(v);
            return;
        }
        stage.removeView(v);
        v.destroy();
    }

    private int backTarget() {
        android.webkit.WebBackForwardList list = web.copyBackForwardList();
        int i = list.getCurrentIndex() - 1;
        while (i >= 0 && redirector(list.getItemAtIndex(i).getUrl())) i--;
        return i < 0 ? 0 : i - list.getCurrentIndex();
    }

    private static boolean redirector(String url) {
        if (url == null || url.startsWith("about:")) return true;
        Uri u = Uri.parse(url);
        String h = u.getHost() == null ? "" : u.getHost();
        String p = u.getPath() == null ? "" : u.getPath();
        return h.matches("(www\\.)?google\\.[a-z.]+") && (p.equals("/url") || p.startsWith("/goto") || p.equals("/interstitial"))
                || h.endsWith("bing.com") && p.startsWith("/ck/")
                || h.endsWith("duckduckgo.com") && p.startsWith("/l/");
    }

    private void goUp() {
        Siblings g = groups.get(web);
        if (g != null && g.origin != web && !web.canGoBack() && !under.containsKey(web)) {
            WebView o = g.origin;
            int at = tabs.indexOf(web);
            if (at < 0 || o == null) return;
            tabs.set(at, o);
            show(o);
            dropGroup(o);
            if (o.canGoBack()) o.goBack();
            return;
        }
        int step = web.canGoBack() ? backTarget() : 0;
        if (step < 0) {
            web.goBackOrForward(step);
            return;
        }
        if (!under.containsKey(web)) {
            if (web.canGoBack()) web.goBack();
            return;
        }
        WebView child = web;
        WebView parent = under.remove(child);
        if (parent == null) return;
        int at = tabs.indexOf(child);
        if (at < 0) return;
        tabs.set(at, parent);
        show(parent);
        destroyView(child);
    }

    private void forgetView(WebView w) {
        refused.remove(w);
        stoppedJump.remove(w);
        settled.remove(w);
        consentSent.remove(w);
        consentDone.remove(w);
        heading.remove(w);
        shots.remove(w);
        hosts.remove(w);
        certBad.remove(w);
        blockedOn.remove(w);
        requestsOn.remove(w);
        timing.remove(w);
        shields.remove(w);
        lateShield.remove(w);
        siteLog.remove(w);
    }

    private void closeTab(WebView w) {
        int at = tabs.indexOf(w);
        if (at < 0) return;
        for (WebView p = under.remove(w); p != null; p = under.remove(p)) {
            forgetView(p);
            p.destroy();
        }
        Siblings sg = groups.remove(w);
        if (sg != null) {
            for (WebView v : sg.byTab.values()) {
                if (v == w) continue;
                groups.remove(v);
                for (WebView p = under.remove(v); p != null; p = under.remove(p)) destroyView(p);
                if (!under.containsValue(v)) destroyView(v);
            }
        }
        tabs.remove(at);
        heading.remove(w);
        shots.remove(w);
        hosts.remove(w);
        certBad.remove(w);
        blockedOn.remove(w);
        requestsOn.remove(w);
        timing.remove(w);
        shields.remove(w);
        lateShield.remove(w);
        siteLog.remove(w);
        if (w == web) {
            if (tabs.isEmpty()) {
                newTab(Local.BASE);
            } else {
                show(tabs.get(Math.max(0, at - 1)));
            }
        }
        stage.removeView(w);
        w.destroy();
        tabCount.setText(String.valueOf(tabs.size()));
    }

    private void capture(WebView w) {
        if (w.getWidth() <= 0 || w.getHeight() <= 0) return;
        float k = 0.34f;
        int bw = Math.round(w.getWidth() * k);
        int bh = Math.round(bw * 1.25f);
        Bitmap b = Bitmap.createBitmap(bw, bh, Bitmap.Config.RGB_565);
        android.graphics.Canvas c = new android.graphics.Canvas(b);
        c.drawColor(getColor(R.color.bg));
        c.scale(k, k);
        c.translate(-w.getScrollX(), -w.getScrollY());
        w.draw(c);
        shots.put(w, b);
    }

    private String tabTitle(WebView w) {
        String url = w.getUrl();
        String q = Local.queryOf(url);
        if (q != null) return q;
        if (url == null || url.equals(Local.BASE) || url.startsWith("about:")) return getString(R.string.new_tab);
        String t = w.getTitle();
        if (t != null && !t.trim().isEmpty() && !url.contains(t)) return t;
        String h = Uri.parse(url).getHost();
        return h == null ? url : normalHost(h);
    }

    private void openSwitcher() {
        if (switcher != null) return;
        hideKeyboard();
        capture(web);
        switcher = new FrameLayout(this);
        switcher.setBackgroundColor(getColor(R.color.bg));
        switcher.setClickable(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(20), dp(8), dp(8), dp(8));
        TextView title = new TextView(this);
        title.setText(R.string.tabs);
        title.setTextColor(getColor(R.color.text));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageButton add = iconButton(R.drawable.ic_plus, R.string.new_tab);
        add.setOnClickListener(v -> closeSwitcher(() -> {
            newTab(Local.BASE);
            address.requestFocus();
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(address, InputMethodManager.SHOW_IMPLICIT);
        }));
        head.addView(add);
        ImageButton done = iconButton(R.drawable.ic_x, R.string.cancel);
        done.setOnClickListener(v -> closeSwitcher(null));
        head.addView(done);
        col.addView(head);

        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(dp(12), dp(4), dp(12), dp(24));
        switcherGrid = grid;
        fillGrid(grid);
        scroll.addView(grid);
        col.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        switcher.addView(col);
        root.addView(switcher, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        switcher.setAlpha(0f);
        grid.setScaleX(.94f);
        grid.setScaleY(.94f);
        switcher.animate().alpha(1f).setDuration(200).setInterpolator(new PathInterpolator(.2f, .8f, .2f, 1f)).start();
        grid.animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(new PathInterpolator(.2f, .8f, .2f, 1f)).start();
    }

    private View tabCard(WebView w) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(16));
        bg.setColor(getColor(R.color.field));
        if (w == web) bg.setStroke(dp(2), getColor(R.color.accent));
        card.setBackground(bg);
        card.setClipToOutline(true);
        card.setPadding(dp(2), dp(2), dp(2), dp(2));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(12), 0, 0, 0);
        TextView name = new TextView(this);
        name.setText(tabTitle(w));
        name.setTextColor(getColor(R.color.text));
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageButton x = iconButton(R.drawable.ic_x, R.string.close_tab);
        x.setTag("close");
        x.setPadding(dp(9), dp(9), dp(9), dp(9));
        x.setScaleType(ImageView.ScaleType.FIT_CENTER);
        x.setLayoutParams(new LinearLayout.LayoutParams(dp(36), dp(36)));
        x.setOnClickListener(v -> card.animate().alpha(0f).scaleX(.9f).scaleY(.9f).setDuration(160)
                .withEndAction(() -> {
                    closeTab(w);
                    if (switcherGrid != null) fillGrid(switcherGrid);
                }).start());
        top.addView(x);
        card.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38)));

        ImageView shot = new ImageView(this);
        shot.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Bitmap b = shots.get(w);
        if (b != null) shot.setImageBitmap(b);
        else shot.setBackgroundColor(getColor(R.color.bg));
        GradientDrawable clip = new GradientDrawable();
        clip.setCornerRadius(dp(14));
        clip.setColor(getColor(R.color.bg));
        shot.setBackground(clip);
        shot.setClipToOutline(true);
        card.addView(shot, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(190)));

        card.setOnClickListener(v -> closeSwitcher(() -> show(w)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.setMargins(dp(6), dp(6), dp(6), dp(6));
        card.setLayoutParams(lp);
        return card;
    }

    private void fillGrid(LinearLayout grid) {
        grid.removeAllViews();
        LinearLayout row = null;
        for (int i = 0; i < tabs.size(); i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                grid.addView(row);
            }
            row.addView(tabCard(tabs.get(i)));
        }
        if (row != null && tabs.size() % 2 == 1) {
            View pad = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1);
            lp.setMargins(dp(6), dp(6), dp(6), dp(6));
            row.addView(pad, lp);
        }
    }

    private void closeSwitcher(Runnable then) {
        if (switcher == null) {
            if (then != null) then.run();
            return;
        }
        View s = switcher;
        switcher = null;
        switcherGrid = null;
        if (then != null) then.run();
        s.animate().alpha(0f).setDuration(160).setInterpolator(new PathInterpolator(.4f, 0f, 1f, 1f))
                .withEndAction(() -> root.removeView(s)).start();
    }

    private void setupWeb(WebView w) {
        WebSettings s = w.getSettings();
        s.setOffscreenPreRaster(true);
        w.setOnLongClickListener(v -> linkMenu(w));
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setGeolocationEnabled(false);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSaveFormData(false);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setUserAgentString(mobileUa());
        Privacy.harden(s);
        if (Build.VERSION.SDK_INT >= 26) s.setSafeBrowsingEnabled(false);
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, false);
        Shield shield = new Shield(blocker, prefs);
        shields.put(w, shield);
        w.addJavascriptInterface(shield, blocker.name());
        boolean early = false;
        if (!blocker.script().isEmpty()) {
            try {
                if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT)) {
                    androidx.webkit.WebViewCompat.addDocumentStartJavaScript(w, blocker.script(), java.util.Collections.singleton("*"));
                    early = true;
                }
            } catch (RuntimeException e) {
                early = false;
            }
            if (!early) lateShield.add(w);
        }

        w.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                if (Local.owns(u)) {
                    if (!"GET".equalsIgnoreCase(req.getMethod()) || !req.isForMainFrame() && !fromLocal(view)) {
                        return new WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", null, new ByteArrayInputStream(new byte[0]));
                    }
                    return local.handle(u);
                }
                if (req.isForMainFrame() && guard != null && guard.bad(u.getHost()) && !guardPass.contains(normalHost(u.getHost()))) {
                    return guardPage(u);
                }
                if (req.isForMainFrame() && prefs.adsOn() && !guardPass.contains(normalHost(u.getHost())) && blocker.document(u.toString(), u.getHost())) {
                    return guardPage(u);
                }
                if (!req.isForMainFrame() && !(view == web && verifyBack != null)) {
                    requestsOn.computeIfAbsent(view, k -> new java.util.concurrent.atomic.AtomicInteger()).incrementAndGet();
                    int type = Blocker.type(req);
                    boolean stop = blocker.request(req, type, hosts.get(view), prefs.adsOn(), prefs.trackersOn());
                    note(view, (stop ? "B " : "  ") + type + " " + u);
                    if (stop) {
                        if (Jank.ON) Jank.mark("blocked type=" + type + " " + u);
                        countBlocked(view);
                        return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
                    }
                } else {
                    note(view, "NAV " + u);
                }
                return null;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                if (Local.owns(u) && "/guard-pass".equals(u.getPath())) {
                    String target = u.getQueryParameter("u");
                    String from = hosts.get(view);
                    if (target != null && URLUtil.isNetworkUrl(target) && passKey.equals(u.getQueryParameter("k"))
                            && from != null && from.equals(Uri.parse(target).getHost())) {
                        guardPass.add(normalHost(Uri.parse(target).getHost()));
                        view.loadUrl(target);
                    }
                    return true;
                }
                if (Local.owns(u) && "/search".equals(u.getPath()) && req.isForMainFrame()) Local.wakePolls();
                if (Local.owns(u) && "/verify".equals(u.getPath())) {
                    if (fromLocal(view)) startVerify(view.getUrl(), u.getQueryParameter("e"), u.getQueryParameter("u"));
                    return true;
                }
                if (Local.owns(u) && !fromLocal(view)) return true;
                String scheme = u.getScheme() == null ? "" : u.getScheme();
                if (!scheme.equals("http") && !scheme.equals("https")) {
                    external(u.toString(), view.getUrl());
                    return true;
                }
                if (req.isForMainFrame() && !req.hasGesture() && !req.isRedirect() && settled.contains(view) && !Local.owns(u)
                        && android.os.SystemClock.uptimeMillis() - lastTouch > JUMP_GRACE_MS) {
                    String from = hosts.get(view);
                    String to = u.getHost();
                    if (from != null && to != null && !Local.owns(Uri.parse("https://" + from + "/"))
                            && !Blocker.base(from).equals(Blocker.base(to))) {
                        stoppedJump.put(view, u.toString());
                        if (view == web) {
                            android.widget.Toast.makeText(MainActivity.this, getString(R.string.perm_redirect, normalHost(to)),
                                    android.widget.Toast.LENGTH_SHORT).show();
                        }
                        return true;
                    }
                }
                if (req.isForMainFrame() && req.hasGesture() && !req.isRedirect() && prefs.adsOn() && !Local.owns(u) && hijacked(view, u)) {
                    note(view, "HIJACK stopped " + u);
                    stoppedJump.put(view, u.toString());
                    countBlocked(view);
                    if (view == web) {
                        android.widget.Toast.makeText(MainActivity.this, getString(R.string.perm_redirect, normalHost(u.getHost())),
                                android.widget.Toast.LENGTH_SHORT).show();
                    }
                    return true;
                }
                if (req.isForMainFrame() && view == web && isResults(u.toString()) && isResults(view.getUrl()) && switchTab(view, u.toString())) {
                    return true;
                }
                if (req.isForMainFrame() && view == web && req.hasGesture() && !Local.owns(u) && isResults(view.getUrl())) {
                    openOver(view, u.toString());
                    return true;
                }
                if (req.isForMainFrame() && !Local.owns(u) && applyJs(u.getHost())) {
                    open(view, u.toString());
                    return true;
                }
                if (req.isForMainFrame() && !Local.owns(u) && !Privacy.clean(u.toString()).equals(u.toString())) {
                    note(view, "CLEAN " + u);
                    open(view, u.toString());
                    return true;
                }
                return false;
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap icon) {
                Jank.mark("page start " + Jank.where(url));
                translated.remove(view);
                String h = url == null ? null : Uri.parse(url).getHost();
                if (h != null) hosts.put(view, h);
                else hosts.remove(view);
                blockedOn.put(view, new java.util.concurrent.atomic.AtomicInteger());
                siteLog.put(view, new java.util.ArrayDeque<>());
                note(view, "START " + url);
                requestsOn.put(view, new java.util.concurrent.atomic.AtomicInteger());
                timing.put(view, new long[] {android.os.SystemClock.uptimeMillis(), 0, 0});
                settled.remove(view);
                refused.remove(view);
                stoppedJump.remove(view);
                consentSent.remove(view);
                consentDone.remove(view);
                String bad = certBad.get(view);
                if (bad != null && !bad.equals(h)) certBad.remove(view);
                boolean ours = url == null || url.startsWith("about:") || Local.owns(Uri.parse(url));
                view.setBackgroundColor(ours ? getColor(R.color.bg) : Color.WHITE);
                boolean wantJs = ours || !prefs.jsOff(normalHost(h));
                if (view.getSettings().getJavaScriptEnabled() != wantJs) {
                    view.getSettings().setJavaScriptEnabled(wantJs);
                    view.post(view::reload);
                }
                if (view != web) return;
                loading = true;
                showAddress(url);
            }

            @Override
            public void onPageCommitVisible(WebView view, String url) {
                painted.add(view);
                long[] t = timing.get(view);
                if (t != null && t[1] == 0) t[1] = android.os.SystemClock.uptimeMillis();
                if (lateShield.contains(view) && url != null && !Local.owns(Uri.parse(url))) view.evaluateJavascript(blocker.script(), null);
                sendConsent(view, url);
                if (view == revealFor && reveal != null) {
                    if (waitContent.remove(view)) awaitContent(view, 0);
                    else runReveal(view);
                }
                if (desktop.contains(view) && url != null && !Local.owns(Uri.parse(url))) view.evaluateJavascript(DESKTOP_VIEWPORT, null);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                Jank.mark("page done " + Jank.where(url));
                settled.add(view);
                long[] t = timing.get(view);
                if (t != null && t[2] == 0) t[2] = android.os.SystemClock.uptimeMillis();
                sendConsent(view, url);
                view.postDelayed(() -> view.evaluateJavascript(CONSENT_RESULT, v -> {
                    if (v != null && v.length() > 2 && !"null".equals(v)) consentDone.put(view, v.substring(1, v.length() - 1));
                }), CONSENT_LOOK_MS);
                if (desktop.contains(view) && url != null && !Local.owns(Uri.parse(url))) view.evaluateJavascript(DESKTOP_VIEWPORT, null);
                if (view != web) return;
                loading = false;
                progress.setVisibility(View.INVISIBLE);
                showAddress(url);
                if (refreshing) endPull();
                checkVerify(url);
            }

            @Override
            public void onReceivedSslError(WebView view, android.webkit.SslErrorHandler handler, android.net.http.SslError error) {
                handler.cancel();
                String h = error.getUrl() == null ? null : Uri.parse(error.getUrl()).getHost();
                String page = view.getUrl() == null ? null : Uri.parse(view.getUrl()).getHost();
                if (h != null && (page == null || h.equals(page) || h.equals(hosts.get(view)))) {
                    certBad.put(view, h);
                    if (view == web) showAddress(view.getUrl() == null ? error.getUrl() : view.getUrl());
                }
            }

            @Override
            public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
                if (view == web) showAddress(url);
                if (view == web && pickKeys != null && isResults(url)) settlePick();
            }
        });

        w.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(android.webkit.ConsoleMessage m) {
                if (Jank.ON) Jank.mark("console " + m.messageLevel() + " " + m.message() + " @" + Jank.where(m.sourceId()) + ":" + m.lineNumber());
                return super.onConsoleMessage(m);
            }

            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message resultMsg) {
                return openWindow(view, isUserGesture, resultMsg);
            }

            @Override
            public void onPermissionRequest(android.webkit.PermissionRequest request) {
                for (String r : request.getResources()) {
                    if (android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r)) noteRefused(w, "camera");
                    else if (android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)) noteRefused(w, "mic");
                    else noteRefused(w, "device");
                }
                request.deny();
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, android.webkit.GeolocationPermissions.Callback callback) {
                noteRefused(w, "location");
                callback.invoke(origin, false, false);
            }

            @Override
            public boolean onShowFileChooser(WebView view, android.webkit.ValueCallback<Uri[]> callback, FileChooserParams params) {
                noteRefused(view, "files");
                callback.onReceiveValue(null);
                return true;
            }

            @Override
            public void onProgressChanged(WebView view, int p) {
                if (view != web) return;
                String at = view.getUrl();
                boolean own = at != null && Local.owns(Uri.parse(at));
                progress.setProgress(p);
                progress.setVisibility(p >= 100 || own ? View.INVISIBLE : View.VISIBLE);
            }

            @Override
            public void onShowCustomView(View view, CustomViewCallback done) {
                if (fullscreen != null) {
                    done.onCustomViewHidden();
                    return;
                }
                fullscreen = view;
                fullscreenDone = done;
                root.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
                getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
            }

            @Override
            public void onHideCustomView() {
                if (fullscreen == null) return;
                root.removeView(fullscreen);
                fullscreen = null;
                getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
                if (fullscreenDone != null) fullscreenDone.onCustomViewHidden();
                fullscreenDone = null;
            }
        });

        w.setDownloadListener((url, ua, disposition, mime, length) -> download(w, url, ua, disposition, mime, length, false));
        w.setFindListener((active, matches, done) -> {
            if (w != web || !finding()) return;
            if (findInput.getText().length() == 0) findCount.setText("");
            else findCount.setText(matches == 0 ? "0/0" : (active + 1) + "/" + matches);
        });
    }

    private boolean applyJs(String host) {
        boolean want = !prefs.jsOff(normalHost(host));
        WebSettings s = web.getSettings();
        if (s.getJavaScriptEnabled() == want) return false;
        s.setJavaScriptEnabled(want);
        return true;
    }

    private static String normalHost(String host) {
        if (host == null) return null;
        return host.startsWith("www.") ? host.substring(4) : host;
    }

    private static void open(WebView w, String url) {
        if (url == null || Local.owns(Uri.parse(url))) {
            w.loadUrl(url);
            return;
        }
        w.loadUrl(Privacy.clean(url), Privacy.HEADERS);
    }

    private void go(String url) {
        Uri u = Uri.parse(url);
        if (!Local.owns(u)) applyJs(u.getHost());
        else web.getSettings().setJavaScriptEnabled(true);
        open(web, url);
        web.requestFocus();
        hideKeyboard();
    }

    private RippleDrawable roundRipple() {
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(Color.WHITE);
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, mask);
    }

    private void warmEngines() {
        boolean turkish = "tr".equals(java.util.Locale.getDefault().getLanguage());
        java.util.List<String> urls = new java.util.ArrayList<>();
        for (Engine e : meta.engines()) {
            String home = e.home(turkish);
            if (home != null) urls.add(home);
        }
        root.postDelayed(() -> {
            Jank.mark("scout warm " + urls.size() + " pages");
            scout.warm(urls);
        }, 600);
        new Thread(meta::warm, "warm").start();
    }

    private void startVerify(String back, String engineId, String target) {
        Engine e = engineId == null ? null : Engine.byId(engineId);
        if (target == null || e == null) return;
        Uri t = Uri.parse(target);
        if (!"https".equals(t.getScheme())) return;
        verifyBack = back;
        verifyHost = t.getHost();
        verifyReady = e.ready();
        verifyEngine = e.id;
        Shield.paused = true;
        if (Jank.ON) Jank.mark("verify start " + e.id + " shields paused");
        web.loadUrl(target);
    }

    private void checkVerify(String url) {
        verifyLoop.removeCallbacksAndMessages(null);
        if (verifyBack == null || url == null) return;
        Uri u = Uri.parse(url);
        if (Local.owns(u)) {
            verifyBack = null;
            Shield.paused = false;
            return;
        }
        if (verifyHost == null || !verifyHost.equals(u.getHost())) return;
        String js = "(function(){if(" + Scout.CAPTCHA + ")return false;return document.readyState!=='loading'&&!!document.querySelector('"
                + verifyReady.replace("'", "\\'") + "')})()";
        web.evaluateJavascript(js, value -> {
            if (verifyBack == null) return;
            if ("true".equals(value)) {
                returnFromVerify();
            } else {
                verifyLoop.postDelayed(() -> checkVerify(web.getUrl()), 900);
            }
        });
    }

    private void returnFromVerify() {
        String back = verifyBack;
        verifyBack = null;
        Shield.paused = false;
        if (Jank.ON) Jank.mark("verify passed " + verifyEngine);
        verifyLoop.removeCallbacksAndMessages(null);
        if (verifyEngine != null) local.retry(verifyEngine);
        WebBackForwardList list = web.copyBackForwardList();
        int now = list.getCurrentIndex();
        for (int i = now - 1; i >= 0; i--) {
            if (back.equals(list.getItemAtIndex(i).getUrl())) {
                web.goBackOrForward(i - now);
                return;
            }
        }
        web.loadUrl(back);
    }

    private static final String INNER_SCROLL = "(function(x,y){var e=document.elementFromPoint(x,y);"
            + "while(e&&e!==document.body&&e!==document.documentElement){"
            + "var o=getComputedStyle(e).overflowY;"
            + "if((o==='auto'||o==='scroll')&&e.scrollTop>0)return 1;e=e.parentElement}"
            + "return 0})(%.1f,%.1f)";
    private int pullGesture;
    private boolean innerScrolled;

    private void setupPull(WebView w) {
        int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        w.setOnTouchListener((v, ev) -> {
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN || ev.getActionMasked() == MotionEvent.ACTION_UP) {
                lastTouch = android.os.SystemClock.uptimeMillis();
            }
            if (refreshing || fullscreen != null) return false;
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    pullStart = ev.getY();
                    pulling = false;
                    int gesture = ++pullGesture;
                    innerScrolled = true;
                    float density = getResources().getDisplayMetrics().density;
                    w.evaluateJavascript(String.format(java.util.Locale.ROOT, INNER_SCROLL, ev.getX() / density, ev.getY() / density),
                            value -> {
                                if (gesture == pullGesture) innerScrolled = !"0".equals(value);
                            });
                    return false;
                }
                case MotionEvent.ACTION_MOVE: {
                    float dy = ev.getY() - pullStart;
                    if (!pulling) {
                        if (dy > slop && !innerScrolled && !web.canScrollVertically(-1) && ev.getPointerCount() == 1) {
                            pulling = true;
                            pullStart = ev.getY();
                            MotionEvent cancel = MotionEvent.obtain(ev);
                            cancel.setAction(MotionEvent.ACTION_CANCEL);
                            web.onTouchEvent(cancel);
                            cancel.recycle();
                            puller.animate().cancel();
                        } else {
                            return false;
                        }
                    }
                    float raw = Math.max(0, ev.getY() - pullStart);
                    float max = dp(PULL_MAX);
                    pullDistance = max * (1 - (float) Math.exp(-raw / max));
                    showPull(pullDistance);
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (!pulling) return false;
                    pulling = false;
                    if (ev.getActionMasked() == MotionEvent.ACTION_UP && pullDistance >= dp(PULL_TRIGGER)) {
                        startRefresh();
                    } else {
                        hidePull();
                    }
                    return true;
                default:
                    return pulling;
            }
        });
    }

    private void showPull(float d) {
        float t = Math.min(1f, d / dp(PULL_TRIGGER));
        puller.setTranslationY(d - dp(PULL_HIDE));
        puller.setAlpha(Math.min(1f, t * 1.4f));
        puller.setRotation(t * 270f);
        float s = 0.6f + 0.4f * t;
        puller.setScaleX(s);
        puller.setScaleY(s);
        puller.setImageAlpha(t >= 1f ? 255 : 150);
    }

    private void startRefresh() {
        refreshing = true;
        puller.setImageAlpha(255);
        puller.animate().translationY(dp(PULL_REST)).scaleX(1f).scaleY(1f).alpha(1f).setDuration(220)
                .setInterpolator(new PathInterpolator(.2f, .8f, .2f, 1f)).start();
        spin = ObjectAnimator.ofFloat(puller, View.ROTATION, puller.getRotation(), puller.getRotation() + 360f);
        spin.setDuration(700);
        spin.setRepeatCount(ValueAnimator.INFINITE);
        spin.setInterpolator(new LinearInterpolator());
        spin.start();
        String url = web.getUrl();
        if (url != null && Local.owns(Uri.parse(url))) local.dropJobs();
        web.reload();
        verifyLoop.postDelayed(() -> {
            if (refreshing && !loading) endPull();
        }, 900);
    }

    private void endPull() {
        refreshing = false;
        puller.animate().translationY(-dp(PULL_HIDE)).alpha(0f).scaleX(.6f).scaleY(.6f).setDuration(260)
                .setStartDelay(150).setInterpolator(new PathInterpolator(.4f, 0f, .2f, 1f))
                .withEndAction(() -> {
                    if (spin != null) spin.cancel();
                    puller.animate().setStartDelay(0);
                }).start();
    }

    private void hidePull() {
        puller.animate().translationY(-dp(PULL_HIDE)).alpha(0f).scaleX(.6f).scaleY(.6f).setDuration(220)
                .setStartDelay(0).setInterpolator(new PathInterpolator(.4f, 0f, .2f, 1f)).start();
    }

    private void inputMode(boolean ours) {
        int adjust = ours ? WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING : WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        int mode = getWindow().getAttributes().softInputMode;
        int keep = mode & ~(WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST | WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE);
        if (mode == (keep | adjust)) return;
        getWindow().setSoftInputMode(keep | adjust);
    }

    private void showAddress(String url) {
        if (url == null && web != null) url = heading.get(web);
        url = display(url);
        boolean search = url == null || url.startsWith("about:") || Local.owns(Uri.parse(url));
        inputMode(search);
        boolean bad = !search && !secure(url);
        badge.setImageResource(search ? R.drawable.ic_globe : bad ? R.drawable.ic_shield_alert : R.drawable.ic_shield_check);
        badge.setImageTintList(bad ? ColorStateList.valueOf(getColor(R.color.pink)) : null);
        badge.setContentDescription(getString(search ? R.string.menu : R.string.site_info));
        badge.setClickable(!search);
        if (address.hasFocus()) return;
        String q = Local.queryOf(url);
        String text = q != null ? q : url == null || url.equals(Local.BASE) || url.startsWith("about:") ? "" : url;
        if (!text.contentEquals(address.getText())) address.setText(text);
    }

    private static String display(String url) {
        if (url == null || url.startsWith("about:") || !redirector(url)) return url;
        Uri u = Uri.parse(url);
        String h = u.getHost() == null ? "" : u.getHost();
        String t = null;
        try {
            if (h.endsWith("duckduckgo.com")) {
                t = u.getQueryParameter("uddg");
            } else if (h.endsWith("bing.com")) {
                String b = u.getQueryParameter("u");
                if (b != null && b.startsWith("a1")) {
                    t = new String(android.util.Base64.decode(b.substring(2),
                            android.util.Base64.URL_SAFE | android.util.Base64.NO_PADDING | android.util.Base64.NO_WRAP),
                            java.nio.charset.StandardCharsets.UTF_8);
                }
            } else {
                t = u.getQueryParameter("url");
                if (t == null || !t.startsWith("http")) t = u.getQueryParameter("q");
            }
        } catch (RuntimeException e) {
            t = null;
        }
        return t != null && t.startsWith("http") ? t : url;
    }

    private boolean secure(String url) {
        if (url == null || !url.startsWith("https:")) return false;
        String bad = certBad.get(web);
        return bad == null || !bad.equals(Uri.parse(url).getHost());
    }

    private void note(WebView view, String line) {
        java.util.ArrayDeque<String> log = siteLog.computeIfAbsent(view, k -> new java.util.ArrayDeque<>());
        synchronized (log) {
            if (log.size() >= 400) log.pollFirst();
            log.addLast(line.length() > 300 ? line.substring(0, 300) : line);
        }
    }

    private void saveSiteLog() {
        WebView w = web;
        String url = w.getUrl();
        String page = hosts.get(w);
        StringBuilder b = new StringBuilder();
        b.append("SITE ").append(url).append('\n');
        b.append(blocker.status()).append('\n');
        android.content.pm.PackageInfo wv = androidx.webkit.WebViewCompat.getCurrentWebViewPackage(this);
        b.append("PRIVACY ").append(Privacy.state).append(" webview=").append(wv == null ? "?" : wv.packageName + " " + wv.versionName).append('\n');
        b.append("ads=").append(prefs.adsOn()).append(" trackers=").append(prefs.trackersOn())
                .append(" docstart=").append(!lateShield.contains(w)).append(" js=").append(w.getSettings().getJavaScriptEnabled())
                .append(" pageAllowed=").append(blocker.allowedPage(page)).append('\n');
        Shield sh = shields.get(w);
        if (sh != null) b.append("shield inits=").append(sh.inits.get()).append(" gens=").append(sh.gens.get()).append(" last=").append(sh.lastInit).append('\n');
        long[] t = timing.get(w);
        if (t != null) b.append("timing visible=").append(t[1] > 0 ? t[1] - t[0] : -1).append(" ms finished=").append(t[2] > 0 ? t[2] - t[0] : -1).append(" ms\n");
        java.util.concurrent.atomic.AtomicInteger n = blockedOn.get(w), r = requestsOn.get(w);
        b.append("requests=").append(r == null ? 0 : r.get()).append(" blocked=").append(n == null ? 0 : n.get()).append("\n\n");
        java.util.ArrayDeque<String> log = siteLog.get(w);
        java.util.List<String> lines = new java.util.ArrayList<>();
        if (log != null) synchronized (log) {
            lines.addAll(log);
        }
        new Thread(() -> {
            int explained = 0;
            for (String line : lines) {
                b.append(line);
                if (line.startsWith("B ") && explained < 200) {
                    int sp = line.indexOf(' ', 2);
                    try {
                        int type = Integer.parseInt(line.substring(2, sp));
                        b.append("  <- ").append(blocker.explain(line.substring(sp + 1), page, type));
                        explained++;
                    } catch (RuntimeException e) {
                        b.append("  <- ?");
                    }
                }
                b.append('\n');
            }
            String text = b.toString();
            runOnUiThread(() -> copyText(text));
        }, "mojinga-sitelog").start();
    }

    private boolean fromLocal(WebView view) {
        String from = hosts.get(view);
        return from != null && Local.owns(Uri.parse("https://" + from + "/"));
    }

    private void countBlocked(WebView view) {
        blockedOn.computeIfAbsent(view, k -> new java.util.concurrent.atomic.AtomicInteger()).incrementAndGet();
    }

    private static boolean sameSite(String a, String b) {
        return a != null && b != null && Blocker.base(a).equals(Blocker.base(b));
    }

    private boolean hijacked(WebView view, Uri u) {
        String from = hosts.get(view);
        String to = u.getHost();
        if (from == null || to == null || sameSite(from, to) || Local.owns(Uri.parse("https://" + from + "/"))) return false;
        Shield sh = shields.get(view);
        String tap = sh == null ? null : sh.recentTap();
        if (tap != null && !tap.isEmpty()) {
            String th = Uri.parse(tap).getHost();
            if (th != null && !sameSite(th, to)) return true;
        }
        return blocker.popup(u.toString(), from);
    }

    private boolean openWindow(WebView view, boolean gesture, android.os.Message msg) {
        String from = hosts.get(view);
        if (!gesture) {
            note(view, "WINDOW without tap, refused");
            countBlocked(view);
            return false;
        }
        Shield sh = shields.get(view);
        String tap = sh == null ? null : sh.recentTap();
        if (tap == null) {
            WebView.HitTestResult hit = view.getHitTestResult();
            int type = hit == null ? 0 : hit.getType();
            if (type == WebView.HitTestResult.SRC_ANCHOR_TYPE || type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) tap = hit.getExtra();
        }
        boolean ours = from == null || Local.owns(Uri.parse("https://" + from + "/"));
        String tapped = tap;
        WebView probe = new WebView(this);
        boolean[] done = {false};
        java.util.function.Consumer<String> decide = target -> {
            if (done[0]) return;
            done[0] = true;
            probe.stopLoading();
            view.post(probe::destroy);
            if (target == null || !URLUtil.isNetworkUrl(target)) {
                note(view, "WINDOW refused " + target);
                countBlocked(view);
                return;
            }
            String th = Uri.parse(target).getHost();
            String tapHost = tapped == null || tapped.isEmpty() ? null : Uri.parse(tapped).getHost();
            boolean ok = ours || !prefs.adsOn() || tapHost != null && sameSite(tapHost, th) && !blocker.popup(target, from);
            note(view, "WINDOW " + (ok ? "opened " : "refused ") + target + " tap=" + tapped);
            if (ok) open(view, target);
            else countBlocked(view);
        };
        probe.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView t, WebResourceRequest r) {
                decide.accept(r.getUrl().toString());
                return true;
            }

            @Override
            public void onPageStarted(WebView t, String url, Bitmap icon) {
                if (url != null && !url.startsWith("about:")) decide.accept(url);
            }
        });
        ((WebView.WebViewTransport) msg.obj).setWebView(probe);
        msg.sendToTarget();
        view.postDelayed(() -> decide.accept(null), 4000);
        return true;
    }

    private void showSiteInfo() {
        String url = web.getUrl();
        if (url == null) return;
        Uri u = Uri.parse(url);
        boolean ok = secure(url);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(getColor(R.color.menu));
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), getColor(R.color.menu_line));
        card.setBackground(bg);
        card.setElevation(dp(12));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView iv = new ImageView(this);
        iv.setImageResource(ok ? R.drawable.ic_shield_check : R.drawable.ic_shield_alert);
        iv.setImageTintList(ColorStateList.valueOf(getColor(ok ? R.color.accent : R.color.pink)));
        head.addView(iv, new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView title = new TextView(this);
        title.setText(ok ? R.string.site_safe : R.string.site_unsafe);
        title.setTextColor(getColor(ok ? R.color.text : R.color.pink));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tlp.setMarginStart(dp(12));
        head.addView(title, tlp);
        card.addView(head);

        card.addView(infoLine(u.getHost() == null ? url : u.getHost(), R.color.dim, 10));
        java.util.concurrent.atomic.AtomicInteger n = blockedOn.get(web);
        if (n != null && n.get() > 0) card.addView(infoLine(getString(R.string.site_blocked, n.get()), R.color.dim, 8));
        long[] t = timing.get(web);
        java.util.concurrent.atomic.AtomicInteger req = requestsOn.get(web);
        if (t != null && t[1] > 0) {
            String shown = String.format(java.util.Locale.getDefault(), "%.1f", (t[1] - t[0]) / 1000.0);
            String full = t[2] > 0 ? String.format(java.util.Locale.getDefault(), "%.1f", (t[2] - t[0]) / 1000.0) : "-";
            card.addView(infoLine(getString(R.string.site_speed, shown, full, req == null ? 0 : req.get()), R.color.dim, 4));
        }
        TextView perms = infoLine(getString(R.string.site_perms), R.color.text, 16);
        perms.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        card.addView(perms);
        card.addView(infoLine(getString(R.string.perm_none), R.color.accent, 6));
        java.util.Set<String> tried = refused.get(web);
        if (tried != null) for (String k : tried) card.addView(infoLine(getString(R.string.perm_tried, permName(k)), R.color.pink, 6));
        String cmp = consentDone.get(web);
        if (cmp != null) card.addView(infoLine(getString(R.string.consent_done), R.color.text, 6));
        String jump = stoppedJump.get(web);
        if (jump != null) card.addView(infoLine(getString(R.string.perm_redirect, normalHost(Uri.parse(jump).getHost())), R.color.pink, 6));

        PopupWindow pw = new PopupWindow(card, dp(288), ViewGroup.LayoutParams.WRAP_CONTENT, true);
        pw.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        pw.setElevation(dp(12));
        pw.setAnimationStyle(0);
        pw.setOutsideTouchable(true);
        card.setAlpha(0f);
        card.setScaleX(.86f);
        card.setScaleY(.86f);
        card.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                v.removeOnLayoutChangeListener(this);
                v.setPivotX(dp(20));
                v.setPivotY(dp(8));
                v.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(240)
                        .setInterpolator(new PathInterpolator(.2f, .8f, .2f, 1f)).start();
            }
        });
        pw.showAsDropDown(badge, -dp(4), dp(6), Gravity.START);
    }

    private TextView infoLine(String text, int color, int top) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(getColor(color));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setLineSpacing(0, 1.15f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(top);
        t.setLayoutParams(lp);
        return t;
    }

    private View previewShade;
    private WebView previewWeb;

    private boolean linkMenu(WebView w) {
        WebView.HitTestResult hit = w.getHitTestResult();
        int type = hit.getType();
        boolean anchor = type == WebView.HitTestResult.SRC_ANCHOR_TYPE || type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE;
        boolean image = type == WebView.HitTestResult.IMAGE_TYPE || type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE;
        if (!anchor && !image) return false;
        String extra = hit.getExtra();
        if (!anchor) {
            if (extra == null || !URLUtil.isNetworkUrl(extra)) return false;
            showLinkMenu(w, null, null, extra);
            return true;
        }
        android.os.Message m = new android.os.Handler(getMainLooper(), msg -> {
            android.os.Bundle b = msg.getData();
            String url = b.getString("url");
            if (url == null && type == WebView.HitTestResult.SRC_ANCHOR_TYPE) url = extra;
            String img = image ? (b.getString("src") != null ? b.getString("src") : extra) : null;
            if (url != null && !URLUtil.isNetworkUrl(url)) url = null;
            if (img != null && !URLUtil.isNetworkUrl(img)) img = null;
            if (url != null || img != null) showLinkMenu(w, url, b.getString("title"), img);
            return true;
        }).obtainMessage();
        w.requestFocusNodeHref(m);
        return true;
    }

    private static String unwrapLink(String url) {
        if (url == null) return null;
        try {
            Uri u = Uri.parse(url);
            String h = u.getHost();
            String p = u.getPath();
            if (h == null || p == null) return url;
            String to = null;
            if (h.matches("(www\\.)?google\\.[a-z.]+") && p.equals("/url")) {
                to = u.getQueryParameter("q");
                if (to == null) to = u.getQueryParameter("url");
            } else if (h.endsWith("duckduckgo.com") && p.startsWith("/l")) {
                to = u.getQueryParameter("uddg");
            }
            return to != null && URLUtil.isNetworkUrl(to) ? to : url;
        } catch (RuntimeException e) {
            return url;
        }
    }

    private void showLinkMenu(WebView from, String rawLink, String text, String img) {
        String link = unwrapLink(rawLink);
        String label = text == null ? "" : text.trim().replaceAll("\\s+", " ");
        String shown = link != null ? link : img;
        String host = normalHost(Uri.parse(shown).getHost());

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(0, dp(6), 0, dp(6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(getColor(R.color.menu));
        bg.setCornerRadius(dp(20));
        bg.setStroke(dp(1), getColor(R.color.menu_line));
        card.setBackground(bg);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(18), dp(10), dp(18), dp(12));
        TextView letter = new TextView(this);
        letter.setText(host == null || host.isEmpty() ? "?" : host.substring(0, 1).toUpperCase(java.util.Locale.ROOT));
        letter.setGravity(Gravity.CENTER);
        letter.setTextColor(getColor(R.color.text));
        letter.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        letter.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(getColor(R.color.panel));
        letter.setBackground(dot);
        head.addView(letter, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView t1 = new TextView(this);
        t1.setText(label.isEmpty() ? host : label);
        t1.setTextColor(getColor(R.color.text));
        t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t1.setMaxLines(2);
        t1.setEllipsize(android.text.TextUtils.TruncateAt.END);
        words.addView(t1);
        TextView t2 = new TextView(this);
        t2.setText(shown.replaceFirst("^https?://(www\\.)?", ""));
        t2.setTextColor(getColor(R.color.dim));
        t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        t2.setSingleLine(true);
        t2.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        words.addView(t2);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        wlp.setMarginStart(dp(14));
        head.addView(words, wlp);
        card.addView(head);
        View line = new View(this);
        line.setBackgroundColor(getColor(R.color.menu_line));
        card.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        PopupWindow pw = new PopupWindow(card, Math.min(dp(320), root.getWidth() - dp(48)), ViewGroup.LayoutParams.WRAP_CONTENT, true);
        pw.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        pw.setElevation(dp(16));
        pw.setAnimationStyle(0);
        pw.setOutsideTouchable(true);
        String ua = from.getSettings().getUserAgentString();
        if (link != null) {
            card.addView(menuRow(R.drawable.ic_app_window, R.string.link_new_tab, R.color.text, () -> backgroundTab(link), pw));
            card.addView(menuRow(R.drawable.ic_eye, R.string.link_preview, R.color.text, () -> preview(link), pw));
            card.addView(menuRow(R.drawable.ic_copy, R.string.link_copy, R.color.text, () -> copyText(link), pw));
            if (!label.isEmpty()) card.addView(menuRow(R.drawable.ic_type, R.string.link_copy_text, R.color.text, () -> copyText(label), pw));
            card.addView(menuRow(R.drawable.ic_download, R.string.link_download, R.color.text, () -> download(from, link, ua, null, null, -1, false), pw));
            card.addView(menuRow(R.drawable.ic_share_2, R.string.link_share, R.color.text, () -> shareText(link), pw));
        }
        if (img != null) {
            if (link != null) {
                View gap = new View(this);
                gap.setBackgroundColor(getColor(R.color.menu_line));
                LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
                glp.setMargins(0, dp(4), 0, dp(4));
                card.addView(gap, glp);
            }
            card.addView(menuRow(R.drawable.ic_image_plus, R.string.image_new_tab, R.color.text, () -> backgroundTab(img), pw));
            card.addView(menuRow(R.drawable.ic_download, R.string.image_download, R.color.text, () -> download(from, img, ua, null, null, -1, true), pw));
            card.addView(menuRow(R.drawable.ic_copy, R.string.image_copy, R.color.text, () -> copyText(img), pw));
        }
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(card);
        pw.setContentView(scroll);
        pw.setHeight(ViewGroup.LayoutParams.WRAP_CONTENT);
        card.setAlpha(0f);
        card.setScaleX(.92f);
        card.setScaleY(.92f);
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200)
                .setInterpolator(new PathInterpolator(.2f, .8f, .2f, 1f)).start();
        pw.showAtLocation(root, Gravity.CENTER, 0, 0);
        View top = pw.getContentView().getRootView();
        if (top.getLayoutParams() instanceof android.view.WindowManager.LayoutParams) {
            android.view.WindowManager.LayoutParams lp = (android.view.WindowManager.LayoutParams) top.getLayoutParams();
            lp.flags |= android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            lp.dimAmount = 0.45f;
            ((android.view.WindowManager) getSystemService(Context.WINDOW_SERVICE)).updateViewLayout(top, lp);
        }
    }

    private void copyText(String text) {
        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(android.content.ClipData.newPlainText("link", text));
        if (android.os.Build.VERSION.SDK_INT < 33) {
            android.widget.Toast.makeText(this, R.string.copied, android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private void shareText(String text) {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, text);
        try {
            startActivity(Intent.createChooser(send, null));
        } catch (android.content.ActivityNotFoundException ignored) {
        }
    }

    private void backgroundTab(String url) {
        WebView w = Jank.view(this, "tab");
        w.setBackgroundColor(getColor(R.color.bg));
        setupWeb(w);
        setupPull(w);
        tabs.add(w);
        open(w, url);
        tabCount.setText(tabs.size() > 99 ? ":D" : String.valueOf(tabs.size()));
        android.widget.Toast.makeText(this, R.string.link_opened, android.widget.Toast.LENGTH_SHORT).show();
    }

    private void preview(String url) {
        closePreview(false);
        WebView w = Jank.view(this, "tab");
        w.setBackgroundColor(getColor(R.color.bg));
        setupWeb(w);
        setupPull(w);
        FrameLayout shade = new FrameLayout(this);
        shade.setBackgroundColor(0x8C000000);
        shade.setClickable(true);
        shade.setOnClickListener(v -> closePreview(false));
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setClickable(true);
        GradientDrawable sbg = new GradientDrawable();
        sbg.setColor(getColor(R.color.menu));
        float r = dp(20);
        sbg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        sheet.setBackground(sbg);
        sheet.setClipToOutline(true);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(18), 0, dp(6), 0);
        TextView name = new TextView(this);
        name.setText(normalHost(Uri.parse(url).getHost()));
        name.setTextColor(getColor(R.color.text));
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        bar.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageButton open = iconButton(R.drawable.ic_app_window, R.string.link_open_tab);
        open.setOnClickListener(v -> closePreview(true));
        bar.addView(open);
        ImageButton close = iconButton(R.drawable.ic_x, R.string.cancel);
        close.setOnClickListener(v -> closePreview(false));
        bar.addView(close);
        sheet.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));
        sheet.addView(w, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        shade.addView(sheet, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                Math.round(root.getHeight() * 0.86f), Gravity.BOTTOM));
        root.addView(shade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        previewShade = shade;
        previewWeb = w;
        shade.setAlpha(0f);
        shade.animate().alpha(1f).setDuration(180).start();
        sheet.setTranslationY(root.getHeight() * 0.3f);
        sheet.animate().translationY(0).setDuration(320).setInterpolator(new PathInterpolator(.2f, .8f, .2f, 1f)).start();
        open(w, url);
    }

    private void closePreview(boolean keep) {
        View shade = previewShade;
        WebView w = previewWeb;
        if (shade == null || w == null) return;
        previewShade = null;
        previewWeb = null;
        if (keep) {
            ((ViewGroup) w.getParent()).removeView(w);
            root.removeView(shade);
            tabs.add(w);
            show(w);
            return;
        }
        shade.animate().alpha(0f).setDuration(160).withEndAction(() -> {
            root.removeView(shade);
            forgetView(w);
            w.destroy();
        }).start();
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        imm.hideSoftInputFromWindow(address.getWindowToken(), 0);
        address.clearFocus();
    }

    private void applySafeCookies() {
        CookieManager cm = CookieManager.getInstance();
        boolean off = Engine.safeOff;
        cm.setCookie("https://www.bing.com", "SRCHHPGUSR=ADLT=" + (off ? "OFF" : "DEMOTE") + "; domain=.bing.com; path=/");
        cm.setCookie("https://html.duckduckgo.com", "p=" + (off ? "-2" : "-1") + "; domain=.duckduckgo.com; path=/");
        cm.setCookie("https://search.brave.com", "safesearch=" + (off ? "off" : "moderate") + "; domain=search.brave.com; path=/");
        cm.flush();
    }

    private void showMenu(View anchor) {
        String url = web.getUrl();
        Uri u = url == null ? null : Uri.parse(url);
        String host = u == null || Local.owns(u) ? null : normalHost(u.getHost());

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(0, dp(6), 0, dp(6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(getColor(R.color.menu));
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), getColor(R.color.menu_line));
        card.setBackground(bg);
        card.setElevation(dp(12));

        PopupWindow pw = new PopupWindow(card, dp(272), ViewGroup.LayoutParams.WRAP_CONTENT, true);
        pw.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        pw.setElevation(dp(12));
        pw.setAnimationStyle(0);
        pw.setOutsideTouchable(true);

        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setPadding(dp(8), 0, dp(8), dp(4));
        nav.addView(navButton(R.drawable.ic_arrow_left, R.string.back, canGoUp(), this::goUp, pw));
        nav.addView(navButton(R.drawable.ic_arrow_right, R.string.forward, web.canGoForward(), () -> web.goForward(), pw));
        nav.addView(navButton(R.drawable.ic_rotate_cw, R.string.reload, true, () -> web.reload(), pw));
        card.addView(nav);

        View line = new View(this);
        line.setBackgroundColor(getColor(R.color.menu_line));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        lp.setMargins(0, 0, 0, dp(4));
        card.addView(line, lp);

        if (host != null) {
            boolean off = prefs.jsOff(host);
            card.addView(menuRow(R.drawable.ic_code_xml, off ? R.string.js_on : R.string.js_off, R.color.text, () -> {
                prefs.setJsOff(host, !off);
                applyJs(host);
                web.reload();
            }, pw));
        }
        card.addView(menuRow(R.drawable.ic_text_search, R.string.find_in_page, R.color.text, this::openFind, pw));
        boolean[] changed = {false};
        boolean[] safeChanged = {false};
        boolean[] desktopChanged = {false};
        if (host != null) {
            WebView target = web;
            boolean done = translated.contains(target);
            card.addView(menuRow(R.drawable.ic_languages, done ? R.string.show_original : R.string.translate, R.color.text, () -> {
                if (done) {
                    translated.remove(target);
                    translateSeq++;
                    target.reload();
                } else {
                    translatePage();
                }
            }, pw));
            card.addView(toggleRow(R.drawable.ic_monitor, R.string.desktop_site, desktop.contains(target), on -> {
                setDesktop(target, on);
                desktopChanged[0] = !desktopChanged[0];
            }));
        }
        card.addView(toggleRow(R.drawable.ic_shield_check, R.string.safe_search, prefs.safeOn(), on -> {
            prefs.setSafeOn(on);
            Engine.safeOff = !on;
            applyTaste();
            applySafeCookies();
            local.dropJobs();
            safeChanged[0] = true;
        }));
        card.addView(toggleRow(R.drawable.ic_megaphone_off, R.string.block_ads, prefs.adsOn(), on -> {
            prefs.setAdsOn(on);
            changed[0] = true;
        }));
        card.addView(toggleRow(R.drawable.ic_eye_off, R.string.block_trackers, prefs.trackersOn(), on -> {
            prefs.setTrackersOn(on);
            changed[0] = true;
        }));
        if (com.mojinga.Dev.ON) {
            card.addView(toggleRow(R.drawable.ic_code_xml, R.string.dev_mode, Jank.ON, on -> {
                prefs.setDevOn(on);
                Jank.set(on, this, this::memLine);
            }));
        }
        pw.setOnDismissListener(() -> {
            if (changed[0] && host != null || safeChanged[0] && host == null || desktopChanged[0]) web.reload();
        });
        card.addView(menuRow(R.drawable.ic_trash_2, R.string.forget, R.color.pink, this::forgetAndClose, pw));

        card.setAlpha(0f);
        card.setScaleX(.86f);
        card.setScaleY(.86f);
        card.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                v.removeOnLayoutChangeListener(this);
                v.setPivotX(v.getWidth() - dp(20));
                v.setPivotY(dp(8));
                v.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(240)
                        .setInterpolator(new PathInterpolator(.2f, .8f, .2f, 1f)).start();
            }
        });
        pw.showAsDropDown(anchor, -dp(4), -dp(40), Gravity.END);
    }

    private void closeMenu(PopupWindow pw, Runnable then) {
        View v = pw.getContentView();
        v.animate().alpha(0f).scaleX(.94f).scaleY(.94f).setDuration(130)
                .setInterpolator(new PathInterpolator(.4f, 0f, 1f, 1f))
                .withEndAction(() -> {
                    pw.dismiss();
                    if (then != null) then.run();
                }).start();
    }

    private View navButton(int icon, int label, boolean enabled, Runnable action, PopupWindow pw) {
        ImageButton b = iconButton(icon, label);
        b.setLayoutParams(new LinearLayout.LayoutParams(0, dp(48), 1));
        b.setEnabled(enabled);
        b.setImageAlpha(enabled ? 255 : 80);
        b.setOnClickListener(v -> closeMenu(pw, action));
        return b;
    }

    private View menuRow(int icon, int label, int color, Runnable action, PopupWindow pw) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), 0, dp(18), 0);
        TypedValue tv = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        row.setBackgroundResource(tv.resourceId);
        ImageView iv = new ImageView(this);
        iv.setImageResource(icon);
        iv.setImageTintList(ColorStateList.valueOf(getColor(color)));
        row.addView(iv, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView tx = new TextView(this);
        tx.setText(label);
        tx.setTextColor(getColor(color));
        tx.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tlp.setMarginStart(dp(16));
        row.addView(tx, tlp);
        if (pw != null) row.setOnClickListener(v -> closeMenu(pw, action));
        row.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));
        return row;
    }

    private View toggleRow(int icon, int label, boolean initial, java.util.function.Consumer<Boolean> onChange) {
        LinearLayout row = (LinearLayout) menuRow(icon, label, R.color.text, null, null);
        FrameLayout track = new FrameLayout(this);
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setCornerRadius(dp(10));
        track.setBackground(trackBg);
        View knob = new View(this);
        GradientDrawable knobBg = new GradientDrawable();
        knobBg.setShape(GradientDrawable.OVAL);
        knob.setBackground(knobBg);
        track.addView(knob, new FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER_VERTICAL));
        row.addView(track, new LinearLayout.LayoutParams(dp(36), dp(20)));
        boolean[] on = {initial};
        Runnable paint = () -> {
            trackBg.setColor(getColor(on[0] ? R.color.accent : R.color.menu_line));
            knobBg.setColor(on[0] ? getColor(R.color.bg) : getColor(R.color.dim));
        };
        paint.run();
        knob.setTranslationX(dp(on[0] ? 19 : 3));
        row.setOnClickListener(v -> {
            on[0] = !on[0];
            paint.run();
            knob.animate().translationX(dp(on[0] ? 19 : 3)).setDuration(200)
                    .setInterpolator(new PathInterpolator(.2f, .8f, .2f, 1f)).start();
            onChange.accept(on[0]);
        });
        return row;
    }

    private void external(String url, String pageUrl) {
        Intent intent;
        try {
            intent = url.startsWith("intent:") ? Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
                    : new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        } catch (URISyntaxException e) {
            return;
        }
        intent.addCategory(Intent.CATEGORY_BROWSABLE);
        intent.setComponent(null);
        intent.setSelector(null);
        Intent finalIntent = intent;
        android.graphics.drawable.Drawable icon = null;
        CharSequence title = getString(R.string.open_with);
        try {
            android.content.pm.PackageManager pm = getPackageManager();
            android.content.pm.ResolveInfo ri = pm.resolveActivity(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
            if (ri != null && ri.activityInfo != null && !"android".equals(ri.activityInfo.packageName)
                    && !getPackageName().equals(ri.activityInfo.packageName)) {
                icon = ri.loadIcon(pm);
                CharSequence app = ri.loadLabel(pm);
                if (app != null && app.length() > 0) title = getString(R.string.open_in, app);
            }
        } catch (RuntimeException ignored) {
        }
        String fallbackUrl = intent.getStringExtra("browser_fallback_url");
        boolean webFallback = fallbackUrl != null && URLUtil.isNetworkUrl(fallbackUrl);
        Uri data = intent.getData();
        String sub = webFallback ? fallbackUrl : data != null ? data.toString() : url;
        String siteHost = webFallback ? Uri.parse(fallbackUrl).getHost() : pageUrl == null ? null : Uri.parse(pageUrl).getHost();
        if (siteHost != null && Local.owns(Uri.parse(webFallback ? fallbackUrl : pageUrl))) siteHost = null;
        String iconHost = siteHost == null ? null : siteHost.toLowerCase(java.util.Locale.ROOT).replaceFirst("^www\\.", "");
        ImageView logo = confirmCard(icon, R.drawable.ic_app_window, title, sub, R.string.open, () -> {
            try {
                startActivity(finalIntent);
            } catch (ActivityNotFoundException ignored) {
                String fallback = finalIntent.getStringExtra("browser_fallback_url");
                if (fallback != null && URLUtil.isNetworkUrl(fallback)) go(fallback);
            }
        });
        if (icon == null && iconHost != null && local != null) {
            new Thread(() -> {
                byte[] d = local.iconFor(iconHost);
                Bitmap bmp = d == null || d.length == 0 ? null : android.graphics.BitmapFactory.decodeByteArray(d, 0, d.length);
                if (bmp == null) return;
                runOnUiThread(() -> {
                    logo.setImageTintList(null);
                    logo.setPadding(0, 0, 0, 0);
                    logo.setBackground(null);
                    logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    logo.setClipToOutline(true);
                    logo.setOutlineProvider(new android.view.ViewOutlineProvider() {
                        @Override
                        public void getOutline(View v, android.graphics.Outline o) {
                            o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(10));
                        }
                    });
                    logo.setImageBitmap(bmp);
                });
            }, "open-with-icon").start();
        }
    }

    private ImageView confirmCard(android.graphics.drawable.Drawable icon, int fallbackIcon, CharSequence title,
                             CharSequence sub, int okLabel, Runnable ok) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(20), dp(20), dp(16));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(getColor(R.color.menu));
        bg.setCornerRadius(dp(20));
        bg.setStroke(dp(1), getColor(R.color.menu_line));
        card.setBackground(bg);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView iv = new ImageView(this);
        if (icon != null) {
            iv.setImageDrawable(icon);
        } else {
            iv.setImageResource(fallbackIcon);
            iv.setImageTintList(ColorStateList.valueOf(getColor(R.color.text)));
            iv.setPadding(dp(9), dp(9), dp(9), dp(9));
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(getColor(R.color.panel));
            iv.setBackground(dot);
        }
        head.addView(iv, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView t1 = new TextView(this);
        t1.setText(title);
        t1.setTextColor(getColor(R.color.text));
        t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t1.setMaxLines(3);
        t1.setEllipsize(android.text.TextUtils.TruncateAt.END);
        words.addView(t1);
        if (sub != null && sub.length() > 0) {
            TextView t2 = new TextView(this);
            t2.setText(sub);
            t2.setTextColor(getColor(R.color.dim));
            t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            t2.setMaxLines(3);
            t2.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t2.setTextIsSelectable(false);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = dp(2);
            words.addView(t2, slp);
        }
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        wlp.setMarginStart(dp(14));
        head.addView(words, wlp);
        card.addView(head);

        PopupWindow pw = new PopupWindow(card, Math.min(dp(320), root.getWidth() - dp(48)), ViewGroup.LayoutParams.WRAP_CONTENT, true);
        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        TextView no = pill(R.string.cancel, R.color.field, R.color.text);
        no.setOnClickListener(v -> closeMenu(pw, null));
        TextView yes = pill(okLabel, R.color.accent, R.color.bg);
        yes.setOnClickListener(v -> closeMenu(pw, ok));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, dp(44), 1);
        nlp.setMarginEnd(dp(10));
        buttons.addView(no, nlp);
        buttons.addView(yes, new LinearLayout.LayoutParams(0, dp(44), 1));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(20);
        card.addView(buttons, blp);

        pw.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        pw.setElevation(dp(16));
        pw.setAnimationStyle(0);
        pw.setOutsideTouchable(true);
        card.setAlpha(0f);
        card.setScaleX(.92f);
        card.setScaleY(.92f);
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200)
                .setInterpolator(new PathInterpolator(.2f, .8f, .2f, 1f)).start();
        pw.showAtLocation(root, Gravity.CENTER, 0, 0);
        View top = pw.getContentView().getRootView();
        if (top.getLayoutParams() instanceof android.view.WindowManager.LayoutParams) {
            android.view.WindowManager.LayoutParams lp = (android.view.WindowManager.LayoutParams) top.getLayoutParams();
            lp.flags |= android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            lp.dimAmount = 0.45f;
            ((android.view.WindowManager) getSystemService(Context.WINDOW_SERVICE)).updateViewLayout(top, lp);
        }
        return iv;
    }

    private TextView pill(int label, int fill, int color) {
        TextView b = new TextView(this);
        b.setText(label);
        b.setGravity(Gravity.CENTER);
        b.setTextColor(getColor(color));
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(getColor(fill));
        shape.setCornerRadius(dp(22));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), shape, null));
        b.setClickable(true);
        return b;
    }

    private void sendConsent(WebView view, String url) {
        String js = consentJs;
        if (js == null || url == null || !url.startsWith("http") || Local.owns(Uri.parse(url))) return;
        if (verifyBack != null || url.contains("/sorry/")) return;
        if (!view.getSettings().getJavaScriptEnabled() || consentSent.contains(view)) return;
        view.evaluateJavascript(CHALLENGE_CHECK, v -> {
            if (!"0".equals(v) || !url.equals(view.getUrl()) || !consentSent.add(view)) return;
            view.evaluateJavascript(js, null);
        });
    }

    private void noteRefused(WebView view, String what) {
        refused.computeIfAbsent(view, k -> java.util.concurrent.ConcurrentHashMap.newKeySet()).add(what);
    }

    private String permName(String key) {
        switch (key) {
            case "camera": return getString(R.string.perm_camera);
            case "mic": return getString(R.string.perm_mic);
            case "location": return getString(R.string.perm_location);
            case "files": return getString(R.string.perm_files);
            case "download": return getString(R.string.perm_download);
            default: return getString(R.string.perm_device);
        }
    }

    private WebResourceResponse guardPage(Uri u) {
        String host = android.text.TextUtils.htmlEncode(normalHost(u.getHost()));
        String pass = "https://mojinga.local/guard-pass?k=" + passKey + "&u=" + Uri.encode(u.toString());
        String html = "<!doctype html><html><head><meta charset=utf-8><meta name=viewport content=\"width=device-width,initial-scale=1\">"
                + "<style>body{margin:0;padding:48px 24px;background:#0e1830;color:#e8ecf6;font:16px/1.5 system-ui,sans-serif}"
                + "h1{font-size:22px;margin:0 0 12px;color:#faacee}p{margin:0 0 28px;color:#b8c0d8}"
                + "a{display:block;text-align:center;padding:14px;border-radius:24px;margin-bottom:12px;text-decoration:none}"
                + ".back{background:#cfff0d;color:#0e1830;font-weight:600}.go{color:#8a93ad;border:1px solid #2c3a66}</style></head><body>"
                + "<h1>" + android.text.TextUtils.htmlEncode(getString(R.string.guard_title)) + "</h1>"
                + "<p>" + android.text.TextUtils.htmlEncode(getString(R.string.guard_text, normalHost(u.getHost()))) + "</p>"
                + "<a class=back href=\"javascript:history.back()\">" + android.text.TextUtils.htmlEncode(getString(R.string.guard_back)) + "</a>"
                + "<a class=go href=\"" + android.text.TextUtils.htmlEncode(pass) + "\">" + android.text.TextUtils.htmlEncode(getString(R.string.guard_open)) + "</a>"
                + "</body></html>";
        return new WebResourceResponse("text/html", "utf-8", new ByteArrayInputStream(html.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    private void download(WebView from, String url, String ua, String disposition, String mime, long length, boolean image) {
        if (!URLUtil.isNetworkUrl(url)) return;
        String host = normalHost(Uri.parse(url).getHost());
        if (android.os.SystemClock.uptimeMillis() - lastTouch > DOWNLOAD_GRACE_MS) {
            noteRefused(from, "download");
            android.widget.Toast.makeText(this, getString(R.string.download_blocked, host), android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        String name = fileName(url, disposition, mime, image);
        StringBuilder msg = new StringBuilder(name);
        if (mime != null && !mime.isEmpty()) msg.append('\n').append(mime);
        if (length > 0) msg.append('\n').append(android.text.format.Formatter.formatShortFileSize(this, length));
        msg.append('\n').append(getString(R.string.download_from, host));
        boolean risky = RISKY_FILE.matcher(name).find() || "application/vnd.android.package-archive".equals(mime);
        if (risky) msg.append("\n\n").append(getString(R.string.download_danger));
        new AlertDialog.Builder(this)
                .setTitle(R.string.download_title)
                .setMessage(msg.toString())
                .setPositiveButton(R.string.download, (d, w) -> startDownload(url, ua, disposition, mime, image))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static String fileName(String url, String disposition, String mime, boolean image) {
        String name = URLUtil.guessFileName(url, disposition, mime);
        if (!image) return name;
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(java.util.Locale.ROOT);
        if (ext.equals("bin")) return name.substring(0, dot) + ".jpg";
        if (!MimeTypeMap.getSingleton().hasExtension(ext)) return name + ".jpg";
        return name;
    }

    private void startDownload(String url, String ua, String disposition, String mime, boolean image) {
        String name = fileName(url, disposition, mime, image);
        DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
        r.setMimeType(mime);
        r.addRequestHeader("User-Agent", ua);
        String cookies = CookieManager.getInstance().getCookie(url);
        if (cookies != null) r.addRequestHeader("Cookie", cookies);
        r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
        r.setTitle(name);
        try {
            ((DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(r);
        } catch (RuntimeException e) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            } catch (ActivityNotFoundException ignored) {
            }
        }
    }

    private void forgetAndClose() {
        pickKeys = null;
        com.mojinga.search.Taste t = taste;
        com.mojinga.search.Taste.active = null;
        if (t != null) t.clear();
        tasteStore.clear();
        local.forget();
        scout.destroy();
        web.loadUrl("about:blank");
        Wipe.all(this, web);
        finishAndRemoveTask();
    }

    @Override
    public void onBackPressed() {
        if (previewShade != null) {
            closePreview(false);
            return;
        }
        if (switcher != null) {
            closeSwitcher(null);
            return;
        }
        if (fullscreen != null) {
            web.getWebChromeClient().onHideCustomView();
            return;
        }
        if (finding()) {
            closeFind();
            return;
        }
        if (address.hasFocus()) {
            hideKeyboard();
            showAddress(web.getUrl());
            return;
        }
        if (canGoUp()) {
            goUp();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onStart() {
        long lt0 = android.os.SystemClock.uptimeMillis();
        super.onStart();
        if (Jank.ON) getWindow().getDecorView().post(() -> Jank.mark("lifecycle onStart+frame " + (android.os.SystemClock.uptimeMillis() - lt0) + " ms"));
        if (web != null) {
            web.resumeTimers();
            web.onResume();
        }
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        if (!Jank.ON) return super.dispatchTouchEvent(ev);
        int action = ev.getActionMasked();
        long at = ev.getEventTime();
        long start = android.os.SystemClock.uptimeMillis();
        boolean handled = super.dispatchTouchEvent(ev);
        if (action == android.view.MotionEvent.ACTION_DOWN || action == android.view.MotionEvent.ACTION_UP) {
            long done = android.os.SystemClock.uptimeMillis();
            String kind = action == android.view.MotionEvent.ACTION_DOWN ? "down" : "up";
            android.view.Choreographer.getInstance().postFrameCallback(f -> Jank.mark("touch " + kind
                    + " queue " + (start - at) + " ms dispatch " + (done - start) + " ms next frame "
                    + (android.os.SystemClock.uptimeMillis() - at) + " ms"));
        }
        return handled;
    }

    @Override
    protected void onStop() {
        long lt0 = android.os.SystemClock.uptimeMillis();
        try {
            stopInner();
        } finally {
            Jank.mark("lifecycle onStop " + (android.os.SystemClock.uptimeMillis() - lt0) + " ms");
        }
    }

    private void stopInner() {
        settlePick();
        com.mojinga.search.Taste t = taste;
        if (t != null) new Thread(() -> tasteStore.save(t), "taste-save").start();
        if (web != null) {
            web.onPause();
            web.pauseTimers();
        }
        super.onStop();
    }

    private String memLine() {
        WebView w = web;
        Shield sh = w == null ? null : shields.get(w);
        java.util.concurrent.atomic.AtomicInteger r = w == null ? null : requestsOn.get(w), b = w == null ? null : blockedOn.get(w);
        long shotBytes = 0;
        for (Bitmap x : shots.values()) if (x != null) shotBytes += x.getByteCount();
        return String.format(java.util.Locale.ROOT, "tabs=%d shields=%d shots=%dK req=%d blocked=%d inits=%d gens=%d genNames=%dK genCss=%dK",
                tabs.size(), shields.size(), shotBytes >> 10, r == null ? 0 : r.get(), b == null ? 0 : b.get(),
                sh == null ? 0 : sh.inits.get(), sh == null ? 0 : sh.gens.get(),
                sh == null ? 0 : sh.genNames.get() >> 10, sh == null ? 0 : sh.genChars.get() >> 10);
    }

    @Override
    protected void onDestroy() {
        Jank.memStop();
        if (isFinishing()) {
            local.forget();
            Wipe.all(this, web);
        }
        meta.close();
        scout.destroy();
        for (WebView w : tabs) w.destroy();
        for (WebView w : groups.keySet()) if (!tabs.contains(w) && !under.containsValue(w)) w.destroy();
        groups.clear();
        for (WebView w : under.values()) w.destroy();
        under.clear();
        tabs.clear();
        super.onDestroy();
    }
}
