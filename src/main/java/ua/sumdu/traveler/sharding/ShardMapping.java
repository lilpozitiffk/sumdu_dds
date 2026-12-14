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
        Map<String, String> urls = new LinkedHashMap<>();
        for (char c : KEYS.toCharArray()) {
            String key = String.valueOf(c);
            String url = shards.path(key).asText("");
            if (url.isBlank()) {
                throw new IllegalStateException("Shard mapping " + file + " has no url for shard " + key);
            }
            urls.put(key, url);
        }
        if (shards.size() != KEYS.length()) {
            throw new IllegalStateException("Shard mapping " + file + " must contain exactly 16 shards 0..f");
        }
        return new ShardMapping(urls);
    }

    public static String keyOf(UUID id) {
        return String.valueOf(Character.forDigit((int) (id.getLeastSignificantBits() & 0xF), 16));
    }

    public Map<String, String> urls() {
        return urls;
    }

    public String url(String key) {
        return urls.get(key);
    }
}
