
# SUNRA Showroom Management System

## Part 06 - Customer Management Module

**Developer:** Nipuni Navoddya  
**University:** NSBM Green University  
**Module:** CS304.3 - Advanced Database Management Systems  
**Git Branch:** part6/customer-management  
**Implementation Date:** 23 December 2026

---

## 1. Project Overview

The Customer Management Module is designed to manage
customer information within the SUNRA Showroom Management
System.

The module provides customer registration, profile viewing,
searching, updating, soft deletion, and purchase history
retrieval through an integrated web application.

---

## 2. Module Objectives

- Register and manage customer information.
- Prevent duplicate NIC and phone numbers.
- Validate customer information.
- Improve customer search efficiency using database indexes.
- Retrieve customer purchase history.
- Preserve historical customer records through soft deletion.
- Restrict customer information to authorized users.

---

## 3. Technology Stack

| Component | Technology |
|-----------|------------|
| Frontend | React, JavaScript, CSS |
| Backend | Java 21, Spring Boot 3.5.6 |
| Database | MySQL 8.4 |
| Database Migration | Flyway |
| API Communication | REST, Axios, JSON |
| Authentication | Spring Security, JWT |
| Database Environment | Docker |
| API Testing | Postman |
| Automated Testing | JUnit, Mockito, MockMvc |
| Version Control | Git, GitHub |

---

## 4. System Architecture

Customer Browser
        |
React Customer Management Page
        |
Shared Axios API Client
        |
Spring Security / JWT Authentication
        |
CustomerController
        |
CustomerService
        |
JdbcTemplate
        |
MySQL Database

The module follows a layered architecture to separate
presentation, application logic, and database operations.

---

## 5. Database Implementation

### 5.1 Customer Table

The module uses the existing customer table defined
in the shared database schema.

| Column | Data Type | Purpose |
|--------|-----------|---------|
| customer_id | INT UNSIGNED | Primary key |
| nic | VARCHAR(12) | Unique NIC number |
| first_name | VARCHAR(50) | Customer first name |
| last_name | VARCHAR(50) | Customer last name |
| phone | VARCHAR(10) | Unique phone number |
| email | VARCHAR(100) | Email address |
| address | VARCHAR(255) | Customer address |
| city | VARCHAR(50) | Customer city |
| is_active | BOOLEAN | Customer status |
| created_at | DATETIME | Registration timestamp |
| updated_at | DATETIME | Last update timestamp |

### 5.2 Database Migration Files

- V6_1__customer_indexes.sql
- R__06_customer.sql

Flyway is used to manage database migrations.
Existing shared schema migrations were preserved.

---

## 6. Advanced Database Features

### 6.1 UNIQUE Constraints

Existing UNIQUE constraints on NIC and phone numbers
prevent duplicate customer registrations.

### 6.2 CHECK Constraints

The existing REGEXP-based CHECK constraints validate:

- Old NIC format: 9 digits followed by V or X.
- New NIC format: 12 digits.
- Phone number format: 10 digits starting with 0.

### 6.3 Database Indexing

The following indexes were implemented:

- idx_customer_first_name
- idx_customer_last_name

These indexes support efficient prefix-based customer
name searches.

EXPLAIN testing confirmed that MySQL selected the
first-name index for the tested prefix search.

Observed execution plan:

- Access type: range
- Index: idx_customer_first_name
- Estimated rows: 1
- Extra: Using index condition

This verifies index usage, but does not establish
a measured performance improvement.

### 6.4 Stored Procedure

Procedure name: sp_search_customer

The stored procedure retrieves active customers using:

- First name prefix
- Last name prefix
- Exact NIC number
- Exact phone number

It excludes inactive customer records.

### 6.5 Database View

View name: v_customer_purchase_history

The view retrieves completed purchase information
by joining the following tables:

- customer
- sale
- sale_item
- product

Cancelled sales are excluded from purchase history.

### 6.6 Soft Delete

Customer records are not physically deleted.

Instead, the is_active column is updated to FALSE.
This allows customer records and related purchase
history to be preserved.

---

## 7. Backend Implementation

The following Java classes were implemented:

| Java File | Responsibility |
|-----------|----------------|
| CustomerRequest.java | Request data and validation |
| CustomerDto.java | Customer response data |
| PurchaseHistoryDto.java | Purchase history response |
| CustomerNotFoundException.java | Custom exception |
| CustomerService.java | Business logic and SQL operations |
| CustomerController.java | REST API endpoints |

JdbcTemplate is used to execute parameterized SQL
queries and the customer search stored procedure.

Transactional methods are used for customer write
operations.

The existing authentication context and database
session context are used to support audit integration.

---

## 8. REST API Documentation

Base URL:

http://localhost:8080/api/customers

| Method | Endpoint | Description |
|--------|----------|-------------|
| GET | /api/customers | List active customers |
| GET | /api/customers?includeInactive=true | Include inactive customers |
| GET | /api/customers/search?keyword=K | Search customers |
| GET | /api/customers/{id} | View customer profile |
| POST | /api/customers | Register customer |
| PUT | /api/customers/{id} | Update customer |
| PATCH | /api/customers/{id}/deactivate | Soft delete |
| GET | /api/customers/{id}/history | View purchase history |

