package ua.pp.great4.app;

/** Порівняння номерів версій. Чиста Java, без Android. */
final class Versions {
    private Versions() {}

    /** Чи новіша версія a за b: «v0.10» новіша за «0.9». */
    static boolean newer(String a, String b) {
        String[] x = a.replaceAll("^v", "").split("\\."), y = b.replaceAll("^v", "").split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int d = part(x, i) - part(y, i);
            if (d != 0) return d > 0;
        }
        return false;
    }

    private static int part(String[] parts, int i) {
        if (i >= parts.length || !parts[i].matches("\\d{1,8}")) return 0;
        return Integer.parseInt(parts[i]);
    }
}
