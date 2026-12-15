package com.turnero.api.controller;

import com.turnero.api.auth.AdminAuthInterceptor;
import com.turnero.api.dto.AdminAvailabilityResponse;
import com.turnero.api.service.AdminAvailabilityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AvailabilityController.class)
public class AvailabilityControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AdminAvailabilityService availabilityService;
    @MockitoBean
    private AdminAuthInterceptor adminAuthInterceptor;

    private static final String ZONE = "America/Argentina/Buenos_Aires";
    private static final AdminAvailabilityResponse.Slot SLOT = new AdminAvailabilityResponse.Slot(
            OffsetDateTime.parse("2024-06-10T09:00:00-03:00"),
            OffsetDateTime.parse("2024-06-10T09:30:00-03:00"), true);
    private static final String BASE_URL = "/api/v1/availability/slots";

    @BeforeEach
    void allowAdminRequests() throws Exception {
        given(adminAuthInterceptor.preHandle(any(), any(), any())).willReturn(true);
    }

    @Test
    void getAvailableSlots_withDate_shouldReturn200AndEnvelope() throws Exception {
        // Given
        LocalDate date = LocalDate.of(2024, 6, 10);
        Long serviceOfferingId = 1L;
        Long staffMemberId = 2L;

        given(availabilityService.find(date, null, null, serviceOfferingId, staffMemberId, null))
                .willReturn(new AdminAvailabilityResponse.Daily(date, serviceOfferingId, staffMemberId, ZONE, List.of(SLOT)));

        // When + Then
        mockMvc.perform(get(BASE_URL).param("date", "2024-06-10")
                        .param("service_offering_id", "1")
                        .param("staff_member_id", "2"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.date").value("2024-06-10"))
                .andExpect(jsonPath("$.timezone").value(ZONE))
                .andExpect(jsonPath("$.service_offering_id").value(1))
                .andExpect(jsonPath("$.staff_member_id").value(2))
                .andExpect(jsonPath("$.slots.length()").value(1))
                .andExpect(jsonPath("$.slots[0].starts_at").value("2024-06-10T09:00:00-03:00"))
                .andExpect(jsonPath("$.slots[0].ends_at").value("2024-06-10T09:30:00-03:00"))
                .andExpect(jsonPath("$.slots[0].available").value(true));

        then(availabilityService).should().find(date, null, null, serviceOfferingId, staffMemberId, null);
    }

    @Test
    void getAvailableSlots_withFromAndTo_shouldReturn200AndEnvelope() throws Exception {
        // Given
        LocalDate from = LocalDate.of(2024, 6, 10);
        LocalDate to = LocalDate.of(2024, 6, 11);
        Long serviceOfferingId = 1L;
        Long staffMemberId = 2L;
        Long excludeAppointmentId = 10L;

        given(availabilityService.find(null, from, to, serviceOfferingId, staffMemberId, excludeAppointmentId))
                .willReturn(new AdminAvailabilityResponse.Range(from, to, serviceOfferingId, staffMemberId, ZONE,
                        List.of(new AdminAvailabilityResponse.Day(from, List.of(SLOT)),
                                new AdminAvailabilityResponse.Day(to, List.of()))));

        // When + Then
        mockMvc.perform(get(BASE_URL)
                        .param("from", "2024-06-10")
                        .param("to", "2024-06-11")
                        .param("service_offering_id", "1")
                        .param("staff_member_id", "2")
                        .param("exclude_appointment_id", "10"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.from").value("2024-06-10"))
                .andExpect(jsonPath("$.to").value("2024-06-11"))
                .andExpect(jsonPath("$.days[0].slots[0].starts_at").value("2024-06-10T09:00:00-03:00"))
                .andExpect(jsonPath("$.days[1].date").value("2024-06-11"))
                .andExpect(jsonPath("$.days[1].slots").isEmpty());

        then(availabilityService).should().find(null, from, to, serviceOfferingId, staffMemberId, excludeAppointmentId);
    }

    @Test
    void getAvailableSlots_withDateAndRange_shouldReturn400() throws Exception {
        // When + Then
        mockMvc.perform(get(BASE_URL)
                        .param("date", "2024-06-10")
                        .param("from", "2024-06-10")
                        .param("to", "2024-06-11")
                        .param("service_offering_id", "1")
                        .param("staff_member_id", "2"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message")
                        .value("date cannot be combined with from or to"))
                .andExpect(jsonPath("$.path").value(BASE_URL))
                .andExpect(jsonPath("$.timestamp").exists());

        then(availabilityService).shouldHaveNoInteractions();
    }

    @Test
    void getAvailableSlots_withoutDateOrRange_shouldReturn400() throws Exception {
        // When + Then
        mockMvc.perform(get(BASE_URL)
                        .param("service_offering_id", "1")
                        .param("staff_member_id", "2"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message")
                        .value("Provide date or both from and to"))
                .andExpect(jsonPath("$.path").value(BASE_URL))
                .andExpect(jsonPath("$.timestamp").exists());

        then(availabilityService).shouldHaveNoInteractions();
    }
}
