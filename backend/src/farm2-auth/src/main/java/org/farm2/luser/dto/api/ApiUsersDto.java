package org.farm2.luser.dto.api;

import lombok.Data;

import java.util.List;

@Data
public class ApiUsersDto {
    private List<ApiUserDto> users;
}
