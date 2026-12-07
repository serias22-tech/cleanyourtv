package com.gathin.tvhome;
import org.junit.Test;
import static org.junit.Assert.*;

public class NikaiInstallStatusTest {
    @Test public void readsExplicitModes(){
        assertEquals(1,NikaiLocalAdmin.parseUnknownMode("REQUEST_INSTALL_PACKAGES: allow; time=+1s\nNIKAI_DONE"));
        assertEquals(0,NikaiLocalAdmin.parseUnknownMode("REQUEST_INSTALL_PACKAGES: deny\nNIKAI_DONE"));
        assertEquals(0,NikaiLocalAdmin.parseUnknownMode("REQUEST_INSTALL_PACKAGES: default\nNIKAI_DONE"));
        assertEquals(0,NikaiLocalAdmin.parseUnknownMode("No operations.\nNIKAI_DONE"));
    }
    @Test public void uidModeTakesPrecedence(){
        assertEquals(0,NikaiLocalAdmin.parseUnknownMode("Uid mode: REQUEST_INSTALL_PACKAGES: ignore\nREQUEST_INSTALL_PACKAGES: allow\nNIKAI_DONE"));
    }
    @Test public void errorsNeverLookLikeDenialOrSuccess(){
        assertEquals(-1,NikaiLocalAdmin.parseUnknownMode("REQUEST_INSTALL_PACKAGES: allow"));
        assertEquals(-1,NikaiLocalAdmin.parseUnknownMode("unexpected\nNIKAI_DONE"));
        assertEquals(-1,NikaiLocalAdmin.parseUnknownMode("REQUEST_INSTALL_PACKAGES: unknown\nNIKAI_DONE"));
    }
}
