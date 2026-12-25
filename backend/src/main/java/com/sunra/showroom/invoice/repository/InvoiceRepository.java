package com.sunra.showroom.invoice.repository;

import com.sunra.showroom.invoice.dto.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.CallableStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Invoice data access. Writes go only through sp_generate_invoice; reads use
 * v_invoice_summary and v_sale_pending_invoice (see R__08_invoice.sql).
 */
@Repository
@RequiredArgsConstructor
public class InvoiceRepository {

    private static final String SUMMARY_COLUMNS =
            "invoice_id, invoice_no, issued_at, total_amount, paid_amount, status, " +
            "sale_id, sale_no, sale_date, subtotal, discount_amount, sold_by_name, " +
            "customer_id, customer_name, customer_nic, customer_phone, customer_email, " +
            "customer_address, customer_city, latest_document_id";

    private final JdbcTemplate jdbcTemplate;

    /** OUT parameters of sp_generate_invoice. */
    public record GeneratedInvoice(int invoiceId, String invoiceNo, boolean created) {}

    /** A v_invoice_summary row with the extra columns the detail view needs. */
    public record InvoiceRow(
            InvoiceSummaryDto summary,
            InvoiceCustomerDto customer,
            String soldByName,
            BigDecimal subtotal,
            BigDecimal discountAmount
    ) {}

    /**
     * CALL sp_generate_invoice. The procedure runs its own transaction and locks
     * the sale and invoice_sequence rows FOR UPDATE; business errors come back as
     * SQLSTATE 45000 and are turned into HTTP 400 by GlobalExceptionHandler.
     */
    public GeneratedInvoice generateInvoice(int saleId) {
        return jdbcTemplate.execute((ConnectionCallback<GeneratedInvoice>) con -> {
            try (CallableStatement cs = con.prepareCall("{call sp_generate_invoice(?, ?, ?, ?)}")) {
                cs.setInt(1, saleId);
                cs.registerOutParameter(2, Types.INTEGER);
                cs.registerOutParameter(3, Types.VARCHAR);
                cs.registerOutParameter(4, Types.BOOLEAN);
                cs.execute();
                return new GeneratedInvoice(cs.getInt(2), cs.getString(3), cs.getBoolean(4));
            }
        });
    }

    public Optional<InvoiceRow> findRow(int invoiceId) {
        List<InvoiceRow> rows = jdbcTemplate.query(
                "SELECT " + SUMMARY_COLUMNS + " FROM v_invoice_summary WHERE invoice_id = ?",
                (rs, n) -> mapRow(rs), invoiceId);
        return rows.stream().findFirst();
    }

    public PageResponse<InvoiceSummaryDto> search(InvoiceSearchCriteria c) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();

        if (hasText(c.q())) {
            String q = c.q().trim();
            where.append(" AND (invoice_no LIKE ? OR sale_no LIKE ? OR customer_nic LIKE ?" +
                         " OR customer_phone LIKE ? OR customer_name LIKE ?)");
            String prefix = SqlLike.startsWith(q.toUpperCase());
            params.add(prefix);
            params.add(prefix);
            params.add(prefix);
            params.add(SqlLike.startsWith(q));
            params.add(SqlLike.contains(q));
        }
        if (hasText(c.status())) {
            where.append(" AND status = ?");
            params.add(c.status().trim().toUpperCase());
        }
        if (c.customerId() != null) {
            where.append(" AND customer_id = ?");
            params.add(c.customerId());
        }
        // Half-open range keeps the predicate index-friendly (no DATE(issued_at))
        if (c.from() != null) {
            where.append(" AND issued_at >= ?");
            params.add(c.from().atStartOfDay());
        }
        if (c.to() != null) {
            where.append(" AND issued_at < ?");
            params.add(c.to().plusDays(1).atStartOfDay());
        }

        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM v_invoice_summary" + where, Long.class, params.toArray());

        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(c.size());
        pageParams.add((long) c.page() * c.size());

