package com.sunra.showroom.invoice.pdf;

import com.sunra.showroom.invoice.dto.*;
import com.sunra.showroom.invoice.exception.DocumentStorageException;
import org.openpdf.text.*;
import org.openpdf.text.pdf.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Renders an invoice as an A4 PDF with OpenPDF.
 * Pure function of the invoice data: it reads nothing from the database.
 */
@Component
public class InvoicePdfRenderer {

    private static final Color INK = new Color(0x1d, 0x27, 0x33);
    private static final Color MUTED = new Color(0x6b, 0x77, 0x85);
    private static final Color RULE = new Color(0xe3, 0xe7, 0xec);
    private static final Color HEAD_BG = new Color(0x13, 0x20, 0x2f);
    private static final Color ACCENT = new Color(0xe8, 0xa3, 0x17);
    private static final Color STRIPE = new Color(0xf5, 0xf6, 0xf8);

    private static final Font TITLE = new Font(Font.HELVETICA, 20, Font.BOLD, INK);
    private static final Font BRAND_ACCENT = new Font(Font.HELVETICA, 20, Font.NORMAL, ACCENT);
    private static final Font H2 = new Font(Font.HELVETICA, 16, Font.BOLD, INK);
    private static final Font LABEL = new Font(Font.HELVETICA, 8, Font.BOLD, MUTED);
    private static final Font BODY = new Font(Font.HELVETICA, 9.5f, Font.NORMAL, INK);
    private static final Font BODY_BOLD = new Font(Font.HELVETICA, 9.5f, Font.BOLD, INK);
    private static final Font SMALL = new Font(Font.HELVETICA, 8, Font.NORMAL, MUTED);
    private static final Font TABLE_HEAD = new Font(Font.HELVETICA, 8.5f, Font.BOLD, Color.WHITE);
    private static final Font TOTAL = new Font(Font.HELVETICA, 11, Font.BOLD, INK);

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", Locale.ENGLISH);

    private final String showroomName;
    private final String showroomAddress;
    private final String showroomContact;

    public InvoicePdfRenderer(
            @Value("${app.documents.showroom-name:SUNRA Showroom}") String showroomName,
            @Value("${app.documents.showroom-address:Sri Lanka}") String showroomAddress,
            @Value("${app.documents.showroom-contact:}") String showroomContact) {
        this.showroomName = showroomName;
        this.showroomAddress = showroomAddress;
        this.showroomContact = showroomContact;
    }

