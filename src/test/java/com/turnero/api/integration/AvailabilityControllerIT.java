package com.turnero.api.integration;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.turnero.api.config.SessionProperties;
import com.turnero.api.dto.AdminAvailabilityResponse;
import com.turnero.api.dto.BusinessHoursDayRequestDto;
import com.turnero.api.dto.BusinessHoursReplaceRequestDto;
import com.turnero.api.model.*;
import com.turnero.api.model.enums.AppointmentStatus;
import com.turnero.api.model.enums.DayOfWeek;
import com.turnero.api.repository.*;
import com.turnero.api.service.SessionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.AssertionsForInterfaceTypes.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
public class AvailabilityControllerIT {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    AppointmentRepository appointmentRepository;

    @Autowired
    ServOfferingRepository servOfferingRepository;

    @Autowired
    StaffMemberRepository staffMemberRepository;

    @Autowired
    BusinessHoursRepository businessHoursRepository;

    @Autowired
    StaffWorkingHoursRepository staffWorkingHoursRepository;

    @Autowired
    BookingSettingsRepository bookingSettingsRepository;

    @Autowired
    BusinessRepository businessRepository;

    @Autowired
    UserRepository userRepository;

    @Autowired
    SessionService sessionService;

    @Autowired
    SessionProperties sessionProperties;

    @Autowired
    WebApplicationContext webApplicationContext;

    private static final String BASE_URL = "/api/v1/availability/slots";

    private static final String ZONE = "America/Argentina/Buenos_Aires";
    private Long businessId;

    @BeforeEach
    void setUpAdminAuth() {
        businessId = businessRepository.save(Business.builder()
                .name("Availability Studio").slug("availability-studio").timezone(ZONE).build()).getId();
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .defaultRequest(get("/").cookie(adminAuth().ownerSessionCookie(businessId)))
                .build();
    }

    private AdminAuthTestHelper adminAuth() {
        return new AdminAuthTestHelper(userRepository, sessionService, sessionProperties);
    }

