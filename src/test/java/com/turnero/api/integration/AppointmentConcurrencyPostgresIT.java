package com.turnero.api.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.turnero.api.context.CurrentBusinessContext;
import com.turnero.api.controller.AppointmentController;
import com.turnero.api.controller.PublicBookingController;
import com.turnero.api.controller.PublicCancellationController;
import com.turnero.api.dto.CustomerRequestDto;
import com.turnero.api.exception.GlobalExceptionHandler;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.turnero.api.dto.AdminAvailabilityResponse;
import com.turnero.api.dto.AppointmentRequestDto;
import com.turnero.api.dto.AppointmentUpdateRequestDto;
import com.turnero.api.dto.PublicAppointmentCustomerRequestDto;
import com.turnero.api.dto.PublicAppointmentRequestDto;
import com.turnero.api.exception.AppointmentOverlapException;
import com.turnero.api.model.*;
import com.turnero.api.model.enums.*;
import com.turnero.api.repository.*;
import com.turnero.api.security.PublicTokenHasher;
import com.turnero.api.service.AdminAvailabilityService;
import com.turnero.api.service.AppointmentService;
import com.turnero.api.service.PublicBookingService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
// No test-level transaction: fixtures and result reads are independent of the workers.
class AppointmentConcurrencyPostgresIT {

