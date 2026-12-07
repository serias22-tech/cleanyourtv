package com.gathin.tvhome;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.usage.StorageStats;
import android.app.usage.StorageStatsManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;
import android.provider.Settings;
import android.text.format.Formatter;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** TV-friendly app catalogue, with honest ADB fallbacks for privileged actions on stock Android 9. */
public final class AppManagerActivity extends Activity {
    private TextView ramText, storageText;
    private android.widget.ProgressBar ramBar, storageBar;
    private Button bulk;
    private static final java.util.concurrent.atomic.AtomicBoolean ADMIN_BUSY = new java.util.concurrent.atomic.AtomicBoolean();

    static Intent intent(Context ctx, String pkg, boolean recent) {
        return new Intent(ctx, AppManagerActivity.class).putExtra("pkg", pkg);
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        page.setPadding(pad, pad, pad, pad);
        page.setBackgroundColor(0xff152033);
        TextView heading = new TextView(this);
        String pkg = getIntent().getStringExtra("pkg");
        heading.setText(R.string.am_title);
        heading.setTextColor(0xffffffff);
        heading.setTextSize(20);
        page.addView(heading);
        if (pkg != null) {
            ApplicationInfo app = lookup(pkg);
            if (app == null || !manageable(app)) { finish(); return; }
            heading.setText(label(app));
            ListView actions = new ListView(this);
            styleList(actions);
            page.addView(actions, new LinearLayout.LayoutParams(-1, 0, 1));
            setContentView(page);
            details(pkg, actions);
            actions.requestFocus();
            return;
        }
        ramText = metric(page);
        ramBar = meter(page);
        storageText = metric(page);
        storageBar = meter(page);
        LinearLayout bar = new LinearLayout(this);
        bulk = button(bar, R.string.am_close_all, this::closeAll);
        button(bar, R.string.am_cache_all, this::clearAllCache);
        page.addView(bar);
        setContentView(page);
        refresh();
        bulk.requestFocus();
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
    }

