package com.sunra.showroom.invoice;

import com.sunra.showroom.invoice.dto.GenerateInvoiceResult;
import com.sunra.showroom.invoice.event.InvoiceAfterSaleListener;
import com.sunra.showroom.invoice.event.SaleCompletedEvent;
import com.sunra.showroom.invoice.service.InvoiceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.*;

class InvoiceAfterSaleListenerTest {

    private final InvoiceService invoiceService = mock(InvoiceService.class);
    private final InvoiceAfterSaleListener listener = new InvoiceAfterSaleListener(invoiceService);

    @Test
    @DisplayName("Runs only after the sale transaction commits")
    void listensAfterCommit() throws Exception {
        TransactionalEventListener ann = InvoiceAfterSaleListener.class
                .getMethod("onSaleCompleted", SaleCompletedEvent.class)
                .getAnnotation(TransactionalEventListener.class);
        assertThat(ann.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
        assertThat(ann.fallbackExecution()).isTrue();
    }

    @Test
    @DisplayName("Generates the invoice for the committed sale")
    void generatesInvoice() {
        when(invoiceService.generateForSale(11, 2))
                .thenReturn(new GenerateInvoiceResult(true, null, InvoiceTestData.detail("ISSUED")));

        listener.onSaleCompleted(new SaleCompletedEvent(11, 2));

        verify(invoiceService).generateForSale(11, 2);
    }

    @Test
    @DisplayName("A failure is logged, never thrown back to the (already committed) sale")
    void swallowsFailures() {
        when(invoiceService.generateForSale(anyInt(), any())).thenThrow(new IllegalStateException("boom"));

        assertThatCode(() -> listener.onSaleCompleted(new SaleCompletedEvent(11, 2))).doesNotThrowAnyException();
    }
}
