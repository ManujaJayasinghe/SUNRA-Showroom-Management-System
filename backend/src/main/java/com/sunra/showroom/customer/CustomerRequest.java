package com.sunra.showroom.customer;

import jakarta.validation.constraints.*;

public record CustomerRequest(

    @NotBlank
    @Pattern(
        regexp = "([0-9]{9}[VvXx]|[0-9]{12})",
        message = "Enter a valid old or new NIC"
    )
    String nic,

    @NotBlank
    @Size(max = 50)
    String firstName,

    @NotBlank
    @Size(max = 50)
    String lastName,

    @NotBlank
    @Pattern(
        regexp = "0[0-9]{9}",
        message = "Phone must have 10 digits starting with 0"
    )
    String phone,

    @Email
    @Size(max = 100)
    String email,

    @Size(max = 255)
    String address,

    @Size(max = 50)
    String city

) {}