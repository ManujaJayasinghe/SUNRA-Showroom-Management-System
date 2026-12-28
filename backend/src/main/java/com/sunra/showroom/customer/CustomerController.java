package com.sunra.showroom.customer;

import com.sunra.showroom.common.exception.ApiError;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.dao.DuplicateKeyException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.springframework.security.access.prepost.PreAuthorize;

import org.springframework.web.bind.annotation.*;

import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.List;


@RestController
@RequestMapping("/api/customers")
@PreAuthorize("hasAnyRole('ADMIN','SALES')")
@RequiredArgsConstructor
public class CustomerController {

    private final CustomerService service;


    // 01. Get All Customers

    @GetMapping
    public List<CustomerDto> list(

        @RequestParam(defaultValue = "false")
        boolean includeInactive

    ) {

        return service.list(includeInactive);

    }


    // 02. Search Customers

    @GetMapping("/search")
    public List<CustomerDto> search(

        @RequestParam(defaultValue = "")
        String keyword

    ) {

        return service.search(keyword);

    }


    // 03. Get Customer by ID

    @GetMapping("/{id}")
    public CustomerDto get(

        @PathVariable long id

    ) {

        return service.get(id);

    }


    // 04. Register Customer

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CustomerDto create(

        @Valid @RequestBody CustomerRequest request

    ) {

        return service.create(request);

    }


    // 05. Update Customer

    @PutMapping("/{id}")
    public CustomerDto update(

        @PathVariable long id,

        @Valid @RequestBody CustomerRequest request

    ) {

        return service.update(id, request);

    }


    // 06. Deactivate Customer

    @PatchMapping("/{id}/deactivate")
    public CustomerDto deactivate(

        @PathVariable long id

    ) {

        return service.deactivate(id);

    }


    // 07. Reactivate Customer

    @PatchMapping("/{id}/activate")
    public CustomerDto activate(

        @PathVariable long id

    ) {

        return service.activate(id);

    }


    // 08. Customer Purchase History

    @GetMapping("/{id}/history")
    public List<PurchaseHistoryDto> history(

        @PathVariable long id

    ) {

        return service.history(id);

    }


    // 09. Handle Customer Not Found

    @ExceptionHandler(CustomerNotFoundException.class)
    public ResponseEntity<ApiError> notFound(

        CustomerNotFoundException ex

    ) {

        return ResponseEntity
            .status(HttpStatus.NOT_FOUND)
            .body(ApiError.of(
                404,
                "Not found",
                ex.getMessage()
            ));

    }


    // 10. Handle Duplicate NIC or Phone

    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<ApiError> duplicate() {

        return ResponseEntity
            .status(HttpStatus.CONFLICT)
            .body(ApiError.of(
                409,
                "Conflict",
                "NIC or phone already belongs to a customer"
            ));

    }


    // 11. Handle Invalid Customer ID

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> invalidId(

        MethodArgumentTypeMismatchException ex

    ) {

        return ResponseEntity
            .badRequest()
            .body(ApiError.of(
                400,
                "Bad request",
                "Invalid value for " + ex.getName()
            ));

    }

}