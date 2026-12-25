package com.sunra.showroom.invoice.repository;

import com.sunra.showroom.invoice.dto.DocumentDto;
import com.sunra.showroom.invoice.dto.DocumentSearchCriteria;
import com.sunra.showroom.invoice.dto.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.CallableStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Document references. Inserts go through sp_register_document; reads use
 * v_document_search, whose filters are backed by the V8_1 indexes.
 */
@Repository
@RequiredArgsConstructor
public class DocumentRepository {

    private static final String COLUMNS =
            "document_id, document_type, invoice_id, invoice_no, invoice_status, purchase_id, purchase_no, " +
            "customer_id, customer_name, file_name, file_path, mime_type, file_size_bytes, " +
            "checksum_sha256, uploaded_by_name, created_at";

    private final JdbcTemplate jdbcTemplate;

    /** Input of sp_register_document. */
    public record NewDocument(
            String documentType,
            Integer invoiceId,
            Integer purchaseId,
            Integer customerId,
            String fileName,
            String filePath,
            String mimeType,
            long fileSizeBytes,
            String checksumSha256,
            Integer uploadedBy
    ) {}

    /** CALL sp_register_document and return the new document_id. */
    public int register(NewDocument d) {
        return jdbcTemplate.execute((ConnectionCallback<Integer>) con -> {
            try (CallableStatement cs = con.prepareCall(
                    "{call sp_register_document(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)}")) {
                cs.setString(1, d.documentType());
                setNullableInt(cs, 2, d.invoiceId());
                setNullableInt(cs, 3, d.purchaseId());
                setNullableInt(cs, 4, d.customerId());
                cs.setString(5, d.fileName());
                cs.setString(6, d.filePath());
                cs.setString(7, d.mimeType());
                cs.setLong(8, d.fileSizeBytes());
                cs.setString(9, d.checksumSha256());
                setNullableInt(cs, 10, d.uploadedBy());
                cs.registerOutParameter(11, Types.INTEGER);
                cs.execute();
                return cs.getInt(11);
            }
        });
    }

    public Optional<DocumentDto> findById(int documentId) {
        return jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM v_document_search WHERE document_id = ?",
                (rs, n) -> map(rs), documentId).stream().findFirst();
    }

    /** Newest first. */
    public List<DocumentDto> findByInvoice(int invoiceId) {
        return jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM v_document_search WHERE invoice_id = ? ORDER BY document_id DESC",
                (rs, n) -> map(rs), invoiceId);
    }

    public PageResponse<DocumentDto> search(DocumentSearchCriteria c) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();

        if (hasText(c.type())) {
            where.append(" AND document_type = ?");
            params.add(c.type().trim().toUpperCase());
        }
        if (hasText(c.invoiceNo())) {
            // Prefix match -> range scan on uq_invoice_no
            where.append(" AND invoice_no LIKE ?");
            params.add(SqlLike.startsWith(c.invoiceNo().trim().toUpperCase()));
        }
        if (c.customerId() != null) {
            // -> idx_document_customer_created_at
            where.append(" AND customer_id = ?");
            params.add(c.customerId());
        }
        if (hasText(c.customer())) {
            String q = c.customer().trim();
            where.append(" AND (customer_name LIKE ? OR customer_nic LIKE ? OR customer_phone LIKE ?)");
            params.add(SqlLike.contains(q));
            params.add(SqlLike.startsWith(q.toUpperCase()));
            params.add(SqlLike.startsWith(q));
        }
        // -> idx_document_created_at / idx_document_type_created_at
        if (c.from() != null) {
            where.append(" AND created_at >= ?");
            params.add(c.from().atStartOfDay());
        }
        if (c.to() != null) {
            where.append(" AND created_at < ?");
            params.add(c.to().plusDays(1).atStartOfDay());
        }

        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM v_document_search" + where, Long.class, params.toArray());

        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(c.size());
        pageParams.add((long) c.page() * c.size());

        List<DocumentDto> content = jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM v_document_search" + where +
                " ORDER BY created_at DESC, document_id DESC LIMIT ? OFFSET ?",
                (rs, n) -> map(rs), pageParams.toArray());

        return PageResponse.of(content, c.page(), c.size(), total == null ? 0 : total);
    }

    private static DocumentDto map(ResultSet rs) throws SQLException {
        return new DocumentDto(
                rs.getInt("document_id"),
                rs.getString("document_type"),
                rs.getObject("invoice_id", Integer.class),
                rs.getString("invoice_no"),
                rs.getString("invoice_status"),
                rs.getObject("purchase_id", Integer.class),
                rs.getString("purchase_no"),
                rs.getObject("customer_id", Integer.class),
                rs.getString("customer_name"),
                rs.getString("file_name"),
                rs.getString("file_path"),
                rs.getString("mime_type"),
                rs.getLong("file_size_bytes"),
                rs.getString("checksum_sha256"),
                rs.getString("uploaded_by_name"),
                rs.getObject("created_at", LocalDateTime.class));
    }

    private static void setNullableInt(CallableStatement cs, int index, Integer value) throws SQLException {
        if (value == null) {
            cs.setNull(index, Types.INTEGER);
        } else {
            cs.setInt(index, value);
        }
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }
}