    public byte[] render(InvoiceDetailDto detail) {
        InvoiceSummaryDto inv = detail.invoice();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 42, 42, 42, 56);
        try {
            PdfWriter writer = PdfWriter.getInstance(doc, out);
            writer.setPageEvent(new FooterAndWatermark(inv.invoiceNo(), "VOID".equals(inv.status())));

            doc.addTitle("Invoice " + inv.invoiceNo());
            doc.addSubject("Sales invoice for sale " + inv.saleNo());
            doc.addAuthor(showroomName);
            doc.addCreator("SUNRA Showroom Management System");
            doc.open();

            doc.add(header(inv));
            doc.add(rule());
            doc.add(parties(detail));
            doc.add(itemsTable(detail));
            doc.add(totalsTable(detail.sale()));
            if (!detail.payments().isEmpty()) {
                doc.add(paymentsTable(detail));
            }
            doc.add(notes(detail));

            doc.close();
        } catch (DocumentException e) {
            throw new DocumentStorageException("Could not render invoice PDF", e);
        }
        return out.toByteArray();
    }

    // ------------------------------------------------------------------ sections

    private PdfPTable header(InvoiceSummaryDto inv) {
        PdfPTable t = table(new float[]{1.3f, 1f});

        PdfPCell brand = blank();
        Paragraph name = new Paragraph();
        String[] parts = showroomName.split(" ", 2);
        name.add(new Chunk(parts[0], TITLE));
        if (parts.length > 1) {
            name.add(new Chunk(" " + parts[1], BRAND_ACCENT));
        }
        brand.addElement(name);
        brand.addElement(new Paragraph(showroomAddress, SMALL));
        if (!showroomContact.isBlank()) {
            brand.addElement(new Paragraph(showroomContact, SMALL));
        }
        t.addCell(brand);

        PdfPCell meta = blank();
        Paragraph title = new Paragraph("INVOICE", H2);
        title.setAlignment(Element.ALIGN_RIGHT);
        meta.addElement(title);
        meta.addElement(rightLine("Invoice no.", inv.invoiceNo()));
        meta.addElement(rightLine("Issued", format(inv.issuedAt())));
        meta.addElement(rightLine("Sale no.", inv.saleNo()));
        meta.addElement(rightLine("Status", inv.status()));
        t.addCell(meta);
        return t;
    }

    private PdfPTable parties(InvoiceDetailDto d) {
        PdfPTable t = table(new float[]{1f, 1f});
        t.setSpacingBefore(10);
        t.setSpacingAfter(14);

        InvoiceCustomerDto c = d.customer();
        PdfPCell bill = blank();
        bill.addElement(new Paragraph("BILL TO", LABEL));
        bill.addElement(new Paragraph(c.name(), BODY_BOLD));
        bill.addElement(new Paragraph("NIC: " + c.nic(), BODY));
        bill.addElement(new Paragraph("Phone: " + c.phone(), BODY));
        String address = join(c.address(), c.city());
        if (!address.isEmpty()) {
            bill.addElement(new Paragraph(address, BODY));
        }
        if (c.email() != null && !c.email().isBlank()) {
            bill.addElement(new Paragraph(c.email(), BODY));
        }
        t.addCell(bill);

        InvoiceSaleDto s = d.sale();
        PdfPCell sale = blank();
        sale.addElement(new Paragraph("SALE", LABEL));
        sale.addElement(new Paragraph("Sale date: " + format(s.saleDate()), BODY));
        sale.addElement(new Paragraph("Sold by: " + s.soldByName(), BODY));
        t.addCell(sale);
        return t;
    }

    private PdfPTable itemsTable(InvoiceDetailDto d) {
        PdfPTable t = table(new float[]{0.35f, 1.1f, 2.6f, 0.9f, 0.5f, 1.25f, 1.35f});
        headCell(t, "#", Element.ALIGN_LEFT);
        headCell(t, "Model", Element.ALIGN_LEFT);
        headCell(t, "Description", Element.ALIGN_LEFT);
        headCell(t, "Warranty", Element.ALIGN_LEFT);
        headCell(t, "Qty", Element.ALIGN_RIGHT);
        headCell(t, "Unit price", Element.ALIGN_RIGHT);
        headCell(t, "Amount", Element.ALIGN_RIGHT);
        t.setHeaderRows(1);

        int i = 0;
        for (InvoiceLineDto line : d.items()) {
            boolean stripe = i % 2 == 1;
            String desc = line.productName() + (line.colour() != null ? " (" + line.colour() + ")" : "");
            bodyCell(t, String.valueOf(++i), Element.ALIGN_LEFT, stripe);
            bodyCell(t, line.modelCode(), Element.ALIGN_LEFT, stripe);
            bodyCell(t, desc, Element.ALIGN_LEFT, stripe);
            bodyCell(t, line.warrantyMonths() + " months", Element.ALIGN_LEFT, stripe);
            bodyCell(t, String.valueOf(line.quantity()), Element.ALIGN_RIGHT, stripe);
            bodyCell(t, money(line.unitPrice()), Element.ALIGN_RIGHT, stripe);
            bodyCell(t, money(line.lineTotal()), Element.ALIGN_RIGHT, stripe);
        }
        return t;
    }

    private PdfPTable totalsTable(InvoiceSaleDto s) {
        PdfPTable t = new PdfPTable(new float[]{1.6f, 1f});
        t.setWidthPercentage(45);
        t.setHorizontalAlignment(Element.ALIGN_RIGHT);
        t.setSpacingBefore(8);
        totalRow(t, "Subtotal", money(s.subtotal()), BODY, false);
        if (s.discountAmount() != null && s.discountAmount().signum() > 0) {
            totalRow(t, "Discount", "- " + money(s.discountAmount()), BODY, false);
        }
        totalRow(t, "Total (LKR)", money(s.totalAmount()), TOTAL, true);
        totalRow(t, "Paid", money(s.paidAmount()), BODY, false);
        totalRow(t, "Balance due", money(s.balanceDue()), BODY_BOLD, false);
        return t;
    }

    private PdfPTable paymentsTable(InvoiceDetailDto d) {
        PdfPTable t = table(new float[]{1.2f, 1.6f, 1.4f, 1.2f});
        t.setSpacingBefore(16);
        PdfPCell caption = blank();
        caption.setColspan(4);
        caption.setPaddingBottom(4);
        caption.addElement(new Paragraph("PAYMENTS", LABEL));
        t.addCell(caption);
        headCell(t, "Method", Element.ALIGN_LEFT);
        headCell(t, "Reference", Element.ALIGN_LEFT);
        headCell(t, "Paid at", Element.ALIGN_LEFT);
        headCell(t, "Amount", Element.ALIGN_RIGHT);
        int i = 0;
        for (InvoicePaymentDto p : d.payments()) {
            boolean stripe = i++ % 2 == 1;
            bodyCell(t, p.paymentMethod().replace('_', ' '), Element.ALIGN_LEFT, stripe);
            bodyCell(t, p.referenceNo() == null ? "-" : p.referenceNo(), Element.ALIGN_LEFT, stripe);
            bodyCell(t, format(p.paidAt()), Element.ALIGN_LEFT, stripe);
            bodyCell(t, money(p.amount()), Element.ALIGN_RIGHT, stripe);
        }
        return t;
    }

    private Paragraph notes(InvoiceDetailDto d) {
        Paragraph p = new Paragraph();
        p.setSpacingBefore(24);
        p.add(new Chunk("Warranty is counted from the issue date of this invoice and requires it as proof of purchase.\n", SMALL));
        p.add(new Chunk("This is a computer-generated invoice and does not need a signature. "
                + "Its SHA-256 checksum is recorded by the showroom to verify the file.", SMALL));
        return p;
    }

    // ------------------------------------------------------------------ helpers

    private static PdfPTable table(float[] widths) {
        PdfPTable t = new PdfPTable(widths);
        t.setWidthPercentage(100);
        return t;
    }

    private static PdfPCell blank() {
        PdfPCell c = new PdfPCell();
        c.setBorder(Rectangle.NO_BORDER);
        c.setPadding(0);
        return c;
    }

    private static Paragraph rightLine(String label, String value) {
        Paragraph p = new Paragraph();
        p.setAlignment(Element.ALIGN_RIGHT);
        p.add(new Chunk(label + ":  ", SMALL));
        p.add(new Chunk(value == null ? "-" : value, BODY_BOLD));
        return p;
    }

    private static LineSeparatorParagraph rule() {
        return new LineSeparatorParagraph();
    }

    private static void headCell(PdfPTable t, String text, int align) {
        PdfPCell c = new PdfPCell(new Phrase(text, TABLE_HEAD));
        c.setBackgroundColor(HEAD_BG);
        c.setBorder(Rectangle.NO_BORDER);
        c.setPadding(6);
        c.setHorizontalAlignment(align);
        t.addCell(c);
    }

    private static void bodyCell(PdfPTable t, String text, int align, boolean stripe) {
        PdfPCell c = new PdfPCell(new Phrase(text == null ? "" : text, BODY));
        c.setBorder(Rectangle.BOTTOM);
        c.setBorderColor(RULE);
        c.setPadding(6);
        c.setHorizontalAlignment(align);
        if (stripe) {
            c.setBackgroundColor(STRIPE);
        }
        t.addCell(c);
    }

    private static void totalRow(PdfPTable t, String label, String value, Font font, boolean emphasise) {
        PdfPCell l = new PdfPCell(new Phrase(label, font));
        PdfPCell v = new PdfPCell(new Phrase(value, font));
        for (PdfPCell c : new PdfPCell[]{l, v}) {
            c.setBorder(emphasise ? Rectangle.TOP | Rectangle.BOTTOM : Rectangle.NO_BORDER);
            c.setBorderColor(INK);
            c.setPadding(4);
            c.setPaddingTop(emphasise ? 6 : 3);
            c.setPaddingBottom(emphasise ? 6 : 3);
        }
        v.setHorizontalAlignment(Element.ALIGN_RIGHT);
        t.addCell(l);
        t.addCell(v);
    }

    static String money(BigDecimal amount) {
        DecimalFormat f = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.US));
        return "Rs. " + f.format(amount == null ? BigDecimal.ZERO : amount);
    }

    private static String format(LocalDateTime t) {
        return t == null ? "-" : t.format(DATE_TIME);
    }

    private static String join(String a, String b) {
        StringBuilder sb = new StringBuilder();
        if (a != null && !a.isBlank()) sb.append(a.trim());
        if (b != null && !b.isBlank()) sb.append(sb.isEmpty() ? "" : ", ").append(b.trim());
        return sb.toString();
    }

    /** A thin horizontal rule as a paragraph. */
    private static final class LineSeparatorParagraph extends Paragraph {
        LineSeparatorParagraph() {
            super(new Chunk(new org.openpdf.text.pdf.draw.LineSeparator(0.6f, 100, RULE, Element.ALIGN_CENTER, -4)));
            setSpacingBefore(6);
        }
    }

    /** Page footer (invoice number + page) and a diagonal VOID mark on void invoices. */
    private static final class FooterAndWatermark extends PdfPageEventHelper {
        private static final Font FOOT = new Font(Font.HELVETICA, 7.5f, Font.NORMAL, MUTED);
        private static final Font VOID_MARK = new Font(Font.HELVETICA, 96, Font.BOLD, new Color(0xc0, 0x39, 0x2b));

        private final String invoiceNo;
        private final boolean isVoid;

        FooterAndWatermark(String invoiceNo, boolean isVoid) {
            this.invoiceNo = invoiceNo;
            this.isVoid = isVoid;
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            PdfContentByte over = writer.getDirectContent();
            float y = document.bottom() - 24;
            ColumnText.showTextAligned(over, Element.ALIGN_LEFT,
                    new Phrase(invoiceNo, FOOT), document.left(), y, 0);
            ColumnText.showTextAligned(over, Element.ALIGN_RIGHT,
                    new Phrase("Page " + writer.getPageNumber(), FOOT), document.right(), y, 0);

            if (isVoid) {
                PdfContentByte under = writer.getDirectContentUnder();
                under.saveState();
                PdfGState gs = new PdfGState();
                gs.setFillOpacity(0.18f);
                under.setGState(gs);
                Rectangle page = document.getPageSize();
                ColumnText.showTextAligned(under, Element.ALIGN_CENTER, new Phrase("VOID", VOID_MARK),
                        page.getWidth() / 2, page.getHeight() / 2, 45);
                under.restoreState();
            }
        }
    }
}
