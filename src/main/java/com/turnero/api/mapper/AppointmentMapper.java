package com.turnero.api.mapper;

import com.turnero.api.dto.AppointmentResponseDto;
import com.turnero.api.model.*;
import org.mapstruct.Mapper;

import java.util.List;


@Mapper(componentModel = "spring")
public interface AppointmentMapper {

    AppointmentResponseDto toResponseDto(Appointment appointment);

    List<AppointmentResponseDto> toResponseDtoList(List<Appointment> appointments);
}
