package com.turnero.api.service;

import com.turnero.api.context.CurrentBusinessContext;
import com.turnero.api.dto.AdminAvailabilityResponse;
import com.turnero.api.dto.AdminAvailabilityResponse.Day;
import com.turnero.api.dto.AdminAvailabilityResponse.Slot;
import com.turnero.api.dto.AvailabilitySlotResponseDto;
import com.turnero.api.exception.ResourceNotFoundException;
import com.turnero.api.repository.BusinessRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class AdminAvailabilityService {
    private final CurrentBusinessContext context;
    private final BusinessRepository businesses;
    private final AvailabilityService availability;

    public AdminAvailabilityService(CurrentBusinessContext context, BusinessRepository businesses,
                                    AvailabilityService availability) {
        this.context = context;
        this.businesses = businesses;
        this.availability = availability;
    }

    public AdminAvailabilityResponse find(LocalDate date, LocalDate from, LocalDate to,
                                         long serviceId, long staffId, Long excludeAppointmentId) {
        long businessId = context.getCurrentBusinessId();
        ZoneId zone = ZoneId.of(businesses.findById(businessId)
                .orElseThrow(() -> new ResourceNotFoundException("Business not found.")).getTimezone());
        LocalDate first = date == null ? from : date;
        LocalDate last = date == null ? to : date;
        var availableSlots = availability.getAvailableSlotsForBusiness(
                businessId, first, last, serviceId, staffId, excludeAppointmentId);

        var slotsByDate = new LinkedHashMap<LocalDate, List<Slot>>();
        for (LocalDate day = first; !day.isAfter(last); day = day.plusDays(1)) {
            slotsByDate.put(day, new ArrayList<>());
        }
        for (var localSlot : availableSlots) {
            var slot = withOffset(localSlot, zone);
            if (slot != null) {
                slotsByDate.get(localSlot.getStartsAt().toLocalDate()).add(slot);
            }
        }

        if (date != null) {
            return new AdminAvailabilityResponse.Daily(date, serviceId, staffId, zone.getId(), slotsByDate.get(date));
        }
        var days = slotsByDate.entrySet().stream()
                .map(entry -> new Day(entry.getKey(), entry.getValue()))
                .toList();
        return new AdminAvailabilityResponse.Range(from, to, serviceId, staffId, zone.getId(), days);
    }

    private Slot withOffset(AvailabilitySlotResponseDto slot, ZoneId zone) {
        var localStart = slot.getStartsAt();
        var localEnd = slot.getEndsAt();
        var start = localStart.atZone(zone);
        var end = localEnd.atZone(zone);
        // Use the earlier offset for repeated times. A slot must keep its wall times and service duration.
        if (!start.toLocalDateTime().equals(localStart) || !end.toLocalDateTime().equals(localEnd)
                || !Duration.between(start, end).equals(Duration.between(localStart, localEnd))) {
            return null;
        }
        return new Slot(start.toOffsetDateTime(), end.toOffsetDateTime(), slot.isAvailable());
    }
}
