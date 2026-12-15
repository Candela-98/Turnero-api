package com.turnero.api.service;

import com.turnero.api.context.CurrentBusinessContext;
import com.turnero.api.dto.AdminAvailabilityResponse.Daily;
import com.turnero.api.dto.AvailabilitySlotResponseDto;
import com.turnero.api.model.Business;
import com.turnero.api.repository.BusinessRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdminAvailabilityServiceTest {
    @Test
    void preservesWallTimesAndDurationAtTimezoneTransitions() {
        var context = mock(CurrentBusinessContext.class);
        var businesses = mock(BusinessRepository.class);
        var availability = mock(AvailabilityService.class);
        var service = new AdminAvailabilityService(context, businesses, availability);
        when(context.getCurrentBusinessId()).thenReturn(42L);
        when(businesses.findById(42L)).thenReturn(Optional.of(
                Business.builder().timezone("America/New_York").build()));

        var spring = LocalDate.of(2026, 3, 8);
        when(availability.getAvailableSlotsForBusiness(42L, spring, spring, 20L, 1L, null))
                .thenReturn(List.of(slot(spring, 1, 30), slot(spring, 2, 0), slot(spring, 3, 0)));
        var springSlots = ((Daily) service.find(spring, null, null, 20L, 1L, null)).slots();
        assertThat(springSlots).singleElement().satisfies(slot -> {
            assertThat(slot.startsAt()).isEqualTo(OffsetDateTime.parse("2026-03-08T03:00:00-04:00"));
            assertThat(slot.endsAt()).isEqualTo(OffsetDateTime.parse("2026-03-08T03:30:00-04:00"));
        });

        var fall = LocalDate.of(2026, 11, 1);
        when(availability.getAvailableSlotsForBusiness(42L, fall, fall, 20L, 1L, null))
                .thenReturn(List.of(slot(fall, 1, 0), slot(fall, 1, 30), slot(fall, 2, 0)));
        var fallSlots = ((Daily) service.find(fall, null, null, 20L, 1L, null)).slots();
        assertThat(fallSlots).extracting(slot -> slot.startsAt()).containsExactly(
                OffsetDateTime.parse("2026-11-01T01:00:00-04:00"),
                OffsetDateTime.parse("2026-11-01T02:00:00-05:00"));
    }

    private AvailabilitySlotResponseDto slot(LocalDate date, int hour, int minute) {
        var start = date.atTime(LocalTime.of(hour, minute));
        return AvailabilitySlotResponseDto.builder().startsAt(start).endsAt(start.plusMinutes(30))
                .available(true).build();
    }
}
