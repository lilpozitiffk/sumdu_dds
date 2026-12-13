package ua.sumdu.traveler.api.dto;

import java.util.HashSet;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonIgnore;

public abstract class PatchRequest {

    @JsonIgnore
    private final Set<String> present = new HashSet<>();

    protected void mark(String field) {
        present.add(field);
    }

    public boolean has(String field) {
        return present.contains(field);
    }

    @JsonIgnore
    public boolean isEmpty() {
        return present.isEmpty();
    }
}
