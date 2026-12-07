package com.gathin.tvhome;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

/** Explicit NIKAI local administration. No external command entry point. */
final class NikaiLocalAdmin {
    static final int OK = 0, NO_ROOT = 1, UNKNOWN = 2;
    private NikaiLocalAdmin() {}

    static String script(String pkg, boolean clear) {
        if (!AppManagerPolicy.manageable(pkg, "com.gathin.tvhome", false))
            throw new IllegalArgumentException("Protected or invalid package");
        String action = clear
                ? "out=$(pm clear --user 0 " + pkg + " 2>&1) && [ \"$out\" = Success ]"
                : "am force-stop --user 0 " + pkg;
        return "if [ \"$(id -u)\" != 0 ]; then exit 77; fi; echo NIKAI_ROOT; "
                + action + " && echo NIKAI_DONE";
    }

    static int execute(String pkg, boolean clear, boolean localAdb) {
        if (localAdb) {
            try {
                String output = NikaiLocalAdb.run(script(pkg, clear));
                boolean root = false, done = false;
                for (String line : output.split("\\r?\\n")) {
                    if ("NIKAI_ROOT".equals(line.trim())) root = true;
                    if ("NIKAI_DONE".equals(line.trim())) done = true;
                }
                return root && done ? OK : root ? UNKNOWN : NO_ROOT;
            } catch (NikaiLocalAdb.AuthRequired e) {
                return NO_ROOT;
            } catch (IOException | RuntimeException e) {
                // Never retry a possibly executed command automatically.
                return UNKNOWN;
            }
        }
        return executeSu(pkg, clear);
    }

    private static int executeSu(String pkg, boolean clear) {
        java.lang.Process process = null;
        try {
            String cmd = script(pkg, clear);
            process = new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start();
            if (!process.waitFor(15, TimeUnit.SECONDS)) return UNKNOWN;
            boolean root = false, done = false;
            try (BufferedReader r = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = r.readLine()) != null) {
                    if ("NIKAI_ROOT".equals(line.trim())) root = true;
                    if ("NIKAI_DONE".equals(line.trim())) done = true;
                }
            }
            if (root && done && process.exitValue() == 0) return OK;
            return root ? UNKNOWN : NO_ROOT;
        } catch (IOException e) {
            return process == null ? NO_ROOT : UNKNOWN;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return UNKNOWN;
        } catch (RuntimeException e) {
            return UNKNOWN;
        } finally {
            if (process != null) process.destroyForcibly();
        }
    }
}
