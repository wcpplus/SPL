package org.farm2.service.dto.api;

import lombok.Data;

@Data
public class ApiTicketDto {
    private String ticket;
    private int expiresIn;
    private String userKey;
    private String issuedAt;
}
