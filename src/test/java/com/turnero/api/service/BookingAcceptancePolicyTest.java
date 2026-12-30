package com.turnero.api.service;

import com.turnero.api.exception.ForbiddenException;
import com.turnero.api.model.BookingSettings;
import com.turnero.api.model.enums.AppointmentStatus;
import com.turnero.api.model.enums.BusinessStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BookingAcceptancePolicyTest {
    private final LocalDateTime now = LocalDateTime.of(2026, 12, 30, 10, 0);
    private final BookingSettings rules = BookingSettings.builder().publicBookingEnabled(true)
            .bookingWindowDays(2).minNoticeHours(2).build();

    @Test
    void businessAndPublicBookingMustBothBeEnabled() {
        assertThatThrownBy(() -> BookingAcceptancePolicy.evaluate(BusinessStatus.INACTIVE, rules, now.plusHours(2), now))
                .isInstanceOf(ForbiddenException.class);
        rules.setPublicBookingEnabled(false);
        assertThatThrownBy(() -> evaluate(now.plusHours(2))).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void includesExactNoticeBoundaryAndRejectsEarlierOrDelayedAcceptance() {
        var start = now.plusHours(2);
        assertThat(evaluate(start)).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThatThrownBy(() -> evaluate(now.plusHours(1))).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> BookingAcceptancePolicy.evaluate(BusinessStatus.ACTIVE, rules, start, now.plusSeconds(1)))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void countsTodayAsDayOneAndUsesManualApproval() {
        rules.setManualConfirmationEnabled(true);
        var exclusiveEnd = now.toLocalDate().plusDays(2).atStartOfDay();
        assertThat(evaluate(exclusiveEnd.minusMinutes(1))).isEqualTo(AppointmentStatus.PENDING);
        assertThatThrownBy(() -> evaluate(exclusiveEnd)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> evaluate(now.minusDays(1))).isInstanceOf(ResponseStatusException.class);
    }

    @ParameterizedTest
    @CsvSource({"0,0", "-1,0", "2,-1"})
    void invalidLimitsAreRejected(int window, int notice) {
        rules.setBookingWindowDays(window);
        rules.setMinNoticeHours(notice);
        assertThatThrownBy(() -> evaluate(now.plusHours(2))).isInstanceOf(ResponseStatusException.class);
    }

    private AppointmentStatus evaluate(LocalDateTime start) {
        return BookingAcceptancePolicy.evaluate(BusinessStatus.ACTIVE, rules, start, now);
    }
}
