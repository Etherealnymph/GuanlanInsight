package io.github.etherealnymph.updates;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.*;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

import java.io.*;
import java.lang.ref.WeakReference;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.UUID;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

/** Settings-only, user-confirmed updates for the current app. No external intents or URLs as input. */
public final class AppUpdateActivity extends Activity {
    private static final String APP = "GuanlanInsight";
    private static final boolean OWN_REPO = true;
    private static final String SITE = "https://etherealnymph.github.io/web-projects/";
    private static final String REPO = "https://raw.githubusercontent.com/Etherealnymph/";
    private static final long MAX_BYTES = 100L * 1024 * 1024;
    private static final int PICK = 301, PERMISSION = 302;
    private static final int SIGNING = Build.VERSION.SDK_INT >= 28
        ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
    private static final String RESULT = "io.github.etherealnymph.updates.INSTALL";
    private static WeakReference<AppUpdateActivity> current = new WeakReference<>(null);

    private PackageInfo installed;
    private File cache;
    private TextView title, detail;
    private Button primary, local;
    private ProgressBar progress;
    private boolean night, english, front;
    private int ink, muted, accent, panel;
    private volatile int generation;
    private volatile int sessionId = -1;
    private String ticket = "";
    private Intent approval;
    private String readyHash;
    private volatile HttpsURLConnection active;
    private volatile Closeable reading;

    public static void open(Activity owner) {
        if (owner == null || owner.isFinishing() || owner.isDestroyed()) return;
        owner.runOnUiThread(() -> {
            if (owner.isFinishing() || owner.isDestroyed()) return;
            AppUpdateActivity view = current.get();
            if (view == null || view.isDestroyed() || view.isFinishing())
                owner.startActivity(new Intent(owner, AppUpdateActivity.class));
        });
    }

    private String t(String zh, String en) { return english ? en : zh; }
    private int dp(int x) { return Math.round(x * getResources().getDisplayMetrics().density); }

