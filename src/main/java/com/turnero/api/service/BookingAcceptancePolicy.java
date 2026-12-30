package com.turnero.api.service;

import com.turnero.api.exception.ForbiddenException;
import com.turnero.api.model.BookingSettings;
import com.turnero.api.model.enums.AppointmentStatus;
import com.turnero.api.model.enums.BusinessStatus;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;

final class BookingAcceptancePolicy {
    private BookingAcceptancePolicy() {}

    static void requireActive(BusinessStatus status) {
        if (status != BusinessStatus.ACTIVE) throw new ForbiddenException("Public booking is not available");
    }

    static void requireEnabled(BookingSettings settings) {
        if (!settings.isPublicBookingEnabled()) throw new ForbiddenException("Public booking is disabled");
    }

    static LocalDate lastBookingDate(BookingSettings settings, LocalDate today) {
        int days = settings.getBookingWindowDays();
        if (days <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Booking window must be greater than zero");
        }
        return today.plusDays(days - 1L);
    }

    static LocalDateTime earliestStart(BookingSettings settings, LocalDateTime now) {
        int hours = settings.getMinNoticeHours();
        if (hours < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Minimum notice hours cannot be negative");
        }
        return now.plusHours(hours);
    }

    static AppointmentStatus evaluate(BusinessStatus status, BookingSettings settings,
                                      LocalDateTime startsAt, LocalDateTime now) {
        requireActive(status);
        requireEnabled(settings);
        LocalDate today = now.toLocalDate();
        LocalDate last = lastBookingDate(settings, today);
        if (startsAt.toLocalDate().isBefore(today) || startsAt.toLocalDate().isAfter(last)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Requested date is outside the public booking window");
        }
        if (startsAt.isBefore(earliestStart(settings, now))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Appointment does not meet the minimum notice requirement");
        }
        return settings.isManualConfirmationEnabled() ? AppointmentStatus.PENDING : AppointmentStatus.CONFIRMED;
    }
}
