package com.turnero.api.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.turnero.api.model.enums.AppointmentStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import jakarta.validation.constraints.AssertTrue;
import com.fasterxml.jackson.annotation.JsonIgnore;

import java.time.OffsetDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public class AppointmentRequestDto {
    @Positive
    private Long customerId;
    @Valid
    private CustomerRequestDto customer;
    @NotNull @Positive
    private Long serviceOfferingId;
    @NotNull @Positive
    private Long staffMemberId;
    @NotNull
    @JsonFormat(without = JsonFormat.Feature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
    private OffsetDateTime startsAt;
    @NotNull
    private AppointmentStatus status;
    private String customerNotes;
    private String internalNotes;

    @AssertTrue(message = "Provide exactly one of customer_id or customer.")
    @JsonIgnore
    public boolean isCustomerSelectionValid() {
        return (customerId == null) != (customer == null);
    }

    @JsonAnySetter
    public void rejectUnknownField(String field, Object value) {
        throw new IllegalArgumentException("Unsupported appointment field: " + field);
    }
}
