package com.sunra.showroom.invoice;

import com.sunra.showroom.auth.security.*;
import com.sunra.showroom.common.exception.GlobalExceptionHandler;
import com.sunra.showroom.invoice.controller.DocumentController;
import com.sunra.showroom.invoice.controller.InvoiceController;
import com.sunra.showroom.invoice.dto.DocumentDto;
import com.sunra.showroom.invoice.dto.GenerateInvoiceResult;
import com.sunra.showroom.invoice.dto.PageResponse;
import com.sunra.showroom.invoice.exception.DocumentIntegrityException;
import com.sunra.showroom.invoice.exception.InvoiceNotFoundException;
import com.sunra.showroom.invoice.service.DocumentContent;
import com.sunra.showroom.invoice.service.DocumentService;
import com.sunra.showroom.invoice.service.InvoiceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest({InvoiceController.class, DocumentController.class})
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class, GlobalExceptionHandler.class})
class InvoiceControllerSecurityTest {

    private static final String SHA = "a".repeat(64);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private InvoiceService invoiceService;

    @MockitoBean
    private DocumentService documentService;

    @MockitoBean
    private JwtTokenProvider jwtTokenProvider;

    @Test
    @DisplayName("No token -> 401")
    void anonymousIsRejected() throws Exception {
        mockMvc.perform(get("/api/invoices")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/documents")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("STOCK role -> 403 on invoices and documents")
    @WithMockUser(roles = "STOCK")
    void stockIsForbidden() throws Exception {
        mockMvc.perform(get("/api/invoices")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/documents")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/invoices/1/pdf")).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/invoices").contentType(MediaType.APPLICATION_JSON).content("{\"saleId\":1}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(invoiceService, documentService);
    }

    @Test
    @DisplayName("SALES role can list invoices")
    @WithMockUser(roles = "SALES")
    void salesCanList() throws Exception {
        when(invoiceService.search(any())).thenReturn(PageResponse.of(List.of(), 0, 20, 0));
        mockMvc.perform(get("/api/invoices").param("q", "INV-2026"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    @DisplayName("POST /api/invoices: 201 for a new invoice, 200 when the sale already had one")
    @WithMockUser(roles = "SALES")
    void generateStatusCodes() throws Exception {
        when(invoiceService.generateForSale(eq(5), any()))
                .thenReturn(new GenerateInvoiceResult(true, null, InvoiceTestData.detail("ISSUED")));
        when(invoiceService.generateForSale(eq(6), any()))
                .thenReturn(new GenerateInvoiceResult(false, null, InvoiceTestData.detail("ISSUED")));

        mockMvc.perform(post("/api/invoices").contentType(MediaType.APPLICATION_JSON).content("{\"saleId\":5}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.invoice.invoice.invoiceNo").value("INV-2026-000123"));
        mockMvc.perform(post("/api/invoices").contentType(MediaType.APPLICATION_JSON).content("{\"saleId\":6}"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("POST /api/invoices without saleId -> 400 validation error")
    @WithMockUser(roles = "SALES")
    void generateValidation() throws Exception {
        mockMvc.perform(post("/api/invoices").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.saleId").exists());
    }

    @Test
    @DisplayName("PDF download returns the file with its checksum header")
    @WithMockUser(roles = "SALES")
    void downloadPdf() throws Exception {
        byte[] bytes = "%PDF-1.7".getBytes();
        DocumentDto doc = InvoiceTestData.document(1, "INVOICE", "invoices/2026/INV-2026-000123.pdf", SHA, bytes.length);
        when(invoiceService.latestPdf(7, false)).thenReturn(new DocumentContent(doc, bytes));

        mockMvc.perform(get("/api/invoices/7/pdf"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Disposition", containsString("attachment")))
                .andExpect(header().string("Content-Disposition", containsString("INV-2026-000123.pdf")))
                .andExpect(header().string("X-Content-SHA256", SHA))
                .andExpect(content().bytes(bytes));
    }

    @Test
    @DisplayName("Admin flag is passed to the document service (admins see all document types)")
    @WithMockUser(roles = "ADMIN")
    void adminFlag() throws Exception {
        when(documentService.search(any(), eq(true))).thenReturn(PageResponse.of(List.of(), 0, 20, 0));
        mockMvc.perform(get("/api/documents").param("type", "PURCHASE")).andExpect(status().isOk());
        verify(documentService).search(any(), eq(true));
    }

    @Test
    @DisplayName("Altered file -> 409, unknown invoice -> 404")
    @WithMockUser(roles = "SALES")
    void errorMapping() throws Exception {
        when(documentService.open(9, false)).thenThrow(new DocumentIntegrityException("x.pdf failed the integrity check"));
        when(invoiceService.getDetail(404)).thenThrow(new InvoiceNotFoundException("Invoice 404 not found"));

        mockMvc.perform(get("/api/documents/9/download"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("x.pdf failed the integrity check"));
        mockMvc.perform(get("/api/invoices/404"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Bad query parameters -> 400")
    @WithMockUser(roles = "SALES")
    void badParameters() throws Exception {
        mockMvc.perform(get("/api/invoices").param("from", "23-12-2026")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/invoices").param("size", "1000")).andExpect(status().isBadRequest());
    }
}
