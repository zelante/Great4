package ua.pp.great4.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

/** Показує сайт на весь екран додатка. Адреса сайту в res/values/values.xml. */
public final class MainActivity extends Activity {
    private static final int PICK_FILE = 1;
    /** Новий запуск перевіряє оновлення завжди, повернення з фону не частіше ніж раз на 10 хвилин. */
    private static final long CHECK_EVERY = 10 * 60 * 1000L;
    private static final int HOLD_MS = 800, GEAR_MS = 5000;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private String siteUrl, siteHost, adminUrl;
    private FrameLayout root;
    private WebView web;
    private ProgressBar progress;
    private View errorView, gear;
    private TextView errorText;
    private boolean failed;

    private boolean gearAllowed, cornerTouch, swallow;
    private float downX, downY;
    private final Runnable showGear = this::showGear, hideGear = this::hideGear;

    private Updater updater;
    private long lastCheck; // 0, доки в цьому запуску не було вдалої перевірки
    private AlertDialog offer, updating;

    private ValueCallback<Uri[]> fileCallback;
    private View fullscreen;
    private WebChromeClient.CustomViewCallback fullscreenCallback;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        siteUrl = getString(R.string.site_url);
        siteHost = Uri.parse(siteUrl).getHost();
        adminUrl = getString(R.string.admin_url);

