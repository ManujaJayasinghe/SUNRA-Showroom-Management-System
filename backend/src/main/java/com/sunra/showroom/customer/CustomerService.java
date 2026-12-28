package com.sunra.showroom.customer;

import com.sunra.showroom.auth.security.SecurityUtils;
import com.sunra.showroom.common.db.DbSessionContext;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class CustomerService {

    private final JdbcTemplate jdbc;
    private final DbSessionContext dbSessionContext;

    private static final String COLUMNS =
            "customer_id,nic,first_name,last_name,phone,"
            + "email,address,city,is_active,created_at,updated_at";

    private static final RowMapper<CustomerDto> CUSTOMER =
        (rs, row) -> new CustomerDto(
            rs.getLong("customer_id"),
            rs.getString("nic"),
            rs.getString("first_name"),
            rs.getString("last_name"),
            rs.getString("phone"),
            rs.getString("email"),
            rs.getString("address"),
            rs.getString("city"),
            rs.getBoolean("is_active"),
            rs.getObject("created_at", LocalDateTime.class),
            rs.getObject("updated_at", LocalDateTime.class)
        );

    // 01. List Customers

    public List<CustomerDto> list(boolean includeInactive) {

        return jdbc.query(
            "SELECT " + COLUMNS + " FROM customer"
            + (includeInactive ? "" : " WHERE is_active = TRUE")
            + " ORDER BY first_name,last_name,customer_id",
            CUSTOMER
        );
    }

    // 02. Search Customer

    public List<CustomerDto> search(String keyword) {

        String value = keyword == null ? "" : keyword.trim();

        if (value.length() > 100) {
            throw new IllegalArgumentException(
                "Search must be at most 100 characters"
            );
        }

        return jdbc.query(
            "CALL sp_search_customer(?)",
            CUSTOMER,
            value
        );
    }

    // 03. Get Customer by ID

    public CustomerDto get(long id) {

        return jdbc.query(
            "SELECT " + COLUMNS
            + " FROM customer WHERE customer_id = ?",
            CUSTOMER,
            id
        )
        .stream()
        .findFirst()
        .orElseThrow(() ->
            new CustomerNotFoundException(id)
        );
    }

    // 04. Register Customer

    @Transactional
    public CustomerDto create(CustomerRequest r) {

        dbSessionContext.setAppUser(
            SecurityUtils.getRequiredCurrentUserId()
        );

        var key = new GeneratedKeyHolder();

        jdbc.update(connection -> {

            var ps = connection.prepareStatement(
                "INSERT INTO customer"
                + "(nic,first_name,last_name,phone,email,address,city)"
                + " VALUES (?,?,?,?,?,?,?)",
                Statement.RETURN_GENERATED_KEYS
            );

            Object[] values = values(r);

            for (int i = 0; i < values.length; i++) {
                ps.setObject(i + 1, values[i]);
            }

            return ps;

        }, key);

        if (key.getKey() == null) {
            throw new IllegalStateException(
                "Customer ID was not generated"
            );
        }

        return get(key.getKey().longValue());
    }

    // 05. Update Customer

    @Transactional
    public CustomerDto update(long id, CustomerRequest r) {

        dbSessionContext.setAppUser(
            SecurityUtils.getRequiredCurrentUserId()
        );

        get(id);

        Object[] v = values(r);

        jdbc.update(
            "UPDATE customer SET nic=?,first_name=?,"
            + "last_name=?,phone=?,email=?,address=?,city=?"
            + " WHERE customer_id=?",
            v[0], v[1], v[2], v[3],
            v[4], v[5], v[6], id
        );

        return get(id);
    }

    // 06. Soft Delete Customer

    @Transactional
    public CustomerDto deactivate(long id) {

        dbSessionContext.setAppUser(
            SecurityUtils.getRequiredCurrentUserId()
        );

        get(id);

        jdbc.update(
            "UPDATE customer SET is_active=FALSE"
            + " WHERE customer_id=?",
            id
        );

        return get(id);
    }
        // Reactivate Customer

    @Transactional
    public CustomerDto activate(long id) {

        dbSessionContext.setAppUser(
            SecurityUtils.getRequiredCurrentUserId()
        );

        get(id);

        jdbc.update(
            "UPDATE customer SET is_active=TRUE"
            + " WHERE customer_id=?",
            id
        );

        return get(id);
    }


    @Transactional(readOnly = true)
    public List<PurchaseHistoryDto> history(long id) {

        get(id);

        return jdbc.query("""
            SELECT sale_id,sale_no,sale_date,sale_item_id,
                   product_id,model_code,product_name,
                   quantity,unit_price,line_total,
                   total_amount,status
            FROM v_customer_purchase_history
            WHERE customer_id=?
            ORDER BY sale_date DESC,sale_id DESC,sale_item_id
            """,

            (rs, row) -> new PurchaseHistoryDto(
                rs.getLong("sale_id"),
                rs.getString("sale_no"),
                rs.getObject("sale_date", LocalDateTime.class),
                rs.getLong("sale_item_id"),
                rs.getLong("product_id"),
                rs.getString("model_code"),
                rs.getString("product_name"),
                rs.getInt("quantity"),
                rs.getBigDecimal("unit_price"),
                rs.getBigDecimal("line_total"),
                rs.getBigDecimal("total_amount"),
                rs.getString("status")
            ),
            id
        );
    }

    // 08. Prepare Customer Data

    private static Object[] values(CustomerRequest r) {

        return new Object[]{
            r.nic().toUpperCase(Locale.ROOT),
            r.firstName().trim(),
            r.lastName().trim(),
            r.phone(),
            optional(r.email()),
            optional(r.address()),
            optional(r.city())
        };
    }

    private static String optional(String value) {

        return value == null || value.isBlank()
            ? null
            : value.trim();
    }
}