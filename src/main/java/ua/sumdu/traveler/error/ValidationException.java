package ua.sumdu.traveler.error;

import java.util.List;

public class ValidationException extends RuntimeException {

    private final List<String> details;

    public ValidationException(String detail) {
        super(detail);
        this.details = List.of(detail);
    }

    public List<String> getDetails() {
        return details;
    }
}
