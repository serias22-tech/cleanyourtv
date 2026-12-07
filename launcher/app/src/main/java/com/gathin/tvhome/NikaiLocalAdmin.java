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

    private static void checkPackage(String pkg) {
        if (!AppManagerPolicy.manageable(pkg,"com.gathin.tvhome",false)) throw new IllegalArgumentException("Invalid package");
    }
    private static int action(String command) {
        try {
            String result=NikaiLocalAdb.run("if [ \"$(id -u)\" != 0 ]; then exit 77; fi; echo NIKAI_ROOT; "+command+" && echo NIKAI_DONE");
            boolean root=false,done=false;
            for(String line:result.split("\\r?\\n")){
                if("NIKAI_ROOT".equals(line.trim()))root=true;
                if("NIKAI_DONE".equals(line.trim()))done=true;
            }
            return root&&done?OK:UNKNOWN;
        }catch(IOException|RuntimeException e){return UNKNOWN;}
    }
    static int permission(String pkg,String perm,boolean grant) {
        checkPackage(pkg);
        if(perm==null || !perm.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+"))return UNKNOWN;
        return action("pm "+(grant?"grant":"revoke")+" --user 0 "+pkg+" "+perm);
    }
    // Read only the requested package's install-source AppOp. Unknown output is not a denial.
    static int parseUnknownMode(String output) {
        if (output == null) return -1;
        boolean done=false, noOps=false;
        int pkgMode=-1, uidMode=-1;
        boolean uidSeen=false, pkgSeen=false;
        for (String raw:output.split("\\r?\\n")) {
            String line=raw.trim();
            if ("NIKAI_DONE".equals(line)) { done=true; continue; }
            if ("No operations.".equals(line) || "No operations".equals(line)) noOps=true;
            boolean uid=line.startsWith("Uid mode: ");
            if (uid) line=line.substring("Uid mode: ".length()).trim();
            if (!line.startsWith("REQUEST_INSTALL_PACKAGES:")) continue;
            String mode=line.substring("REQUEST_INSTALL_PACKAGES:".length()).trim().split("[;\\s]",2)[0];
            int value="allow".equals(mode)?1:
                ("deny".equals(mode)||"ignore".equals(mode)||"default".equals(mode)||"errored".equals(mode))?0:-1;
            if(uid){uidSeen=true;uidMode=value;}else{pkgSeen=true;pkgMode=value;}
        }
        if(!done)return -1;
        if(uidSeen)return uidMode;
        if(pkgSeen)return pkgMode;
        return noOps?0:-1;
    }
    static int unknownMode(String pkg) {
        try {
            checkPackage(pkg);
            return parseUnknownMode(NikaiLocalAdb.run("if [ \"$(id -u)\" != 0 ]; then exit 77; fi; "+
                "appops get --user 0 "+pkg+" REQUEST_INSTALL_PACKAGES && echo NIKAI_DONE"));
        } catch(IOException|RuntimeException e){return -1;}
    }
    static int unknown(String pkg,boolean allow) {
        checkPackage(pkg);
        String mode=allow?"allow":"deny";
        return action("appops set --user 0 "+pkg+" REQUEST_INSTALL_PACKAGES "+mode+
            " && appops get --user 0 "+pkg+" REQUEST_INSTALL_PACKAGES | grep -E '^REQUEST_INSTALL_PACKAGES: "+mode+"([; ]|$)' >/dev/null");
    }
    // Only known private cache directories. Never clear data, code_cache or external storage.
    static String cacheCommand(String pkg,int uid) {
        checkPackage(pkg);
        if(uid<10000 || uid>=100000)throw new IllegalArgumentException("Not a user-0 app");
        return "am force-stop --user 0 "+pkg+" && ("+
            "for d in /data/user/0/"+pkg+"/cache /data/user_de/0/"+pkg+"/cache; do "+
            "[ ! -L \"$d\" ] || exit 1; [ -e \"$d\" ] || continue; [ -d \"$d\" ] || exit 1; "+
            "real=$(readlink -f \"$d\") || exit 1; "+
            "case \"$real\" in /data/data/"+pkg+"/cache|/data/user/0/"+pkg+"/cache|/data/user_de/0/"+pkg+"/cache) ;; *) exit 1;; esac; "+
            "[ \"$(stat -c %u \"$real\")\" = "+uid+" ] || exit 1; "+
            "(cd -P \"$real\" && [ \"$(pwd -P)\" = \"$real\" ] && "+
            "rm -rf -- ./* ./.[!.]* ./..?* && "+
            "for f in ./* ./.[!.]* ./..?*; do [ ! -e \"$f\" ] && [ ! -L \"$f\" ] || exit 1; done) || exit 1; "+
            "done; true)";
    }
    static int cache(String pkg,int uid) {
        try{return action(cacheCommand(pkg,uid));}catch(RuntimeException e){return UNKNOWN;}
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
