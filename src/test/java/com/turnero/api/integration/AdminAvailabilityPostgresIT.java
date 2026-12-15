package com.turnero.api.integration;

import com.turnero.api.config.SessionProperties;
import com.turnero.api.repository.UserRepository;
import com.turnero.api.service.SessionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
@Transactional
class AdminAvailabilityPostgresIT {
    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.PostgreSQLDialect");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.enabled", () -> "true");
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository users;
    @Autowired SessionService sessions;
    @Autowired SessionProperties sessionProperties;

    @Test
    void rendersScopedRangeAndRestoresTheExcludedAppointmentSlot() throws Exception {
        long business = business("availability-owner");
        long otherBusiness = business("availability-other");
        var cookie = new AdminAuthTestHelper(users, sessions, sessionProperties).ownerSessionCookie(business);
        long service = id("""
                INSERT INTO service_offerings(business_id,name,status,duration_minutes,price_cents,created_at,updated_at)
                VALUES (?, 'Corte','ACTIVE',30,1000,now(),now()) RETURNING id
                """, business);
        long staff = staff(business);
        long otherStaff = staff(otherBusiness);
        long customer = id("""
                INSERT INTO customers(business_id,name,status,public_booking_blocked,created_at,updated_at)
                VALUES (?, 'Cliente','ACTIVE',false,now(),now()) RETURNING id
                """, business);
        jdbc.update("""
                INSERT INTO booking_settings(business_id,public_booking_enabled,requires_customer_login,
                booking_window_days,min_notice_hours,cancellation_notice_hours,slot_interval_minutes,
                manual_confirmation_enabled,whatsapp_reminders_enabled,created_at,updated_at)
                VALUES (?,false,false,30,0,0,30,false,false,now(),now())
                """, business);
        jdbc.update("""
                INSERT INTO business_hours(business_id,day_of_week,opens_at,closes_at,is_closed)
                VALUES (?,'MONDAY','09:00','10:00',false)
                """, business);
        jdbc.update("""
                INSERT INTO staff_working_hours(staff_member_id,day_of_week,starts_at,ends_at,is_available)
                VALUES (?,'MONDAY','09:00','10:00',true)
                """, staff);
        long appointment = id("""
                INSERT INTO appointments(business_id,customer_id,staff_member_id,service_offering_id,
                starts_at,ends_at,duration_minutes,price_cents,status,source,created_at,updated_at)
                VALUES (?,?,?,?,'2026-08-03 09:00','2026-08-03 09:30',30,1000,'PENDING','ADMIN',now(),now())
                RETURNING id
                """, business, customer, staff, service);

        var daily = get("/api/v1/availability/slots").cookie(cookie).param("date", "2026-08-03")
                .param("service_offering_id", Long.toString(service));
        mvc.perform(daily.param("staff_member_id", Long.toString(otherStaff)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/availability/slots").cookie(cookie)
                        .param("from", "2026-08-03").param("to", "2026-08-04")
                        .param("service_offering_id", Long.toString(service))
                        .param("staff_member_id", Long.toString(staff)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timezone").value("America/Argentina/Buenos_Aires"))
                .andExpect(jsonPath("$.days[0].slots.length()").value(1))
                .andExpect(jsonPath("$.days[0].slots[0].starts_at").value("2026-08-03T09:30:00-03:00"))
                .andExpect(jsonPath("$.days[1].slots").isEmpty());
        mvc.perform(get("/api/v1/availability/slots").cookie(cookie).param("date", "2026-08-03")
                        .param("service_offering_id", Long.toString(service))
                        .param("staff_member_id", Long.toString(staff))
                        .param("exclude_appointment_id", Long.toString(appointment)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots.length()").value(2))
                .andExpect(jsonPath("$.slots[0].starts_at").value("2026-08-03T09:00:00-03:00"));
    }

    private long business(String slug) {
        return id("""
                INSERT INTO businesses(name,slug,timezone,status,onboarding_status,created_at,updated_at)
                VALUES ('Studio',?,'America/Argentina/Buenos_Aires','ACTIVE','READY',now(),now()) RETURNING id
                """, slug);
    }

    private long staff(long business) {
        return id("""
                INSERT INTO staff_members(business_id,name,status,created_at,updated_at)
                VALUES (?, 'Profesional','ACTIVE',now(),now()) RETURNING id
                """, business);
    }

    private long id(String sql, Object... params) {
        return jdbc.queryForObject(sql, Long.class, params);
    }
}
