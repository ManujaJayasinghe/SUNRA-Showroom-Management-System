# Part 06 - Customer Management Module

## Developer Information

- Developer: Nipuni Navoddya
- Project: SUNRA Showroom Management System
- Module: Part 06 - Customer Management
- Branch: part6/customer-management
- Pull Request: #3

---

## 1. Module Overview

The Customer Management module manages customer
registration, customer profiles, customer information
updates, customer searches, activation, deactivation
and completed purchase history.

The module is integrated with the existing SUNRA
Showroom Management System.

---

## 2. Technologies Used

- Java 21
- Spring Boot
- Spring JDBC
- Spring Security
- JWT Authentication
- MySQL 8.4
- Flyway Database Migration
- React
- Vite
- Axios
- Docker
- Postman
- JUnit 5
- Mockito
- Git and GitHub

---

## 3. Implemented Features

- Customer registration
- Customer list
- Customer profile viewing
- Customer information updating
- First name search
- Last name search
- Full name search
- NIC number search
- Phone number search
- Customer deactivation
- Customer reactivation
- Inactive customer filtering
- Customer purchase history
- NIC and phone number validation
- Duplicate customer prevention
- JWT authentication
- Role-based authorization
- Automated Controller testing

---

## 4. Database Implementation

The module uses the existing customer table.

Customer information is stored using the
following database fields:

| Column | Description |
|---|---|
| customer_id | Primary key |
| nic | Unique NIC number |
| first_name | Customer first name |
| last_name | Customer last name |
| phone | Unique phone number |
| email | Customer email |
| address | Customer address |
| city | Customer city |
| is_active | Customer active status |
| created_at | Record creation date |
| updated_at | Last update date |

### Database Migration Files

- V6_1__customer_indexes.sql
- R__06_customer.sql

The versioned index migration remains unchanged.

The repeatable customer migration contains the
customer search procedure and purchase history view.

---

## 5. Database Indexes

The following indexes support customer searching:

- idx_customer_first_name
- idx_customer_last_name
- uq_customer_nic
- uq_customer_phone

The NIC and phone indexes also enforce uniqueness.

### Verify Indexes

```sql
SHOW INDEX FROM customer;
```

### Verify Name Search Performance

```sql
EXPLAIN
SELECT *
FROM customer
WHERE first_name LIKE 'N%';
```

The name-prefix index was verified using EXPLAIN.
Actual index selection depends on the query
and database statistics.

---

## 6. Customer Search Stored Procedure

Stored procedure:

```sql
sp_search_customer
```

Supported searches:

- First name prefix
- Last name prefix
- Full name prefix
- Exact NIC number
- Exact phone number

The procedure returns active customers only.

Full name searching uses:

```sql
CONCAT(first_name, ' ', last_name)
```

The search prefix is escaped to prevent LIKE
wildcard characters from changing search behaviour.

### Search Examples

```sql
CALL sp_search_customer('');
```

```sql
CALL sp_search_customer('Nimali');
```

```sql
CALL sp_search_customer('Fernando');
```

```sql
CALL sp_search_customer('Nimali Fernando');
```

```sql
CALL sp_search_customer('UnknownCustomer123');
```

---

## 7. Customer Deactivation

Customer deactivation is implemented using soft deletion.

The customer record is retained in the database.

```sql
UPDATE customer
SET is_active = FALSE
WHERE customer_id = ?;
```

Inactive customers are excluded from active searches.

Purchase history and existing customer relationships
are preserved.

---

## 8. Customer Reactivation

Customer reactivation allows an inactive customer
to become active again.

```sql
UPDATE customer
SET is_active = TRUE
WHERE customer_id = ?;
```

The existing customer ID, NIC, phone number and
purchase history are preserved.

The customer does not need to register again.

The React interface displays:

- Deactivate button for active customers.
- Activate button for inactive customers.

The customer list refreshes automatically after
successful activation or deactivation.

---

## 9. Customer Purchase History

Database view:

```sql
v_customer_purchase_history
```

Verify using:

```sql
SELECT *
FROM v_customer_purchase_history;
```

The purchase history view joins:

- customer
- sale
- sale_item
- product

Only completed sales are included.

The frontend displays:

- Sale number
- Sale date
- Product name
- Product model code
- Quantity
- Unit price
- Line total
- Total completed sales
- Total amount spent

Invoice totals are counted once per sale ID to
avoid double counting multi-item sales.

---

## 10. Backend Implementation

Backend package:

```text
com.sunra.showroom.customer
```

Java files:

| File | Responsibility |
|---|---|
| CustomerController.java | REST API endpoints |
| CustomerService.java | Business logic and database operations |
| CustomerDto.java | Customer response data |
| CustomerRequest.java | Customer request validation |
| PurchaseHistoryDto.java | Purchase history response data |
| CustomerNotFoundException.java | Missing customer exception |

