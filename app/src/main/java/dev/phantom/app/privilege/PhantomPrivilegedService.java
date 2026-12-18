package dev.phantom.app.privilege;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// Shizuku UserService implementation. Instantiated by Shizuku inside an
// app_process running as shell (UID 2000); only framework APIs and shell
// commands are used here, never app-side singletons.
public class PhantomPrivilegedService extends IPhantomPrivilegedService.Stub {

    // No-arg constructor avoids Shizuku ServiceStarter calling LoadedApk.makeApplication(),
    // which throws NPE in synthetic shell processes on Android 14+ OEM ROMs.
    public PhantomPrivilegedService() {
    }

    @Override
    public boolean setAppOp(String packageName, int userId, String op, int mode) {
        // An op the ROM does not support must degrade to false, never crash the
        // binder thread (IllegalArgumentException/SecurityException are RuntimeExceptions).
        try {
            String modeName;
            switch (mode) {
                case 0: modeName = "allow"; break;
                case 1: modeName = "ignore"; break;
                case 2: modeName = "deny"; break;
                case 3: modeName = "default"; break;
                default: return false;
            }
            String result = exec("cmd", "appops", "set", "--user", String.valueOf(userId),
                    packageName, op, modeName);
            return result != null;
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public int getAppOp(String packageName, int userId, String op) {
        try {
            String result = exec("cmd", "appops", "get", "--user", String.valueOf(userId),
                    packageName, op);
            if (result == null) return -1;
            if (result.contains("allow")) return 0;
            if (result.contains("ignore")) return 1;
            if (result.contains("deny")) return 2;
            if (result.contains("default")) return 3;
            return -1;
        } catch (RuntimeException e) {
            return -1;
        }
    }

    @Override
    public boolean setComponentEnabled(String packageName, String componentName, int userId, boolean enabled) {
        String component = packageName + "/" + componentName;
        String result;
        if (enabled) {
            result = exec("cmd", "package", "enable", "--user", String.valueOf(userId), component);
        } else {
            result = exec("cmd", "package", "disable-user", "--user", String.valueOf(userId), component);
        }
        return result != null;
    }

    @Override
    public List<String> getRunningPackages(int userId) {
        Set<String> packages = new HashSet<>();
        String out = exec("ps", "-A", "-o", "USER,NAME");
        if (out != null) {
            String prefix = "u" + userId + "_";
            for (String line : out.split("\n")) {
                String trimmed = line.trim();
                if (!trimmed.startsWith(prefix)) continue;
                String[] parts = trimmed.split("\\s+");
                if (parts.length >= 2) {
                    String proc = parts[1];
                    int colon = proc.indexOf(':');
                    packages.add(colon > 0 ? proc.substring(0, colon) : proc);
                }
            }
        }
        return new ArrayList<>(packages);
    }

    @Override
    public void exit() {
        System.exit(0);
    }

    // Returns stdout on success (exit 0), null on any failure.
    private String exec(String... command) {
        Process process = null;
        try {
            process = new ProcessBuilder(command).redirectErrorStream(true).start();
            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append('\n');
                }
            }
            // waitFor(timeout) / destroyForcibly require API 26; minSdk is 24.
            final Process proc = process;
            Thread waiter = new Thread(() -> {
                try {
                    proc.waitFor();
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            });
            waiter.start();
            waiter.join(10_000);
            if (waiter.isAlive()) {
                proc.destroy();
                waiter.interrupt();
                return null;
            }
            if (process.exitValue() != 0) {
                return null;
            }
            return output.toString();
        } catch (Exception e) {
            return null;
        } finally {
            if (process != null) {
                process.destroy();
            }
        }
    }
}
