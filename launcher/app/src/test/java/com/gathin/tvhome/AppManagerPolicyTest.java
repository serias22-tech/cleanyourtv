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
    @Test public void bulkExcludesPlaybackAndDownloads() {
        for(String p : new String[]{"org.videolan.vlc","com.dv.adm","com.esaba.downloader"})
            assertFalse(AppManagerPolicy.bulkEligible(p,"com.gathin.tvhome",false));
        assertTrue(AppManagerPolicy.bulkEligible("org.example.app","com.gathin.tvhome",false));
    }
}
