package com.turnero.api.service;

import com.turnero.api.context.CurrentBusinessContext;
import com.turnero.api.dto.AppointmentCancelRequestDto;
import com.turnero.api.dto.AppointmentRequestDto;
import com.turnero.api.dto.AppointmentResponseDto;
import com.turnero.api.dto.AppointmentUpdateRequestDto;
import com.turnero.api.exception.AppointmentOverlapException;
import com.turnero.api.exception.InvalidStateTransitionException;
import com.turnero.api.exception.ResourceNotFoundException;
import com.turnero.api.mapper.AppointmentMapper;
import com.turnero.api.model.Appointment;
import com.turnero.api.model.Customer;
import com.turnero.api.model.ServiceOffering;
import com.turnero.api.model.enums.StaffMemberStatus;
import com.turnero.api.model.enums.AppointmentSource;
import com.turnero.api.model.enums.CustomerStatus;
import com.turnero.api.model.enums.ServiceOfferingStatus;
import com.turnero.api.repository.BusinessRepository;
import com.turnero.api.repository.StaffServiceOfferingRepository;

import com.turnero.api.model.enums.AppointmentStatus;
import com.turnero.api.repository.AppointmentRepository;
import com.turnero.api.repository.CustomerRepository;
import com.turnero.api.repository.ServOfferingRepository;
import com.turnero.api.repository.StaffMemberRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

@Slf4j
@RequiredArgsConstructor
@Service
public class AppointmentServiceImpl implements AppointmentService {

    private final AppointmentRepository appointmentRepository;
    private final CustomerRepository customerRepository;
    private final ServOfferingRepository serviceRepository;
    private final StaffMemberRepository staffMemberRepository;
    private final CurrentBusinessContext currentBusinessContext;
    private final AppointmentMapper appointmentMapper;


    private final BusinessRepository businesses;
    private final StaffServiceOfferingRepository staffServices;
    private final AvailabilityService availability;
    private final CustomerService customerService;