    private static final int DURATION_MINUTES = 30;
    private static final int PRICE_CENTS = 2000;
    // The coordinator owns the deadline; workers and SQL guards must outlive its observation.
    private static final Duration COORDINATION_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration COMPLETION_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration LOCK_TIMEOUT = COORDINATION_TIMEOUT.plus(COMPLETION_TIMEOUT);
    private static final Duration STATEMENT_TIMEOUT = LOCK_TIMEOUT.plus(COMPLETION_TIMEOUT);
    private static final Duration CLEANUP_TIMEOUT = STATEMENT_TIMEOUT.plus(COMPLETION_TIMEOUT);
    private static final Duration WORKER_GUARD_TIMEOUT = COORDINATION_TIMEOUT.plus(CLEANUP_TIMEOUT);
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Argentina/Buenos_Aires");

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        // Two worker connections plus an independent lock observer.
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "4");
        registry.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.PostgreSQLDialect");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.locations", () -> "classpath:db/migration");
    }

    @Autowired AppointmentService admin;
    @Autowired AdminAvailabilityService adminAvailability;
    @Autowired AppointmentController controller;
    @Autowired PublicBookingController publicController;
    @Autowired PublicCancellationController cancellationController;
    @Autowired ObjectMapper json;
    @Autowired PublicBookingService booking;
    @Autowired AppointmentRepository appointments;
    @Autowired BusinessRepository businesses;
    @Autowired StaffMemberRepository staff;
    @Autowired ServOfferingRepository services;
    @Autowired StaffServiceOfferingRepository assignments;
    @Autowired CustomerRepository customers;
    @Autowired BookingSettingsRepository settings;
    @Autowired AvailabilityExceptionRepository exceptions;
    @Autowired BusinessHoursRepository businessHours;
    @Autowired StaffWorkingHoursRepository workingHours;
    @MockitoSpyBean AppointmentPublicTokenRepository tokens;
    @Autowired PublicTokenHasher tokenHasher;
    @Autowired PlatformTransactionManager transactions;
    @Autowired JdbcTemplate jdbc;
    @PersistenceContext EntityManager entityManager;
    @MockitoBean CurrentBusinessContext context;

    Long businessId;
    String businessSlug;
    Long staffMemberId;
    Long secondStaffMemberId;
    Long serviceOfferingId;
    Long firstCustomerId;
    Long secondCustomerId;
    String publicFirstEmail;
    String publicSecondEmail;
    LocalDateTime startsAt;
    AppointmentRequestDto firstRequest;
    AppointmentRequestDto secondRequest;

    @BeforeEach
    void setup() {
        String fixtureId = UUID.randomUUID().toString();
        LocalDateTime now = LocalDateTime.now(BUSINESS_ZONE).withNano(0);
        startsAt = LocalDate.now(BUSINESS_ZONE).plusDays(3).atTime(13, 0);
        businessSlug = "concurrency-" + fixtureId;
        publicFirstEmail = "public-first-" + fixtureId + "@example.com";
        publicSecondEmail = "public-second-" + fixtureId + "@example.com";

        newTransaction().executeWithoutResult(status -> {
            businessId = businesses.saveAndFlush(Business.builder()
                    .name("Concurrency Studio").slug(businessSlug).timezone(BUSINESS_ZONE.getId())
                    .status(BusinessStatus.ACTIVE).onboardingStatus(BusinessOnboardingStatus.PENDING_SETUP)
                    .createdAt(now).updatedAt(now).build()).getId();
            staffMemberId = persistStaffMember("First professional", now);
            secondStaffMemberId = persistStaffMember("Second professional", now);
            serviceOfferingId = services.saveAndFlush(ServiceOffering.builder()
                    .businessId(businessId).name("30 minute service")
                    .durationMinutes(DURATION_MINUTES).priceCents(PRICE_CENTS)
                    .status(ServiceOfferingStatus.ACTIVE).createdAt(now).updatedAt(now).build()).getId();
            for (Long staffId : List.of(staffMemberId, secondStaffMemberId)) {
                assignments.saveAndFlush(StaffServiceOffering.builder()
                        .staffMemberId(staffId).serviceOfferingId(serviceOfferingId).build());
            }
            settings.saveAndFlush(BookingSettings.builder().businessId(businessId).publicBookingEnabled(true)
                    .requiresCustomerLogin(false).bookingWindowDays(30).minNoticeHours(0)
                    .cancellationNoticeHours(0).slotIntervalMinutes(15)
                    .manualConfirmationEnabled(false).createdAt(now).updatedAt(now).build());
            var day = com.turnero.api.model.enums.DayOfWeek.valueOf(startsAt.getDayOfWeek().name());
            businessHours.saveAndFlush(BusinessHours.builder().businessId(businessId).dayOfWeek(day)
                    .isClosed(false).opensAt(LocalTime.of(9, 0)).closesAt(LocalTime.of(18, 0)).build());
            for (Long staffId : List.of(staffMemberId, secondStaffMemberId)) {
                workingHours.saveAndFlush(StaffWorkingHours.builder().staffMemberId(staffId).dayOfWeek(day)
                        .isAvailable(true).startsAt(LocalTime.of(9, 0)).endsAt(LocalTime.of(18, 0)).build());
            }
            firstCustomerId = persistCustomer("First customer", "first-" + fixtureId + "@example.com",
                    "111111111", now);
            secondCustomerId = persistCustomer("Second customer", "second-" + fixtureId + "@example.com",
                    "222222222", now);
        });
        // executeWithoutResult has committed before requests can be used by other threads.
        when(context.getCurrentBusinessId()).thenReturn(businessId);
        firstRequest = adminRequest(firstCustomerId);
        secondRequest = adminRequest(secondCustomerId);
    }

    private Long persistStaffMember(String name, LocalDateTime now) {
        return staff.saveAndFlush(StaffMember.builder().businessId(businessId).name(name)
                .status(StaffMemberStatus.ACTIVE).createdAt(now).updatedAt(now).build()).getId();
    }

    private Long persistCustomer(String name, String email, String phone, LocalDateTime now) {
        return customers.saveAndFlush(Customer.builder().businessId(businessId).name(name)
                .email(email).phoneNumber(phone).status(CustomerStatus.ACTIVE)
                .createdAt(now).updatedAt(now).build()).getId();
    }

    AppointmentRequestDto adminRequest(Long customerId) {
        return adminRequest(customerId, staffMemberId, startsAt);
    }

    AppointmentRequestDto adminRequest(Long customerId, Long requestedStaffId, LocalDateTime requestedStart) {
        return AppointmentRequestDto.builder().customerId(customerId).staffMemberId(requestedStaffId)
                .serviceOfferingId(serviceOfferingId).startsAt(requestedStart.atZone(BUSINESS_ZONE).toOffsetDateTime())
                .status(AppointmentStatus.CONFIRMED).build();
    }

    private void preparePublicBooking(boolean manualConfirmation) {
        newTransaction().executeWithoutResult(status -> {
            var config = settings.findByBusinessId(businessId).orElseThrow();
            config.setManualConfirmationEnabled(manualConfirmation);
        });
    }

    private PublicAppointmentRequestDto publicRequest(String email, String phone, LocalDateTime start) {
        var customer = new PublicAppointmentCustomerRequestDto();
        customer.setName("Public visitor");
        customer.setEmail(email);
        customer.setPhoneNumber(phone);
        var request = new PublicAppointmentRequestDto();
        request.setServiceOfferingId(serviceOfferingId);
        request.setStaffMemberId(staffMemberId.toString());
        request.setStartsAt(start);
        request.setCustomer(customer);
        return request;
    }

    private Booking reserveAdmin(AppointmentRequestDto request) {
        return new Booking(admin.saveAppointment(request).getId(), null);
    }

    private Booking reservePublic(PublicAppointmentRequestDto request) {
        var response = booking.createPublicAppointment(businessSlug, request);
        return new Booking(response.getAppointmentId(), response.getCancelToken());
    }

    private void setPublicInterval(int minutes) {
        newTransaction().executeWithoutResult(status ->
                settings.findByBusinessId(businessId).orElseThrow().setSlotIntervalMinutes(minutes));
    }

    private List<LocalDateTime> adminStarts(Long serviceId) {
        var day = startsAt.toLocalDate();
        var result = (AdminAvailabilityResponse.Daily) adminAvailability.find(
                day, null, null, serviceId, staffMemberId, null);
        return result.slots().stream().map(slot -> slot.startsAt().toLocalDateTime()).toList();
    }

    @ParameterizedTest
    @ValueSource(ints = {15, 30, 45, 60})
    void onlyPublicAvailabilityAndBookingFollowConfiguredInterval(int interval) {
        setPublicInterval(interval);
        var day = startsAt.toLocalDate();
        var opening = day.atTime(9, 0);
        var quarterPast = opening.plusMinutes(15);
        assertThat(adminStarts(serviceOfferingId)).startsWith(opening, quarterPast, opening.plusMinutes(30));

        var expected = new ArrayList<LocalDateTime>();
        for (var start = opening; !start.plusMinutes(DURATION_MINUTES).isAfter(day.atTime(18, 0));
             start = start.plusMinutes(interval)) {
            expected.add(start);
        }
        for (boolean anyStaff : List.of(false, true)) {
            var slots = booking.getPublicAvailability(businessSlug, day, day, serviceOfferingId,
                    anyStaff ? null : staffMemberId);
            assertThat(slots).extracting(slot -> slot.getStartsAt()).containsExactlyInAnyOrderElementsOf(expected);
            if (interval > 15) {
                var request = publicRequest(publicFirstEmail, "333333333", quarterPast);
                if (anyStaff) request.setStaffMemberId("any");
                assertThatThrownBy(() -> reservePublic(request)).isInstanceOf(AppointmentOverlapException.class);
            }
        }
        assertThat(persistedAppointments()).isEmpty();
        assertThat(customerCount(publicFirstEmail)).isZero();
        assertThat(tokenCount()).isZero();

        var allowed = opening.plusMinutes(interval);
        reservePublic(publicRequest(publicFirstEmail, "333333333", allowed));
        assertThat(persistedAppointments()).extracting(Appointment::getStartsAt).containsExactly(allowed);
        assertThat(tokenCount()).isOne();
        assertThat(adminStarts(serviceOfferingId)).doesNotContain(allowed, allowed.plusMinutes(15));
    }

    @Test
    void bothIntervalsStartAtTheEffectiveOpeningAndRespectSpecialClosingTime() {
        setPublicInterval(30);
        var day = startsAt.toLocalDate();
        exceptions.saveAndFlush(AvailabilityException.builder().businessId(businessId).staffMemberId(staffMemberId)
                .date(day).type(AvailabilityExceptionsType.SPECIAL_HOURS)
                .startsAt(LocalTime.of(9, 10)).endsAt(LocalTime.of(10, 10)).build());

        assertThat(adminStarts(serviceOfferingId))
                .containsExactly(day.atTime(9, 10), day.atTime(9, 25), day.atTime(9, 40));
        assertThat(booking.getPublicAvailability(businessSlug, day, day, serviceOfferingId, staffMemberId))
                .extracting(slot -> slot.getStartsAt()).containsExactly(day.atTime(9, 10), day.atTime(9, 40));
        assertThatThrownBy(() -> reserveAdmin(adminRequest(firstCustomerId, staffMemberId, day.atTime(9, 15))))
                .isInstanceOf(AppointmentOverlapException.class);
    }

    @Test
    void onlyAdminCanFillQuarterHourGapAndOnlyWithAServiceThatFits() {
        setPublicInterval(30);
        var now = LocalDateTime.now(BUSINESS_ZONE);
        var shortId = services.saveAndFlush(ServiceOffering.builder().businessId(businessId)
                .name("Barba premium").durationMinutes(15).priceCents(PRICE_CENTS)
                .status(ServiceOfferingStatus.ACTIVE).createdAt(now).updatedAt(now).build()).getId();
        assignments.saveAndFlush(StaffServiceOffering.builder()
                .staffMemberId(staffMemberId).serviceOfferingId(shortId).build());
        var day = startsAt.toLocalDate();
        var gap = day.atTime(9, 15);
        for (int minute : List.of(0, 30)) {
            var existing = adminRequest(firstCustomerId, staffMemberId, day.atTime(9, minute));
            existing.setServiceOfferingId(shortId);
            reserveAdmin(existing);
        }

        assertThat(adminStarts(shortId)).startsWith(gap, day.atTime(9, 45));
        assertThat(adminStarts(serviceOfferingId)).doesNotContain(gap);
        var request = adminRequest(secondCustomerId, staffMemberId, gap);
        assertThatThrownBy(() -> reserveAdmin(request)).isInstanceOf(AppointmentOverlapException.class);

        assertThat(booking.getPublicAvailability(businessSlug, day, day, shortId, staffMemberId))
                .extracting(slot -> slot.getStartsAt()).startsWith(day.atTime(10, 0));
        var publicRequest = publicRequest(publicFirstEmail, "333333333", gap);
        publicRequest.setServiceOfferingId(shortId);
        assertThatThrownBy(() -> reservePublic(publicRequest)).isInstanceOf(AppointmentOverlapException.class);

        request.setServiceOfferingId(shortId);
        var saved = appointments.findById(reserveAdmin(request).id()).orElseThrow();
        assertThat(saved.getStartsAt()).isEqualTo(gap);
        assertThat(saved.getEndsAt()).isEqualTo(day.atTime(9, 30));
        assertThat(adminStarts(shortId)).doesNotContain(gap);
        assertThat(persistedAppointments()).hasSize(3);
        assertThat(tokenCount()).isZero();
    }

    @Test
    void publicAnyStaffCanStillBookTheOtherProfessionalWhenAdminOverlapsTwoPublicSlots() throws Exception {
        setPublicInterval(30);
        var day = startsAt.toLocalDate();
        var offGrid = day.atTime(9, 15);
        var http = http();
        var endpoint = "/api/v1/public/businesses/{slug}/appointments";
        var request = publicRequest(publicFirstEmail, "333333333", offGrid);
        request.setStaffMemberId("any");
        http.perform(post(endpoint, businessSlug).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(request)))
                .andExpect(status().isConflict());

        http.perform(post("/api/v1/appointments").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(adminRequest(firstCustomerId, staffMemberId, offGrid))))
                .andExpect(status().isCreated());

        var specific = booking.getPublicAvailability(businessSlug, day, day, serviceOfferingId, staffMemberId);
        assertThat(specific).extracting(slot -> slot.getStartsAt()).startsWith(day.atTime(10, 0));
        var anyStaff = booking.getPublicAvailability(businessSlug, day, day, serviceOfferingId, null);
        assertThat(anyStaff).filteredOn(slot -> slot.getStartsAt().isBefore(day.atTime(10, 0)))
                .hasSize(2).allSatisfy(slot ->
                        assertThat(slot.getAvailableStaffMemberIds()).containsExactly(secondStaffMemberId));

        request.setStartsAt(day.atTime(9, 30));
        http.perform(post(endpoint, businessSlug).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(request)))
                .andExpect(status().isCreated());
        assertThat(persistedAppointments()).filteredOn(a -> a.getSource() == AppointmentSource.PUBLIC_BOOKING)
                .extracting(Appointment::getStaffMemberId).containsExactly(secondStaffMemberId);
        assertThat(tokenCount()).isOne();
    }

    @Test
    void adminBooking_directServiceCall_ownsTransactionAndCommits() {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
        // Observes the service entry, before any repository can create its own transaction.
        // Removing @Transactional from saveAppointment makes these assertions fail.
        when(context.getCurrentBusinessId()).thenAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                    .as("saveAppointment must start its own transaction").isTrue();
            assertThat(entityManager.isJoinedToTransaction()).isTrue();
            return businessId;
        });

        var response = admin.saveAppointment(firstRequest);
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
        assertSingleAppointment(new Booking(response.getId(), null), firstCustomerId,
                AppointmentSource.ADMIN, startsAt, AppointmentStatus.CONFIRMED);
        assertThatThrownBy(() -> admin.saveAppointment(secondRequest))
                .isExactlyInstanceOf(AppointmentOverlapException.class);
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
        assertThat(persistedAppointments()).hasSize(1);
        assertThat(tokenCount()).isZero();
    }

    @Test
    void adminHttpCreatesQuickCustomerAndDerivesSnapshots() throws Exception {
        var request = quickCustomerRequest();
        http().perform(post("/api/v1/appointments").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.durationMinutes").value(DURATION_MINUTES))
                .andExpect(jsonPath("$.priceCents").value(PRICE_CENTS))
                .andExpect(jsonPath("$.source").value("ADMIN"));
        var customer = customers.findAllByBusinessId(businessId).stream()
                .filter(candidate -> "quick@example.test".equals(candidate.getEmail())).findFirst().orElseThrow();
        assertThat(customer.getStatus()).isEqualTo(CustomerStatus.ACTIVE);
        assertThat(persistedAppointments()).singleElement().satisfies(saved -> {
            assertThat(saved.getCustomerId()).isEqualTo(customer.getId());
            assertThat(saved.getStartsAt()).isEqualTo(startsAt);
            assertThat(saved.getEndsAt()).isEqualTo(startsAt.plusMinutes(DURATION_MINUTES));
        });
    }

    @Test
    void adminHttpRejectsConflictWithoutCreatingQuickCustomer() throws Exception {
        admin.saveAppointment(firstRequest);
        http().perform(post("/api/v1/appointments").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(quickCustomerRequest())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLOT_UNAVAILABLE"));
        assertThat(customerCount("quick@example.test")).isZero();
        assertThat(persistedAppointments()).hasSize(1);
    }

    @Test
    void adminRejectionOfAnUnassignedServiceAndOutsideHoursLeavesNoWrites() throws Exception {
        var request = quickCustomerRequest();
        request.setStartsAt(startsAt.withHour(19).atZone(BUSINESS_ZONE).toOffsetDateTime());
        http().perform(post("/api/v1/appointments").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(request)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SLOT_UNAVAILABLE"));
        assignments.deleteAll(assignments.findAllByStaffMemberId(staffMemberId));
        http().perform(post("/api/v1/appointments").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(quickCustomerRequest())))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STAFF_SERVICE_MISMATCH"));
        assertThat(customerCount("quick@example.test")).isZero();
        assertThat(persistedAppointments()).isEmpty();
    }

    @Test
    void rollbackOfQuickCustomerBookingRemovesBothWrites() {
        newTransaction().executeWithoutResult(transaction -> {
            admin.saveAppointment(quickCustomerRequest());
            assertThat(customerCount("quick@example.test")).isEqualTo(1);
            transaction.setRollbackOnly();
        });
        assertThat(customerCount("quick@example.test")).isZero();
        assertThat(persistedAppointments()).isEmpty();
    }

    @Test
    void foreignReferencesAreRejectedInTheAuthenticatedBusiness() {
        long authenticatedBusiness = businessId;
        long foreignBusiness = jdbc.queryForObject("""
                INSERT INTO businesses(name,slug,timezone,status,onboarding_status,created_at,updated_at)
                VALUES ('Foreign',?,'UTC','ACTIVE','READY',now(),now()) RETURNING id
                """, Long.class, UUID.randomUUID().toString());
        jdbc.update("UPDATE customers SET business_id = ? WHERE id = ?", foreignBusiness, firstCustomerId);
        assertThatThrownBy(() -> admin.saveAppointment(firstRequest))
                .isInstanceOf(com.turnero.api.exception.ResourceNotFoundException.class);
        jdbc.update("UPDATE customers SET business_id = ? WHERE id = ?", authenticatedBusiness, firstCustomerId);
        jdbc.update("UPDATE service_offerings SET business_id = ? WHERE id = ?", foreignBusiness, serviceOfferingId);
        assertThatThrownBy(() -> admin.saveAppointment(firstRequest))
                .isInstanceOf(com.turnero.api.exception.ResourceNotFoundException.class);
        jdbc.update("UPDATE service_offerings SET business_id = ? WHERE id = ?", authenticatedBusiness, serviceOfferingId);
        jdbc.update("UPDATE staff_members SET business_id = ? WHERE id = ?", foreignBusiness, staffMemberId);
        assertThatThrownBy(() -> admin.saveAppointment(firstRequest))
                .isInstanceOf(com.turnero.api.exception.ResourceNotFoundException.class);
        assertThat(persistedAppointments()).isEmpty();
    }

    @Test
    void patchUsesOwnSlotAndCurrentServiceThenClearsOnlyTheSpecifiedNote() throws Exception {
        setPublicInterval(30);
        firstRequest.setCustomerNotes("Preservar");
        firstRequest.setInternalNotes("Borrar");
        Long id = admin.saveAppointment(firstRequest).getId();
        var now = LocalDateTime.now(BUSINESS_ZONE);
        var service = services.saveAndFlush(ServiceOffering.builder().businessId(businessId)
                .name("Barba").durationMinutes(15).priceCents(1250)
                .status(ServiceOfferingStatus.ACTIVE).createdAt(now).updatedAt(now).build());
        assignments.saveAndFlush(StaffServiceOffering.builder().staffMemberId(staffMemberId)
                .serviceOfferingId(service.getId()).build());
        var requested = startsAt.plusMinutes(15).atZone(BUSINESS_ZONE).toInstant();
        http().perform(patch("/api/v1/appointments/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customer_id":%d,"service_offering_id":%d,"starts_at":"%s","internal_notes":null}
                                """.formatted(secondCustomerId, service.getId(), requested)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.durationMinutes").value(15))
                .andExpect(jsonPath("$.priceCents").value(1250));
        var saved = appointments.findById(id).orElseThrow();
        assertThat(saved.getStartsAt()).isEqualTo(startsAt.plusMinutes(15));
        assertThat(saved.getEndsAt()).isEqualTo(startsAt.plusMinutes(30));
        assertThat(saved.getCustomerId()).isEqualTo(secondCustomerId);
        assertThat(saved.getInternalNotes()).isNull();
        assertThat(saved.getCustomerNotes()).isEqualTo("Preservar");
        assertThat(saved.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
    }

    @Test
    void patchChecksScheduleAndAssignmentWithoutPartialChanges() throws Exception {
        var id = admin.saveAppointment(firstRequest).getId();
        var occupied = admin.saveAppointment(adminRequest(secondCustomerId, secondStaffMemberId, startsAt));
        var before = appointments.findById(id).orElseThrow();
        var change = AppointmentUpdateRequestDto.builder().staffMemberId(secondStaffMemberId)
                .customerId(secondCustomerId).internalNotes("Changed").build();
        http().perform(patch("/api/v1/appointments/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(change)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SLOT_UNAVAILABLE"));
        assertThat(appointments.findById(id).orElseThrow()).usingRecursiveComparison().isEqualTo(before);
        jdbc.update("UPDATE appointments SET status='CANCELLED' WHERE id=?", occupied.getId());
        newTransaction().executeWithoutResult(tx -> {
            admin.updateAppointment(id, change);
            appointments.flush();
            tx.setRollbackOnly();
        });
        assertThat(appointments.findById(id).orElseThrow()).usingRecursiveComparison().isEqualTo(before);
        assertThat(admin.updateAppointment(id, change).getStaffMemberId()).isEqualTo(secondStaffMemberId);
        assignments.deleteAll(assignments.findAllByStaffMemberId(staffMemberId));
        change.setStaffMemberId(staffMemberId);
        http().perform(patch("/api/v1/appointments/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(change)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STAFF_SERVICE_MISMATCH"));
        assertThat(appointments.findById(id).orElseThrow().getStaffMemberId()).isEqualTo(secondStaffMemberId);
    }

    @Test
    void patchScopesAppointmentAndReplacementReferencesToBusiness() throws Exception {
        var id = admin.saveAppointment(firstRequest).getId();
        var before = appointments.findById(id).orElseThrow();
        long other = jdbc.queryForObject("""
                INSERT INTO businesses(name,slug,timezone,status,onboarding_status,created_at,updated_at)
                VALUES ('Other',?,'UTC','ACTIVE','READY',now(),now()) RETURNING id
                """, Long.class, UUID.randomUUID().toString());
        jdbc.update("UPDATE customers SET business_id=? WHERE id=?", other, secondCustomerId);
        jdbc.update("UPDATE staff_members SET business_id=? WHERE id=?", other, secondStaffMemberId);
        long foreignService = services.saveAndFlush(ServiceOffering.builder().businessId(other)
                .name("Other").durationMinutes(30).priceCents(1000).status(ServiceOfferingStatus.ACTIVE)
                .createdAt(startsAt).updatedAt(startsAt).build()).getId();
        for (var request : List.of(AppointmentUpdateRequestDto.builder().customerId(secondCustomerId).build(),
                AppointmentUpdateRequestDto.builder().staffMemberId(secondStaffMemberId).build(),
                AppointmentUpdateRequestDto.builder().serviceOfferingId(foreignService).build())) {
            http().perform(patch("/api/v1/appointments/{id}", id).contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(request))).andExpect(status().isNotFound());
        }
        when(context.getCurrentBusinessId()).thenReturn(other);
        http().perform(patch("/api/v1/appointments/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"internal_notes":"foreign"}
                                """)).andExpect(status().isNotFound());
        assertThat(appointments.findById(id).orElseThrow()).usingRecursiveComparison().isEqualTo(before);
    }

    @Test
    void concurrentCreationAndReschedulingCannotTakeTheSameSlot() throws Exception {
        var id = admin.saveAppointment(adminRequest(secondCustomerId, staffMemberId, startsAt.plusHours(1))).getId();
        var change = AppointmentUpdateRequestDto.builder().startsAt(firstRequest.getStartsAt()).build();
        contend(() -> reserveAdmin(firstRequest),
                () -> new Booking(admin.updateAppointment(id, change).getId(), null), false, true);
        assertThat(appointments.findById(id).orElseThrow().getStartsAt()).isEqualTo(startsAt.plusHours(1));
        assertThat(persistedAppointments()).hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"cancellation_reason", "cancellationReason"})
    void cancellationPersistsReasonInDetailAndReleasesSlot(String field) throws Exception {
        Long id = reserveAdmin(firstRequest).id();
        var mvc = http();
        assertThat(adminStarts(serviceOfferingId)).doesNotContain(startsAt);
        mvc.perform(post("/api/v1/appointments/{id}/cancel", id)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"" + field + "\":\"Viaje\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellationReason").value("Viaje"));
        assertThat(appointments.findById(id).orElseThrow().getCancellationReason()).isEqualTo("Viaje");
        mvc.perform(get("/api/v1/appointments/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancellation_reason").value("Viaje"));
        assertThat(adminStarts(serviceOfferingId)).contains(startsAt);
        var day = startsAt.toLocalDate();
        assertThat(booking.getPublicAvailability(businessSlug, day, day, serviceOfferingId, staffMemberId))
                .extracting(slot -> slot.getStartsAt()).contains(startsAt);
    }

    @Test
    void cancellationWithoutReasonIsStillAllowed() throws Exception {
        firstRequest.setStatus(AppointmentStatus.PENDING);
        Long id = reserveAdmin(firstRequest).id();
        http().perform(post("/api/v1/appointments/{id}/cancel", id)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(appointments.findById(id).orElseThrow().getCancellationReason()).isNull();
    }

    @Test
    void transitionsAreScopedToTheAuthenticatedBusiness() throws Exception {
        Long id = reserveAdmin(firstRequest).id();
        var before = appointments.findById(id).orElseThrow();
        when(context.getCurrentBusinessId()).thenReturn(businessId + 1);
        var mvc = http();
        for (String action : List.of("confirm", "cancel", "complete", "no-show")) {
            mvc.perform(post("/api/v1/appointments/{id}/{action}", id, action)
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isNotFound());
        }
        assertThat(appointments.findById(id).orElseThrow()).usingRecursiveComparison().isEqualTo(before);
    }

    @ParameterizedTest
    @CsvSource({"cancel,CANCELLED", "complete,COMPLETED", "no-show,NO_SHOW"})
    void terminalAppointmentsRejectEveryTransition(String finish, AppointmentStatus terminal) throws Exception {
        Long id = reserveAdmin(firstRequest).id();
        var mvc = http();
        mvc.perform(post("/api/v1/appointments/{id}/{action}", id, finish)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value(terminal.name()));
        var before = appointments.findById(id).orElseThrow();
        for (String action : List.of("confirm", "cancel", "complete", "no-show")) {
            mvc.perform(post("/api/v1/appointments/{id}/{action}", id, action)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"cancellation_reason\":\"Intento\"}"))
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));
        }
        assertThat(appointments.findById(id).orElseThrow()).usingRecursiveComparison().isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"complete", "no-show"})
    void pendingAppointmentsMustBeConfirmedBeforeAttendanceIsRecorded(String action) throws Exception {
        firstRequest.setStatus(AppointmentStatus.PENDING);
        Long id = reserveAdmin(firstRequest).id();
        http().perform(post("/api/v1/appointments/{id}/{action}", id, action))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));
        assertThat(appointments.findById(id).orElseThrow().getStatus()).isEqualTo(AppointmentStatus.PENDING);
    }

    @ParameterizedTest
    @CsvSource({"CONFIRMED,cancel", "CONFIRMED,no-show", "PENDING,confirm"})
    void concurrentTransitionsRejectStaleState(AppointmentStatus initial, String action) throws Exception {
        firstRequest.setStatus(initial);
        Booking saved = reserveAdmin(firstRequest);
        Long id = saved.id();
        var result = whileAppointmentWritePending(() -> {
            if (initial == AppointmentStatus.PENDING) admin.confirmAppointment(id);
            else admin.completeAppointment(id);
            return saved;
        }, post("/api/v1/appointments/{id}/{action}", id, action)
                .contentType(MediaType.APPLICATION_JSON).content("{\"cancellationReason\":\"Viaje\"}"));
        result.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));
        var after = appointments.findById(id).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(initial == AppointmentStatus.PENDING
                ? AppointmentStatus.CONFIRMED : AppointmentStatus.COMPLETED);
        assertThat(after.getCancellationReason()).isNull();
    }

    @Test
    void concurrentTransitionPreservesEditedAppointment() throws Exception {
        Booking saved = reserveAdmin(firstRequest);
        var edit = AppointmentUpdateRequestDto.builder().internalNotes("Nota nueva").build();
        whileAppointmentWritePending(() -> {
            admin.updateAppointment(saved.id(), edit);
            return saved;
        }, post("/api/v1/appointments/{id}/complete", saved.id())).andExpect(status().isOk());
        var after = appointments.findById(saved.id()).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(AppointmentStatus.COMPLETED);
        assertThat(after.getInternalNotes()).isEqualTo("Nota nueva");
    }

    @Test
    void concurrentPublicCancellationCannotOverwriteCompletionOrConsumeToken() throws Exception {
        var saved = reservePublic(publicRequest(publicFirstEmail, "333333333", startsAt));
        whileAppointmentWritePending(() -> {
            admin.completeAppointment(saved.id());
            return saved;
        }, post("/api/v1/public/cancellations/{token}", saved.cancelToken())
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));
        assertPublicWinner(saved, AppointmentStatus.COMPLETED);
    }

    // Hold the first transaction after flush. The HTTP request owns its own transaction.
    private ResultActions whileAppointmentWritePending(Supplier<Booking> write, RequestBuilder request)
            throws Exception {
        var mvc = http();
        var release = new CountDownLatch(1);
        var prepared = new CompletableFuture<Booking>();
        var firstPid = new CompletableFuture<Integer>();
        var executor = Executors.newFixedThreadPool(2);
        Throwable failure = null;
        try {
            long deadline = deadlineAfter(COORDINATION_TIMEOUT);
            var first = executor.submit(() -> heldBooking(write, firstPid, prepared, release, false));
            getBefore(prepared, deadline);
            int holder = getBefore(firstPid, deadline);
            var second = executor.submit(() -> mvc.perform(request));
            await().alias("HTTP request waiting on the appointment row")
                    .atMost(remaining(deadline)).until(() -> {
                        requirePending(first, "first writer");
                        requirePending(second, "HTTP request");
                        return jdbc.queryForObject("""
                                SELECT EXISTS (SELECT 1 FROM pg_stat_activity
                                  WHERE datname = current_database() AND wait_event_type = 'Lock'
                                  AND ? = ANY(pg_blocking_pids(pid)) AND query ILIKE '%appointments%')
                                """, Boolean.class, holder);
                    });
            release.countDown();
            long completion = deadlineAfter(COMPLETION_TIMEOUT);
            getBefore(first, completion);
            return getBefore(second, completion);
        } catch (Exception | Error e) {
            failure = e;
            throw e;
        } finally {
            release.countDown();
            shutdown(executor, failure);
        }
    }

    private AppointmentRequestDto quickCustomerRequest() {
        var request = adminRequest(null);
        request.setCustomer(CustomerRequestDto.builder().name("Cliente rápido")
                .phoneNumber("1112345678").email("quick@example.test").build());
        return request;
    }

    private MockMvc http() {
        return MockMvcBuilders.standaloneSetup(controller, publicController, cancellationController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(json)).build();
    }

    @ParameterizedTest
    @EnumSource(value = AppointmentStatus.class, names = {"PENDING", "CONFIRMED"})
    void concurrentAdminBookings_sameStaffAndStart_onlyOneCommits(AppointmentStatus status) throws Exception {
        firstRequest.setStatus(status);
        secondRequest.setStatus(status);
        Race result = contend(() -> reserveAdmin(firstRequest), () -> reserveAdmin(secondRequest), false, true);
        assertSingleAppointment(result.first(), firstCustomerId, AppointmentSource.ADMIN, startsAt, status);
        assertThat(tokenCount()).isZero();
    }

    @Test
    void concurrentAdminBookings_sameStaffAndPartialOverlap_onlyOneCommits() throws Exception {
        secondRequest = adminRequest(secondCustomerId, staffMemberId, startsAt.plusMinutes(15));
        Race result = contend(() -> reserveAdmin(firstRequest), () -> reserveAdmin(secondRequest), false, true);
        assertSingleAppointment(result.first(), firstCustomerId, AppointmentSource.ADMIN, startsAt, AppointmentStatus.CONFIRMED);
        assertThat(tokenCount()).isZero();
    }

    @Test
    void concurrentAdminBookings_sameStaffAndContiguousSlots_bothCommit() throws Exception {
        secondRequest = adminRequest(secondCustomerId, staffMemberId, startsAt.plusMinutes(DURATION_MINUTES));
        Race result = contend(() -> reserveAdmin(firstRequest), () -> reserveAdmin(secondRequest), false, false);
        assertAdminPair(result.first(), firstRequest, result.second(), secondRequest);
        assertThat(tokenCount()).isZero();
    }

    @Test
    void concurrentAdminBookings_differentStaffAndSameStart_bothCommit() throws Exception {
        secondRequest = adminRequest(secondCustomerId, secondStaffMemberId, startsAt);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CompletableFuture<Booking> prepared = new CompletableFuture<>();
        CompletableFuture<Integer> firstPid = new CompletableFuture<>();
        CompletableFuture<Integer> secondPid = new CompletableFuture<>();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        Throwable primaryFailure = null;
        long coordinationDeadline = deadlineAfter(COORDINATION_TIMEOUT);
        try {
            Future<Booking> first = executor.submit(() -> heldBooking(
                    () -> reserveAdmin(firstRequest), firstPid, prepared, releaseFirst, false));
            Booking firstBooking = getBefore(prepared, coordinationDeadline);
            Future<Booking> second = executor.submit(() -> independentBooking(
                    () -> reserveAdmin(secondRequest), secondPid));
            assertThat(getBefore(secondPid, coordinationDeadline))
                    .isNotEqualTo(getBefore(firstPid, coordinationDeadline));
            await().alias("second professional booking completes while the first remains uncommitted")
                    .atMost(remaining(coordinationDeadline))
                    .until(() -> {
                        requirePending(first, "first worker");
                        return second.isDone();
                    });
            Booking secondBooking = getBefore(second, coordinationDeadline);
            // A committed result for B while A still holds its lock proves independent progress.
            requirePending(first, "first worker");
            assertThat(appointments.findById(firstBooking.id())).isEmpty();
            assertThat(appointments.findById(secondBooking.id())).isPresent();
            long completionDeadline = deadlineAfter(COMPLETION_TIMEOUT);
            releaseFirst.countDown();
            assertThat(getBefore(first, completionDeadline)).isEqualTo(firstBooking);
            assertAdminPair(firstBooking, firstRequest, secondBooking, secondRequest);
            assertThat(tokenCount()).isZero();
        } catch (Exception | Error failure) {
            primaryFailure = failure;
            throw failure;
        } finally {
            releaseFirst.countDown();
            shutdown(executor, primaryFailure);
        }
    }

    @Test
    void concurrentAdminBookings_firstRollsBack_secondCommits() throws Exception {
        Race result = contend(() -> reserveAdmin(firstRequest), () -> reserveAdmin(secondRequest), true, false);
        assertThat(appointments.findById(result.first().id())).isEmpty();
        assertSingleAppointment(result.second(), secondCustomerId, AppointmentSource.ADMIN, startsAt,
                AppointmentStatus.CONFIRMED);
        assertThat(tokenCount()).isZero();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void concurrentPublicBookings_sameStaffAndStart_onlyWinnerAndTokenPersist(boolean manualConfirmation) throws Exception {
        preparePublicBooking(manualConfirmation);
        var first = publicRequest(publicFirstEmail, "333333333", startsAt);
        var second = publicRequest(publicSecondEmail, "444444444", startsAt);
        Race result = contend(() -> reservePublic(first), () -> reservePublic(second), false, true);
        assertPublicWinner(result.first(), manualConfirmation ? AppointmentStatus.PENDING : AppointmentStatus.CONFIRMED);
        assertThat(customerCount(publicSecondEmail)).isZero();
        assertThat(customers.findAllByBusinessId(businessId)).hasSize(3);
    }

    @Test
    void concurrentPublicBookings_partialOverlap_onlyWinnerAndTokenPersist() throws Exception {
        preparePublicBooking(false);
        var first = publicRequest(publicFirstEmail, "333333333", startsAt);
        var second = publicRequest(publicSecondEmail, "444444444", startsAt.plusMinutes(15));
        Race result = contend(() -> reservePublic(first), () -> reservePublic(second), false, true);
        assertPublicWinner(result.first(), AppointmentStatus.CONFIRMED);
        assertThat(customerCount(publicSecondEmail)).isZero();
        assertThat(customers.findAllByBusinessId(businessId)).hasSize(3);
    }

    @ParameterizedTest
    @CsvSource({"false,15,0,0", "false,15,0,15", "true,15,0,0", "true,15,15,0",
            "false,30,15,0", "true,30,15,0"})
    void concurrentMixedBookings_shareStaffLockAndOnlyFirstCommits(boolean publicFirst, int interval,
            int adminOffset, int publicOffset) throws Exception {
        setPublicInterval(interval);
        var adminStart = startsAt.plusMinutes(adminOffset);
        var adminRequest = adminRequest(firstCustomerId, staffMemberId, adminStart);
        var publicRequest = publicRequest(publicFirstEmail, "333333333", startsAt.plusMinutes(publicOffset));
        Supplier<Booking> first = publicFirst ? () -> reservePublic(publicRequest) : () -> reserveAdmin(adminRequest);
        Supplier<Booking> second = publicFirst ? () -> reserveAdmin(adminRequest) : () -> reservePublic(publicRequest);
        Race result = contend(first, second, false, true);
        if (publicFirst) {
            assertPublicWinner(result.first(), AppointmentStatus.CONFIRMED);
            assertThat(customers.findAllByBusinessId(businessId)).hasSize(3);
        } else {
            assertSingleAppointment(result.first(), firstCustomerId, AppointmentSource.ADMIN, adminStart,
                    AppointmentStatus.CONFIRMED);
            assertThat(tokenCount()).isZero();
            assertThat(customerCount(publicFirstEmail)).isZero();
            assertThat(customers.findAllByBusinessId(businessId)).hasSize(2);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void publicBooking_tokenPersistenceFailure_rollsBackAppointmentCustomerAndToken(boolean restoreArchived) {
        preparePublicBooking(false);
        String email = publicFirstEmail;
        String phone = "333333333";
        LocalDateTime originalUpdatedAt = LocalDateTime.now(BUSINESS_ZONE).minusDays(1).withNano(0);
        if (restoreArchived) {
            Customer archived = customers.findById(firstCustomerId).orElseThrow();
            email = archived.getEmail();
            phone = archived.getPhoneNumber();
            newTransaction().executeWithoutResult(status -> {
                Customer customer = customers.findById(firstCustomerId).orElseThrow();
                customer.setStatus(CustomerStatus.INACTIVE);
                customer.setUpdatedAt(originalUpdatedAt);
                customers.saveAndFlush(customer);
            });
        }
        var request = publicRequest(email, phone, startsAt);
        AtomicLong attemptedAppointmentId = new AtomicLong();
        AtomicLong attemptedTokenId = new AtomicLong();
        AtomicLong attemptedCustomerId = new AtomicLong();

        // Only this failure test intercepts save, delegating to the real saveAndFlush before injecting failure.
        doAnswer(invocation -> {
            AppointmentPublicToken saved = tokens.saveAndFlush(invocation.getArgument(0));
            entityManager.flush();
            attemptedAppointmentId.set(saved.getAppointmentId());
            attemptedTokenId.set(saved.getId());
            Appointment appointment = appointments.findById(saved.getAppointmentId()).orElseThrow();
            attemptedCustomerId.set(appointment.getCustomerId());
            assertThat(customers.findById(appointment.getCustomerId()).orElseThrow().getStatus())
                    .isEqualTo(CustomerStatus.ACTIVE);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM appointment_public_tokens WHERE id = ?",
                    Long.class, saved.getId())).isEqualTo(1L);
            // A real duplicate-hash INSERT fails in PostgreSQL, after all three entities reached the DB.
            jdbc.update("""
                    INSERT INTO appointment_public_tokens
                        (appointment_id, token_hash, type, expires_at, used_at, created_at)
                    SELECT appointment_id, token_hash, type, expires_at, used_at, created_at
                    FROM appointment_public_tokens WHERE id = ?
                    """, saved.getId());
            throw new AssertionError("The duplicate token hash must be rejected by PostgreSQL");
        }).when(tokens).save(any(AppointmentPublicToken.class));

        assertThatThrownBy(() -> booking.createPublicAppointment(businessSlug, request))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().isInstanceOf(java.sql.SQLException.class)
                .satisfies(cause -> assertThat(((java.sql.SQLException) cause).getSQLState()).isEqualTo("23505"));
        assertThat(attemptedAppointmentId.get()).isPositive();
        assertThat(attemptedTokenId.get()).isPositive();
        assertThat(persistedAppointments()).isEmpty();
        assertThat(appointments.findById(attemptedAppointmentId.get())).isEmpty();
        assertThat(tokens.findById(attemptedTokenId.get())).isEmpty();
        assertThat(tokenCount()).isZero();
        assertThat(customers.findAllByBusinessId(businessId)).hasSize(2);
        if (restoreArchived) {
            Customer restored = customers.findById(firstCustomerId).orElseThrow();
            assertThat(attemptedCustomerId.get()).isEqualTo(firstCustomerId);
            assertThat(restored.getStatus()).isEqualTo(CustomerStatus.INACTIVE);
            assertThat(restored.getUpdatedAt()).isEqualTo(originalUpdatedAt);
        } else {
            assertThat(customers.findById(attemptedCustomerId.get())).isEmpty();
            assertThat(customerCount(publicFirstEmail)).isZero();
        }
    }

    private Race contend(Supplier<Booking> firstOperation, Supplier<Booking> secondOperation,
                         boolean rollbackFirst, boolean secondConflicts) throws Exception {
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CompletableFuture<Booking> prepared = new CompletableFuture<>();
        CompletableFuture<Integer> firstPid = new CompletableFuture<>();
        CompletableFuture<Integer> secondPid = new CompletableFuture<>();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        Throwable primaryFailure = null;
        // Preparation, PID publication and lock observation share this single deadline.
        long coordinationDeadline = deadlineAfter(COORDINATION_TIMEOUT);
        try {
            Future<Booking> first = executor.submit(() -> heldBooking(
                    firstOperation, firstPid, prepared, releaseFirst, rollbackFirst));
            Booking attemptedFirst = getBefore(prepared, coordinationDeadline);
            Future<Booking> second = executor.submit(() -> independentBooking(secondOperation, secondPid));
            int holder = getBefore(firstPid, coordinationDeadline);
            int waiter = getBefore(secondPid, coordinationDeadline);
            assertThat(waiter).isNotEqualTo(holder);
            await().alias("second PostgreSQL backend waiting for the first professional lock")
                    .atMost(remaining(coordinationDeadline))
                    .until(() -> {
                        requirePending(first, "first worker");
                        requirePending(second, "second worker");
                        return isWaitingForStaffLock(waiter, holder);
                    });
            requirePending(first, "first worker");
            requirePending(second, "second worker");
            // Observer uses a third connection: the first INSERT is not committed yet.
            assertThat(appointments.findById(attemptedFirst.id())).isEmpty();
            // Both transaction outcomes share a second, bounded completion deadline.
            long completionDeadline = deadlineAfter(COMPLETION_TIMEOUT);
            releaseFirst.countDown();
            Booking firstResult = getBefore(first, completionDeadline);
            Booking secondResult = null;
            if (secondConflicts) {
                assertThatThrownBy(() -> getBefore(second, completionDeadline))
                        .isInstanceOf(ExecutionException.class)
                        .hasCauseExactlyInstanceOf(AppointmentOverlapException.class);
            } else {
                secondResult = getBefore(second, completionDeadline);
            }
            return new Race(firstResult, secondResult);
        } catch (Exception | Error failure) {
            primaryFailure = failure;
            throw failure;
        } finally {
            releaseFirst.countDown();
            shutdown(executor, primaryFailure);
        }
    }

    private Booking heldBooking(Supplier<Booking> operation, CompletableFuture<Integer> pid,
                                CompletableFuture<Booking> prepared, CountDownLatch release, boolean rollback) {
        try {
            return newTransaction().execute(status -> {
                configureWorker();
                pid.complete(currentBackendPid());
                Booking result = operation.get();
                entityManager.flush();
                prepared.complete(result);
                awaitRelease(release);
                if (rollback) status.setRollbackOnly();
                return result;
            });
        } catch (RuntimeException | Error failure) {
            pid.completeExceptionally(failure);
            prepared.completeExceptionally(failure);
            throw failure;
        }
    }

    private Booking independentBooking(Supplier<Booking> operation, CompletableFuture<Integer> pid) {
        try {
            return newTransaction().execute(status -> {
                configureWorker();
                pid.complete(currentBackendPid());
                return operation.get();
            });
        } catch (RuntimeException | Error failure) {
            pid.completeExceptionally(failure);
            throw failure;
        }
    }

    private TransactionTemplate newTransaction() {
        var template = new TransactionTemplate(transactions);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }

    private void configureWorker() {
        // Assert the effective environment instead of silently changing its isolation level.
        assertThat(jdbc.queryForObject("SHOW transaction_isolation", String.class)).isEqualTo("read committed");
        jdbc.execute("SET LOCAL lock_timeout = '" + LOCK_TIMEOUT.toMillis() + "ms'");
        jdbc.execute("SET LOCAL statement_timeout = '" + STATEMENT_TIMEOUT.toMillis() + "ms'");
    }

    private static void awaitRelease(CountDownLatch latch) {
        try {
            if (!latch.await(WORKER_GUARD_TIMEOUT.toNanos(), TimeUnit.NANOSECONDS)) {
                throw new AssertionError("Timed out waiting for permission to finish the first transaction");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Worker interrupted", interrupted);
        }
    }

    private static long deadlineAfter(Duration timeout) {
        return System.nanoTime() + timeout.toNanos();
    }

    private static Duration remaining(long deadline) throws TimeoutException {
        long nanos = deadline - System.nanoTime();
        if (nanos <= 0) throw new TimeoutException("The shared test phase deadline expired");
        return Duration.ofNanos(nanos);
    }

    private static <T> T getBefore(Future<T> future, long deadline) throws Exception {
        return future.get(remaining(deadline).toNanos(), TimeUnit.NANOSECONDS);
    }

    private static void requirePending(Future<?> future, String worker) throws Exception {
        if (future.isDone()) {
            // get preserves the real worker exception instead of reporting a lock-observation timeout.
            future.get(0, TimeUnit.NANOSECONDS);
            throw new AssertionError(worker + " completed before the coordinator released the first transaction");
        }
    }

    private static void shutdown(ExecutorService executor, Throwable primaryFailure) throws Exception {
        // Clear an existing interrupt only during bounded cleanup, and restore it afterwards.
        boolean interrupted = Thread.interrupted() || primaryFailure instanceof InterruptedException;
        Throwable cleanupFailure = null;
        long deadline = deadlineAfter(CLEANUP_TIMEOUT);
        try {
            executor.shutdownNow();
            while (!executor.isTerminated()) {
                try {
                    assertThat(executor.awaitTermination(remaining(deadline).toNanos(), TimeUnit.NANOSECONDS))
                            .as("workers must terminate and release their transactions").isTrue();
                } catch (InterruptedException failure) {
                    interrupted = true;
                    if (cleanupFailure == null) cleanupFailure = failure;
                    else cleanupFailure.addSuppressed(failure);
                    // Still wait for worker termination, bounded by the original cleanup deadline.
                }
            }
        } catch (Exception | Error failure) {
            if (cleanupFailure == null) cleanupFailure = failure;
            else cleanupFailure.addSuppressed(failure);
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
        if (cleanupFailure != null) {
            if (primaryFailure != null) primaryFailure.addSuppressed(cleanupFailure);
            else if (cleanupFailure instanceof Exception failure) throw failure;
            else throw (Error) cleanupFailure;
        }
    }

    int currentBackendPid() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Query the backend PID inside the worker transaction");
        }
        return jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
    }

    boolean isWaitingForStaffLock(int waitingPid, int blockingPid) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Observe locks outside worker transactions, using a separate connection");
        }
        if (waitingPid <= 0 || blockingPid <= 0 || waitingPid == blockingPid) {
            throw new IllegalArgumentException("Lock observation requires two distinct, positive backend PIDs");
        }
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM pg_stat_activity activity
                    WHERE activity.pid = ?
                      AND activity.datname = current_database()
                      AND activity.wait_event_type = 'Lock'
                      AND ? = ANY (pg_blocking_pids(activity.pid))
                      AND activity.query ILIKE '%staff_members%'
                )
                """, Boolean.class, waitingPid, blockingPid));
    }

    private List<Appointment> persistedAppointments() {
        return appointments.findAllByBusinessId(businessId);
    }

    private long customerCount(String email) {
        return jdbc.queryForObject("SELECT count(*) FROM customers WHERE business_id = ? AND email = ?",
                Long.class, businessId, email);
    }

    private long tokenCount() {
        return jdbc.queryForObject("""
                SELECT count(*) FROM appointment_public_tokens token
                JOIN appointments appointment ON appointment.id = token.appointment_id
                WHERE appointment.business_id = ?
                """, Long.class, businessId);
    }

    private void assertAdminPair(Booking first, AppointmentRequestDto firstExpected,
                                 Booking second, AppointmentRequestDto secondExpected) {
        assertThat(first.id()).isNotNull().isNotEqualTo(second.id());
        assertThat(second.id()).isNotNull();
        List<Appointment> saved = persistedAppointments();
        assertThat(saved).hasSize(2);
        assertThat(saved).extracting(Appointment::getId).containsExactlyInAnyOrder(first.id(), second.id());
        assertAdminAppointment(appointments.findById(first.id()).orElseThrow(), first, firstExpected);
        assertAdminAppointment(appointments.findById(second.id()).orElseThrow(), second, secondExpected);
    }

    private void assertAdminAppointment(Appointment saved, Booking result, AppointmentRequestDto expected) {
        assertThat(saved.getId()).isEqualTo(result.id());
        assertThat(saved.getBusinessId()).isEqualTo(businessId);
        assertThat(saved.getStaffMemberId()).isEqualTo(expected.getStaffMemberId());
        assertThat(saved.getCustomerId()).isEqualTo(expected.getCustomerId());
        assertThat(saved.getServiceOfferingId()).isEqualTo(expected.getServiceOfferingId());
        assertThat(saved.getStartsAt()).isEqualTo(expected.getStartsAt().toLocalDateTime());
        assertThat(saved.getEndsAt()).isEqualTo(expected.getStartsAt().toLocalDateTime().plusMinutes(DURATION_MINUTES));
        assertThat(saved.getDurationMinutes()).isEqualTo(DURATION_MINUTES);
        assertThat(saved.getPriceCents()).isEqualTo(PRICE_CENTS);
        assertThat(saved.getStatus()).isEqualTo(expected.getStatus());
        assertThat(saved.getSource()).isEqualTo(AppointmentSource.ADMIN);
    }

    private void assertSingleAppointment(Booking winner, Long customerId, AppointmentSource source,
                                         LocalDateTime start, AppointmentStatus status) {
        assertThat(persistedAppointments()).singleElement().satisfies(saved -> {
            assertThat(saved.getId()).isEqualTo(winner.id());
            assertThat(saved.getCustomerId()).isEqualTo(customerId);
            assertThat(saved.getStaffMemberId()).isEqualTo(staffMemberId);
            assertThat(saved.getServiceOfferingId()).isEqualTo(serviceOfferingId);
            assertThat(saved.getSource()).isEqualTo(source);
            assertThat(saved.getStatus()).isEqualTo(status);
            assertThat(saved.getStartsAt()).isEqualTo(start);
            assertThat(saved.getEndsAt()).isEqualTo(start.plusMinutes(DURATION_MINUTES));
            assertThat(saved.getDurationMinutes()).isEqualTo(DURATION_MINUTES);
        });
    }

    private void assertPublicWinner(Booking winner, AppointmentStatus status) {
        assertThat(winner.cancelToken()).isNotBlank();
        Customer customer = customers.findByBusinessIdAndEmailIgnoreCase(businessId, publicFirstEmail).orElseThrow();
        assertSingleAppointment(winner, customer.getId(), AppointmentSource.PUBLIC_BOOKING, startsAt, status);
        assertThat(tokenCount()).isEqualTo(1);
        AppointmentPublicToken token = tokens.findByTokenHashAndType(
                tokenHasher.hash(winner.cancelToken()), AppointmentPublicTokenType.CANCEL).orElseThrow();
        assertThat(token.getAppointmentId()).isEqualTo(winner.id());
        assertThat(token.getExpiresAt()).isEqualTo(startsAt);
        assertThat(token.getUsedAt()).isNull();
        assertThat(token.getTokenHash()).isNotEqualTo(winner.cancelToken());
    }

    private record Booking(Long id, String cancelToken) {}
    private record Race(Booking first, Booking second) {}
}
