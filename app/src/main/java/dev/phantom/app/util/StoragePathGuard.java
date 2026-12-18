package dev.phantom.app.util;

import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;

// Confines cross-profile document paths to the external-storage root.
// JVM-only (no Android / java.nio deps, minSdk 24 safe) so containment is
// unit-testable. Normalizes "." and ".." lexically AND verifies the canonical
// (symlink-resolved) path stays inside the root, closing both lexical traversal
// and symlink escapes in FileShuttleService.
public final class StoragePathGuard {
    private StoragePathGuard() {}

    // Maps a DUMMY_ROOT-prefixed document id to the real external root, then
    // normalizes and verifies containment. Returns null if the path escapes.
    public static String resolveContained(String root, String dummyRoot, String path) {
        if (path == null || root == null) return null;
        String resolved = (dummyRoot != null && path.startsWith(dummyRoot))
                ? root + path.substring(dummyRoot.length())
                : path;
        String norm = normalize(resolved);
        String rootNorm = normalize(root);
        if (!(norm.equals(rootNorm) || norm.startsWith(rootNorm + "/"))) {
            return null;
        }
        // Lexical containment is not enough: a symlink inside the root could
        // point outside. Require the canonical path to stay within the root too.
        try {
            String canonical = new File(norm).getCanonicalPath();
            String rootCanonical = new File(rootNorm).getCanonicalPath();
            if (canonical.equals(rootCanonical) || canonical.startsWith(rootCanonical + File.separator)) {
                return norm;
            }
            return null;
        } catch (IOException e) {
            return null; // fail closed
        }
    }

    public static boolean isContained(String parent, String child) {
        if (parent == null || child == null) return false;
        String p = normalize(parent);
        String c = normalize(child);
        return c.equals(p) || c.startsWith(p + "/");
    }

    // Lexical normalization (no filesystem access, no symlink resolution):
    // collapses "." and ".." so a traversal cannot slip past a prefix check.
    static String normalize(String path) {
        boolean absolute = path.startsWith("/");
        ArrayDeque<String> stack = new ArrayDeque<>();
        for (String part : path.split("/")) {
            if (part.isEmpty() || part.equals(".")) continue;
            if (part.equals("..")) {
                if (!stack.isEmpty()) stack.removeLast();
            } else {
                stack.addLast(part);
            }
        }
        StringBuilder sb = new StringBuilder();
        if (absolute) sb.append('/');
        boolean first = true;
        for (String s : stack) {
            if (!first) sb.append('/');
            sb.append(s);
            first = false;
        }
        if (sb.length() == 0) return absolute ? "/" : ".";
        return sb.toString();
    }
}