        root = new FrameLayout(this);
        web = createWebView();
        root.addView(web, new FrameLayout.LayoutParams(MATCH, MATCH));
        gear = createGear();
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.BOTTOM | Gravity.END);
        corner.setMargins(dp(16), dp(16), dp(16), dp(16));
        root.addView(gear, corner);
        errorView = createErrorView();
        root.addView(errorView, new FrameLayout.LayoutParams(MATCH, MATCH));
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        root.addView(progress, new FrameLayout.LayoutParams(MATCH, dp(4), Gravity.TOP));
        setContentView(root);

        updater = new Updater(this, new Updates());
        if (state == null || web.restoreState(state) == null) web.loadUrl(siteUrl);
    }

    @Override
    protected void onStart() {
        super.onStart();
        long now = android.os.SystemClock.elapsedRealtime();
        if (updating == null && (lastCheck == 0 || now - lastCheck > CHECK_EVERY)) updater.check();
    }

    private final class Updates implements Updater.Listener {
        @Override
        public void onChecked(Updater.Update update) {
            lastCheck = android.os.SystemClock.elapsedRealtime();
            if (update == null || isFinishing() || offer != null && offer.isShowing()) return;
            offer = new AlertDialog.Builder(MainActivity.this)
                    .setTitle("Є нова версія " + update.version)
                    .setMessage("Оновити додаток? Вхід на сайт збережеться.")
                    .setPositiveButton("Оновити", (d, w) -> install(update))
                    .setNegativeButton("Пізніше", null)
                    .show();
        }

        @Override
        public void onProgress(String message) {
            if (updating != null) updating.setMessage(message);
        }

        @Override
        public void onFailed(String message) {
            // Невдала фонова перевірка не заважає користуватися сайтом, тому про неї мовчимо.
            if (updating == null) return;
            closeUpdating();
            toast(message);
        }
    }

    private void install(Updater.Update update) {
        updating = new AlertDialog.Builder(this)
                .setTitle("Оновлення")
                .setMessage("Завантажую версію " + update.version + "…")
                .setCancelable(false)
                .show();
        updater.install(update);
    }

    private void closeUpdating() {
        if (updating != null) updating.dismiss();
        updating = null;
    }

    private WebView createWebView() {
        WebView view = new WebView(this);
        view.setBackgroundColor(getColor(R.color.background));
        WebSettings s = view.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        view.setOnLongClickListener(v -> cornerTouch); // у кутку не виділяємо текст
        view.setWebViewClient(new Pages());
        view.setWebChromeClient(new Chrome());
        view.setDownloadListener((url, agent, disposition, mime, length) ->
                download(url, agent, disposition, mime));
        return view;
    }

    /** Кнопка з шестернею: відкриває адмін-сторінку. З'являється після довгого натискання в кутку. */
    private View createGear() {
        ImageButton button = new ImageButton(this);
        button.setImageResource(R.drawable.gear);
        button.setBackgroundResource(R.drawable.gear_button);
        button.setAlpha(0.8f);
        button.setContentDescription("Адмін-панель");
        button.setVisibility(View.GONE);
        button.setOnClickListener(v -> {
            hideGear();
            web.loadUrl(adminUrl);
        });
        return button;
    }

    /** На самій адмін-сторінці та на чужих сайтах шестерня не потрібна. */
    private void updateGear(String url) {
        Uri uri = url == null ? null : Uri.parse(url);
        String path = uri == null ? null : uri.getPath();
        boolean admin = path != null && path.startsWith(Uri.parse(adminUrl).getPath());
        gearAllowed = isSite(uri) && !admin;
        if (!gearAllowed) hideGear();
    }

    private void hideGear() {
        root.removeCallbacks(hideGear);
        gear.setVisibility(View.GONE);
    }

    private void showGear() {
        // Сторінка вже отримала дотик: скасовуємо його, щоб відпускання пальця нічого там не натиснуло.
        long now = android.os.SystemClock.uptimeMillis();
        MotionEvent cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, downX, downY, 0);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();
        swallow = true;
        root.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        gear.setVisibility(View.VISIBLE);
        root.postDelayed(hideGear, GEAR_MS);
    }

    private boolean inCorner(MotionEvent e) {
        int[] at = new int[2];
        root.getLocationInWindow(at);
        float right = at[0] + root.getWidth() - e.getX(), bottom = at[1] + root.getHeight() - e.getY();
        return right >= 0 && right <= dp(80) && bottom >= 0 && bottom <= dp(80);
    }

    /** Лише спостерігає за дотиками в правому нижньому кутку; звичайні натискання йдуть на сторінку. */
    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            swallow = false;
            downX = e.getX();
            downY = e.getY();
            cornerTouch = gearAllowed && fullscreen == null && gear.getVisibility() != View.VISIBLE
                    && errorView.getVisibility() != View.VISIBLE && inCorner(e);
            root.removeCallbacks(showGear);
            if (cornerTouch) root.postDelayed(showGear, HOLD_MS);
        } else if (action != MotionEvent.ACTION_MOVE || Math.hypot(e.getX() - downX, e.getY() - downY)
                > ViewConfiguration.get(this).getScaledTouchSlop()) {
            root.removeCallbacks(showGear); // палець відпустили, зсунули або додали другий
        }
        return swallow || super.dispatchTouchEvent(e);
    }

    private View createErrorView() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(32), dp(32), dp(32), dp(32));
        box.setBackgroundColor(getColor(R.color.background));
        box.setClickable(true); // щоб дотики не проходили до сторінки під ним
        errorText = new TextView(this);
        errorText.setTextSize(18);
        errorText.setGravity(Gravity.CENTER);
        box.addView(errorText, new LinearLayout.LayoutParams(MATCH, WRAP));
        Button retry = new Button(this);
        retry.setText("Спробувати ще раз");
        retry.setOnClickListener(v -> {
            if (web.getUrl() == null) web.loadUrl(siteUrl);
            else web.reload();
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(WRAP, WRAP);
        p.topMargin = dp(24);
        box.addView(retry, p);
        box.setVisibility(View.GONE);
        return box;
    }

    private void showError(String text) {
        failed = true;
        errorText.setText(text);
        errorView.setVisibility(View.VISIBLE);
    }

    private boolean isSite(Uri uri) {
        String host = uri == null ? null : uri.getHost();
        return host != null && (host.equalsIgnoreCase(siteHost)
                || host.toLowerCase(java.util.Locale.ROOT).endsWith("." + siteHost));
    }

    private void openOutside(Uri uri) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException | SecurityException e) {
            toast("Немає додатка, щоб відкрити це посилання");
        }
    }

    private void download(String url, String agent, String disposition, String mime) {
        if (!URLUtil.isHttpsUrl(url)) {
            toast("Цей файл можна завантажити лише в браузері");
            return;
        }
        try {
            String name = URLUtil.guessFileName(url, disposition, mime);
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
            r.setMimeType(mime);
            r.setTitle(name);
            r.addRequestHeader("User-Agent", agent);
            String cookies = CookieManager.getInstance().getCookie(url);
            if (cookies != null) r.addRequestHeader("Cookie", cookies);
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            // До Android 10 спільна тека потребує окремого дозволу, тому там беремо теку додатка.
            if (Build.VERSION.SDK_INT >= 29) {
                r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
            } else {
                r.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, name);
            }
            getSystemService(DownloadManager.class).enqueue(r);
            toast("Завантажую " + name);
        } catch (RuntimeException e) {
            toast("Не вдалося завантажити файл");
        }
    }

    private final class Pages extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri uri = request.getUrl();
            String scheme = uri.getScheme();
            if ("https".equals(scheme) || "http".equals(scheme)) {
                // Перенаправлення лишаємо в додатку, щоб працював вхід через сторонній сервіс.
                boolean tapped = request.isForMainFrame() && request.hasGesture() && !request.isRedirect();
                String current = view.getUrl();
                if (isSite(uri) || !tapped || current == null || !isSite(Uri.parse(current))) return false;
                openOutside(uri);
                return true;
            }
            if (request.hasGesture() && !"intent".equals(scheme)) openOutside(uri); // tel:, mailto:, tg: …
            return true;
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap icon) {
            failed = false;
        }

        @Override
        public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
            updateGear(url);
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            if (!failed) errorView.setVisibility(View.GONE);
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            if (request.isForMainFrame()) {
                showError("Не вдалося відкрити сайт.\nПеревірте інтернет і спробуйте ще раз.");
            }
        }

        @Override
        public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
            handler.cancel();
            if (isSite(Uri.parse(error.getUrl()))) {
                showError("Сертифікат сайту недійсний, тому з'єднання зупинено.");
            }
        }

        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            // Android зупинив процес сторінки (зазвичай бракує пам'яті): відкриваємо сайт заново.
            root.removeView(view);
            view.destroy();
            web = createWebView();
            root.addView(web, 0, new FrameLayout.LayoutParams(MATCH, MATCH));
            web.loadUrl(siteUrl);
            return true;
        }
    }

    private final class Chrome extends WebChromeClient {
        @Override
        public void onProgressChanged(WebView view, int percent) {
            progress.setProgress(percent);
            progress.setVisibility(percent < 100 ? View.VISIBLE : View.GONE);
        }

        @Override
        public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
            if (fileCallback != null) fileCallback.onReceiveValue(null);
            fileCallback = callback;
            Intent pick = params.createIntent();
            if (params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) {
                pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            }
            try {
                startActivityForResult(pick, PICK_FILE);
                return true;
            } catch (ActivityNotFoundException e) {
                fileCallback = null;
                toast("Немає додатка для вибору файлів");
                return false;
            }
        }

        @Override
        public void onShowCustomView(View view, CustomViewCallback callback) {
            if (fullscreen != null) {
                callback.onCustomViewHidden();
                return;
            }
            fullscreen = view;
            fullscreenCallback = callback;
            view.setBackgroundColor(0xFF000000);
            root.addView(view, new FrameLayout.LayoutParams(MATCH, MATCH));
            root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }

        @Override
        public void onHideCustomView() {
            closeFullscreen();
        }
    }

    private void closeFullscreen() {
        if (fullscreen == null) return;
        root.removeView(fullscreen);
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        fullscreen = null;
        WebChromeClient.CustomViewCallback callback = fullscreenCallback;
        fullscreenCallback = null;
        callback.onCustomViewHidden();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_FILE || fileCallback == null) return;
        Uri[] files = WebChromeClient.FileChooserParams.parseResult(result, data);
        ClipData many = result == RESULT_OK && data != null ? data.getClipData() : null;
        if (many != null && many.getItemCount() > 0) {
            files = new Uri[many.getItemCount()];
            for (int i = 0; i < files.length; i++) files[i] = many.getItemAt(i).getUri();
        }
        fileCallback.onReceiveValue(files);
        fileCallback = null;
    }

    @Override
    public void onBackPressed() {
        if (fullscreen != null) closeFullscreen();
        else if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override
    protected void onPause() {
        CookieManager.getInstance().flush(); // щоб вхід на сайт зберігся
        web.onPause();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
        closeUpdating(); // повернулися із системного вікна встановлення
    }

    @Override
    protected void onDestroy() {
        root.removeCallbacks(showGear);
        root.removeCallbacks(hideGear);
        updater.close();
        if (offer != null) offer.dismiss();
        closeUpdating();
        root.removeView(web);
        web.destroy();
        super.onDestroy();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }
}
