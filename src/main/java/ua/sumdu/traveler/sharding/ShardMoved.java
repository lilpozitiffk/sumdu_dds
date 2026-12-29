package ua.sumdu.traveler.sharding;

import java.sql.SQLException;
import java.util.Set;

public final class ShardMoved {

    private static final Set<String> SIGNALS = Set.of("57P01", "55000", "3D000", "08006", "08003", "58000");

    private ShardMoved() {
    }

    public static boolean isSignal(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql) {
                for (SQLException s = sql; s != null; s = s.getNextException()) {
                    if (s.getSQLState() != null && SIGNALS.contains(s.getSQLState())) {
                        return true;
                    }
                }
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return false;
    }
}