    private List<AdminAvailabilityResponse.Slot> dailySlots(String json) throws Exception {
        return objectMapper.readerFor(AdminAvailabilityResponse.Daily.class)
                .without(DeserializationFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
                .<AdminAvailabilityResponse.Daily>readValue(json).slots();
    }

    //region Helper Methods
    private ServiceOffering getServiceOfferingEntity(){
        return ServiceOffering.builder()
                .businessId(businessId)
                .name("Corte")
                .durationMinutes(30)
                .priceCents(15000)
                .build();
    }

    private StaffMember getStaffMemberEntity() {
        return StaffMember.builder()
                .businessId(businessId)
                .name("Maria Gomez")
                .specialty("Corte")
                .build();
    }

    private BookingSettings getBookingSettingsEntity() {
        return BookingSettings.builder()
                .businessId(businessId)
                .publicBookingEnabled(true)
                .requiresCustomerLogin(false)
                .bookingWindowDays(30)
                .minNoticeHours(0)
                .cancellationNoticeHours(0)
                .slotIntervalMinutes(30)
                .manualConfirmationEnabled(false)
                .whatsappRemindersEnabled(false)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
    }

    private BusinessHours getBusinessHoursEntity(LocalDate date) {
        return BusinessHours.builder()
                .businessId(businessId)
                .dayOfWeek(DayOfWeek.valueOf(date.getDayOfWeek().name()))
                .opensAt(LocalTime.of(9, 0))
                .closesAt(LocalTime.of(10, 0))
                .isClosed(false)
                .build();
    }

    private StaffWorkingHours getStaffWorkingHoursEntity(Long staffMemberId, LocalDate date) {
        return StaffWorkingHours.builder()
                .staffMemberId(staffMemberId)
                .dayOfWeek(DayOfWeek.valueOf(date.getDayOfWeek().name()))
                .startsAt(LocalTime.of(9, 0))
                .endsAt(LocalTime.of(10, 0))
                .isAvailable(true)
                .build();
    }

    //endregion

    @Test
    void getAvailableSlots_whenBusinessAndStaffAreOpen_returns200AndSlots() throws Exception {
        // Given
        LocalDate date = LocalDate.of(2026, 8, 3);
        ServiceOffering serviceOffering = servOfferingRepository.save(getServiceOfferingEntity());
        StaffMember staffMember = staffMemberRepository.save(getStaffMemberEntity());
        bookingSettingsRepository.save(getBookingSettingsEntity());
        businessHoursRepository.save(getBusinessHoursEntity(date));
        staffWorkingHoursRepository.save(getStaffWorkingHoursEntity(staffMember.getId(), date));

        // When
        MvcResult result = mockMvc.perform(get(BASE_URL)
                        .param("date", date.toString())
                        .param("service_offering_id", serviceOffering.getId().toString())
                        .param("staff_member_id", staffMember.getId().toString())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn();

        // Then
        String json = result.getResponse().getContentAsString();

        List<AdminAvailabilityResponse.Slot> response = dailySlots(json);

        assertThat(response).hasSize(3);
        assertThat(response.get(0).startsAt().toLocalDateTime()).isEqualTo(LocalDateTime.of(date, LocalTime.of(9, 0)));
        assertThat(response.get(0).endsAt().toLocalDateTime()).isEqualTo(LocalDateTime.of(date, LocalTime.of(9, 30)));
        assertThat(response.get(0).available()).isTrue();
        assertThat(response.get(1).startsAt().toLocalDateTime()).isEqualTo(date.atTime(9, 15));
        assertThat(response.get(1).endsAt().toLocalDateTime()).isEqualTo(date.atTime(9, 45));
        assertThat(response.get(2).startsAt().toLocalDateTime()).isEqualTo(LocalDateTime.of(date, LocalTime.of(9, 30)));
        assertThat(response.get(2).endsAt().toLocalDateTime()).isEqualTo(LocalDateTime.of(date, LocalTime.of(10, 0)));
        assertThat(response.get(2).available()).isTrue();
    }

    @Test
    void getAvailableSlots_whenBusinessIsClosed_returnsEmptyList() throws Exception{
        // Given
        BusinessHours closedBusinessHours = BusinessHours.builder()
                .businessId(businessId)
                .dayOfWeek(DayOfWeek.MONDAY)
                .isClosed(true)
                .build();

        ServiceOffering serviceOffering = servOfferingRepository.save(getServiceOfferingEntity());
        StaffMember staffMember = staffMemberRepository.save(getStaffMemberEntity());
        bookingSettingsRepository.save(getBookingSettingsEntity());
        staffWorkingHoursRepository.save(getStaffWorkingHoursEntity(staffMember.getId(), LocalDate.of(2026, 8, 3)));
        businessHoursRepository.save(closedBusinessHours);

        // When
        MvcResult result = mockMvc.perform(get(BASE_URL)
                        .param("date", "2026-08-03")
                        .param("service_offering_id", serviceOffering.getId().toString())
                        .param("staff_member_id", staffMember.getId().toString())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn();

        // Then
        String json = result.getResponse().getContentAsString();
        List<AdminAvailabilityResponse.Slot> response = dailySlots(json);
        assertThat(response).isEmpty();
    }

    @Test
    void getAvailableSlots_afterBusinessHoursAreReplaced_usesTheUpdatedWeek() throws Exception {
        LocalDate date = LocalDate.of(2026, 8, 3);
        ServiceOffering serviceOffering = servOfferingRepository.save(getServiceOfferingEntity());
        StaffMember staffMember = staffMemberRepository.save(getStaffMemberEntity());
        bookingSettingsRepository.save(getBookingSettingsEntity());
        businessHoursRepository.save(getBusinessHoursEntity(date));
        staffWorkingHoursRepository.save(getStaffWorkingHoursEntity(staffMember.getId(), date));

        mockMvc.perform(get(BASE_URL)
                        .param("date", date.toString())
                        .param("service_offering_id", serviceOffering.getId().toString())
                        .param("staff_member_id", staffMember.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots.length()").value(3));

        mockMvc.perform(put("/api/v1/business-hours")
                        .contentType(MediaType.APPLICATION_JSON)
                        .cookie(adminAuth().ownerSessionCookie(businessId))
                        .content(objectMapper.writeValueAsString(fullWeekWithMondayClosed())))
                .andExpect(status().isOk());

        mockMvc.perform(get(BASE_URL)
                        .param("date", date.toString())
                        .param("service_offering_id", serviceOffering.getId().toString())
                        .param("staff_member_id", staffMember.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots.length()").value(0));
    }

    @Test
    void rangeIncludesEveryDayInOrderAndSupportsExactly31Days() throws Exception {
        LocalDate from = LocalDate.of(2026, 8, 3);
        var service = servOfferingRepository.save(getServiceOfferingEntity());
        var staff = staffMemberRepository.save(getStaffMemberEntity());
        bookingSettingsRepository.save(getBookingSettingsEntity());
        businessHoursRepository.save(getBusinessHoursEntity(from));
        staffWorkingHoursRepository.save(getStaffWorkingHoursEntity(staff.getId(), from));

        for (int days : List.of(1, 31)) {
            LocalDate to = from.plusDays(days - 1);
            mockMvc.perform(get(BASE_URL)
                            .param("from", from.toString()).param("to", to.toString())
                            .param("service_offering_id", service.getId().toString())
                            .param("staff_member_id", staff.getId().toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.date").doesNotExist())
                    .andExpect(jsonPath("$.timezone").value(ZONE))
                    .andExpect(jsonPath("$.days.length()").value(days))
                    .andExpect(jsonPath("$.days[0].slots[0].starts_at").value("2026-08-03T09:00:00-03:00"))
                    .andExpect(jsonPath("$.days[0].slots[1].starts_at").value("2026-08-03T09:15:00-03:00"))
                    .andExpect(jsonPath("$.days[" + (days - 1) + "].date").value(to.toString()));
        }
    }

    private BusinessHoursReplaceRequestDto fullWeekWithMondayClosed() {
        List<BusinessHoursDayRequestDto> hours = List.of(DayOfWeek.values()).stream().map(day -> {
            BusinessHoursDayRequestDto hour = new BusinessHoursDayRequestDto();
            hour.setDayOfWeek(day);
            boolean closed = day == DayOfWeek.MONDAY;
            hour.setIsClosed(closed);
            if (!closed) {
                hour.setOpensAt(LocalTime.of(9, 0));
                hour.setClosesAt(LocalTime.of(10, 0));
            }
            return hour;
        }).toList();
        BusinessHoursReplaceRequestDto request = new BusinessHoursReplaceRequestDto();
        request.setHours(hours);
        return request;
    }

    @Test
    void getAvailableSlots_whenStaffIsUnavailable_returnsEmptyList() throws Exception{
        // Given
        ServiceOffering serviceOffering = servOfferingRepository.save(getServiceOfferingEntity());
        StaffMember staffMember = staffMemberRepository.save(getStaffMemberEntity());
        bookingSettingsRepository.save(getBookingSettingsEntity());
        businessHoursRepository.save(getBusinessHoursEntity(LocalDate.of(2026, 8, 3)));

        StaffWorkingHours unavailableStaffHours = StaffWorkingHours.builder()
                .staffMemberId(staffMember.getId())
                .dayOfWeek(DayOfWeek.MONDAY)
                .isAvailable(false)
                .build();
        staffWorkingHoursRepository.save(unavailableStaffHours);

        // When
        MvcResult result = mockMvc.perform(get(BASE_URL)
                        .param("date", "2026-08-03")
                        .param("service_offering_id", serviceOffering.getId().toString())
                        .param("staff_member_id", staffMember.getId().toString())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn();

        // Then
        String json = result.getResponse().getContentAsString();
        List<AdminAvailabilityResponse.Slot> response = dailySlots(json);
        assertThat(response).isEmpty();
    }

    @Test
    void getAvailableSlots_whenPendingAppointmentExists_excludesOccupiedSlot() throws Exception{
        // Given
        LocalDate date = LocalDate.of(2026, 8, 3);
        ServiceOffering serviceOffering = servOfferingRepository.save(getServiceOfferingEntity());
        StaffMember staffMember = staffMemberRepository.save(getStaffMemberEntity());
        bookingSettingsRepository.save(getBookingSettingsEntity());
        businessHoursRepository.save(getBusinessHoursEntity(date));
        staffWorkingHoursRepository.save(getStaffWorkingHoursEntity(staffMember.getId(), date));

        Appointment pendingAppointment = Appointment.builder()
                .businessId(businessId)
                .serviceOfferingId(serviceOffering.getId())
                .staffMemberId(staffMember.getId())
                .startsAt(LocalDateTime.of(date, LocalTime.of(9, 0)))
                .endsAt(LocalDateTime.of(date, LocalTime.of(9, 30)))
                .status(AppointmentStatus.PENDING)
                .build();
        appointmentRepository.save(pendingAppointment);

        // When
        MvcResult result = mockMvc.perform(get(BASE_URL)
                        .param("date", date.toString())
                        .param("service_offering_id", serviceOffering.getId().toString())
                        .param("staff_member_id", staffMember.getId().toString())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn();

        // Then
        String json = result.getResponse().getContentAsString();
        List<AdminAvailabilityResponse.Slot> response = dailySlots(json);
        assertThat(response).hasSize(1);
        assertThat(response.get(0).startsAt().toLocalDateTime()).isEqualTo(LocalDateTime.of(date, LocalTime.of(9, 30)));
        assertThat(response.get(0).endsAt().toLocalDateTime()).isEqualTo(LocalDateTime.of(date, LocalTime.of(10, 0)));
    }

    @Test
    void getAvailableSlots_whenConfirmedAppointmentExists_excludesOccupiedSlot() throws Exception{
        // Given
        LocalDate date = LocalDate.of(2026, 8, 3);
        ServiceOffering serviceOffering = servOfferingRepository.save(getServiceOfferingEntity());
        StaffMember staffMember = staffMemberRepository.save(getStaffMemberEntity());
        bookingSettingsRepository.save(getBookingSettingsEntity());
        businessHoursRepository.save(getBusinessHoursEntity(date));
        staffWorkingHoursRepository.save(getStaffWorkingHoursEntity(staffMember.getId(), date));

        Appointment confirmedAppointment = Appointment.builder()
                .businessId(businessId)
                .serviceOfferingId(serviceOffering.getId())
                .staffMemberId(staffMember.getId())
                .startsAt(LocalDateTime.of(date, LocalTime.of(9, 0)))
                .endsAt(LocalDateTime.of(date, LocalTime.of(9, 30)))
                .status(AppointmentStatus.CONFIRMED)
                .build();
        appointmentRepository.save(confirmedAppointment);

        // When
        MvcResult result = mockMvc.perform(get(BASE_URL)
                        .param("date", date.toString())
                        .param("service_offering_id", serviceOffering.getId().toString())
                        .param("staff_member_id", staffMember.getId().toString())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn();

        // Then
        String json = result.getResponse().getContentAsString();
        List<AdminAvailabilityResponse.Slot> response = dailySlots(json);
        assertThat(response).hasSize(1);
        assertThat(response.get(0).startsAt().toLocalDateTime()).isEqualTo(LocalDateTime.of(date, LocalTime.of(9, 30)));
        assertThat(response.get(0).endsAt().toLocalDateTime()).isEqualTo(LocalDateTime.of(date, LocalTime.of(10, 0)));
    }

    @Test
    void getAvailableSlots_whenNonBlockingAppointmentExists_doesNotExcludeSlot() throws Exception{
        // Given
        LocalDate date = LocalDate.of(2026, 8, 3);
        ServiceOffering serviceOffering = servOfferingRepository.save(getServiceOfferingEntity());
        StaffMember staffMember = staffMemberRepository.save(getStaffMemberEntity());
        bookingSettingsRepository.save(getBookingSettingsEntity());
        businessHoursRepository.save(getBusinessHoursEntity(date));
        staffWorkingHoursRepository.save(getStaffWorkingHoursEntity(staffMember.getId(), date));

        Appointment nonBlockingAppointment = Appointment.builder()
                .businessId(businessId)
                .serviceOfferingId(serviceOffering.getId())
                .staffMemberId(staffMember.getId())
                .startsAt(LocalDateTime.of(date, LocalTime.of(9, 0)))
                .endsAt(LocalDateTime.of(date, LocalTime.of(9, 30)))
                .status(AppointmentStatus.CANCELLED)
                .build();
        appointmentRepository.save(nonBlockingAppointment);

        // When
        MvcResult result = mockMvc.perform(get(BASE_URL)
                        .param("date", date.toString())
                        .param("service_offering_id", serviceOffering.getId().toString())
                        .param("staff_member_id", staffMember.getId().toString())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn();

        // Then
        String json = result.getResponse().getContentAsString();
        List<AdminAvailabilityResponse.Slot> response = dailySlots(json);
        assertThat(response).hasSize(3);
    }

    @Test
    void getAvailableSlots_whenCompletedAppointmentExists_doesNotExcludeSlot() throws Exception{
        // Given
        LocalDate date = LocalDate.of(2026, 8, 3);
        ServiceOffering serviceOffering = servOfferingRepository.save(getServiceOfferingEntity());
        StaffMember staffMember = staffMemberRepository.save(getStaffMemberEntity());
        bookingSettingsRepository.save(getBookingSettingsEntity());
        businessHoursRepository.save(getBusinessHoursEntity(date));
        staffWorkingHoursRepository.save(getStaffWorkingHoursEntity(staffMember.getId(), date));

        Appointment completedAppointment = Appointment.builder()
                .businessId(businessId)
                .serviceOfferingId(serviceOffering.getId())
                .staffMemberId(staffMember.getId())
                .startsAt(LocalDateTime.of(date, LocalTime.of(9, 0)))
                .endsAt(LocalDateTime.of(date, LocalTime.of(9, 30)))
                .status(AppointmentStatus.COMPLETED)
                .build();
        appointmentRepository.save(completedAppointment);

        // When
        MvcResult result = mockMvc.perform(get(BASE_URL)
                        .param("date", date.toString())
                        .param("service_offering_id", serviceOffering.getId().toString())
                        .param("staff_member_id", staffMember.getId().toString())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn();

        // Then
        String json = result.getResponse().getContentAsString();
        List<AdminAvailabilityResponse.Slot> response = dailySlots(json);
        assertThat(response).hasSize(3);
    }

    @Test
    void getAvailableSlots_whenNoShowAppointmentExists_doesNotExcludeSlot() throws Exception{
        // Given
        LocalDate date = LocalDate.of(2026, 8, 3);
        ServiceOffering serviceOffering = servOfferingRepository.save(getServiceOfferingEntity());
        StaffMember staffMember = staffMemberRepository.save(getStaffMemberEntity());
        bookingSettingsRepository.save(getBookingSettingsEntity());
        businessHoursRepository.save(getBusinessHoursEntity(date));
        staffWorkingHoursRepository.save(getStaffWorkingHoursEntity(staffMember.getId(), date));

        Appointment noShowAppointment = Appointment.builder()
                .businessId(businessId)
                .serviceOfferingId(serviceOffering.getId())
                .staffMemberId(staffMember.getId())
                .startsAt(LocalDateTime.of(date, LocalTime.of(9, 0)))
                .endsAt(LocalDateTime.of(date, LocalTime.of(9, 30)))
                .status(AppointmentStatus.NO_SHOW)
                .build();
        appointmentRepository.save(noShowAppointment);

        // When
        MvcResult result = mockMvc.perform(get(BASE_URL)
                        .param("date", date.toString())
                        .param("service_offering_id", serviceOffering.getId().toString())
                        .param("staff_member_id", staffMember.getId().toString())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn();

        // Then
        String json = result.getResponse().getContentAsString();
        List<AdminAvailabilityResponse.Slot> response = dailySlots(json);
        assertThat(response).hasSize(3);
    }

    @Test
    void getAvailableSlots_whenRangeExceedsMaximumAllowed_returnsBadRequest() throws Exception{
        // Given
        LocalDate from = LocalDate.of(2026, 8, 3);
        LocalDate to = from.plusDays(31);
        ServiceOffering serviceOffering = servOfferingRepository.save(getServiceOfferingEntity());
        StaffMember staffMember = staffMemberRepository.save(getStaffMemberEntity());

        // When + Then
        mockMvc.perform(get(BASE_URL)
                        .param("from", from.toString())
                        .param("to", to.toString())
                        .param("service_offering_id", serviceOffering.getId().toString())
                        .param("staff_member_id", staffMember.getId().toString())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
    }

    @Test
    void getAvailableSlots_whenExcludeAppointmentIdIsProvided_ignoresCurrentAppointment() throws Exception{
        // Given
        LocalDate date = LocalDate.of(2026, 8, 3);

        ServiceOffering serviceOffering = servOfferingRepository.save(getServiceOfferingEntity());

        StaffMember staffMember = staffMemberRepository.save(getStaffMemberEntity());

        bookingSettingsRepository.save(getBookingSettingsEntity());
        businessHoursRepository.save(getBusinessHoursEntity(date));
        staffWorkingHoursRepository.save(getStaffWorkingHoursEntity(staffMember.getId(), date));

        Appointment pendingAppointment = Appointment.builder()
                .businessId(businessId)
                .serviceOfferingId(serviceOffering.getId())
                .staffMemberId(staffMember.getId())
                .startsAt(LocalDateTime.of(date, LocalTime.of(9, 0)))
                .endsAt(LocalDateTime.of(date, LocalTime.of(9, 30)))
                .status(AppointmentStatus.PENDING)
                .build();

        pendingAppointment =
                appointmentRepository.save(pendingAppointment);

        // When
        MvcResult result = mockMvc.perform(get(BASE_URL)
                        .param("date", date.toString())
                        .param("service_offering_id", serviceOffering.getId().toString())
                        .param("staff_member_id", staffMember.getId().toString())
                        .param("exclude_appointment_id", pendingAppointment.getId().toString())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn();

        // Then
        String json = result.getResponse().getContentAsString();

        List<AdminAvailabilityResponse.Slot> response = dailySlots(json);

        assertThat(response).hasSize(3);
        assertThat(response.get(0).startsAt().toLocalDateTime()).isEqualTo(LocalDateTime.of(date, LocalTime.of(9, 0)));
        assertThat(response.get(2).startsAt().toLocalDateTime()).isEqualTo(LocalDateTime.of(date, LocalTime.of(9, 30)));
    }
}
