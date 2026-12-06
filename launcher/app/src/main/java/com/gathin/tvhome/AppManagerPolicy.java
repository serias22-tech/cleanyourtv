package com.gathin.tvhome;

/** Never offer destructive operations on the home app or vendor/system services. */
final class AppManagerPolicy {
    private AppManagerPolicy() {}
    static boolean manageable(String pkg, String self, boolean system) {
        if (pkg == null || !pkg.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")) return false;
        return !system && !pkg.equals(self) && !pkg.equals("com.gathin.tvhome")
                && !pkg.startsWith("com.hisilicon.") && !pkg.startsWith("com.cultraview.")
                && !pkg.startsWith("com.ctv.") && (!pkg.startsWith("com.android.") || pkg.equals("com.android.chrome"))
                && !pkg.equals("com.google.android.gms") && !pkg.equals("com.google.android.gsf")
                && !pkg.equals("com.google.android.webview");
    }
    static boolean autoShow(String pkg, String self, boolean system,
                            boolean hidden, boolean excluded, boolean removed) {
        return !hidden && !excluded && !removed && manageable(pkg, self, system);
    }
    static boolean bulkEligible(String pkg, String self, boolean system) {
        return manageable(pkg, self, system) && !pkg.equals("org.videolan.vlc")
                && !pkg.equals("com.dv.adm") && !pkg.equals("com.esaba.downloader");
    }
}