    private TextView metric(LinearLayout page) {
        TextView t = new TextView(this);
        t.setTextColor(0xffffffff); t.setTextSize(18);
        t.setPadding(0, dp(12), 0, dp(4));
        page.addView(t);
        return t;
    }
    private android.widget.ProgressBar meter(LinearLayout page) {
        android.widget.ProgressBar p = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        p.setMax(100);
        page.addView(p, new LinearLayout.LayoutParams(-1, dp(12)));
        return p;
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
    private boolean system(ApplicationInfo a) {
        return (a.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
    }
    private boolean manageable(ApplicationInfo a) {
        return AppManagerPolicy.manageable(a.packageName, getPackageName(), system(a));
    }
    private String label(ApplicationInfo a) { return String.valueOf(a.loadLabel(getPackageManager())); }
    private void refresh() {
        if (ramText == null) return;
        ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        if (am != null) {
            ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(m);
            long used = Math.max(0, m.totalMem - m.availMem);
            ramText.setText(getString(R.string.am_ram, size(used), size(m.totalMem), size(m.availMem)));
            ramBar.setProgress(m.totalMem > 0 ? (int)(100.0 * used / m.totalMem) : 0);
        }
        android.os.StatFs fs = new android.os.StatFs(android.os.Environment.getDataDirectory().getPath());
        long total = fs.getTotalBytes(), avail = fs.getAvailableBytes(), used = Math.max(0,total-avail);
        storageText.setText(getString(R.string.am_storage, size(used), size(total), size(avail)));
        storageBar.setProgress(total > 0 ? (int)(100.0 * used / total) : 0);
    }
    private List<String> bulkTargets() {
        List<String> targets = new ArrayList<>();
        for (ApplicationInfo app : getPackageManager().getInstalledApplications(0))
            if (AppManagerPolicy.bulkEligible(app.packageName, getPackageName(), system(app))) targets.add(app.packageName);
        java.util.Collections.sort(targets);
        return targets;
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
    private void closeAll() {
        List<String> targets = bulkTargets();
        if (targets.isEmpty()) { toast(R.string.am_unavailable); return; }
        confirm(R.string.am_close_all, R.string.am_bulk_confirm, () -> {
            if (privilegedForceAvailable()) privilegedForce(targets, true);
            else if (localAdbEligible()) localForceAll(targets);
            else toast(R.string.am_unavailable);
        });
    }
    private void clearAllCache() {
        List<String> targets = bulkTargets();
        if (targets.isEmpty() || !localAdbEligible()) { toast(R.string.am_unavailable); return; }
        confirm(R.string.am_cache_all, R.string.am_cache_all_confirm, () -> localCache(targets, true));
    }
    private void localCache(List<String> targets, boolean group) {
        if (!localAdbEligible()) { toast(R.string.am_unavailable); return; }
        if (!ADMIN_BUSY.compareAndSet(false, true)) { toast(R.string.am_admin_busy); return; }
        toast(R.string.am_admin_busy);
        new Thread(() -> {
            int done=0;
            try {
                for(String pkg:targets) {
                    ApplicationInfo app;
                    try { app=getPackageManager().getApplicationInfo(pkg,0); }
                    catch(PackageManager.NameNotFoundException | RuntimeException e) { continue; }
                    if (!manageable(app) || (group && !AppManagerPolicy.bulkEligible(pkg,getPackageName(),system(app)))) continue;
                    if (NikaiLocalAdmin.cache(pkg,app.uid)==NikaiLocalAdmin.OK) done++;
                    else break;
                }
            } finally {
                int count=done;
                ADMIN_BUSY.set(false);
                runOnUiThread(() -> {
                    if(isFinishing() || isDestroyed()) return;
                    if(count==targets.size() && count>0) toast(R.string.am_admin_done);
                    else Toast.makeText(this,getString(R.string.am_cache_result,count,targets.size()),Toast.LENGTH_LONG).show();
                    refresh();
                });
            }
        },"nikai-cache").start();
    }
    private void add(List<String> names, List<Runnable> actions, int label, Runnable action) {
        names.add(getString(label)); actions.add(action);
    }
    private void details(String pkg) { details(pkg, null); }
    private void details(String pkg, ListView direct) {
        ApplicationInfo a = lookup(pkg);
        if (a == null || !manageable(a)) return;
        List<String> names = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        add(names, actions, R.string.am_info, () -> info(a));
        add(names, actions, R.string.am_open, () -> {
            Intent i = getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
            if (i == null) i = getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) { toast(R.string.am_unavailable); return; }
            try { startActivity(i); }
            catch (RuntimeException e) { toast(R.string.am_unavailable); }
        });
        Intent nativeInfo = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg));
        add(names, actions, R.string.am_permissions, () -> permissions(a));
        if (manageable(a)) {
            add(names, actions, R.string.am_force, () -> confirm(R.string.am_force, R.string.am_force_confirm,
                    () -> localAdmin(pkg, false)));
            add(names, actions, R.string.am_cache, () -> {
                if (localAdbEligible()) confirm(R.string.am_cache,R.string.am_cache_confirm,
                    () -> localCache(java.util.Collections.singletonList(pkg),false));
                else if (nativeInfo.resolveActivity(getPackageManager()) != null) launch(nativeInfo);
                else toast(R.string.am_unavailable);
            });
            add(names, actions, R.string.am_clear, () -> confirm(R.string.am_clear, R.string.am_data_confirm,
                    () -> localAdmin(pkg, true)));
            add(names, actions, R.string.am_remove, () -> confirm(R.string.am_remove, R.string.am_remove_confirm,
                    () -> launch(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg)))));
        }
        if (direct != null) {
            direct.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, names) {
                @Override public View getView(int p, View v, android.view.ViewGroup parent) {
                    TextView t = (TextView) super.getView(p, v, parent);
                    t.setTextColor(0xffffffff); t.setTextSize(17); return t;
                }
            });
            direct.setOnItemClickListener((parent, view, pos, id) -> {
                ApplicationInfo current = lookup(pkg);
                if (current != null && manageable(current)) actions.get(pos).run();
            });
            return;
        }
        managerDialog().setTitle(label(a) + (manageable(a) ? "" : " • " + getString(R.string.am_protected)))
                .setItems(names.toArray(new String[0]), (d, which) -> actions.get(which).run())
                .setNegativeButton(android.R.string.cancel, null).show();
    }
    // Only explicit, confirmed single-app operations. No background root service or arbitrary command input.
    private void localAdmin(String pkg, boolean clear) {
        ApplicationInfo current = lookup(pkg);
        if (current == null || !manageable(current)) return;
        if (!clear && privilegedForceAvailable()) {
            privilegedForce(java.util.Collections.singletonList(pkg), false);
            return;
        }
        if (!ADMIN_BUSY.compareAndSet(false, true)) { toast(R.string.am_admin_busy); return; }
        toast(R.string.am_admin_busy);
        String command = (clear ? "pm clear --user 0 " : "am force-stop --user 0 ") + pkg;
        new Thread(() -> {
            int result = NikaiLocalAdmin.execute(pkg, clear, localAdbEligible());
            if (result == NikaiLocalAdmin.OK && !clear && !isStopped(pkg)) result = NikaiLocalAdmin.UNKNOWN;
            final int confirmed = result;
            ADMIN_BUSY.set(false);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (confirmed == NikaiLocalAdmin.OK) { toast(R.string.am_admin_done); refresh(); }
                else if (confirmed == NikaiLocalAdmin.NO_ROOT) copyCommand(command);
                else toast(R.string.am_admin_unconfirmed);
            });
        }, "nikai-admin").start();
    }

    private boolean localAdbEligible() {
        return android.os.Build.VERSION.SDK_INT == 28
                && "com.gathin.tvhome".equals(getPackageName())
                && "Hi3751V560".equalsIgnoreCase(android.os.Build.DEVICE);
    }

    private boolean isStopped(String pkg) {
        for (int i = 0; i < 4; i++) {
            try {
                ApplicationInfo after = getPackageManager().getApplicationInfo(pkg, 0);
                if ((after.flags & ApplicationInfo.FLAG_STOPPED) != 0) return true;
                if (i < 3) Thread.sleep(150);
            } catch (PackageManager.NameNotFoundException | RuntimeException e) {
                return false;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    private void localForceAll(List<String> targets) {
        if (!localAdbEligible()) { toast(R.string.am_unavailable); return; }
        if (!ADMIN_BUSY.compareAndSet(false, true)) { toast(R.string.am_admin_busy); return; }
        toast(R.string.am_admin_busy);
        final List<String> snapshot = new ArrayList<>(targets);
        new Thread(() -> {
            int done = 0;
            try {
                for (String pkg : snapshot) {
                    ApplicationInfo app;
                    try { app = getPackageManager().getApplicationInfo(pkg, 0); }
                    catch (PackageManager.NameNotFoundException | RuntimeException e) { continue; }
                    if (!AppManagerPolicy.bulkEligible(pkg, getPackageName(), system(app))) continue;
                    int result = NikaiLocalAdmin.execute(pkg, false, true);
                    if (result != NikaiLocalAdmin.OK) break;
                    if (isStopped(pkg)) done++;
                }
            } finally {
                final int confirmed = done;
                ADMIN_BUSY.set(false);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (confirmed == snapshot.size() && confirmed > 0) toast(R.string.am_admin_done);
                    else Toast.makeText(this, getString(R.string.am_force_result, confirmed, snapshot.size()),
                            Toast.LENGTH_LONG).show();
                    refresh();
                });
            }
        }, "nikai-local-force").start();
    }

    private boolean privilegedForceAvailable() {
        return android.os.Build.VERSION.SDK_INT == 28
                && "com.gathin.tvhome".equals(getPackageName())
                && (getApplicationInfo().flags & ApplicationInfo.FLAG_SYSTEM) != 0
                && checkSelfPermission("android.permission.FORCE_STOP_PACKAGES")
                    == PackageManager.PERMISSION_GRANTED;
    }

    // Use the platform's own permission-checked SystemApi; no hidden-API policy changes.
    // No exported entry point, arbitrary commands, root daemon, or automatic stopping.
    @android.annotation.SuppressLint({"DiscouragedPrivateApi", "PrivateApi"})
    private void privilegedForce(List<String> targets, boolean group) {
        if (!privilegedForceAvailable()) { toast(R.string.am_unavailable); return; }
        if (!ADMIN_BUSY.compareAndSet(false, true)) { toast(R.string.am_admin_busy); return; }
        toast(R.string.am_admin_busy);
        final List<String> snapshot = new ArrayList<>(targets);
        new Thread(() -> {
            int done = 0;
            try {
                ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
                if (am != null) {
                    java.lang.reflect.Method stop = ActivityManager.class.getMethod("forceStopPackage", String.class);
                    for (String pkg : snapshot) {
                        try {
                            ApplicationInfo a = getPackageManager().getApplicationInfo(pkg, 0);
                            if (!manageable(a) || (group && !AppManagerPolicy.bulkEligible(
                                    pkg, getPackageName(), system(a)))) continue;
                            stop.invoke(am, pkg);
                            ApplicationInfo after = getPackageManager().getApplicationInfo(pkg, 0);
                            if ((after.flags & ApplicationInfo.FLAG_STOPPED) != 0) done++;
                        } catch (ReflectiveOperationException | PackageManager.NameNotFoundException | RuntimeException ignored) {
                            // Do not report success or automatically retry a potentially performed operation.
                        }
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Vendor API may be inaccessible even with the permission.
            } finally {
                final int confirmed = done;
                ADMIN_BUSY.set(false);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (confirmed == snapshot.size() && confirmed > 0) toast(R.string.am_admin_done);
                    else Toast.makeText(this, getString(R.string.am_force_result, confirmed, snapshot.size()),
                            Toast.LENGTH_LONG).show();
                    refresh();
                });
            }
        }, "nikai-force").start();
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
        String body = getString(R.string.am_version) + ": " + version + "\nAPK: " + size(apk);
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
        ApplicationInfo current = lookup(a.packageName);
        if (current == null || !manageable(current)) return;
        try {
            PackageInfo p = getPackageManager().getPackageInfo(current.packageName, PackageManager.GET_PERMISSIONS);
            boolean hasInstaller=current.targetSdkVersion>=26 && p.requestedPermissions!=null
                && java.util.Arrays.asList(p.requestedPermissions).contains("android.permission.REQUEST_INSTALL_PACKAGES");
            if(hasInstaller && localAdbEligible()) {
                if(!ADMIN_BUSY.compareAndSet(false,true)){toast(R.string.am_admin_busy);return;}
                new Thread(()->{
                    int mode;
                    try { mode=NikaiLocalAdmin.unknownMode(current.packageName); }
                    finally { ADMIN_BUSY.set(false); }
                    final int status=mode;
                    runOnUiThread(()->{
                        if(!isFinishing()&&!isDestroyed()) showPermissions(current,status);
                    });
                },"nikai-install-status").start();
            } else showPermissions(current,-1);
        } catch(PackageManager.NameNotFoundException e){toast(R.string.am_unavailable);}
    }

    private void showPermissions(ApplicationInfo current,int installMode) {
        ApplicationInfo updated=lookup(current.packageName);
        if(updated==null || !manageable(updated))return;
        try {
            PackageInfo p = getPackageManager().getPackageInfo(current.packageName, PackageManager.GET_PERMISSIONS);
            List<String> rows = new ArrayList<>();
            List<Runnable> actions = new ArrayList<>();
            if (p.requestedPermissions != null) {
                for (int i = 0; i < p.requestedPermissions.length; i++) {
                    String perm = p.requestedPermissions[i];
                    if ("android.permission.REQUEST_INSTALL_PACKAGES".equals(perm)) {
                        if (current.targetSdkVersion >= 26) {
                            rows.add((installMode==1?"✓ ":installMode==0?"— ":"? ")+getString(R.string.am_unknown_install));
                            actions.add(()->unknownInstall(current));
                        }
                        continue;
                    }
                    if (!perm.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")) continue;
                    PermissionInfo pi;
                    try { pi = getPackageManager().getPermissionInfo(perm, 0); }
                    catch (PackageManager.NameNotFoundException ignored) { continue; }
                    if ((pi.protectionLevel & PermissionInfo.PROTECTION_MASK_BASE) != PermissionInfo.PROTECTION_DANGEROUS) continue;
                    boolean granted = (p.requestedPermissionsFlags[i] & PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0;
                    CharSequence permLabel=pi.loadLabel(getPackageManager());
                    rows.add((granted ? "✓ " : "— ") + permLabel);
                    actions.add(() -> {
                        if (current.targetSdkVersion < 23) { toast(R.string.am_permission_limit); return; }
                        boolean nowGranted = getPackageManager().checkPermission(perm, current.packageName)
                                == PackageManager.PERMISSION_GRANTED;
                        confirm(nowGranted ? R.string.am_revoke : R.string.am_grant, R.string.am_permission_confirm,
                                () -> changePermission(current.packageName,perm,!nowGranted));
                    });
                }
            }
            if (rows.isEmpty()) { toast(R.string.am_unavailable); return; }
            managerDialog().setTitle(R.string.am_permissions).setItems(rows.toArray(new String[0]),
                    (d,w) -> actions.get(w).run()).setNegativeButton(android.R.string.cancel, null).show();
        } catch (PackageManager.NameNotFoundException e) { toast(R.string.am_unavailable); }
    }

    private void changePermission(String pkg,String perm,boolean grant) {
        ApplicationInfo app=lookup(pkg);
        if(app==null || !manageable(app) || app.targetSdkVersion<23 || !localAdbEligible()) {toast(R.string.am_unavailable);return;}
        try {
            PackageInfo p=getPackageManager().getPackageInfo(pkg,PackageManager.GET_PERMISSIONS);
            PermissionInfo pi=getPackageManager().getPermissionInfo(perm,0);
            if(p.requestedPermissions==null || !java.util.Arrays.asList(p.requestedPermissions).contains(perm)
                || (pi.protectionLevel & PermissionInfo.PROTECTION_MASK_BASE)!=PermissionInfo.PROTECTION_DANGEROUS) {
                toast(R.string.am_permission_limit); return;
            }
        } catch(PackageManager.NameNotFoundException e){toast(R.string.am_unavailable);return;}
        if(!ADMIN_BUSY.compareAndSet(false,true)){toast(R.string.am_admin_busy);return;}
        new Thread(() -> {
            boolean ok=false;
            try {
                ok=NikaiLocalAdmin.permission(pkg,perm,grant)==NikaiLocalAdmin.OK
                    && (getPackageManager().checkPermission(perm,pkg)==PackageManager.PERMISSION_GRANTED)==grant;
            } finally {
                boolean confirmed=ok;
                ADMIN_BUSY.set(false);
                runOnUiThread(() -> {
                    if(isFinishing()||isDestroyed())return;
                    toast(confirmed?R.string.am_admin_done:R.string.am_admin_unconfirmed);
                    ApplicationInfo updated=lookup(pkg); if(updated!=null) permissions(updated);
                });
            }
        },"nikai-permission").start();
    }
    private void unknownInstall(ApplicationInfo app) {
        ApplicationInfo current=lookup(app.packageName);
        if(current==null || !manageable(current))return;
        if(!localAdbEligible()) {
            Intent page=new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+current.packageName));
            if(page.resolveActivity(getPackageManager())!=null)launch(page);else toast(R.string.am_unavailable);
            return;
        }
        managerDialog().setTitle(R.string.am_unknown_install).setMessage(R.string.am_unknown_install_hint)
            .setNegativeButton(android.R.string.cancel,null)
            .setNeutralButton(R.string.am_deny,(d,w)->setUnknown(current.packageName,false))
            .setPositiveButton(R.string.am_allow,(d,w)->setUnknown(current.packageName,true)).show();
    }
    private void setUnknown(String pkg,boolean allow) {
        ApplicationInfo app=lookup(pkg);
        if(app==null || !manageable(app) || app.targetSdkVersion<26 || !localAdbEligible()){toast(R.string.am_unavailable);return;}
        try {
            PackageInfo p=getPackageManager().getPackageInfo(pkg,PackageManager.GET_PERMISSIONS);
            if(p.requestedPermissions==null || !java.util.Arrays.asList(p.requestedPermissions).contains("android.permission.REQUEST_INSTALL_PACKAGES")){toast(R.string.am_permission_limit);return;}
        }catch(PackageManager.NameNotFoundException e){toast(R.string.am_unavailable);return;}
        if(!ADMIN_BUSY.compareAndSet(false,true)){toast(R.string.am_admin_busy);return;}
        new Thread(()->{
            int result=NikaiLocalAdmin.unknown(pkg,allow);
            ADMIN_BUSY.set(false);
            runOnUiThread(()->{
                if(isFinishing()||isDestroyed())return;
                toast(result==NikaiLocalAdmin.OK?R.string.am_admin_done:R.string.am_admin_unconfirmed);
                ApplicationInfo updated=lookup(pkg); if(updated!=null) permissions(updated);
            });
        },"nikai-install-permission").start();
    }

}