    private GradientDrawable rounded(int bg, int radius) {
        GradientDrawable r = new GradientDrawable();
        r.setColor(bg);
        r.setCornerRadius(dp(radius));
        return r;
    }
    private TextView label(LinearLayout parent, String s, int size, int color, int gap, boolean bold) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextSize(size);
        v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        v.setLineSpacing(dp(2), 1);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(gap);
        parent.addView(v, p);
        return v;
    }
    private Button button(LinearLayout parent, String text, boolean filled) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setPadding(dp(14), dp(9), dp(14), dp(9));
        b.setTextSize(16);
        b.setMinHeight(dp(50));
        b.setTextColor(filled ? 0xffffffff : accent);
        b.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x3884a8ff),
            rounded(filled ? 0xff404eaf : (night ? 0xff252e46 : 0xffe5ebfe), 14), null));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(12);
        parent.addView(b, p);
        return b;
    }
    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        current = new WeakReference<>(this);
        english = "en".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());
        night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
        try { installed = getPackageManager().getPackageInfo(getPackageName(), SIGNING); }
        catch (Exception e) { finish(); return; }
        cache = new File(getCacheDir(), "verified-update.apk");
        int background = night ? 0xff101521 : 0xfff2f5fc;
        panel = night ? 0xff1c2233 : 0xffffffff;
        ink = night ? 0xfff4f6ff : 0xff17203a;
        muted = night ? 0xffb9c5df : 0xff46516e;
        accent = night ? 0xffbbccff : 0xff384b9e;
        getWindow().setNavigationBarColor(background);
        getWindow().setStatusBarColor(background);
        if (!night) getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(background);
        scroll.setFitsSystemWindows(true);
        LinearLayout body = column();
        body.setPadding(dp(20), dp(12), dp(20), dp(32));
        scroll.addView(body, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_HORIZONTAL));
        scroll.addOnLayoutChangeListener((v,l,top,r,b,ol,ot,or,ob) -> {
            int width = Math.min(dp(564), r-l);
            if (width > 0 && body.getLayoutParams().width != width) {
                body.getLayoutParams().width = width;
                body.requestLayout();
            }
        });
        TextView back = label(body, t("‹  返回", "‹  Back"), 16, accent, 0, true);
        back.setMinHeight(dp(48));
        back.setGravity(Gravity.CENTER_VERTICAL);
        back.setOnClickListener(v -> finish());
        label(body, t("软件更新", "App updates"), 27, ink, 3, true);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, dp(20), 0, dp(24));
        ImageView mark = new ImageView(this);
        mark.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
        head.addView(mark, new LinearLayout.LayoutParams(dp(52), dp(52)));
        LinearLayout id = column();
        id.setPadding(dp(14), 0, 0, 0);
        head.addView(id);
        label(id, APP, 19, ink, 0, true);
        label(id, t("已安装  ", "Installed  ") + installed.versionName, 14, muted, 2, false);
        body.addView(head);
        LinearLayout card = column();
        card.setBackground(rounded(panel, 20));
        card.setPadding(dp(20), dp(19), dp(20), dp(20));
        body.addView(card);
        title = label(card, "", 19, ink, 0, true);
        title.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        detail = label(card, "", 15, muted, 8, false);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-1, dp(9));
        pp.topMargin = dp(12);
        card.addView(progress, pp);
        primary = button(card, "", true);
        local = button(body, t("选择本地 APK", "Choose a local APK"), false);
        local.setOnClickListener(v -> choose());
        label(body, t("仅安装本应用同签名的更高版本。系统会在安装前请求确认。请先保存正在编辑的内容，更新无需卸载原应用。",
            "Only newer versions of this app with a matching signature are accepted. Save your work before confirming the system prompt. No uninstall is needed."), 14, muted, 16, false);
        setContentView(scroll);
        if (state != null && state.getString("ready") != null && cache.isFile()) {
            readyHash = state.getString("ready");
            ready(state.getString("version", ""));
        } else {
            check();
        }
    }

    private String shownVersion;
    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        if (readyHash != null) {
            b.putString("ready", readyHash);
            b.putString("version", shownVersion);
        }
    }
    @Override protected void onResume() {
        super.onResume();
        front = true;
        showApproval();
    }
    @Override protected void onPause() {
        front = false;
        super.onPause();
    }
    @Override protected void onDestroy() {
        if (current.get() == this) current.clear();
        cancelWork();
        if (isFinishing()) {
            if (approval != null) abandon();
            if (sessionId < 0) cacheDelete();
        }
        super.onDestroy();
    }
    private void cacheDelete() { if (cache != null) cache.delete(); }
    private void cancelWork() {
        generation++;
        HttpsURLConnection conn = active;
        Closeable close = reading;
        if (conn == null && close == null) return;
        new Thread(() -> {
            try { if (close != null) close.close(); } catch (Exception ignored) {}
            try { if (conn != null) conn.disconnect(); } catch (Exception ignored) {}
        }).start();
    }
    private boolean live(int task) {
        return task == generation && !isDestroyed() && !isFinishing();
    }
    private void state(String heading, String message, String button, Runnable action, boolean busy) {
        title.setText(heading);
        detail.setText(message);
        progress.setIndeterminate(busy);
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        primary.setVisibility(button == null ? View.GONE : View.VISIBLE);
        primary.setText(button);
        primary.setOnClickListener(v -> { if (action != null) action.run(); });
        local.setVisibility(busy && sessionId >= 0 ? View.GONE : View.VISIBLE);
        local.setEnabled(!busy || sessionId < 0);
    }
    private void retry(String message) {
        state(t("暂时无法更新", "Update unavailable"), message,
            t("重新检查", "Check again"), this::check, false);
    }
    private void busy(String heading, String note) {
        state(heading, note, t("取消", "Cancel"), () -> {
            cancelWork();
            retry(t("操作已取消，原应用未更改。", "Cancelled. Your installed app is unchanged."));
        }, true);
    }
    private static long version(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }
    private static String mb(long bytes) {
        if (bytes < 1048576) return Math.max(1, (bytes + 1023) / 1024) + " KB";
        return String.format(Locale.ROOT, "%.1f MB", bytes / 1048576.0);
    }
    private static String hex(byte[] bytes) {
        StringBuilder s = new StringBuilder();
        for (byte b : bytes) s.append(String.format(Locale.ROOT, "%02x", b & 255));
        return s.toString();
    }
    private static final class Release {
        long size, code;
        String version, hash, file, date, note;
        String[] urls;
    }

    // Both metadata and the binary live at fixed, first-party HTTPS locations.
    // No download URL, package name or local path is accepted from a WebView.
    private String[] origins() {
        String raw = REPO + "web-projects/main/";
        return OWN_REPO ? new String[] { REPO + APP + "/main/release/", SITE, raw }
                        : new String[] { SITE, raw };
    }
    private HttpsURLConnection connection(String url, int task, boolean binary) throws IOException {
        if (!live(task)) throw new InterruptedIOException();
        HttpsURLConnection c = (HttpsURLConnection) new URL(url).openConnection();
        active = c;
        c.setConnectTimeout(binary ? 9000 : 5500);
        c.setReadTimeout(binary ? 30000 : 6500);
        c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        c.setRequestProperty("Accept-Encoding", "identity");
        c.setRequestProperty("Cache-Control", "no-cache");
        try {
            if (c.getResponseCode() != 200) throw new IOException();
            return c;
        } catch (IOException ex) { c.disconnect(); throw ex; }
    }
    private Release metadata(String base, int task) throws Exception {
        String url = base + (base.endsWith("/release/") ? "update.json" : "portal/updates/" + APP + ".json");
        HttpsURLConnection c = connection(url, task, false);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream in = c.getInputStream()) {
            byte[] part = new byte[4096];
            for (int n; (n = in.read(part)) != -1;) {
                if (!live(task) || bytes.size() + n > 32768) throw new IOException();
                bytes.write(part, 0, n);
            }
        } finally { c.disconnect(); }
        JSONObject root = new JSONObject(bytes.toString("UTF-8"));
        JSONObject a = root.getJSONObject("android");
        Release r = new Release();
        r.code = a.getLong("versionCode");
        r.version = a.getString("versionName");
        r.size = a.getLong("size");
        r.hash = a.getString("sha256");
        r.file = a.getString("file");
        r.date = root.getString("published");
        r.note = root.optString(english ? "notesEn" : "notes");
        if (root.getInt("schema") != 1 || !APP.equals(root.getString("app"))
            || !getPackageName().equals(a.getString("package")) || !r.version.matches("[0-9]+(\\.[0-9]+){1,3}")
            || !r.hash.matches("[0-9a-f]{64}") || !r.date.matches("\\d{4}-\\d\\d-\\d\\d")
            || !r.file.matches(APP + "-[0-9]+(\\.[0-9]+){1,3}\\.apk") || r.code < 1
            || r.note.length() > 500 || r.size <= 0 || r.size > MAX_BYTES) throw new IOException();
        String[] bases = origins();
        r.urls = new String[bases.length];
        for (int i = 0; i < bases.length; i++)
            r.urls[i] = bases[i] + (bases[i].endsWith("/release/") ? "" : "portal/assets/downloads/") + r.file;
        return r;
    }
    private void check() {
        cancelWork();
        final int task = generation;
        readyHash = null;
        cacheDelete();
        busy(t("正在检查版本", "Checking for updates"),
            t("只读取发布清单，不会上传应用数据。", "Only the release list is requested. Your app data stays here."));
        new Thread(() -> {
            Release found = null;
            for (String base : origins()) {
                if (!live(task)) return;
                try { found = metadata(base, task); break; }
                catch (Exception ignored) {}
            }
            final Release r = found;
            runOnUiThread(() -> {
                if (!live(task)) return;
                if (r == null) {
                    retry(t("暂时无法读取发布清单。请检查网络或稍后重试，也可以选择已下载的 APK。",
                        "The release list is unavailable. Try again later or choose an APK on this device."));
                } else if (r.code <= version(installed)) {
                    state(t("暂无新版本", "No newer version"), t("发布版本  ", "Published  ") + r.version + "  ·  " + r.date,
                        t("再次检查", "Check again"), this::check, false);
                } else {
                    state(t("发现新版本  ", "Update available  ") + r.version,
                        r.date + "  ·  " + mb(r.size) + (r.note.isEmpty() ? "" : "\n" + r.note),
                        t("下载并校验", "Download and verify"), () -> receive(null, r), false);
                }
            });
        }, "release-check").start();
    }
    private void choose() {
        cancelWork();
        state(t("选择安装包", "Choose an APK"), t("只接受此应用的新版 APK。", "Select a newer build of this app."),
            t("重新检查", "Check again"), this::check, false);
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES,
                    new String[]{"application/vnd.android.package-archive","application/octet-stream"}), PICK);
        } catch (Exception ex) { retry(t("无法打开系统文件选择器。", "The system file picker is unavailable.")); }
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == PERMISSION) {
            if (readyHash == null) return;
            if (canInstall()) install();
            else ready(shownVersion);
        } else if (request == PICK && result == RESULT_OK && data != null && data.getData() != null
            && "content".equals(data.getData().getScheme())) receive(data.getData(), null);
    }
    private static class Refused extends IOException {
        Refused(String why) { super(why); }
    }
    private HashSet<Signature> signers(PackageInfo info) throws Refused {
        Signature[] list;
        if (Build.VERSION.SDK_INT >= 28)
            list = info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners();
        else list = info.signatures;
        if (list == null || list.length == 0)
            throw new Refused(t("未找到有效的应用签名。", "A signing certificate could not be verified."));
        return new HashSet<>(Arrays.asList(list));
    }
    private String verify(File file, Release r) throws Exception {
        PackageInfo pkg = getPackageManager().getPackageArchiveInfo(file.getAbsolutePath(), SIGNING);
        if (pkg == null) throw new Refused(t("安装包无效或不完整。", "Invalid or incomplete APK."));
        if (!getPackageName().equals(pkg.packageName))
            throw new Refused(t("这个安装包属于其他应用，请重新选择。", "This APK belongs to another app."));
        if (!signers(installed).equals(signers(pkg)))
            throw new Refused(t("签名与当前应用不同，已阻止安装。请保留原应用。", "Signature mismatch. Keep your installed app."));
        if (version(pkg) <= version(installed))
            throw new Refused(t("所选版本与当前版本相同或更旧，无需安装。", "This build is the same version or older."));
        if (pkg.applicationInfo == null || pkg.applicationInfo.minSdkVersion > Build.VERSION.SDK_INT)
            throw new Refused(t("此版本需要更新的安卓系统。", "This build requires a newer version of Android."));
        if (pkg.versionName == null || !pkg.versionName.matches("[0-9]+(\\.[0-9]+){1,3}")
            || r != null && (version(pkg) != r.code || !r.version.equals(pkg.versionName)))
            throw new Refused(t("版本信息与发布记录不符。", "Version information does not match."));
        return pkg.versionName;
    }
    private String copy(InputStream input, OutputStream output, long expected, int task, boolean show) throws Exception {
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        long total = 0, next = 0;
        byte[] buffer = new byte[65536];
        for (int n; (n = input.read(buffer)) != -1;) {
            total += n;
            if (!live(task)) throw new InterruptedIOException();
            if (total > MAX_BYTES || expected > 0 && total > expected) throw new IOException();
            hash.update(buffer, 0, n);
            output.write(buffer, 0, n);
            if (show && total >= next) {
                next = total + 262144;
                final long sent = total;
                runOnUiThread(() -> {
                    if (!live(task)) return;
                    if (expected > 0) {
                        progress.setIndeterminate(false);
                        progress.setProgress((int)(sent * 100 / expected));
                    }
                    detail.setText(mb(sent) + (expected > 0 ? " / " + mb(expected) : ""));
                });
            }
        }
        if (total == 0 || expected > 0 && total != expected) throw new IOException();
        output.flush();
        return hex(hash.digest());
    }
    private String download(String url, Uri uri, File part, long size, int task) throws Exception {
        HttpsURLConnection c = uri == null ? connection(url, task, true) : null;
        try {
            if (c != null && c.getContentLengthLong() > 0 && c.getContentLengthLong() != size)
                throw new IOException();
            try (InputStream stream = uri != null ? getContentResolver().openInputStream(uri) : c.getInputStream();
                 FileOutputStream out = new FileOutputStream(part)) {
                if (stream == null) throw new IOException();
                reading = stream;
                return copy(stream, out, size, task, true);
            }
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private void receive(Uri localUri, Release r) {
        cancelWork();
        final int task = generation;
        readyHash = null;
        cacheDelete();
        busy(localUri == null ? t("下载并校验安装包", "Downloading and verifying") : t("校验本地 APK", "Verifying local APK"),
            t("正在准备…", "Preparing…"));
        new Thread(() -> {
            File part = null;
            try {
                part = File.createTempFile("update-", ".apk", getCacheDir());
                String digest = null;
                if (localUri != null) digest = download(null, localUri, part, -1, task);
                else {
                    for (String url : r.urls) {
                        if (!live(task)) return;
                        try { digest = download(url, null, part, r.size, task); break; }
                        catch (Exception ex) { if (!live(task)) return; }
                    }
                    if (digest == null) throw new IOException();
                    if (!r.hash.equals(digest)) throw new Refused(t("安装包校验失败。请稍后重新下载。", "Integrity check failed. Try again later."));
                }
                String ver = verify(part, r);
                final String hash = digest;
                final File checked = part;
                runOnUiThread(() -> {
                    if (!live(task)) { checked.delete(); return; }
                    if (!checked.renameTo(cache)) {
                        checked.delete();
                        retry(t("无法保存安装包，请检查剩余空间。", "Unable to save the update. Check free storage."));
                        return;
                    }
                    readyHash = hash;
                    ready(ver);
                });
                part = null;
            } catch (Exception ex) {
                runOnUiThread(() -> {
                    if (live(task)) retry(ex instanceof Refused ? ex.getMessage() :
                        t("不能读取完整安装包，请检查网络、文件和设备空间。", "Unable to read the full APK. Check the file, connection and free space."));
                });
            } finally { if (part != null) part.delete(); }
        }, "apk-transfer").start();
    }
    private boolean canInstall() {
        try { return getPackageManager().canRequestPackageInstalls(); }
        catch (Exception e) { return false; }
    }
    private void ready(String ver) {
        shownVersion = ver;
        boolean allowed = canInstall();
        state(t("校验通过  ", "Verified  ") + ver,
            allowed ? t("安装时应用会关闭。下次打开即可使用新版本。", "Installation closes this app. Open it again to use the update.")
                    : t("请在系统中允许此来源安装应用，返回后确认更新。授权只用于你选择的安装操作。",
                        "Allow installs from this source in system settings, then return to confirm the update."),
            allowed ? t("更新并保留数据", "Update and keep data") : t("前往授权", "Open settings"), this::install, false);
    }
    private void install() {
        if (readyHash == null || !cache.isFile()) { check(); return; }
        if (!canInstall()) {
            try { startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + getPackageName())), PERMISSION); }
            catch (Exception ex) { retry(t("请在系统设置中允许此来源安装应用。", "Allow installs from this app in system settings.")); }
            return;
        }
        final int task = ++generation;
        final String verified = readyHash;
        final String unique = UUID.randomUUID().toString();
        ticket = unique;
        state(t("等待系统安装", "Preparing installer"),
            t("请在系统面板确认本次更新。", "Confirm this update in the system prompt."), null, null, true);
        local.setVisibility(View.GONE);
        new Thread(() -> {
            PackageInstaller pm = getPackageManager().getPackageInstaller();
            int id = -1;
            boolean committed = false;
            try {
                PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(
                    PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                p.setAppPackageName(getPackageName());
                p.setSize(cache.length());
                if (Build.VERSION.SDK_INT >= 31)
                    p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
                id = pm.createSession(p);
                try (PackageInstaller.Session s = pm.openSession(id)) {
                    try (FileInputStream in = new FileInputStream(cache);
                         OutputStream out = s.openWrite("base.apk", 0, cache.length())) {
                        if (!verified.equals(copy(in, out, cache.length(), task, false))) throw new IOException();
                        s.fsync(out);
                    }
                    if (!live(task)) return;
                    Intent result = new Intent(this, Result.class).setAction(RESULT + unique);
                    int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                    PendingIntent sender = PendingIntent.getBroadcast(this, id, result, flags);
                    sessionId = id;
                    s.commit(sender.getIntentSender());
                    committed = true;
                }
            } catch (Exception ex) {
                runOnUiThread(() -> {
                    if (!live(task)) return;
                    sessionId = -1;
                    retry(t("系统无法启动安装。请检查设备管理限制和剩余空间。", "Installer unavailable. Check storage and device policy."));
                });
            } finally {
                if (id >= 0 && !committed) try { pm.abandonSession(id); } catch (Exception ignored) {}
            }
        }, "apk-install").start();
    }
    public static final class Result extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent.getAction() != null && intent.getAction().startsWith(RESULT)
                && intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1) == PackageInstaller.STATUS_SUCCESS) {
                new File(context.getCacheDir(), "verified-update.apk").delete();
            }
            AppUpdateActivity a = current.get();
            if (a == null || a.isFinishing() || a.isDestroyed() || a.sessionId < 0 ||
                !(RESULT + a.ticket).equals(intent.getAction()) ||
                intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != a.sessionId) return;
            int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                a.approval = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (a.approval != null) { a.showApproval(); return; }
            }
            a.sessionId = -1;
            a.approval = null;
            if (status == PackageInstaller.STATUS_SUCCESS) {
                a.cacheDelete();
                a.finish();
            } else if (status == PackageInstaller.STATUS_FAILURE_ABORTED && a.readyHash != null && a.cache.isFile()) {
                a.ready(a.shownVersion);
                a.title.setText(a.t("已取消，可再次安装", "Cancelled. Ready to retry."));
            } else {
                a.cacheDelete();
                a.readyHash = null;
                a.retry(a.t("系统未完成更新。请保留原应用并检查安装权限、空间及版本兼容性。",
                    "Update not completed. Keep this app and check install permissions, storage and compatibility."));
            }
        }
    }
    private void showApproval() {
        if (approval == null || !front) return;
        Intent request = approval;
        approval = null;
        try { startActivity(request); }
        catch (Exception ex) { abandon(); retry(t("无法打开系统确认面板。", "The system confirmation prompt is unavailable.")); }
    }
    private void abandon() {
        if (sessionId >= 0) try { getPackageManager().getPackageInstaller().abandonSession(sessionId); } catch (Exception ignored) {}
        sessionId = -1;
    }
}
