package com.fincore.notification_service.email;

import com.lowagie.text.*;
import com.lowagie.text.Font;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Generates clean, bank-grade PDF account statements using OpenPDF for email attachments.
 */
@Service
public class StatementPdfGenerator {

    private static final ZoneId DISPLAY_ZONE = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter TS_FMT =
            DateTimeFormatter.ofPattern("dd-MMM-yyyy HH:mm").withZone(DISPLAY_ZONE);

    public record StatementLine(
            String transactionId,
            String transactionType,
            BigDecimal amount,
            BigDecimal balanceAfter,
            String referenceId,
            Instant createdAt
    ) {}

    public byte[] generatePdf(
            String customerName,
            String maskedAccount,
            LocalDate fromDate,
            LocalDate toDate,
            BigDecimal openingBalance,
            BigDecimal totalDeposits,
            BigDecimal totalWithdrawals,
            BigDecimal closingBalance,
            List<StatementLine> lines
    ) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4.rotate(), 32, 32, 32, 32);
            PdfWriter.getInstance(doc, baos);
            doc.open();

            Font brandFont = new Font(Font.HELVETICA, 18, Font.BOLD, Color.WHITE);
            Font subFont = new Font(Font.HELVETICA, 10, Font.NORMAL, new Color(191, 219, 254));
            Font labelFont = new Font(Font.HELVETICA, 9, Font.BOLD, new Color(71, 85, 105));
            Font valueFont = new Font(Font.HELVETICA, 10, Font.BOLD, new Color(15, 23, 42));
            Font bodyFont = new Font(Font.HELVETICA, 9, Font.NORMAL, new Color(30, 41, 59));
            Font thFont = new Font(Font.HELVETICA, 9, Font.BOLD, Color.WHITE);

            // Header Banner
            PdfPTable banner = new PdfPTable(1);
            banner.setWidthPercentage(100);
            PdfPCell bannerCell = new PdfPCell();
            bannerCell.setBackgroundColor(new Color(18, 37, 63));
            bannerCell.setPadding(14);
            bannerCell.setBorder(Rectangle.NO_BORDER);
            bannerCell.addElement(new Paragraph("FinCore Nexus", brandFont));
            String period = (fromDate != null ? fromDate.toString() : "All History")
                    + " to " + (toDate != null ? toDate.toString() : "Present");
            bannerCell.addElement(new Paragraph("ACCOUNT STATEMENT  |  Period: " + period, subFont));
            banner.addCell(bannerCell);
            doc.add(banner);
            doc.add(Chunk.NEWLINE);

            // Customer & Account Metadata
            PdfPTable meta = new PdfPTable(4);
            meta.setWidthPercentage(100);
            addMetaCell(meta, "ACCOUNT HOLDER", customerName != null ? customerName : "Customer", labelFont, valueFont);
            addMetaCell(meta, "MASKED ACCOUNT", SensitiveMaskingUtil.maskAccountNumber(maskedAccount), labelFont, valueFont);
            addMetaCell(meta, "STATEMENT PERIOD", period, labelFont, valueFont);
            addMetaCell(meta, "GENERATED ON", TS_FMT.format(Instant.now()), labelFont, valueFont);
            doc.add(meta);
            doc.add(Chunk.NEWLINE);

            // Balance Summary KPIs
            PdfPTable summary = new PdfPTable(4);
            summary.setWidthPercentage(100);
            addSummaryCard(summary, "OPENING BALANCE", EmailTemplateService.formatInr(openingBalance), labelFont, valueFont);
            addSummaryCard(summary, "TOTAL CREDITS", EmailTemplateService.formatInr(totalDeposits), labelFont, valueFont);
            addSummaryCard(summary, "TOTAL DEBITS", EmailTemplateService.formatInr(totalWithdrawals), labelFont, valueFont);
            addSummaryCard(summary, "CLOSING BALANCE", EmailTemplateService.formatInr(closingBalance), labelFont, valueFont);
            doc.add(summary);
            doc.add(Chunk.NEWLINE);

            // Ledger Table
            PdfPTable table = new PdfPTable(new float[]{2.1f, 1.8f, 2.2f, 1.8f, 1.8f});
            table.setWidthPercentage(100);
            for (String h : new String[]{"Timestamp (IST)", "Type", "Reference", "Amount", "Balance After"}) {
                PdfPCell th = new PdfPCell(new Phrase(h, thFont));
                th.setBackgroundColor(new Color(30, 41, 59));
                th.setPadding(7);
                th.setBorderColor(new Color(51, 65, 85));
                table.addCell(th);
            }

            if (lines == null || lines.isEmpty()) {
                PdfPCell empty = new PdfPCell(new Phrase("No posted transactions during this period.", bodyFont));
                empty.setColspan(5);
                empty.setPadding(12);
                empty.setHorizontalAlignment(Element.ALIGN_CENTER);
                table.addCell(empty);
            } else {
                boolean alt = false;
                for (StatementLine line : lines) {
                    Color rowBg = alt ? new Color(248, 250, 252) : Color.WHITE;
                    alt = !alt;
                    addRowCell(table, line.createdAt() != null ? TS_FMT.format(line.createdAt()) : "—", bodyFont, rowBg, Element.ALIGN_LEFT);
                    addRowCell(table, line.transactionType() != null ? line.transactionType().replace('_', ' ') : "—", bodyFont, rowBg, Element.ALIGN_LEFT);
                    addRowCell(table, SensitiveMaskingUtil.maskReference(line.referenceId() != null ? line.referenceId() : line.transactionId()), bodyFont, rowBg, Element.ALIGN_LEFT);
                    addRowCell(table, EmailTemplateService.formatInr(line.amount()), bodyFont, rowBg, Element.ALIGN_RIGHT);
                    addRowCell(table, EmailTemplateService.formatInr(line.balanceAfter()), bodyFont, rowBg, Element.ALIGN_RIGHT);
                }
            }

            doc.add(table);
            doc.add(Chunk.NEWLINE);
            Paragraph footer = new Paragraph(
                    "Computer-generated FinCore Nexus bank statement. Sensitive identifiers are masked in accordance with PCI-DSS v4.0.",
                    new Font(Font.HELVETICA, 8, Font.ITALIC, new Color(100, 116, 139))
            );
            doc.add(footer);
            doc.close();
            return baos.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to generate statement PDF attachment", e);
        }
    }

    private void addMetaCell(PdfPTable table, String label, String value, Font labelFont, Font valueFont) {
        PdfPCell cell = new PdfPCell();
        cell.setBorderColor(new Color(226, 232, 240));
        cell.setPadding(8);
        cell.addElement(new Paragraph(label, labelFont));
        cell.addElement(new Paragraph(value, valueFont));
        table.addCell(cell);
    }

    private void addSummaryCard(PdfPTable table, String label, String value, Font labelFont, Font valueFont) {
        PdfPCell cell = new PdfPCell();
        cell.setBackgroundColor(new Color(241, 245, 249));
        cell.setBorderColor(new Color(203, 213, 225));
        cell.setPadding(9);
        cell.addElement(new Paragraph(label, labelFont));
        cell.addElement(new Paragraph(value, valueFont));
        table.addCell(cell);
    }

    private void addRowCell(PdfPTable table, String text, Font font, Color bg, int align) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setBackgroundColor(bg);
        cell.setBorderColor(new Color(226, 232, 240));
        cell.setPadding(6);
        cell.setHorizontalAlignment(align);
        table.addCell(cell);
    }
}
