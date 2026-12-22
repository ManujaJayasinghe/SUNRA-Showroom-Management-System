package com.sunra.showroom.customer;

import java.time.LocalDateTime;

public record CustomerDto(

    long customerId,
    String nic,
    String firstName,
    String lastName,
    String phone,
    String email,
    String address,
    String city,
    boolean isActive,
    LocalDateTime createdAt,
    LocalDateTime updatedAt

) {}