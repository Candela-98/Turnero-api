package com.turnero.api.controller;

import com.turnero.api.dto.AdminAvailabilityResponse;
import com.turnero.api.service.AdminAvailabilityService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;

@Tag(
        name = "Availability",
        description = "Endpoints para consultar disponibilidad de turnos"
)
@RestController
@RequestMapping("/api/v1/availability")
public class AvailabilityController {

    private final AdminAvailabilityService availabilityService;

    public AvailabilityController(AdminAvailabilityService availabilityService) {
        this.availabilityService = availabilityService;
    }

    @Operation(
            summary = "Consultar slots disponibles",
            description = "Inicios administrativos cada 15 minutos desde la apertura efectiva. "
                    + "Usar date para un día o from y to para un rango inclusivo de hasta 31 días en la zona del negocio."
    )
    @ApiResponse(responseCode = "200", description = "Disponibilidad diaria o por rango",
            content = @Content(mediaType = "application/json", schema = @Schema(oneOf = {
                    AdminAvailabilityResponse.Daily.class, AdminAvailabilityResponse.Range.class
            })))
    @ApiResponse(responseCode = "400", description = "Parámetros o rango inválidos")
    @ApiResponse(responseCode = "404", description = "Servicio o profesional inexistente para el negocio")
    @GetMapping("/slots")
    public ResponseEntity<AdminAvailabilityResponse> getAvailableSlots(
            @RequestParam(required = false) LocalDate date,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(name = "service_offering_id") Long serviceOfferingId,
            @RequestParam(name = "staff_member_id") Long staffMemberId,
            @RequestParam(name = "exclude_appointment_id", required = false) Long excludeAppointmentId
    ) {
        validateDateParameters(date, from, to);

        return ResponseEntity.ok(availabilityService.find(
                date, from, to, serviceOfferingId, staffMemberId, excludeAppointmentId));
    }

    private void validateDateParameters(
            LocalDate date,
            LocalDate from,
            LocalDate to
    ) {
        var hasDate = date != null;
        var hasFrom = from != null;
        var hasTo = to != null;

        if (hasDate && (hasFrom || hasTo)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "date cannot be combined with from or to"
            );
        }

        if (!hasDate && (!hasFrom || !hasTo)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Provide date or both from and to"
            );
        }
    }
}
