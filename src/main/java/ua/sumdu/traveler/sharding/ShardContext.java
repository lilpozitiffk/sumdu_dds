package ua.sumdu.traveler.sharding;

public final class ShardContext {

    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private ShardContext() {
    }

    public static String current() {
        return CURRENT.get();
    }

    static String set(String key) {
        String previous = CURRENT.get();
        CURRENT.set(key);
        return previous;
    }

    static void restore(String previous) {
        if (previous == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(previous);
        }
    }
}
