package com.sunra.showroom.invoice;

import com.sunra.showroom.invoice.pdf.InvoicePdfRenderer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class InvoicePdfRendererTest {

    private final InvoicePdfRenderer renderer = new InvoicePdfRenderer("SUNRA Showroom", "Homagama", "011 000 0000");

    @Test
    @DisplayName("Renders a one-page PDF containing the invoice number, customer, items and totals")
    void rendersInvoice() throws Exception {
        byte[] pdf = renderer.render(InvoiceTestData.detail("ISSUED"));

        assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.getNumberOfPages()).isEqualTo(1);
            assertThat(reader.getInfo().get("Title")).isEqualTo("Invoice INV-2026-000123");
            String text = new PdfTextExtractor(reader).getTextFromPage(1);
            assertThat(text)
                    .contains("INV-2026-000123")
                    .contains("Nimali Fernando")
                    .contains("987654321V")
                    .contains("SMP-SC-02")
                    .contains("Rs. 740,000.00")
                    .contains("Rs. 500,000.00")
                    .contains("BANK TRANSFER")
                    .doesNotContain("VOID");
        }
    }

    @Test
    @DisplayName("A void invoice carries a VOID watermark")
    void voidWatermark() throws Exception {
        byte[] pdf = renderer.render(InvoiceTestData.detail("VOID"));
        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).contains("VOID");
        }
    }
}
