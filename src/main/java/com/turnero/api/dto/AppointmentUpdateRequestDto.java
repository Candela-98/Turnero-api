package com.turnero.api.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Positive;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;

@Getter
@Setter
@NoArgsConstructor
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AppointmentUpdateRequestDto {
    @Positive @JsonSetter(nulls = Nulls.FAIL)
    private Long customerId;
    @Positive @JsonSetter(nulls = Nulls.FAIL)
    private Long serviceOfferingId;
    @Positive @JsonSetter(nulls = Nulls.FAIL)
    private Long staffMemberId;
    @Future @JsonSetter(nulls = Nulls.FAIL)
    @JsonFormat(without = JsonFormat.Feature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
    private OffsetDateTime startsAt;
    private String customerNotes;
    private String internalNotes;

    // PATCH distinguishes an omitted note from an explicit null (clear the note).
    @Getter(lombok.AccessLevel.NONE) @Setter(lombok.AccessLevel.NONE)
    private boolean customerNotesPresent;
    @Getter(lombok.AccessLevel.NONE) @Setter(lombok.AccessLevel.NONE)
    private boolean internalNotesPresent;

    @Builder
    private AppointmentUpdateRequestDto(Long customerId, Long serviceOfferingId, Long staffMemberId,
                                        OffsetDateTime startsAt, String customerNotes, String internalNotes) {
        this.customerId = customerId;
        this.serviceOfferingId = serviceOfferingId;
        this.staffMemberId = staffMemberId;
        this.startsAt = startsAt;
        if (customerNotes != null) setCustomerNotes(customerNotes);
        if (internalNotes != null) setInternalNotes(internalNotes);
    }

    public void setCustomerNotes(String value) {
        customerNotesPresent = true;
        customerNotes = value;
    }

    public void setInternalNotes(String value) {
        internalNotesPresent = true;
        internalNotes = value;
    }

    public boolean hasCustomerNotes() { return customerNotesPresent; }
    public boolean hasInternalNotes() { return internalNotesPresent; }

    @JsonAnySetter
    public void rejectUnknownField(String field, Object value) {
        throw new IllegalArgumentException("Unsupported appointment field: " + field);
    }
}
