package com.turnero.api.dto;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public interface AdminAvailabilityResponse {

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record Daily(LocalDate date, long serviceOfferingId, long staffMemberId, String timezone,
                 List<Slot> slots) implements AdminAvailabilityResponse {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record Range(LocalDate from, LocalDate to, long serviceOfferingId, long staffMemberId, String timezone,
                 List<Day> days) implements AdminAvailabilityResponse {}

    record Day(LocalDate date, List<Slot> slots) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record Slot(OffsetDateTime startsAt, OffsetDateTime endsAt, boolean available) {}
}
