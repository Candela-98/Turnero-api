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
import com.turnero.api.model.ServiceOffering;
import com.turnero.api.model.enums.AppointmentStatus;
import com.turnero.api.repository.AppointmentRepository;
import com.turnero.api.repository.CustomerRepository;
import com.turnero.api.repository.ServOfferingRepository;
import com.turnero.api.repository.StaffMemberRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import com.turnero.api.dto.AvailabilitySlotResponseDto;
import com.turnero.api.model.Business;
import com.turnero.api.model.Customer;
import com.turnero.api.model.enums.CustomerStatus;
import com.turnero.api.model.enums.ServiceOfferingStatus;
import com.turnero.api.repository.BusinessRepository;
import com.turnero.api.repository.StaffServiceOfferingRepository;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AppointmentServiceImplTest {

    @Mock
    private AppointmentRepository appointmentRepository;

    @InjectMocks
    private AppointmentServiceImpl appointmentService;

    @Mock
    private AppointmentMapper appointmentMapper;

    @Mock
    private CurrentBusinessContext currentBusinessContext;

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private ServOfferingRepository servOfferingRepository;

    @Mock
    private StaffMemberRepository staffMemberRepository;

    @org.junit.jupiter.api.BeforeEach void activeStaffLock() {
        lenient().when(staffMemberRepository.findByIdAndBusinessIdForUpdate(anyLong(), anyLong()))
                .thenAnswer(call -> Optional.of(com.turnero.api.model.StaffMember.builder().id(call.getArgument(0))
                        .businessId(call.getArgument(1)).status(com.turnero.api.model.enums.StaffMemberStatus.ACTIVE).build()));
    }

    @Mock BusinessRepository businesses;
    @Mock StaffServiceOfferingRepository assignments;
    @Mock AvailabilityService availability;

    @Test
    void saveAppointmentRejectsTerminalInitialStatusBeforeWriting() {
        var request = AppointmentRequestDto.builder().customerId(1L).status(AppointmentStatus.COMPLETED).build();
        assertThrows(IllegalArgumentException.class, () -> appointmentService.saveAppointment(request));
        verifyNoInteractions(appointmentRepository, customerRepository);
    }

    @Test
    void findAllAppointments() {
        Long businessId = 1L;

        Appointment appointment1 = new Appointment();
        Appointment appointment2 = new Appointment();

        when(currentBusinessContext.getCurrentBusinessId()).thenReturn(businessId);
        when(appointmentRepository.findAllByBusinessId(businessId))
                .thenReturn(Arrays.asList(appointment1, appointment2));

        List<Appointment> appointments = appointmentService.findAllAppointments();

        assertEquals(2, appointments.size());
        assertTrue(appointments.contains(appointment1));
        assertTrue(appointments.contains(appointment2));

        verify(appointmentRepository).findAllByBusinessId(businessId);
    }



    @Test
    void findAppointment() {
        Long id = 1L;
        Appointment appointment = new Appointment();
        Long businessId = 1L;

        when(currentBusinessContext.getCurrentBusinessId())
                .thenReturn(businessId);

        when(appointmentRepository.findByIdAndBusinessId(id, businessId))
                .thenReturn(Optional.of(appointment));


        Appointment result = appointmentService.findAppointment(id);

        assertNotNull(result);
        assertEquals(appointment, result);
        verify(appointmentRepository).findByIdAndBusinessId(id, businessId);
    }

    @Test
    void findAppointment_whenNotExist_throwsException() {
        Long businessId = 1L;
        Long id = 99L;

        when(currentBusinessContext.getCurrentBusinessId()).thenReturn(businessId);
        when(appointmentRepository.findByIdAndBusinessId(id, businessId)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(
                ResourceNotFoundException.class,
                () -> appointmentService.findAppointment(id)
        );

        assertEquals("Appointment not found with ID: 99", exception.getMessage());
        verify(appointmentRepository).findByIdAndBusinessId(id, businessId);
    }

    private Appointment editableAppointment() {
        var start = LocalDateTime.now(ZoneOffset.UTC).plusDays(2).withHour(10).withMinute(0).withSecond(0).withNano(0);
        var current = Appointment.builder().id(5L).businessId(1L).customerId(1L)
                .serviceOfferingId(2L).staffMemberId(3L).status(AppointmentStatus.PENDING)
                .startsAt(start).endsAt(start.plusMinutes(30)).durationMinutes(30).priceCents(10000)
                .customerNotes("Original").createdAt(start.minusDays(3)).updatedAt(start.minusDays(3)).build();
        when(currentBusinessContext.getCurrentBusinessId()).thenReturn(1L);
        when(appointmentRepository.findByIdAndBusinessIdForUpdate(5L, 1L)).thenReturn(Optional.of(current));
        when(businesses.findById(1L)).thenReturn(Optional.of(Business.builder().timezone("UTC").build()));
        return current;
    }

    private void assignedService(long staffId, long serviceId) {
        var service = ServiceOffering.builder().id(serviceId).businessId(1L)
                .durationMinutes(60).priceCents(25000).status(ServiceOfferingStatus.ACTIVE).build();
        when(servOfferingRepository.findForShare(serviceId, 1L)).thenReturn(Optional.of(service));
        when(assignments.existsByStaffMemberIdAndServiceOfferingId(staffId, serviceId)).thenReturn(true);
    }

    @Test
    void sameSlotAndNewCustomerKeepSnapshotsAndUnspecifiedNotes() {
        var current = editableAppointment();
        var originalCreated = current.getCreatedAt();
        when(customerRepository.findByIdAndBusinessIdForUpdate(10L, 1L))
                .thenReturn(Optional.of(Customer.builder().id(10L).status(CustomerStatus.ACTIVE).build()));
        appointmentService.updateAppointment(5L, AppointmentUpdateRequestDto.builder().customerId(10L)
                .startsAt(current.getStartsAt().atOffset(ZoneOffset.UTC)).internalNotes("New").build());
        assertEquals(10L, current.getCustomerId());
        assertEquals(10000, current.getPriceCents());
        assertEquals("Original", current.getCustomerNotes());
        assertEquals("New", current.getInternalNotes());
        assertEquals(originalCreated, current.getCreatedAt());
        assertTrue(current.getUpdatedAt().isAfter(originalCreated));
        verifyNoInteractions(availability, servOfferingRepository);
        verify(appointmentRepository).save(current);
    }

    @Test
    void changeServiceExcludesCurrentAppointmentAndRecalculatesSnapshots() {
        var current = editableAppointment();
        assignedService(3L, 20L);
        var start = current.getStartsAt();
        var date = start.toLocalDate();
        when(availability.getAdminSlots(1L, date, date, 20L, 3L, 5L)).thenReturn(List.of(
                AvailabilitySlotResponseDto.builder().available(true).startsAt(start).endsAt(start.plusHours(1)).build()));
        appointmentService.updateAppointment(5L, AppointmentUpdateRequestDto.builder().serviceOfferingId(20L).build());
        assertEquals(20L, current.getServiceOfferingId());
        assertEquals(60, current.getDurationMinutes());
        assertEquals(25000, current.getPriceCents());
        assertEquals(start.plusHours(1), current.getEndsAt());
        verify(appointmentRepository).save(current);
    }

    @Test
    void conflictLeavesAllFieldsIntact() {
        var current = editableAppointment();
        assignedService(4L, 2L);
        var request = AppointmentUpdateRequestDto.builder().staffMemberId(4L).internalNotes("Rejected").build();
        assertThrows(AppointmentOverlapException.class, () -> appointmentService.updateAppointment(5L, request));
        assertEquals(3L, current.getStaffMemberId());
        assertNull(current.getInternalNotes());
        verify(appointmentRepository, never()).save(any());
    }

    @Test
    void closedAppointmentsOnlyAllowNoteChanges() {
        var current = editableAppointment();
        current.setStatus(AppointmentStatus.CANCELLED);
        assertThrows(InvalidStateTransitionException.class, () -> appointmentService.updateAppointment(5L,
                AppointmentUpdateRequestDto.builder().customerId(10L).build()));
        verifyNoInteractions(availability, customerRepository);
    }

    @Test
    void confirmAppointment_whenPending_shouldConfirmAndSave() {
        Long appointmentId = 1L;
        Long businessId = 1L;

        LocalDateTime originalUpdatedAt = LocalDateTime.now(ZoneOffset.UTC).minusDays(1);

        Appointment appointment = Appointment.builder()
                .id(appointmentId)
                .businessId(businessId)
                .status(AppointmentStatus.PENDING)
                .updatedAt(originalUpdatedAt)
                .build();

        AppointmentResponseDto responseDto = AppointmentResponseDto.builder()
                .id(appointmentId)
                .status(AppointmentStatus.CONFIRMED)
                .build();

        when(currentBusinessContext.getCurrentBusinessId()).thenReturn(businessId);
        when(appointmentRepository.findByIdAndBusinessIdForUpdate(appointmentId, businessId)).thenReturn(Optional.of(appointment));
        when(businesses.findById(businessId)).thenReturn(Optional.of(Business.builder().timezone("UTC").build()));
        when(appointmentRepository.save(appointment)).thenReturn(appointment);
        when(appointmentMapper.toResponseDto(appointment)).thenReturn(responseDto);

        AppointmentResponseDto result = appointmentService.confirmAppointment(appointmentId);

        assertNotNull(result);
        assertEquals(AppointmentStatus.CONFIRMED, appointment.getStatus());
        assertTrue(appointment.getUpdatedAt().isAfter(originalUpdatedAt));

        verify(appointmentRepository).findByIdAndBusinessIdForUpdate(appointmentId, businessId);
        verify(appointmentRepository).save(appointment);
        verify(appointmentMapper).toResponseDto(appointment);
    }

    @Test
    void confirmAppointment_whenNotPending_shouldThrowException() {
        Long appointmentId = 1L;
        Long businessId = 1L;

        Appointment appointment = Appointment.builder()
                .id(appointmentId)
                .businessId(businessId)
                .status(AppointmentStatus.CONFIRMED)
                .build();

        when(currentBusinessContext.getCurrentBusinessId()).thenReturn(businessId);
        when(appointmentRepository.findByIdAndBusinessIdForUpdate(appointmentId, businessId)).thenReturn(Optional.of(appointment));

        InvalidStateTransitionException exception = assertThrows(InvalidStateTransitionException.class, ()
                -> appointmentService.confirmAppointment(appointmentId));

        assertEquals("Cannot transition appointment from CONFIRMED to CONFIRMED", exception.getMessage());

        verify(appointmentRepository, never()).save(any());
        verify(appointmentMapper, never()).toResponseDto(any());
    }

    @Test
    void cancelAppointment_whenPending_shouldCancelAndSaveReason(){
        Long appointmentId = 1L;
        Long businessId = 1L;

        LocalDateTime originalUpdatedAt = LocalDateTime.now(ZoneOffset.UTC).minusDays(1);

        Appointment appointment = Appointment.builder()
                .id(appointmentId)
                .businessId(businessId)
                .status(AppointmentStatus.PENDING)
                .updatedAt(originalUpdatedAt)
                .build();

        AppointmentCancelRequestDto request = AppointmentCancelRequestDto.builder()
                .cancellationReason("Customer requested cancellation")
                .build();

        AppointmentResponseDto responseDto = AppointmentResponseDto.builder()
                .id(appointmentId)
                .status(AppointmentStatus.CANCELLED)
                .cancellationReason("Customer requested cancellation")
                .build();

        when(currentBusinessContext.getCurrentBusinessId()).thenReturn(businessId);
        when(appointmentRepository.findByIdAndBusinessIdForUpdate(appointmentId, businessId)).thenReturn(Optional.of(appointment));
        when(businesses.findById(businessId)).thenReturn(Optional.of(Business.builder().timezone("UTC").build()));
        when(appointmentRepository.save(appointment)).thenReturn(appointment);
        when(appointmentMapper.toResponseDto(appointment)).thenReturn(responseDto);

        AppointmentResponseDto result = appointmentService.cancelAppointment(appointmentId, request);

        assertNotNull(result);
        assertEquals(AppointmentStatus.CANCELLED, appointment.getStatus());
        assertEquals("Customer requested cancellation", appointment.getCancellationReason());
        assertTrue(appointment.getUpdatedAt().isAfter(originalUpdatedAt));

        verify(appointmentRepository).findByIdAndBusinessIdForUpdate(appointmentId, businessId);
        verify(appointmentRepository).save(appointment);
        verify(appointmentMapper).toResponseDto(appointment);

    }

    @Test
    void cancelAppointment_whenConfirmed_shouldCancel(){
        Long appointmentId = 1L;
        Long businessId = 1L;

        LocalDateTime originalUpdatedAt = LocalDateTime.now(ZoneOffset.UTC).minusDays(1);

        Appointment appointment = Appointment.builder()
                .id(appointmentId)
                .businessId(businessId)
                .status(AppointmentStatus.CONFIRMED)
                .updatedAt(originalUpdatedAt)
                .build();

        AppointmentCancelRequestDto request = AppointmentCancelRequestDto.builder()
                .cancellationReason("Customer requested cancellation")
                .build();

        AppointmentResponseDto responseDto = AppointmentResponseDto.builder()
                .id(appointmentId)
                .status(AppointmentStatus.CANCELLED)
                .cancellationReason("Customer requested cancellation")
                .build();

        when(currentBusinessContext.getCurrentBusinessId()).thenReturn(businessId);
        when(appointmentRepository.findByIdAndBusinessIdForUpdate(appointmentId, businessId)).thenReturn(Optional.of(appointment));
        when(businesses.findById(businessId)).thenReturn(Optional.of(Business.builder().timezone("UTC").build()));
        when(appointmentRepository.save(appointment)).thenReturn(appointment);
        when(appointmentMapper.toResponseDto(appointment)).thenReturn(responseDto);

        AppointmentResponseDto result = appointmentService.cancelAppointment(appointmentId, request);

        assertNotNull(result);
        assertEquals(AppointmentStatus.CANCELLED, appointment.getStatus());
        assertEquals("Customer requested cancellation", appointment.getCancellationReason());
        assertTrue(appointment.getUpdatedAt().isAfter(originalUpdatedAt));

        verify(appointmentRepository).findByIdAndBusinessIdForUpdate(appointmentId, businessId);
        verify(appointmentRepository).save(appointment);
        verify(appointmentMapper).toResponseDto(appointment);
    }

    @Test
    void cancelAppointment_whenAlreadyCancelled_shouldThrowException() {
        Long appointmentId = 1L;
        Long businessId = 1L;

        Appointment appointment = Appointment.builder()
                .id(appointmentId)
                .businessId(businessId)
                .status(AppointmentStatus.CANCELLED)
                .build();

        AppointmentCancelRequestDto request = AppointmentCancelRequestDto.builder()
                        .cancellationReason("Another reason")
                        .build();

        when(currentBusinessContext.getCurrentBusinessId()).thenReturn(businessId);
        when(appointmentRepository.findByIdAndBusinessIdForUpdate(appointmentId, businessId)).thenReturn(Optional.of(appointment));

        InvalidStateTransitionException exception = assertThrows(InvalidStateTransitionException.class, ()
                -> appointmentService.cancelAppointment(appointmentId, request));

        assertEquals("Cannot transition appointment from CANCELLED to CANCELLED", exception.getMessage());
        verify(appointmentRepository, never()).save(any());
        verify(appointmentMapper, never()).toResponseDto(any());
    }

    @Test
    void completeAppointment_whenConfirmed_shouldCompleteAndSave() {
        Long appointmentId = 1L;
        Long businessId = 1L;
        LocalDateTime originalUpdatedAt = LocalDateTime.now(ZoneOffset.UTC).minusDays(1);

        Appointment appointment = Appointment.builder()
                .id(appointmentId)
                .businessId(businessId)
                .status(AppointmentStatus.CONFIRMED)
                .updatedAt(originalUpdatedAt)
                .build();

        AppointmentResponseDto responseDto = AppointmentResponseDto.builder()
                .id(appointmentId)
                .status(AppointmentStatus.COMPLETED)
                .build();

        when(currentBusinessContext.getCurrentBusinessId()).thenReturn(businessId);
        when(appointmentRepository.findByIdAndBusinessIdForUpdate(appointmentId, businessId)).thenReturn(Optional.of(appointment));
        when(businesses.findById(businessId)).thenReturn(Optional.of(Business.builder().timezone("UTC").build()));
        when(appointmentRepository.save(appointment)).thenReturn(appointment);
        when(appointmentMapper.toResponseDto(appointment)).thenReturn(responseDto);

        AppointmentResponseDto result = appointmentService.completeAppointment(appointmentId);

        assertNotNull(result);
        assertEquals(AppointmentStatus.COMPLETED, result.getStatus());
        assertEquals(AppointmentStatus.COMPLETED, appointment.getStatus());
        assertTrue(appointment.getUpdatedAt().isAfter(originalUpdatedAt));

        verify(currentBusinessContext).getCurrentBusinessId();
        verify(appointmentRepository).findByIdAndBusinessIdForUpdate(appointmentId, businessId);
        verify(appointmentRepository).save(appointment);
        verify(appointmentMapper).toResponseDto(appointment);
    }

    @Test
    void completeAppointment_whenCancelled_shouldThrowInvalidStateTransition() {
        Long appointmentId = 1L;
        Long businessId = 1L;

        Appointment appointment = Appointment.builder()
                .id(appointmentId)
                .businessId(businessId)
                .status(AppointmentStatus.CANCELLED)
                .build();

        when(currentBusinessContext.getCurrentBusinessId()).thenReturn(businessId);
        when(appointmentRepository.findByIdAndBusinessIdForUpdate(appointmentId, businessId)).thenReturn(Optional.of(appointment));

        InvalidStateTransitionException exception = assertThrows(InvalidStateTransitionException.class, ()
                -> appointmentService.completeAppointment(appointmentId));

        assertEquals("Cannot transition appointment from CANCELLED to COMPLETED", exception.getMessage());

        verify(currentBusinessContext).getCurrentBusinessId();
        verify(appointmentRepository).findByIdAndBusinessIdForUpdate(appointmentId, businessId);
        verify(appointmentRepository, never()).save(any(Appointment.class));
        verify(appointmentMapper, never()).toResponseDto(any(Appointment.class));
    }

    @Test
    void completeAppointment_whenAppointmentBelongsToAnotherBusiness_shouldThrowNotFound() {
        Long appointmentId = 1L;
        Long currentBusinessId = 1L;

        when(currentBusinessContext.getCurrentBusinessId()).thenReturn(currentBusinessId);
        when(appointmentRepository.findByIdAndBusinessIdForUpdate(appointmentId, currentBusinessId)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, ()
                -> appointmentService.completeAppointment(appointmentId));

        assertEquals("Appointment not found with ID: " + appointmentId, exception.getMessage());

        verify(appointmentRepository).findByIdAndBusinessIdForUpdate(appointmentId, currentBusinessId);
        verify(appointmentRepository, never()).save(any(Appointment.class));
        verify(appointmentMapper, never()).toResponseDto(any(Appointment.class));
    }

    @Test
    void markAppointmentAsNoShow_whenConfirmed_shouldMarkAsNoShowAndSave(){
        Long appointmentId = 1L;
        Long businessId = 1L;
        LocalDateTime originalUpdatedAt = LocalDateTime.now(ZoneOffset.UTC).minusDays(1);

        Appointment appointment = Appointment.builder()
                .id(appointmentId)
                .businessId(businessId)
                .status(AppointmentStatus.CONFIRMED)
                .updatedAt(originalUpdatedAt)
                .build();

        AppointmentResponseDto responseDto = AppointmentResponseDto.builder()
                .id(appointmentId)
                .status(AppointmentStatus.NO_SHOW)
                .build();

        when(currentBusinessContext.getCurrentBusinessId()).thenReturn(businessId);
        when(appointmentRepository.findByIdAndBusinessIdForUpdate(appointmentId, businessId)).thenReturn(Optional.of(appointment));
        when(businesses.findById(businessId)).thenReturn(Optional.of(Business.builder().timezone("UTC").build()));
        when(appointmentRepository.save(appointment)).thenReturn(appointment);
        when(appointmentMapper.toResponseDto(appointment)).thenReturn(responseDto);

        AppointmentResponseDto result = appointmentService.markAppointmentAsNoShow(appointmentId);

        assertNotNull(result);
        assertEquals(AppointmentStatus.NO_SHOW, result.getStatus());
        assertEquals(AppointmentStatus.NO_SHOW, appointment.getStatus());
        assertTrue(appointment.getUpdatedAt().isAfter(originalUpdatedAt));

        verify(currentBusinessContext).getCurrentBusinessId();
        verify(appointmentRepository).findByIdAndBusinessIdForUpdate(appointmentId, businessId);
        verify(appointmentRepository).save(appointment);
        verify(appointmentMapper).toResponseDto(appointment);
    }

    @Test
    void markAppointmentAsNoShow_whenCancelled_shouldThrowInvalidStateTransition() {
        Long appointmentId = 1L;
        Long businessId = 1L;

        Appointment appointment = Appointment.builder()
                .id(appointmentId)
                .businessId(businessId)
                .status(AppointmentStatus.CANCELLED)
                .build();

        when(currentBusinessContext.getCurrentBusinessId()).thenReturn(businessId);
        when(appointmentRepository.findByIdAndBusinessIdForUpdate(appointmentId, businessId)).thenReturn(Optional.of(appointment));

        InvalidStateTransitionException exception = assertThrows(InvalidStateTransitionException.class,
                () -> appointmentService.markAppointmentAsNoShow(appointmentId));

        assertEquals("Cannot transition appointment from CANCELLED to NO_SHOW", exception.getMessage());

        verify(appointmentRepository).findByIdAndBusinessIdForUpdate(appointmentId, businessId);
        verify(appointmentRepository, never()).save(any(Appointment.class));
        verify(appointmentMapper, never()).toResponseDto(any(Appointment.class));
    }

    @Test
    void deleteAppointment_whenExists_shouldDelete() {
        Long id = 1L;
        Long businessId = 1L;

        Appointment appointment = new Appointment();

        when(currentBusinessContext.getCurrentBusinessId()).thenReturn(businessId);
        when(appointmentRepository.findByIdAndBusinessId(id, businessId)).thenReturn(Optional.of(appointment));

        appointmentService.deleteAppointment(id);

        verify(appointmentRepository).delete(appointment);
    }

    @Test
    void deleteAppointment_whenDoesNotExist_shouldNotDelete() {
        Long id = 99L;
        Long businessId = 1L;

        when(currentBusinessContext.getCurrentBusinessId()).thenReturn(businessId);

        when(appointmentRepository.findByIdAndBusinessId(id, businessId)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(
                ResourceNotFoundException.class,
                () -> appointmentService.deleteAppointment(id)
        );

        assertEquals("Appointment not found with ID: 99", exception.getMessage());

        verify(appointmentRepository, never()).delete(any(Appointment.class));    }
}



