package com.gathin.tvhome;
import org.junit.Test;
import static org.junit.Assert.*;
public class AppManagerPolicyTest {
    @Test public void protectsSystemAndVendor() {
        assertFalse(AppManagerPolicy.manageable("com.hisilicon.tvui","com.gathin.tvhome",false));
        assertFalse(AppManagerPolicy.manageable("com.cultraview.launcher.technical.hs351","com.gathin.tvhome",false));
        assertFalse(AppManagerPolicy.manageable("org.example.system","com.gathin.tvhome",true));
        assertFalse(AppManagerPolicy.manageable("com.gathin.tvhome","com.gathin.tvhome",false));
        assertFalse(AppManagerPolicy.manageable("org.foo;reboot","com.gathin.tvhome",false));
        assertTrue(AppManagerPolicy.manageable("org.videolan.vlc","com.gathin.tvhome",false));
        assertTrue(AppManagerPolicy.manageable("com.androidx.example","com.gathin.tvhome",false));
    }
    @Test public void chromeExceptionIsExactAndNonSystem() {
        String self = "com.gathin.tvhome";
        assertTrue(AppManagerPolicy.manageable("com.android.chrome", self, false));
        assertFalse(AppManagerPolicy.manageable("com.android.chrome", self, true));
        assertFalse(AppManagerPolicy.manageable("com.android.chrome.other", self, false));
        assertFalse(AppManagerPolicy.manageable("com.android.systemui", self, false));
    }
    @Test public void ordinaryLauncherAppsRespectProtectionAndOwnerChoices() {
        String self = "com.gathin.tvhome", chrome = "com.android.chrome";
        assertTrue(AppManagerPolicy.autoShow(chrome, self, false, false, false, false));
        assertTrue(AppManagerPolicy.autoShow("org.example.phone", self, false, false, false, false));
        assertFalse(AppManagerPolicy.autoShow(chrome, self, true, false, false, false));
        assertFalse(AppManagerPolicy.autoShow(chrome, self, false, true, false, false));
        assertFalse(AppManagerPolicy.autoShow(chrome, self, false, false, true, false));
        assertFalse(AppManagerPolicy.autoShow(chrome, self, false, false, false, true));
        assertFalse(AppManagerPolicy.autoShow("com.hisilicon.tvui", self, false, false, false, false));
    }
    @Test public void bulkExcludesPlaybackAndDownloads() {
        for(String p : new String[]{"org.videolan.vlc","com.dv.adm","com.esaba.downloader"})
            assertFalse(AppManagerPolicy.bulkEligible(p,"com.gathin.tvhome",false));
        assertTrue(AppManagerPolicy.bulkEligible("org.example.app","com.gathin.tvhome",false));
    }
}
