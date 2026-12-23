package org.farm2.service.dto.api;

import lombok.Data;

@Data
public class ApiRequestDto {
    private String apiUserKey;
    private String apiUserPwd;
    private String secret;
}