        List<InvoiceSummaryDto> content = jdbcTemplate.query(
                "SELECT " + SUMMARY_COLUMNS + " FROM v_invoice_summary" + where +
                " ORDER BY issued_at DESC, invoice_id DESC LIMIT ? OFFSET ?",
                (rs, n) -> mapRow(rs).summary(), pageParams.toArray());

        return PageResponse.of(content, c.page(), c.size(), total == null ? 0 : total);
    }

    public List<InvoiceLineDto> findLines(int saleId) {
        return jdbcTemplate.query("""
                SELECT si.product_id, p.model_code, p.name, p.colour, p.warranty_months,
                       si.quantity, si.unit_price, si.line_total
                FROM sale_item si
                INNER JOIN product p ON p.product_id = si.product_id
                WHERE si.sale_id = ?
                ORDER BY si.sale_item_id
                """,
                (rs, n) -> new InvoiceLineDto(
                        rs.getInt("product_id"),
                        rs.getString("model_code"),
                        rs.getString("name"),
                        rs.getString("colour"),
                        rs.getInt("warranty_months"),
                        rs.getInt("quantity"),
                        rs.getBigDecimal("unit_price"),
                        rs.getBigDecimal("line_total")),
                saleId);
    }

    public List<InvoicePaymentDto> findPayments(int saleId) {
        return jdbcTemplate.query("""
                SELECT payment_id, payment_method, amount, reference_no, paid_at
                FROM payment
                WHERE sale_id = ?
                ORDER BY paid_at, payment_id
                """,
                (rs, n) -> new InvoicePaymentDto(
                        rs.getInt("payment_id"),
                        rs.getString("payment_method"),
                        rs.getBigDecimal("amount"),
                        rs.getString("reference_no"),
                        rs.getObject("paid_at", LocalDateTime.class)),
                saleId);
    }

    public List<PendingSaleDto> findPendingSales(int limit) {
        return jdbcTemplate.query("""
                SELECT sale_id, sale_no, sale_date, total_amount, customer_id, customer_name, customer_phone
                FROM v_sale_pending_invoice
                ORDER BY sale_date DESC, sale_id DESC
                LIMIT ?
                """,
                (rs, n) -> new PendingSaleDto(
                        rs.getInt("sale_id"),
                        rs.getString("sale_no"),
                        rs.getObject("sale_date", LocalDateTime.class),
                        rs.getBigDecimal("total_amount"),
                        rs.getInt("customer_id"),
                        rs.getString("customer_name"),
                        rs.getString("customer_phone")),
                limit);
    }

    private static InvoiceRow mapRow(ResultSet rs) throws SQLException {
        InvoiceSummaryDto summary = new InvoiceSummaryDto(
                rs.getInt("invoice_id"),
                rs.getString("invoice_no"),
                rs.getObject("issued_at", LocalDateTime.class),
                rs.getBigDecimal("total_amount"),
                rs.getBigDecimal("paid_amount"),
                rs.getString("status"),
                rs.getInt("sale_id"),
                rs.getString("sale_no"),
                rs.getObject("sale_date", LocalDateTime.class),
                rs.getInt("customer_id"),
                rs.getString("customer_name"),
                rs.getString("customer_nic"),
                rs.getString("customer_phone"),
                rs.getObject("latest_document_id", Integer.class));
        InvoiceCustomerDto customer = new InvoiceCustomerDto(
                rs.getInt("customer_id"),
                rs.getString("customer_name"),
                rs.getString("customer_nic"),
                rs.getString("customer_phone"),
                rs.getString("customer_email"),
                rs.getString("customer_address"),
                rs.getString("customer_city"));
        return new InvoiceRow(summary, customer,
                rs.getString("sold_by_name"),
                rs.getBigDecimal("subtotal"),
                rs.getBigDecimal("discount_amount"));
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }
}