The module uses the existing JdbcTemplate,
security configuration and database session
context.

---

## 11. REST API Endpoints

Base URL:

```text
http://localhost:8080/api/customers
```

| Method | Endpoint | Description |
|---|---|---|
| GET | /api/customers | List active customers |
| GET | /api/customers?includeInactive=true | List all customers |
| GET | /api/customers/search?keyword=Demo | Search customers |
| GET | /api/customers/{id} | Get customer profile |
| POST | /api/customers | Register customer |
| PUT | /api/customers/{id} | Update customer |
| PATCH | /api/customers/{id}/deactivate | Deactivate customer |
| PATCH | /api/customers/{id}/activate | Reactivate customer |
| GET | /api/customers/{id}/history | Get purchase history |

---

## 12. Authentication and Authorization

The module uses JWT authentication provided by
the existing authentication module.

Supported roles:

- ADMIN
- SALES

Authorization configuration:

```java
@PreAuthorize("hasAnyRole('ADMIN','SALES')")
```

| Role | Customer Module Access |
|---|---|
| ADMIN | Allowed |
| SALES | Allowed |
| STOCK | Denied |
| Unauthenticated user | Denied |

Authenticated requests require a valid Bearer token.

Passwords and JWT tokens must not be committed
to GitHub.

---

## 13. Customer Validation

### NIC Validation

The system accepts:

- 9 digits followed by V or X.
- 12-digit NIC numbers.

### Phone Validation

The phone number must contain 10 digits
and start with zero.

### Duplicate Validation

The database uses UNIQUE constraints for:

- NIC number
- Phone number

Duplicate registration or update requests
return HTTP 409 Conflict.

---

## 14. Error Handling

| HTTP Status | Description |
|---|---|
| 200 | Successful request |
| 201 | Customer created |
| 400 | Invalid request or invalid customer ID |
| 401 | Authentication required |
| 403 | Access denied |
| 404 | Customer not found |
| 409 | Duplicate NIC or phone |

### Invalid Customer ID Fix

Example request:

```text
GET /api/customers/abc
```

The controller handles:

```java
MethodArgumentTypeMismatchException
```

The corrected API returns HTTP 400 Bad Request
instead of HTTP 500 Internal Server Error.

Example response:

```json
{
    "status": 400,
    "error": "Bad request",
    "message": "Invalid value for id",
    "fieldErrors": null
}
```

The actual response also includes a timestamp.

---

## 15. Frontend Implementation

Frontend directory:

```text
frontend/src/modules/customers/
```

Files:

- CustomersPage.jsx
- customers.css

The React interface supports:

- Customer registration form
- Customer editing
- Customer search
- Active customer list
- Include inactive checkbox
- Customer profile
- Purchase history
- Activate button
- Deactivate button
- Confirmation messages
- Error messages
- Success messages
- Loading states

Loading state updates are handled through event
handlers rather than synchronous setState calls
inside useEffect.

The module uses the existing authenticated
Axios API client.

The Customers route is integrated into App.jsx
while preserving the Part 08 invoice routes.

---

## 16. Automated Controller Testing

Test file:

```text
backend/src/test/java/com/sunra/showroom/customer/CustomerControllerTest.java
```

Testing technologies:

- JUnit 5
- Mockito
- Spring MockMvc
- Spring Security Test

### Test Cases

| Test ID | Description | Expected Result |
|---|---|---|
| TC01 | Admin lists customers | 200 |
| TC02 | Sales searches customers | 200 |
| TC03 | Stock access denied | 403 |
| TC04 | Anonymous access denied | 401 |
| TC05 | Valid customer registration | 201 |
| TC06 | Invalid NIC rejected | 400 |
| TC07 | Duplicate customer rejected | 409 |
| TC08 | Missing customer | 404 |
| TC09 | Purchase history and deactivation | 200 |
| TC10 | Customer update | 200 |
| TC11 | Customer reactivation | 200 |
| TC12 | Invalid customer ID | 400 |

### Automated Test Results

Test execution date: 2026-12-28

| Metric | Result |
|---|---|
| Tests executed | 12 |
| Tests passed | 12 |
| Failures | 0 |
| Errors | 0 |
| Skipped | 0 |
| Pass rate | 100% |

These Controller tests mock CustomerService.
Database and browser tests are performed
separately.

---

## 17. Manual Testing Results

The following tests were verified during local
development and PR review fixes.

| Test | Result |
|---|---|
| Customer name indexes | PASS |
| MySQL EXPLAIN verification | PASS |
| Full name SQL search | PASS |
| Full name REST API search | PASS |
| Customer registration | PASS |
| Customer update | PASS |
| Duplicate customer validation | PASS |
| Invalid NIC validation | PASS |
| Customer profile | PASS |
| Purchase history endpoint | PASS |
| Customer deactivation | PASS |
| Include inactive filtering | PASS |
| Customer reactivation API | PASS |
| Frontend Activate button | PASS |
| Activation retained after browser refresh | PASS |
| Invalid customer ID returns 400 | PASS |
| Customer Controller tests | PASS |

