package ua.sumdu.traveler.sharding;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ShardPoolers {

    private final Map<String, String> targets;

    private ShardPoolers(Map<String, String> targets) {
        this.targets = Collections.unmodifiableMap(targets);
    }

    public static ShardPoolers parse(String spec) {
        Map<String, String> targets = new LinkedHashMap<>();
        if (spec != null) {
            for (String pair : spec.split(",")) {
                String item = pair.trim();
                if (item.isEmpty()) {
                    continue;
                }
                int eq = item.indexOf('=');
                if (eq <= 0 || eq == item.length() - 1) {
                    throw new IllegalArgumentException("Pooler entry must look like server=host:port, got " + item);
                }
                targets.put(item.substring(0, eq).trim(), item.substring(eq + 1).trim());
            }
        }
        return new ShardPoolers(targets);
    }

    public String route(String jdbcUrl) {
        String target = targets.get(ShardMapping.host(jdbcUrl));
        if (target == null) {
            return jdbcUrl;
        }
        int start = jdbcUrl.indexOf("//") + 2;
        int end = jdbcUrl.indexOf('/', start);
        String rest = end < 0 ? "" : jdbcUrl.substring(end);
        String routed = jdbcUrl.substring(0, start) + target + rest;
        return routed + (routed.contains("?") ? "&" : "?") + "prepareThreshold=0";
    }

    public Map<String, String> targets() {
        return targets;
    }
}