### HTTP Status Codes

| Status | Description |
|--------|-------------|
| 200 OK | Successful request |
| 201 Created | Customer registered |
| 400 Bad Request | Invalid input |
| 401 Unauthorized | Authentication required |
| 403 Forbidden | Insufficient permissions |
| 404 Not Found | Customer not found |
| 409 Conflict | Duplicate NIC or phone |

---

## 9. Frontend Implementation

The customer frontend consists of:

- CustomersPage.jsx
- customers.css

The Customer Management Page was integrated into
the existing React application routing.

Implemented features:

- Customer list and search
- Customer registration form
- Customer edit form
- Active and inactive status display
- Customer profile
- Purchase history
- Completed sales summary
- Soft delete confirmation
- Loading, success and error messages
- Responsive form layout and scrollable tables

The existing shared layout and API client were reused.

---

## 10. Authentication and Authorization

The module integrates with the existing JWT-based
authentication mechanism.

Controller-level role restrictions allow:

- ADMIN
- SALES
- SALES_ASSISTANT

Unauthorized requests are rejected.

Administrative credentials and authentication tokens
must not be committed to the repository.

---

## 11. Testing and Quality Assurance

### 11.1 Manual API Testing

Postman was used to test the REST API endpoints.

| Test Scenario | Observed Result |
|---------------|-----------------|
| Backend health check | 200 OK |
| Admin login | 200 OK |
| Unauthorized access | 401 Unauthorized |
| Customer list | 200 OK |
| Customer search | 200 OK |
| Customer profile | 200 OK |
| Customer registration | 201 Created |
| Duplicate registration | 409 Conflict |
| Invalid NIC | 400 Bad Request |
| Invalid phone number | 400 Bad Request |
| Customer update | 200 OK |
| Purchase history request | 200 OK |
| Customer deactivation | 200 OK |
| Inactive customer search verification | 200 OK |
| Include inactive customers | 200 OK |

### 11.2 Automated Controller Testing

Test framework:

- JUnit
- Mockito
- Spring MockMvc

Test class:

CustomerControllerTest.java

| Metric | Result |
|--------|--------|
| Total Tests | 10 |
| Passed | 10 |
| Failures | 0 |
| Errors | 0 |
| Skipped | 0 |
| Pass Rate | 100% |
| Test Execution Time | 5.190 seconds |

Build Status: BUILD SUCCESS

The automated tests verify controller behavior,
request validation, exception handling, and
role-based access using mocked dependencies.

They do not replace database integration testing.

Test evidence:

[Automated Test Results](../evidence/part6/Automated-Test-Results.txt)

### 11.3 Frontend Functional Testing

The following workflows were manually exercised:

- Customer list loading
- Admin authentication
- Customer search
- Include inactive customers
- Customer profile
- Customer registration
- Customer update
- Customer deactivation

### 11.4 Production Build

| Metric | Result |
|--------|--------|
| Build Tool | Vite 8.3.8 |
| Modules Transformed | 96 |
| Build Time | 3.10 seconds |
| JavaScript Output | 351.87 kB |
| CSS Output | 3.78 kB |
| Result | Successful |

---

## 12. Database Migration Recovery

During development, a SQL syntax error caused a
repeatable customer migration to fail.

The local recovery process involved:

1. Identifying the failed migration.
2. Backing up the local development database.
3. Correcting the repeatable SQL migration.
4. Removing only the failed migration history entry.
5. Restarting the Spring Boot application.
6. Verifying the stored procedure and database view.

Successful shared migrations and customer records
were preserved.

This recovery procedure was intended only for the
local development database.

---

## 13. Running the Module

Start Docker Desktop and execute from the repository root:

    docker compose up -d

Start the backend:

    cd backend
    .\mvnw.cmd spring-boot:run

In a separate terminal, start the frontend:

    cd frontend
    npm install
    npm run dev

Open:

http://localhost:5173/customers

Use an authorized existing account to sign in.

### Run Automated Tests

From the backend directory:

    .\mvnw.cmd "-Dtest=CustomerControllerTest" test

### Build the Frontend

From the frontend directory:

    npm run build

---

## 14. Limitations and Future Integration

- Purchase history was tested against an empty
  completed-sales result.
- Populated purchase history requires integration
  testing with the Part 07 Sales Module.
- Separate duplicate NIC and duplicate phone database
  tests should be retained as additional evidence.
- Full application regression testing and team review
  are required before merging into the main branch.
- Production deployment has not yet been verified.

---

## 15. Conclusion

The core Customer Management Module was implemented
and tested using React, Spring Boot and MySQL.

The implementation demonstrates database constraints,
indexing, stored procedures, database views,
transactional operations, REST APIs, authentication,
validation and soft deletion.

The targeted automated controller test suite achieved
a 100% pass rate with 10 successful tests.

The frontend production build was completed successfully.

The module is ready for team integration review and
remaining cross-module verification.

---

**Module:** Part 06 - Customer Management

**Developer:** Nipuni Navoddya

**Status:** Core implementation complete; pending
team review and cross-module integration testing.