    private void validateExistingCustomer(Long id, Long businessId) {
        var customer = customerRepository.findByIdAndBusinessIdForUpdate(id, businessId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found."));
        if (customer.getStatus() != CustomerStatus.ACTIVE) {
            throw new InvalidStateTransitionException("Customer is not active.");
        }
    }

    private void validateNoOverlap(Long staffMemberId, LocalDateTime newStart,int durationMinutes,
                                   Long appointmentIdToExclude, Long businessId) {

        LocalDateTime newEnd = newStart.plusMinutes(durationMinutes);
        List<Appointment> staffAppointments = appointmentRepository.findByStaffMemberIdAndBusinessId(
                        staffMemberId,
                        businessId);
        boolean hasOverlap = staffAppointments.stream()
                .filter(existing -> appointmentIdToExclude == null
                        || !existing.getId().equals(appointmentIdToExclude))
                .anyMatch(existing -> {
                    LocalDateTime existingStart = existing.getStartsAt();
                    LocalDateTime existingEnd = existingStart.plusMinutes(existing.getDurationMinutes());
                    return newStart.isBefore(existingEnd) && newEnd.isAfter(existingStart);
                });

        if(hasOverlap) {
            throw new AppointmentOverlapException("Staff member already has an appointment in this time range");
        }
    }

    @Override
    @Transactional
    public AppointmentResponseDto saveAppointment(AppointmentRequestDto request) {
        if ((request.getCustomerId() == null) == (request.getCustomer() == null)) {
            throw new IllegalArgumentException("Provide exactly one of customer_id or customer.");
        }
        if (request.getStatus() != AppointmentStatus.PENDING && request.getStatus() != AppointmentStatus.CONFIRMED) {
            throw new IllegalArgumentException("Initial status must be PENDING or CONFIRMED.");
        }

        Long businessId = currentBusinessContext.getCurrentBusinessId();
        ZoneId zone = ZoneId.of(businesses.findById(businessId)
                .orElseThrow(() -> new ResourceNotFoundException("Business not found.")).getTimezone());
        var requestedStart = request.getStartsAt();
        var startsAt = requestedStart.atZoneSameInstant(zone).toLocalDateTime();
        if (!requestedStart.toInstant().isAfter(Instant.now())
                || !startsAt.atZone(zone).toInstant().equals(requestedStart.toInstant())) {
            throw new IllegalArgumentException("Start time must be future and representable in the business timezone.");
        }

        var staff = staffMemberRepository.findByIdAndBusinessIdForUpdate(request.getStaffMemberId(), businessId)
                .orElseThrow(() -> new ResourceNotFoundException("Staff member not found."));
        var service = serviceRepository.findForShare(request.getServiceOfferingId(), businessId)
                .orElseThrow(() -> new ResourceNotFoundException("Service offering not found."));
        if (staff.getStatus() != StaffMemberStatus.ACTIVE || service.getStatus() != ServiceOfferingStatus.ACTIVE
                || !staffServices.existsByStaffMemberIdAndServiceOfferingId(staff.getId(), service.getId())) {
            throw new AppointmentOverlapException("The professional does not offer the selected service.",
                    "STAFF_SERVICE_MISMATCH");
        }

        Long customerId = request.getCustomerId();
        if (customerId != null) validateExistingCustomer(customerId, businessId);

        var endsAt = startsAt.plusMinutes(service.getDurationMinutes());
        var date = startsAt.toLocalDate();
        var zonedEnd = endsAt.atZone(zone);
        boolean representable = zonedEnd.toLocalDateTime().equals(endsAt)
                && Duration.between(requestedStart, zonedEnd).equals(Duration.ofMinutes(service.getDurationMinutes()));
        boolean available = representable && availability.getAdminSlots(businessId, date, date, service.getId(), staff.getId(), null)
                .stream().anyMatch(slot -> slot.isAvailable() && startsAt.equals(slot.getStartsAt())
                        && endsAt.equals(slot.getEndsAt()));
        if (!available || !requestedStart.toInstant().isAfter(Instant.now())) {
            throw new AppointmentOverlapException("The selected slot is not available.", "SLOT_UNAVAILABLE");
        }

        if (customerId == null) {
            var customer = request.getCustomer();
            customerId = customerService.saveCustomer(Customer.builder().name(customer.getName())
                    .email(customer.getEmail()).phoneNumber(customer.getPhoneNumber()).build()).getId();
        }
        var now = LocalDateTime.now(zone);
        var appointment = Appointment.builder().businessId(businessId).customerId(customerId)
                .staffMemberId(staff.getId()).serviceOfferingId(service.getId()).source(AppointmentSource.ADMIN)
                .startsAt(startsAt).endsAt(endsAt).durationMinutes(service.getDurationMinutes())
                .priceCents(service.getPriceCents()).status(request.getStatus())
                .customerNotes(request.getCustomerNotes()).internalNotes(request.getInternalNotes())
                .createdAt(now).updatedAt(now).build();
        return appointmentMapper.toResponseDto(appointmentRepository.save(appointment));
    }

    @Override
    public List<Appointment> findAllAppointments() {
        Long businessId = currentBusinessContext.getCurrentBusinessId();
        return appointmentRepository.findAllByBusinessId(businessId);
    }

    @Override
    public Appointment findAppointment(Long id) {
        Long businessId = currentBusinessContext.getCurrentBusinessId();
        return appointmentRepository.findByIdAndBusinessId(id, businessId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment not found with ID: " + id));
    }

    @Override
    @Transactional
    public AppointmentResponseDto updateAppointment(
            Long id,
            AppointmentUpdateRequestDto request) {

        Long businessId = currentBusinessContext.getCurrentBusinessId();

        Appointment existingAppointment =
                appointmentRepository.findByIdAndBusinessId(id, businessId)
                        .orElseThrow(() -> new ResourceNotFoundException("Appointment not found with ID: " + id));

        if (request.getCustomerId() != null) {
            if (existingAppointment.getOwnerUserId() != null
                    && !request.getCustomerId().equals(existingAppointment.getCustomerId())) {
                throw new InvalidStateTransitionException("Cannot reassign an appointment with explicit customer ownership");
            }
            if (!customerRepository.existsByIdAndBusinessId(request.getCustomerId(), businessId)) {
                throw new ResourceNotFoundException("Customer not found.");
            }
            existingAppointment.setCustomerId(request.getCustomerId());
        }

        boolean changesSchedule = request.getStaffMemberId() != null || request.getStartsAt() != null || request.getServiceOfferingId() != null;
        if (changesSchedule) {
            Long target = request.getStaffMemberId() == null ? existingAppointment.getStaffMemberId() : request.getStaffMemberId();
            java.util.stream.Stream.of(existingAppointment.getStaffMemberId(), target).distinct().sorted()
                    .forEach(staffId -> {
                        var member = staffMemberRepository.findByIdAndBusinessIdForUpdate(staffId, businessId)
                                .orElseThrow(() -> new ResourceNotFoundException("Staff member not found."));
                        if (staffId.equals(target) && member.getStatus() != StaffMemberStatus.ACTIVE) {
                            throw new InvalidStateTransitionException("Staff member is not active");
                        }
                    });
        }

        if (request.getStaffMemberId() != null) {
            if (!staffMemberRepository.existsByIdAndBusinessId(
                    request.getStaffMemberId(),
                    businessId
            )) {
                throw new ResourceNotFoundException("Staff member not found.");
            }

            existingAppointment.setStaffMemberId(request.getStaffMemberId());
        }

        boolean serviceChanged = request.getServiceOfferingId() != null && !request.getServiceOfferingId()
                        .equals(existingAppointment.getServiceOfferingId());

        if (serviceChanged) {
            ServiceOffering serviceOffering =
                    serviceRepository.findByIdAndBusinessId(request.getServiceOfferingId(), businessId)
                            .filter(service -> service.getDeletedAt() == null)
                            .orElseThrow(() -> new ResourceNotFoundException("Service offering not found."));

            existingAppointment.setServiceOfferingId(serviceOffering.getId());
            existingAppointment.setDurationMinutes(
                    serviceOffering.getDurationMinutes()
            );
            existingAppointment.setPriceCents(
                    serviceOffering.getPriceCents()
            );
        }

        if (request.getStartsAt() != null) {
            existingAppointment.setStartsAt(request.getStartsAt());
        }

        if (serviceChanged || request.getStartsAt() != null) {
            existingAppointment.setEndsAt(existingAppointment.getStartsAt()
                            .plusMinutes(existingAppointment.getDurationMinutes())
            );
        }

        if (request.getCustomerNotes() != null) {
            existingAppointment.setCustomerNotes(request.getCustomerNotes());
        }

        if (request.getInternalNotes() != null) {
            existingAppointment.setInternalNotes(request.getInternalNotes());
        }

        validateNoOverlap(
                existingAppointment.getStaffMemberId(),
                existingAppointment.getStartsAt(),
                existingAppointment.getDurationMinutes(),
                id,
                businessId
        );

        existingAppointment.setUpdatedAt(LocalDateTime.now());

        Appointment updatedAppointment = appointmentRepository.save(existingAppointment);
        log.info("Appointment with id={} businessId={} successfully updated.", id, businessId);

        return appointmentMapper.toResponseDto(updatedAppointment);
    }

    private void validateStatusTransition(AppointmentStatus currentStatus, AppointmentStatus targetStatus) {
        boolean validTransition = (currentStatus == AppointmentStatus.PENDING && targetStatus == AppointmentStatus.CONFIRMED) ||
                        (currentStatus == AppointmentStatus.PENDING && targetStatus == AppointmentStatus.CANCELLED) ||
                        (currentStatus == AppointmentStatus.CONFIRMED && targetStatus == AppointmentStatus.CANCELLED)||
                        (currentStatus == AppointmentStatus.CONFIRMED && targetStatus == AppointmentStatus.COMPLETED) ||
                        (currentStatus == AppointmentStatus.CONFIRMED && targetStatus == AppointmentStatus.NO_SHOW);

        if (!validTransition) {
            throw new InvalidStateTransitionException("Cannot transition appointment from " + currentStatus
                            + " to " + targetStatus);
        }
    }

    @Override
    public AppointmentResponseDto confirmAppointment(Long appointmentId) {
        Long businessId = currentBusinessContext.getCurrentBusinessId();

        Appointment appointment = appointmentRepository.findByIdAndBusinessId(appointmentId, businessId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment not found with ID: " + appointmentId));

        validateStatusTransition(appointment.getStatus(), AppointmentStatus.CONFIRMED);

        appointment.setStatus(AppointmentStatus.CONFIRMED);
        appointment.setUpdatedAt(LocalDateTime.now());

        Appointment updatedAppointment = appointmentRepository.save(appointment);

        log.info("Appointment with id={} businessId={} successfully confirmed.", appointmentId, businessId);

        return appointmentMapper.toResponseDto(updatedAppointment);
    }

    @Override
    public AppointmentResponseDto cancelAppointment(Long appointmentId, AppointmentCancelRequestDto request) {
        Long businessId = currentBusinessContext.getCurrentBusinessId();

        Appointment appointment = appointmentRepository.findByIdAndBusinessId(appointmentId, businessId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment not found with ID: " + appointmentId));

        validateStatusTransition(appointment.getStatus(), AppointmentStatus.CANCELLED);

        appointment.setStatus(AppointmentStatus.CANCELLED);

        if (request.getCancellationReason() != null) {
            appointment.setCancellationReason(request.getCancellationReason());
        }

        appointment.setUpdatedAt(LocalDateTime.now());
        Appointment updatedAppointment = appointmentRepository.save(appointment);
        log.info("Appointment with id={} businessId={} successfully cancelled.", appointmentId, businessId);

        return appointmentMapper.toResponseDto(updatedAppointment);
    }

    @Override
    @Transactional
    public AppointmentResponseDto completeAppointment(Long appointmentId) {
        Long businessId = currentBusinessContext.getCurrentBusinessId();

        Appointment appointment = appointmentRepository.findByIdAndBusinessId(appointmentId, businessId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment not found with ID: " + appointmentId));

        validateStatusTransition(appointment.getStatus(), AppointmentStatus.COMPLETED);

        appointment.setStatus(AppointmentStatus.COMPLETED);
        appointment.setUpdatedAt(LocalDateTime.now());

        Appointment updatedAppointment = appointmentRepository.save(appointment);
        log.info("Appointment with id={} businessId={} successfully completed.", appointmentId, businessId);

        return appointmentMapper.toResponseDto(updatedAppointment);
    }

    @Override
    @Transactional
    public AppointmentResponseDto markAppointmentAsNoShow(Long appointmentId) {
        Long businessId = currentBusinessContext.getCurrentBusinessId();

        Appointment appointment = appointmentRepository.findByIdAndBusinessId(appointmentId, businessId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment not found with ID: " + appointmentId));

        validateStatusTransition(appointment.getStatus(), AppointmentStatus.NO_SHOW);
        appointment.setStatus(AppointmentStatus.NO_SHOW);
        appointment.setUpdatedAt(LocalDateTime.now());

        Appointment updatedAppointment = appointmentRepository.save(appointment);
        log.info("Appointment with id={} businessId={} marked as no-show.", appointmentId, businessId);

        return appointmentMapper.toResponseDto(updatedAppointment);
    }

    @Override
    public void deleteAppointment(Long id) {
        Long businessId = currentBusinessContext.getCurrentBusinessId();

        Appointment appointment = appointmentRepository.findByIdAndBusinessId(id, businessId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment not found with ID: " + id));

        appointmentRepository.delete(appointment);

        log.info("Appointment with id={} businessId={} successfully deleted.", id, businessId);
    }
}
