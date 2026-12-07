package com.gathin.tvhome;

import org.junit.Test;
import static org.junit.Assert.*;

public class NikaiLocalAdminTest {
    @Test public void commandsAreScopedAndRequireRoot() {
        assertTrue(NikaiLocalAdmin.script("com.android.chrome", false).contains("am force-stop --user 0 com.android.chrome"));
        assertTrue(NikaiLocalAdmin.script("cm.aptoide.pt", true).contains("pm clear --user 0 cm.aptoide.pt"));
        assertTrue(NikaiLocalAdmin.script("cm.aptoide.pt", true).contains("id -u"));
    }
    @Test(expected = IllegalArgumentException.class) public void rejectsInjection() {
        NikaiLocalAdmin.script("cm.aptoide.pt; reboot", false);
    }
    @Test(expected = IllegalArgumentException.class) public void rejectsProtected() {
        NikaiLocalAdmin.script("com.hisilicon.tvui", true);
    }
}
