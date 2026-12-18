package ua.sumdu.traveler.sharding;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;

public final class ShardMapping {

    public static final String KEYS = "0123456789abcdef";

    private final Map<String, String> urls;

    private ShardMapping(Map<String, String> urls) {
        this.urls = Collections.unmodifiableMap(urls);
    }

    public static ShardMapping load(Path file) {
        JsonNode shards;
        try {
            shards = new ObjectMapper().readTree(Files.readString(file)).path("shards");
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read shard mapping " + file.toAbsolutePath(), e);
        }
        if (shards.size() != KEYS.length()) {
            throw new IllegalStateException("Shard mapping " + file + " must contain exactly 16 shards 0..f");
        }
        Map<String, String> urls = new LinkedHashMap<>();
        shards.fields().forEachRemaining(e -> urls.put(e.getKey(), e.getValue().asText("")));
        return of(urls, file.toString());
    }

    public static ShardMapping of(Map<String, String> source, String origin) {
        Map<String, String> urls = new LinkedHashMap<>();
        for (char c : KEYS.toCharArray()) {
            String key = String.valueOf(c);
            String url = source.get(key);
            if (url == null || url.isBlank()) {
                throw new IllegalStateException("Shard mapping " + origin + " has no url for shard " + key);
            }
            urls.put(key, url);
        }
        return new ShardMapping(urls);
    }

    public static String keyOf(UUID id) {
        return String.valueOf(Character.forDigit((int) (id.getLeastSignificantBits() & 0xF), 16));
    }

    public static String keyOf(String shard) {
        String key = shard.startsWith("db_") ? shard.substring(3) : shard;
        if (key.length() != 1 || KEYS.indexOf(key.charAt(0)) < 0) {
            throw new IllegalArgumentException("Unknown shard " + shard + ", expected db_0..db_f");
        }
        return key;
    }

    public static String host(String jdbcUrl) {
        String authority = authority(jdbcUrl);
        int colon = authority.lastIndexOf(':');
        return colon < 0 ? authority : authority.substring(0, colon);
    }

    public static int port(String jdbcUrl) {
        String authority = authority(jdbcUrl);
        int colon = authority.lastIndexOf(':');
        return colon < 0 ? 5432 : Integer.parseInt(authority.substring(colon + 1));
    }

    private static String authority(String jdbcUrl) {
        int start = jdbcUrl.indexOf("//");
        if (start < 0) {
            throw new IllegalArgumentException("Unsupported JDBC url " + jdbcUrl);
        }
        int end = jdbcUrl.indexOf('/', start + 2);
        return end < 0 ? jdbcUrl.substring(start + 2) : jdbcUrl.substring(start + 2, end);
    }

    public Map<String, String> urls() {
        return urls;
    }

    public String url(String key) {
        return urls.get(key);
    }

    public ShardMapping withUrl(String key, String url) {
        Map<String, String> copy = new LinkedHashMap<>(urls);
        copy.put(key, url);
        return new ShardMapping(copy);
    }

    public void save(Path file) {
        ObjectMapper json = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
        ObjectNode root = json.createObjectNode();
        ObjectNode shards = root.putObject("shards");
        urls.forEach(shards::put);
        try {
            Files.writeString(file, json.writeValueAsString(root) + System.lineSeparator());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot write shard mapping " + file.toAbsolutePath(), e);
        }
    }
}
