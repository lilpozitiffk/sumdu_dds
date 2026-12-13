package ua.sumdu.traveler.api.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class UpdateLocationRequest extends PatchRequest {

    @Pattern(regexp = "(?s).*\\S.*", message = "Name must not be blank")
    @Size(max = 200, message = "Name must be at most 200 characters")
    private String name;

    private String address;

    @DecimalMin(value = "-90.0", message = "Latitude must be between -90 and 90")
    @DecimalMax(value = "90.0", message = "Latitude must be between -90 and 90")
    @Digits(integer = 2, fraction = 6, message = "Latitude must have at most 6 decimal places")
    private BigDecimal latitude;

    @DecimalMin(value = "-180.0", message = "Longitude must be between -180 and 180")
    @DecimalMax(value = "180.0", message = "Longitude must be between -180 and 180")
    @Digits(integer = 3, fraction = 6, message = "Longitude must have at most 6 decimal places")
    private BigDecimal longitude;

    private OffsetDateTime arrivalDate;

    private OffsetDateTime departureDate;

    @DecimalMin(value = "0.00", message = "Budget must not be negative")
    @Digits(integer = 8, fraction = 2, message = "Budget must have at most 2 decimal places")
    private BigDecimal budget;

    private String notes;

    @Min(value = 1, message = "Visit order must be a positive integer")
    private Integer visitOrder;

    @NotNull(message = "Version is required for optimistic locking")
    @Min(value = 1, message = "Version must be a positive integer")
    private Integer version;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
        mark("name");
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
        mark("address");
    }

    public BigDecimal getLatitude() {
        return latitude;
    }

    public void setLatitude(BigDecimal latitude) {
        this.latitude = latitude;
        mark("latitude");
    }

    public BigDecimal getLongitude() {
        return longitude;
    }

    public void setLongitude(BigDecimal longitude) {
        this.longitude = longitude;
        mark("longitude");
    }

    public OffsetDateTime getArrivalDate() {
        return arrivalDate;
    }

    public void setArrivalDate(OffsetDateTime arrivalDate) {
        this.arrivalDate = arrivalDate;
        mark("arrival_date");
    }

    public OffsetDateTime getDepartureDate() {
        return departureDate;
    }

    public void setDepartureDate(OffsetDateTime departureDate) {
        this.departureDate = departureDate;
        mark("departure_date");
    }

    public BigDecimal getBudget() {
        return budget;
    }

    public void setBudget(BigDecimal budget) {
        this.budget = budget;
        mark("budget");
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
        mark("notes");
    }

    public Integer getVisitOrder() {
        return visitOrder;
    }

    public void setVisitOrder(Integer visitOrder) {
        this.visitOrder = visitOrder;
        mark("visit_order");
    }

    public Integer getVersion() {
        return version;
    }

    public void setVersion(Integer version) {
        this.version = version;
    }
}