Completed purchase history with real completed
sales was also verified by the pull request reviewer.

Final full-project regression testing and frontend
lint/build verification must be completed before
the updated pull request is submitted for review.

---

## 18. Running the Project

### Step 1 - Start Docker Desktop

Make sure Docker Engine is running.

### Step 2 - Start MySQL

From the project root:

```powershell
docker compose up -d
```

```powershell
docker compose ps
```

The sunra-mysql container should be healthy.

### Step 3 - Start Backend

```powershell
cd backend
```

```powershell
.\mvnw.cmd spring-boot:run
```

Backend URL:

```text
http://localhost:8080
```

### Step 4 - Start Frontend

Open a separate terminal at the project root.

```powershell
cd frontend
```

```powershell
npm ci
```

```powershell
npm run dev
```

Frontend URL:

```text
http://localhost:5173
```

Use the URL printed by Vite if the default port
is already occupied.

---

## 19. Running Automated Tests

From the backend directory:

```powershell
.\mvnw.cmd clean "-Dtest=CustomerControllerTest" test
```

To run the complete backend test suite:

```powershell
.\mvnw.cmd test
```

View the Customer Controller test report:

```powershell
Get-Content target/surefire-reports/com.sunra.showroom.customer.CustomerControllerTest.txt
```

---

## 20. Frontend Lint and Build

From the frontend directory:

```powershell
npm run lint
```

```powershell
npm run build
```

The updated frontend must pass these checks before
the final pull request review.

---

## 21. Database Migration Recovery

Versioned migrations must not be modified after
they have been applied and shared.

During local development, a migration checksum
mismatch was identified.

The existing indexes were verified and a database
backup was created before a scoped local migration
history correction was performed.

This correction was local only and was not added
to the project migration files.

The backend subsequently applied the customer
repeatable migration and Part 08 migrations
successfully.

Do not delete database volumes or change migration
history without checking the existing schema and
creating a backup.

---

## 22. Pull Request Review Fixes

The following corrections were implemented
after the review of Pull Request #3.

1. Resolved the App.jsx merge conflict.
2. Preserved Part 08 nested invoice routes.
3. Added full name customer search.
4. Added customer reactivation endpoint.
5. Added frontend Activate button.
6. Added customer reactivation automated test.
7. Fixed invalid customer ID error handling.
8. Added invalid ID automated test.
9. Updated role-based authorization to ADMIN and SALES.
10. Updated loading state handling in React effects.
11. Updated module documentation.

The previously shared V6_1__customer_indexes.sql
migration remains unchanged.

---

## 23. Test Evidence

Evidence directory:

```text
docs/evidence/part6/
```

Recommended evidence:

- Customer database indexes
- EXPLAIN verification
- Full name stored procedure search
- Full name REST API search
- Customer registration
- Customer update
- Duplicate validation
- Customer deactivation
- Customer reactivation
- Frontend Activate button
- Invalid customer ID response
- Automated test results
- Frontend lint results
- Frontend production build

Use synthetic test data and redact sensitive
information in screenshots.

---

## 24. Conclusion

The Customer Management module implements customer
registration, searching, profile management,
updating, activation, deactivation and completed
purchase history.

The module preserves existing customer records
and integrates with the SUNRA authentication,
database and React application.

The latest Customer Controller test execution
passed all 12 test cases.

The module is prepared for final regression
testing and pull request review.

---

Developed by Nipuni Navoddya

SUNRA Showroom Management System
---

## 25. Final Verification Results

Verification date: 2026-12-28

| Verification | Result |
|---|---|
| Customer Controller Tests | 12/12 Passed |
| Full Backend Test Suite | 53/53 Passed |
| Backend Test Failures | 0 |
| Backend Test Errors | 0 |
| Skipped Tests | 0 |
| Frontend Lint Warnings | 0 |
| Frontend Lint Errors | 0 |
| Frontend Production Build | Successful |
| Modules Transformed | 103 |
| Full Name Search | Passed |
| Customer Reactivation API | Passed |
| Frontend Customer Reactivation | Passed |
| Invalid Customer ID | HTTP 400 - Passed |
| Role Correction | Completed |

Frontend lint was executed in a Docker Linux
environment because Windows Application Control
blocked the Oxlint native binding.

The production build completed successfully
using Vite.

Dependency audit reported one moderate severity
vulnerability. No shared dependencies were changed
as part of this review update.

### Test Evidence

- docs/evidence/part6/Automated-Test-Results.txt
- docs/evidence/part6/Full-Backend-Test-Results.txt

Additional screenshots will be added before merge.

All implemented code corrections have been verified
through automated and manual testing.