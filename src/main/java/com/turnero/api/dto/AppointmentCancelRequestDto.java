package com.turnero.api.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AppointmentCancelRequestDto {

    @JsonProperty("cancellation_reason")
    @JsonAlias("cancellationReason")
    private String cancellationReason;
}
