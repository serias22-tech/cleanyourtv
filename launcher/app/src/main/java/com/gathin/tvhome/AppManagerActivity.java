package com.gathin.tvhome;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.usage.StorageStats;
import android.app.usage.StorageStatsManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.ComponentName;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.Log;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.Formatter;
import android.view.View;
import android.view.KeyEvent;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** TV-friendly app catalogue, with honest ADB fallbacks for privileged actions on stock Android 9. */
public final class AppManagerActivity extends Activity {
    private final List<ApplicationInfo> visible = new ArrayList<>();
    private ListView list;
    private EditText search;
    private TextView heading;
    private Button bulk;
    private LinearLayout mediaFallback;
    private final Button[] tabs = new Button[4];
    private int mode;
    private String exportPackage;
    private static final int EXPORT = 42;
    private boolean unlocked;
    private final List<MediaController> sessions = new ArrayList<>();

    static Intent intent(Context ctx, String pkg, boolean recent) {
        return new Intent(ctx, AppManagerActivity.class).putExtra("pkg", pkg).putExtra("recent", recent);
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        mode = getIntent().getBooleanExtra("recent", false) ? 1 : 0;
        if (state != null) exportPackage = state.getString("export");
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        page.setPadding(pad, pad, pad, pad);
        page.setBackgroundColor(0xff152033);
        heading = new TextView(this);
        heading.setTextColor(0xffffffff);
        heading.setTextSize(20);
        page.addView(heading);
        LinearLayout bar = new LinearLayout(this);
        tabs[0] = button(bar, R.string.am_users, () -> switchMode(0));
        tabs[1] = button(bar, R.string.am_recent, () -> switchMode(1));
        tabs[2] = button(bar, R.string.am_system, () -> switchMode(2));
        tabs[3] = button(bar, R.string.am_media, () -> switchMode(3));
        bulk = button(bar, R.string.am_close_all, this::closeAll);
        button(bar, R.string.am_refresh, this::refresh);
        page.addView(bar);
        mediaFallback = new LinearLayout(this);
        button(mediaFallback, R.string.am_current_pause, () -> currentMedia(KeyEvent.KEYCODE_MEDIA_PAUSE));
        button(mediaFallback, R.string.am_current_play, () -> currentMedia(KeyEvent.KEYCODE_MEDIA_PLAY));
        button(mediaFallback, R.string.am_current_stop, () -> currentMedia(KeyEvent.KEYCODE_MEDIA_STOP));
        mediaFallback.setVisibility(View.GONE);
        page.addView(mediaFallback);
        search = new EditText(this);
        search.setSingleLine(true);
        search.setTextColor(0xffffffff);
        search.setHintTextColor(0xffb8c7d9);
        search.setHint(R.string.am_search);
        page.addView(search);
        list = new ListView(this);
        styleList(list);
        page.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(page);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence x, int start, int count, int after) {}
            public void onTextChanged(CharSequence x, int start, int before, int count) { refresh(); }
            public void afterTextChanged(Editable x) {}
        });
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (position < visible.size()) details(visible.get(position).packageName);
        });
        page.setVisibility(View.INVISIBLE);
        AppManagerPin.authenticate(this, () -> {
            unlocked = true;
            page.setVisibility(View.VISIBLE);
            refresh();
            tabs[mode].requestFocus();
            String pkg = getIntent().getStringExtra("pkg");
            if (state == null && pkg != null) details(pkg);
        });
    }

    @Override protected void onResume() { super.onResume(); if (list != null && unlocked) refresh(); }
    @Override protected void onStop() {
        super.onStop();
        // Leaving the manager locks it again; allow an explicitly requested APK save to return.
        if (exportPackage == null) finish();
    }

    private void currentMedia(int key) {
        if (!unlocked || mode != 3) return;
        try {
            AudioManager audio = getSystemService(AudioManager.class);
            if (audio == null) { toast(R.string.am_unavailable); return; }
            // Android routes this to the current media-key receiver, not a chosen package.
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
            toast(R.string.am_media_requested);
        } catch (RuntimeException e) { toast(R.string.am_unavailable); }
    }

    private boolean readSessions() {
        sessions.clear();
        try {
            MediaSessionManager manager = getSystemService(MediaSessionManager.class);
            if (manager == null) return false;
            sessions.addAll(manager.getActiveSessions(new ComponentName(this, GuardRevival.class)));
            return true;
        } catch (RuntimeException e) {
            // Keep access failures distinguishable from an empty, authorized session list.
            Log.w("NikaiAppManager", "Media session query failed: " + e.getClass().getSimpleName());
            return false;
        }
    }

    private MediaController media(String pkg) {
        for (MediaController controller : sessions)
            if (pkg.equals(controller.getPackageName())) return controller;
        return null;
    }

    private long mediaActions(String pkg) {
        MediaController controller = media(pkg);
        try {
            PlaybackState state = controller == null ? null : controller.getPlaybackState();
            return state == null ? 0L : state.getActions();
        } catch (RuntimeException e) { return 0L; }
    }

    private void mediaAction(String pkg, boolean stop) {
        ApplicationInfo app = lookup(pkg);
        if (!unlocked || app == null || !manageable(app) || !readSessions()) {
            toast(R.string.am_unavailable); return;
        }
        long action = stop ? PlaybackState.ACTION_STOP : PlaybackState.ACTION_PAUSE;
        MediaController controller = media(pkg);
        if (controller == null || (mediaActions(pkg) & action) == 0) {
            toast(R.string.am_unavailable); return;
        }
        try {
            if (stop) controller.getTransportControls().stop();
            else controller.getTransportControls().pause();
            toast(R.string.am_media_requested);
            list.postDelayed(() -> { if (!isFinishing()) refresh(); }, 750);
        } catch (RuntimeException e) { toast(R.string.am_unavailable); }
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out); out.putString("export", exportPackage);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable outline(int fill, int stroke, int width) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill); d.setCornerRadius(dp(6));
        d.setStroke(dp(width), stroke);
        return d;
    }

    private void styleButton(Button b) {
        int[] focused = {android.R.attr.state_focused};
        int[] pressed = {android.R.attr.state_pressed};
        int[] selected = {android.R.attr.state_selected};
        int[] normal = {};
        StateListDrawable bg = new StateListDrawable();
        bg.addState(focused, outline(0xffffffff, 0xff53bfff, 3));
        bg.addState(pressed, outline(0xffffffff, 0xff53bfff, 3));
        bg.addState(selected, outline(0xff245fc2, 0xff8db9ff, 2));
        bg.addState(normal, outline(0xff263a5b, 0xff536580, 1));
        b.setBackgroundTintList(null);
        b.setBackground(bg);
        b.setDefaultFocusHighlightEnabled(false);
        b.setTextColor(new ColorStateList(new int[][]{focused, pressed, normal},
                new int[]{0xff102344, 0xff102344, 0xffffffff}));
    }

    private void styleList(ListView target) {
        target.setSelector(outline(0xff245fc2, 0xffa0dcff, 3));
        target.setDrawSelectorOnTop(false);
        target.setDefaultFocusHighlightEnabled(false);
    }

    private AlertDialog.Builder managerDialog() {
        return new AlertDialog.Builder(this) {
            @Override public AlertDialog show() {
                AlertDialog d = super.show();
                if (d.getListView() != null) styleList(d.getListView());
                for (int which : new int[]{AlertDialog.BUTTON_POSITIVE,
                        AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL}) {
                    Button b = d.getButton(which);
                    if (b != null) styleButton(b);
                }
                return d;
            }
        };
    }

    private Button button(LinearLayout bar, int id, Runnable action) {
        Button b = new Button(this);
        b.setText(id); b.setAllCaps(false); b.setFocusable(true);
        b.setMinWidth(0); b.setMinimumWidth(0);
        b.setPadding(dp(4), dp(8), dp(4), dp(8));
        styleButton(b);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.setMargins(dp(3), dp(4), dp(3), dp(4));
        bar.addView(b, params);
        return b;
    }
    // Keep focus on the selected tab; Down enters the search/list naturally.
    private void switchMode(int value) { mode = value; refresh(); tabs[mode].requestFocus(); }
    private boolean system(ApplicationInfo a) {
        return (a.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
    }
    private boolean manageable(ApplicationInfo a) {
        return AppManagerPolicy.manageable(a.packageName, getPackageName(), system(a));
    }
    private String label(ApplicationInfo a) { return String.valueOf(a.loadLabel(getPackageManager())); }
    private void refresh() {
        if (list == null || !unlocked) return;
        boolean mediaReady = mode != 3 || readSessions();
        mediaFallback.setVisibility(mode == 3 && !mediaReady ? View.VISIBLE : View.GONE);
        heading.setText(mode == 3 ? (mediaReady ? R.string.am_media_hint : R.string.am_media_fallback)
                : mode == 1 ? R.string.am_recent_hint : mode == 2 ? R.string.am_system_hint : R.string.am_title);
        for (int i = 0; i < tabs.length; i++) tabs[i].setSelected(i == mode);
        bulk.setVisibility(mode == 1 ? View.VISIBLE : View.GONE);
        String q = search.getText().toString().toLowerCase(Locale.ROOT);
        visible.clear();
        for (ApplicationInfo a : getPackageManager().getInstalledApplications(0)) {
            if (mode == 2 ? manageable(a) : !manageable(a)) continue;
            if (mode == 1 && LastOpened.get(this, a.packageName) == 0) continue;
            if (mode == 3 && (!mediaReady || media(a.packageName) == null)) continue;
            if (!q.isEmpty() && !(label(a) + " " + a.packageName).toLowerCase(Locale.ROOT).contains(q)) continue;
            visible.add(a);
        }
        Comparator<ApplicationInfo> byName = Comparator.comparing(this::label, String.CASE_INSENSITIVE_ORDER);
        if (mode == 1) visible.sort(Comparator.<ApplicationInfo>comparingLong(a -> LastOpened.get(this, a.packageName)).reversed().thenComparing(byName));
        else visible.sort(byName);
        List<String> rows = new ArrayList<>();
        for (ApplicationInfo a : visible) rows.add(label(a) + (a.enabled ? "" : " [off]") + "   •   " + a.packageName);
        list.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, rows) {
            @Override public View getView(int p, View v, android.view.ViewGroup parent) {
                TextView t = (TextView) super.getView(p, v, parent);
                t.setTextColor(0xffffffff); t.setTextSize(17); return t;
            }
        });
    }
    private void toast(int res) { Toast.makeText(this, res, Toast.LENGTH_LONG).show(); }
    private void confirm(int title, int message, Runnable action) {
        managerDialog().setTitle(title).setMessage(message)
                .setNegativeButton(android.R.string.cancel, null).setPositiveButton(android.R.string.ok, (d,w) -> action.run()).show();
    }
    private void copyCommand(String command) {
        managerDialog().setTitle(R.string.am_adb_title)
                .setMessage(getString(R.string.am_adb_hint) + "\n\n" + command)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.copy, (d,w) -> {
                    ClipboardManager cb = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (cb != null) cb.setPrimaryClip(ClipData.newPlainText("ADB", command));
                }).show();
    }
    private ApplicationInfo lookup(String pkg) {
        try { return getPackageManager().getApplicationInfo(pkg, 0); }
        catch (PackageManager.NameNotFoundException e) { toast(R.string.am_unavailable); return null; }
    }
    private void closeBackground(String pkg) {
        ApplicationInfo a = lookup(pkg);
        if (a == null || !manageable(a)) return;
        try {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            if (am == null) { toast(R.string.am_unavailable); return; }
            am.killBackgroundProcesses(pkg);
            toast(R.string.am_close_requested);
        } catch (RuntimeException e) { toast(R.string.am_unavailable); }
    }
    private void closeAll() {
        final List<String> targets = new ArrayList<>();
        for (ApplicationInfo a : visible)
            if (AppManagerPolicy.bulkEligible(a.packageName, getPackageName(), system(a))) targets.add(a.packageName);
        if (targets.isEmpty()) { toast(R.string.am_unavailable); return; }
        managerDialog().setTitle(R.string.am_close_all).setMessage(R.string.am_bulk_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton(R.string.am_bulk_force, (d,w) -> {
                    List<String> commands = new ArrayList<>();
                    for (String pkg : targets) {
                        ApplicationInfo a = lookup(pkg);
                        if (a != null && AppManagerPolicy.bulkEligible(pkg, getPackageName(), system(a)))
                            commands.add("am force-stop --user 0 " + pkg);
                    }
                    if (commands.isEmpty()) { toast(R.string.am_unavailable); return; }
                    confirm(R.string.am_bulk_force, R.string.am_bulk_force_confirm,
                            () -> copyCommand(String.join("; ", commands)));
                })
                .setPositiveButton(R.string.am_close, (d,w) -> {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            if (am == null) { toast(R.string.am_unavailable); return; }
            try {
                for (String pkg : targets) {
                    ApplicationInfo a = lookup(pkg);
                    if (a != null && AppManagerPolicy.bulkEligible(pkg, getPackageName(), system(a))) am.killBackgroundProcesses(pkg);
                }
                toast(R.string.am_close_requested);
            } catch (RuntimeException e) { toast(R.string.am_unavailable); }
        }).show();
    }
    private void add(List<String> names, List<Runnable> actions, int label, Runnable action) {
        names.add(getString(label)); actions.add(action);
    }
    private void details(String pkg) {
        ApplicationInfo a = lookup(pkg);
        if (a == null) return;
        List<String> names = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        add(names, actions, R.string.am_info, () -> info(a));
        add(names, actions, R.string.am_open, () -> {
            Intent i = getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
            if (i == null) i = getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) { toast(R.string.am_unavailable); return; }
            try { startActivity(i); LastOpened.record(this, pkg); }
            catch (RuntimeException e) { toast(R.string.am_unavailable); }
        });
        Intent nativeInfo = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg));
        if (manageable(a) && nativeInfo.resolveActivity(getPackageManager()) != null)
            add(names, actions, R.string.am_native, () -> launch(nativeInfo));
        add(names, actions, R.string.am_permissions, () -> permissions(a));
        if (manageable(a)) {
            if (readSessions()) {
                long actionsSupported = mediaActions(pkg);
                if ((actionsSupported & PlaybackState.ACTION_PAUSE) != 0)
                    add(names, actions, R.string.am_media_pause, () -> mediaAction(pkg, false));
                if ((actionsSupported & PlaybackState.ACTION_STOP) != 0)
                    add(names, actions, R.string.am_media_stop, () -> mediaAction(pkg, true));
            }
            add(names, actions, R.string.am_close, () -> closeBackground(pkg));
            add(names, actions, R.string.am_force, () -> confirm(R.string.am_force, R.string.am_force_confirm,
                    () -> copyCommand("am force-stop --user 0 " + pkg)));
            add(names, actions, R.string.am_cache, () -> {
                if (nativeInfo.resolveActivity(getPackageManager()) != null) launch(nativeInfo);
                else managerDialog().setMessage(R.string.am_cache_limit)
                        .setPositiveButton(android.R.string.ok, null).show();
            });
            add(names, actions, R.string.am_clear, () -> confirm(R.string.am_clear, R.string.am_data_confirm,
                    () -> copyCommand("pm clear --user 0 " + pkg)));
            add(names, actions, a.enabled ? R.string.am_disable : R.string.am_enable,
                    () -> confirm(a.enabled ? R.string.am_disable : R.string.am_enable, R.string.am_disable_confirm,
                            () -> copyCommand("pm " + (a.enabled ? "disable-user" : "enable") + " --user 0 " + pkg)));
            add(names, actions, R.string.am_export, () -> export(a));
            add(names, actions, R.string.am_remove, () -> confirm(R.string.am_remove, R.string.am_remove_confirm,
                    () -> launch(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg)))));
        }
        managerDialog().setTitle(label(a) + (manageable(a) ? "" : " • " + getString(R.string.am_protected)))
                .setItems(names.toArray(new String[0]), (d, which) -> actions.get(which).run())
                .setNegativeButton(android.R.string.cancel, null).show();
    }
    private void launch(Intent i) {
        try { startActivity(i); } catch (RuntimeException e) { toast(R.string.am_unavailable); }
    }
    private String size(long bytes) { return Formatter.formatFileSize(this, bytes); }
    private void info(ApplicationInfo a) {
        String pkg = a.packageName;
        long apk = new File(a.sourceDir).length();
        if (a.splitSourceDirs != null) for (String split : a.splitSourceDirs) apk += new File(split).length();
        String version = "?";
        try { version = getPackageManager().getPackageInfo(pkg, 0).versionName; }
        catch (PackageManager.NameNotFoundException ignored) {}
        String body = pkg + "\n" + getString(R.string.am_version) + ": " + version + "\nAPK: " + size(apk);
        boolean stats = false;
        try {
            StorageStatsManager manager = (StorageStatsManager) getSystemService(STORAGE_STATS_SERVICE);
            if (manager != null) {
                StorageStats value = manager.queryStatsForPackage(a.storageUuid, pkg, Process.myUserHandle());
                body += "\n" + getString(R.string.am_app_size) + ": " + size(value.getAppBytes())
                        + "\n" + getString(R.string.am_data_size) + ": " + size(value.getDataBytes())
                        + "\n" + getString(R.string.am_cache_size) + ": " + size(value.getCacheBytes());
                stats = true;
            }
        } catch (Exception ignored) {}
        AlertDialog.Builder dialog = managerDialog().setTitle(label(a))
                .setMessage(body + (stats ? "" : "\n\n" + getString(R.string.am_stats_limit)))
                .setPositiveButton(android.R.string.ok, null);
        if (!stats) dialog.setNeutralButton(R.string.am_adb_title, (d,w) ->
                copyCommand("appops set " + getPackageName() + " GET_USAGE_STATS allow"));
        dialog.show();
    }
    private void permissions(ApplicationInfo a) {
        try {
            PackageInfo p = getPackageManager().getPackageInfo(a.packageName, PackageManager.GET_PERMISSIONS);
            if (p.requestedPermissions == null || p.requestedPermissions.length == 0) { toast(R.string.am_unavailable); return; }
            String[] rows = new String[p.requestedPermissions.length];
            for (int i=0; i<rows.length; i++) {
                boolean granted = (p.requestedPermissionsFlags[i] & PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0;
                rows[i] = (granted ? "✓ " : "— ") + p.requestedPermissions[i];
            }
            managerDialog().setTitle(R.string.am_permissions).setItems(rows, (d,w) -> {
                String perm = p.requestedPermissions[w];
                if (!manageable(a) || !perm.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")) return;
                try {
                    PermissionInfo pi = getPackageManager().getPermissionInfo(perm, 0);
                    if ((pi.protectionLevel & PermissionInfo.PROTECTION_MASK_BASE) != PermissionInfo.PROTECTION_DANGEROUS || a.targetSdkVersion < 23) {
                        toast(R.string.am_permission_limit); return;
                    }
                    boolean granted = (p.requestedPermissionsFlags[w] & PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0;
                    confirm(granted ? R.string.am_revoke : R.string.am_grant, R.string.am_permission_confirm,
                            () -> copyCommand("pm " + (granted ? "revoke" : "grant") + " --user 0 " + a.packageName + " " + perm));
                } catch (PackageManager.NameNotFoundException e) { toast(R.string.am_permission_limit); }
            }).setNegativeButton(android.R.string.cancel, null).show();
        } catch (PackageManager.NameNotFoundException e) { toast(R.string.am_unavailable); }
    }
    private void export(ApplicationInfo a) {
        if (a.splitSourceDirs != null && a.splitSourceDirs.length > 0) { toast(R.string.am_split); return; }
        exportPackage = a.packageName;
        try {
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/vnd.android.package-archive").putExtra(Intent.EXTRA_TITLE, a.packageName + ".apk"), EXPORT);
        } catch (RuntimeException e) { exportPackage = null; toast(R.string.am_unavailable); }
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != EXPORT) return;
        String pkg = exportPackage; exportPackage = null;
        if (result != RESULT_OK || data == null || data.getData() == null || pkg == null) return;
        ApplicationInfo a = lookup(pkg);
        if (a == null || !manageable(a) || (a.splitSourceDirs != null && a.splitSourceDirs.length > 0)) return;
        Uri uri = data.getData();
        new Thread(() -> {
            boolean ok = false;
            try (FileInputStream in = new FileInputStream(a.sourceDir); OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out != null) {
                    byte[] buf = new byte[65536]; int n;
                    while ((n = in.read(buf)) != -1) out.write(buf,0,n);
                    out.flush(); ok = true;
                }
            } catch (Exception ignored) { ok = false; }
            final boolean success = ok;
            runOnUiThread(() -> toast(success ? R.string.am_exported : R.string.am_unavailable));
        }).start();
    }
}
