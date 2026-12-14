package ua.sumdu.traveler.eventstore;

import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.stereotype.Component;

import ua.sumdu.traveler.domain.PlanEvent;

@Component
public class EventSerializer {

    private static final Map<String, Class<? extends PlanEvent>> TYPES = Arrays.stream(PlanEvent.class.getPermittedSubclasses())
            .map(c -> c.asSubclass(PlanEvent.class))
            .collect(Collectors.toUnmodifiableMap(Class::getSimpleName, Function.identity()));

    private final ObjectMapper mapper = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    public String typeOf(PlanEvent event) {
        return event.getClass().getSimpleName();
    }

    public String write(PlanEvent event) {
        try {
            return mapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize event " + typeOf(event), e);
        }
    }

    public PlanEvent read(String type, String json) {
        Class<? extends PlanEvent> cls = TYPES.get(type);
        if (cls == null) {
            throw new IllegalStateException("Unknown event type " + type);
        }
        try {
            return mapper.readValue(json, cls);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot read event " + type, e);
        }
    }

    public JsonNode tree(String json) {
        try {
            return mapper.readTree(json);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot read event payload", e);
        }
    }
}
