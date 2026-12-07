package com.gathin.tvhome;
import org.junit.Test;
import static org.junit.Assert.*;
public class NikaiCacheTest {
    @Test public void scopesCacheAndPreservesData() {
        String s=NikaiLocalAdmin.cacheCommand("com.android.chrome",10071);
        assertTrue(s.contains("/data/user/0/com.android.chrome/cache"));
        assertTrue(s.contains("/data/user_de/0/com.android.chrome/cache"));
        assertTrue(s.contains("readlink -f"));
        assertTrue(s.contains("stat -c %u"));
        assertFalse(s.contains("pm clear"));
        assertFalse(s.contains("code_cache"));
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsSystemUid(){NikaiLocalAdmin.cacheCommand("com.android.chrome",1000);}
    @Test(expected=IllegalArgumentException.class) public void rejectsInjection(){NikaiLocalAdmin.cacheCommand("com.android.chrome; reboot",10071);}
    @Test(expected=IllegalArgumentException.class) public void rejectsProtected(){NikaiLocalAdmin.cacheCommand("com.gathin.tvhome",10071);}
}
