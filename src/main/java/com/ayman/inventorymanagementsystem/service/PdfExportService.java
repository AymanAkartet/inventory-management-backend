
package com.ayman.inventorymanagementsystem.service;

import com.ayman.inventorymanagementsystem.dto.FinancialReportResponse;
import com.ayman.inventorymanagementsystem.dto.InventoryValuationResponse;
import com.ayman.inventorymanagementsystem.dto.ReportExportMetadata;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

@Service
public class PdfExportService {

    private final ZoneId applicationZone;
    private final Clock clock;

    public PdfExportService(ZoneId applicationZone, Clock clock) {
        this.applicationZone = applicationZone;
        this.clock = clock;
    }

    private String formatDateTime(
            LocalDateTime value,
            ZoneId displayZone
    ) {
        return value.atZone(applicationZone)
                .withZoneSameInstant(displayZone)
                .format(DATE_FORMAT);
    }

    private String formatCalendarDate(LocalDate value) {
        return value.format(DATE_FORMAT_DATE);
    }

    private String formatZoneLabel(ZoneId displayZone) {
        return " (" + displayZone.getId() + ")";
    }

    private String formatNow(ZoneId displayZone) {
        return ZonedDateTime.ofInstant(clock.instant(), displayZone)
                .format(DATE_FORMAT);
    }

    // =============================
    // Report Colors
    // =============================

    private static final Color BLACK =
            new Color(23, 23, 23);

    private static final Color GOLD =
            new Color(212, 175, 55);

    private static final Color DARK_GOLD =
            new Color(140, 108, 20);

    private static final Color GREEN =
            new Color(21, 128, 61);

    private static final Color RED =
            new Color(185, 28, 28);

    private static final Color GRAY =
            new Color(100, 100, 100);

    private static final Color LIGHT_GRAY =
            new Color(230, 230, 230);

    private static final Color WHITE =
            Color.WHITE;

    private static final Color WARNING_BACKGROUND =
            new Color(255, 247, 229);

    private static final Color WARNING_TEXT =
            new Color(146, 98, 0);

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss XXX");

    private static final DateTimeFormatter DATE_FORMAT_DATE =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");

    // =============================
    // Generate Financial PDF
    // =============================

    public byte[] generateFinancialReport(
            FinancialReportResponse report,
            ReportExportMetadata metadata
    ) throws IOException {

        try (
                PDDocument document = new PDDocument();
                ByteArrayOutputStream output =
                        new ByteArrayOutputStream()
        ) {

            PDPage page = new PDPage(PDRectangle.A4);

            document.addPage(page);

            PDFont regularFont = new PDType1Font(
                    Standard14Fonts.FontName.HELVETICA
            );

            PDFont boldFont = new PDType1Font(
                    Standard14Fonts.FontName.HELVETICA_BOLD
            );

            float pageWidth =
                    page.getMediaBox().getWidth();

            float pageHeight =
                    page.getMediaBox().getHeight();

            float margin = 40;

            float contentWidth =
                    pageWidth - (margin * 2);

            try (
                    PDPageContentStream stream =
                            new PDPageContentStream(
                                    document,
                                    page
                            )
            ) {

                // =============================
                // Header
                // =============================

                drawRectangle(
                        stream,
                        0,
                        pageHeight - 115,
                        pageWidth,
                        115,
                        BLACK
                );

                drawRectangle(
                        stream,
                        0,
                        pageHeight - 119,
                        pageWidth,
                        4,
                        GOLD
                );

                drawText(
                        stream,
                        boldFont,
                        10,
                        GOLD,
                        margin,
                        pageHeight - 28,
                        "INVENTORY MANAGEMENT SYSTEM"
                );

                drawText(
                        stream,
                        boldFont,
                        23,
                        WHITE,
                        margin,
                        pageHeight - 58,
                        "Financial Performance Report"
                );

                drawText(
                        stream,
                        regularFont,
                        10,
                        LIGHT_GRAY,
                        margin,
                        pageHeight - 80,
                        "From: " + formatCalendarDate(metadata.startDate())
                                + formatZoneLabel(metadata.timeZone())
                );

                drawText(
                        stream,
                        regularFont,
                        10,
                        LIGHT_GRAY,
                        margin,
                        pageHeight - 96,
                        "Until: " + formatCalendarDate(metadata.endDate())
                                + formatZoneLabel(metadata.timeZone())
                );

                // =============================
                // Executive Summary
                // =============================

                float y = pageHeight - 148;

                drawText(
                        stream,
                        boldFont,
                        15,
                        BLACK,
                        margin,
                        y,
                        "Executive Summary"
                );

                float gap = 12;

                float cardWidth =
                        (contentWidth - gap) / 2;

                float cardHeight = 65;

                float firstRowY = y - 82;

                float secondRowY =
                        firstRowY - cardHeight - gap;

                drawKpiCard(
                        stream,
                        regularFont,
                        boldFont,
                        margin,
                        firstRowY,
                        cardWidth,
                        cardHeight,
                        "Total Revenue",
                        formatMoney(report.getTotalRevenue()),
                        DARK_GOLD
                );

                drawKpiCard(
                        stream,
                        regularFont,
                        boldFont,
                        margin + cardWidth + gap,
                        firstRowY,
                        cardWidth,
                        cardHeight,
                        "Cost of Goods Sold",
                        formatMoney(report.getTotalCogs()),
                        BLACK
                );

                drawKpiCard(
                        stream,
                        regularFont,
                        boldFont,
                        margin,
                        secondRowY,
                        cardWidth,
                        cardHeight,
                        "Gross Profit",
                        formatMoney(report.getGrossProfit()),
                        financialColor(report.getGrossProfit())
                );

                drawKpiCard(
                        stream,
                        regularFont,
                        boldFont,
                        margin + cardWidth + gap,
                        secondRowY,
                        cardWidth,
                        cardHeight,
                        "Profit Margin",
                        formatPercent(report.getProfitMargin()),
                        financialColor(report.getProfitMargin())
                );

                // =============================
                // Financial Overview
                // =============================

                y = secondRowY - 30;

                drawText(
                        stream,
                        boldFont,
                        15,
                        BLACK,
                        margin,
                        y,
                        "Financial Overview"
                );

                BigDecimal maxValue = BigDecimal.ONE
                        .max(absolute(report.getTotalRevenue()))
                        .max(absolute(report.getTotalCogs()))
                        .max(absolute(report.getGrossProfit()));

                y -= 25;

                drawChartBar(
                        stream,
                        regularFont,
                        boldFont,
                        margin,
                        y,
                        contentWidth,
                        "Revenue",
                        report.getTotalRevenue(),
                        maxValue,
                        GOLD
                );

                y -= 39;

                drawChartBar(
                        stream,
                        regularFont,
                        boldFont,
                        margin,
                        y,
                        contentWidth,
                        "COGS",
                        report.getTotalCogs(),
                        maxValue,
                        GRAY
                );

                y -= 39;

                drawChartBar(
                        stream,
                        regularFont,
                        boldFont,
                        margin,
                        y,
                        contentWidth,
                        "Gross Profit",
                        report.getGrossProfit(),
                        maxValue,
                        financialColor(report.getGrossProfit())
                );

                // =============================
                // Operational Statistics
                // =============================

                y -= 45;

                drawText(
                        stream,
                        boldFont,
                        15,
                        BLACK,
                        margin,
                        y,
                        "Operational Statistics"
                );

                y -= 25;

                drawTableRow(
                        stream,
                        regularFont,
                        boldFont,
                        margin,
                        y,
                        contentWidth,
                        "Completed Sales",
                        String.valueOf(report.getTotalSales())
                );

                y -= 25;

                drawTableRow(
                        stream,
                        regularFont,
                        boldFont,
                        margin,
                        y,
                        contentWidth,
                        "Units Sold",
                        String.valueOf(report.getUnitsSold())
                );

                y -= 25;

                drawTableRow(
                        stream,
                        regularFont,
                        boldFont,
                        margin,
                        y,
                        contentWidth,
                        "Average Order Value",
                        formatMoney(report.getAverageOrderValue())
                );

                y -= 25;

                String costQuality =
                        report.getTotalSales() == 0
                                ? "No Sales"
                                : report.isCostDataComplete()
                                ? "Complete"
                                : "Incomplete";

                drawTableRow(
                        stream,
                        regularFont,
                        boldFont,
                        margin,
                        y,
                        contentWidth,
                        "Cost Data Quality",
                        costQuality
                );

                // =============================
                // Data Quality Warnings
                // =============================

                y -= 30;

                if (report.getSalesWithoutCompletionDate() > 0) {

                    drawRectangle(
                            stream,
                            margin,
                            y - 36,
                            contentWidth,
                            45,
                            WARNING_BACKGROUND
                    );

                    drawText(
                            stream,
                            boldFont,
                            10,
                            WARNING_TEXT,
                            margin + 10,
                            y - 5,
                            "Historical Data Warning"
                    );

                    drawText(
                            stream,
                            regularFont,
                            9,
                            WARNING_TEXT,
                            margin + 10,
                            y - 20,
                            report.getSalesWithoutCompletionDate()
                                    + " completed sale(s) excluded due to missing completion dates."
                    );

                    y -= 55;
                }

                if (!report.isCostDataComplete()) {

                    drawRectangle(
                            stream,
                            margin,
                            y - 46,
                            contentWidth,
                            55,
                            WARNING_BACKGROUND
                    );

                    drawText(
                            stream,
                            boldFont,
                            10,
                            WARNING_TEXT,
                            margin + 10,
                            y - 5,
                            "Incomplete Cost Data"
                    );

                    drawText(
                            stream,
                            regularFont,
                            9,
                            WARNING_TEXT,
                            margin + 10,
                            y - 20,
                            report.getMissingHistoricalCosts()
                                    + " sale item(s) have missing historical costs."
                    );

                    drawText(
                            stream,
                            regularFont,
                            9,
                            WARNING_TEXT,
                            margin + 10,
                            y - 34,
                            "COGS and gross profit are unavailable."
                    );
                }

                // =============================
                // Footer
                // =============================

                drawRectangle(
                        stream,
                        margin,
                        52,
                        contentWidth,
                        1,
                        GOLD
                );

                drawText(
                        stream,
                        regularFont,
                        8,
                        GRAY,
                        margin,
                        38,
                        "Generated: " + formatNow(metadata.timeZone())
                                + formatZoneLabel(metadata.timeZone())
                );

                drawText(
                        stream,
                        regularFont,
                        8,
                        GRAY,
                        margin,
                        25,
                        "Inventory Management System"
                );

                drawText(
                        stream,
                        regularFont,
                        8,
                        GRAY,
                        pageWidth - margin - 40,
                        25,
                        "Page 1 / 1"
                );
            }

            document.getDocumentInformation()
                    .setTitle("Financial Performance Report");

            document.getDocumentInformation()
                    .setCreator("Inventory Management System");

            document.save(output);

            return output.toByteArray();
        }
    }

    // =============================
    // Draw Text
    // =============================

    // =============================
    // Generate Inventory Valuation PDF
    // =============================

    public byte[] generateInventoryValuationReport(
            InventoryValuationResponse report,
            ReportExportMetadata metadata
    ) throws IOException {

        try (
                PDDocument document = new PDDocument();
                ByteArrayOutputStream output =
                        new ByteArrayOutputStream()
        ) {

            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);

            PDFont regularFont = new PDType1Font(
                    Standard14Fonts.FontName.HELVETICA
            );

            PDFont boldFont = new PDType1Font(
                    Standard14Fonts.FontName.HELVETICA_BOLD
            );

            float pageWidth = page.getMediaBox().getWidth();
            float pageHeight = page.getMediaBox().getHeight();

            float margin = 40;
            float contentWidth = pageWidth - margin * 2;

            try (
                    PDPageContentStream stream =
                            new PDPageContentStream(document, page)
            ) {

                // =============================
                // Header
                // =============================

                drawRectangle(
                        stream, 0, pageHeight - 115,
                        pageWidth, 115, BLACK
                );

                drawRectangle(
                        stream, 0, pageHeight - 119,
                        pageWidth, 4, GOLD
                );

                drawText(
                        stream, boldFont, 10, GOLD,
                        margin, pageHeight - 28,
                        "INVENTORY MANAGEMENT SYSTEM"
                );

                drawText(
                        stream, boldFont, 23, WHITE,
                        margin, pageHeight - 58,
                        "Inventory Valuation Report"
                );

                drawText(
                        stream, regularFont, 10, LIGHT_GRAY,
                        margin, pageHeight - 80,
                        "Snapshot: " + formatDateTime(
                                report.getGeneratedAt(),
                                metadata.timeZone())
                                + formatZoneLabel(metadata.timeZone())
                );

                drawText(
                        stream, regularFont, 10, LIGHT_GRAY,
                        margin, pageHeight - 96,
                        "Current stock and potential profitability"
                );

                // =============================
                // Executive Summary
                // =============================

                float y = pageHeight - 148;

                drawText(
                        stream, boldFont, 15, BLACK,
                        margin, y,
                        "Executive Summary"
                );

                float gap = 12;
                float cardWidth = (contentWidth - gap) / 2;
                float cardHeight = 65;

                float firstRowY = y - 82;

                float secondRowY =
                        firstRowY - cardHeight - gap;

                drawKpiCard(
                        stream, regularFont, boldFont,
                        margin, firstRowY,
                        cardWidth, cardHeight,
                        "Total Inventory Value",
                        formatMoney(report.getTotalInventoryValue()),
                        DARK_GOLD
                );

                drawKpiCard(
                        stream, regularFont, boldFont,
                        margin + cardWidth + gap, firstRowY,
                        cardWidth, cardHeight,
                        "Potential Revenue",
                        formatMoney(report.getPotentialRevenue()),
                        DARK_GOLD
                );

                drawKpiCard(
                        stream, regularFont, boldFont,
                        margin, secondRowY,
                        cardWidth, cardHeight,
                        "Potential Gross Profit",
                        formatMoney(report.getPotentialGrossProfit()),
                        financialColor(report.getPotentialGrossProfit())
                );

                drawKpiCard(
                        stream, regularFont, boldFont,
                        margin + cardWidth + gap, secondRowY,
                        cardWidth, cardHeight,
                        "Potential Profit Margin",
                        formatPercent(report.getPotentialProfitMargin()),
                        financialColor(report.getPotentialProfitMargin())
                );

                // =============================
                // Inventory Financial Overview
                // =============================

                y = secondRowY - 30;

                drawText(
                        stream, boldFont, 15, BLACK,
                        margin, y,
                        "Inventory Financial Overview"
                );

                BigDecimal maxValue = BigDecimal.ONE
                        .max(absolute(report.getTotalInventoryValue()))
                        .max(absolute(report.getPotentialRevenue()))
                        .max(absolute(report.getPotentialGrossProfit()));

                y -= 25;

                drawChartBar(
                        stream, regularFont, boldFont,
                        margin, y, contentWidth,
                        "Inventory Value",
                        report.getTotalInventoryValue(),
                        maxValue, GRAY
                );

                y -= 39;

                drawChartBar(
                        stream, regularFont, boldFont,
                        margin, y, contentWidth,
                        "Potential Revenue",
                        report.getPotentialRevenue(),
                        maxValue, GOLD
                );

                y -= 39;

                drawChartBar(
                        stream, regularFont, boldFont,
                        margin, y, contentWidth,
                        "Potential Gross Profit",
                        report.getPotentialGrossProfit(),
                        maxValue,
                        financialColor(report.getPotentialGrossProfit())
                );

                // =============================
                // Inventory Statistics
                // =============================

                y -= 45;

                drawText(
                        stream, boldFont, 15, BLACK,
                        margin, y,
                        "Inventory Statistics"
                );

                y -= 25;

                drawTableRow(
                        stream, regularFont, boldFont,
                        margin, y, contentWidth,
                        report.getProductsWithInvalidQuantity() > 0
                                ? "Known Stock Units (Partial)"
                                : "Total Stock Units",
                        String.valueOf(report.getTotalStockUnits())
                );

                y -= 25;

                drawTableRow(
                        stream, regularFont, boldFont,
                        margin, y, contentWidth,
                        "Total Products",
                        String.valueOf(report.getTotalProducts())
                );

                y -= 25;

                drawTableRow(
                        stream, regularFont, boldFont,
                        margin, y, contentWidth,
                        "In Stock Products",
                        String.valueOf(report.getInStockProducts())
                );

                y -= 25;

                drawTableRow(
                        stream, regularFont, boldFont,
                        margin, y, contentWidth,
                        "Out of Stock Products",
                        String.valueOf(report.getOutOfStockProducts())
                );

                // =============================
                // Data Quality
                // =============================

                y -= 25;

                drawTableRow(
                        stream, regularFont, boldFont,
                        margin, y, contentWidth,
                        "Data Quality",
                        report.isDataComplete()
                                ? "Complete"
                                : "Incomplete"
                );

                // =============================
                // Data Quality Warning
                // =============================

                if (!report.isDataComplete()) {

                    y -= 24;

                    drawRectangle(
                            stream, margin, y - 58,
                            contentWidth, 68,
                            WARNING_BACKGROUND
                    );

                    drawText(
                            stream, boldFont, 10, WARNING_TEXT,
                            margin + 10, y - 3,
                            "Inventory Data Quality Warning"
                    );

                    drawText(
                            stream, regularFont, 9, WARNING_TEXT,
                            margin + 10, y - 16,
                            "Invalid costs: "
                                    + report.getProductsWithInvalidCost()
                                    + " | Invalid prices: "
                                    + report.getProductsWithInvalidSellingPrice()
                                    + " | Invalid quantities: "
                                    + report.getProductsWithInvalidQuantity()
                    );

                    drawText(
                            stream, regularFont, 9, WARNING_TEXT,
                            margin + 10, y - 29,
                            "Known inventory value: "
                                    + formatMoney(
                                    report.getKnownInventoryValue())
                    );

                    drawText(
                            stream, regularFont, 9, WARNING_TEXT,
                            margin + 10, y - 42,
                            "Known potential revenue: "
                                    + formatMoney(
                                    report.getKnownPotentialRevenue())
                    );

                    drawText(
                            stream, regularFont, 8, WARNING_TEXT,
                            margin + 10, y - 53,
                            "Known values may be partial. Unavailable totals are N/A."
                    );
                }

                // =============================
                // Footer
                // =============================

                drawRectangle(
                        stream, margin, 52,
                        contentWidth, 1, GOLD
                );

                drawText(
                        stream, regularFont, 8, GRAY,
                        margin, 38,
                        "Potential revenue and profit are estimates, not realized earnings."
                );

                drawText(
                        stream, regularFont, 8, GRAY,
                        margin, 25,
                        "Inventory Management System"
                );

                drawText(
                        stream, regularFont, 8, GRAY,
                        pageWidth - margin - 40, 25,
                        "Page 1 / 1"
                );
            }

            document.getDocumentInformation()
                    .setTitle("Inventory Valuation Report");

            document.getDocumentInformation()
                    .setCreator("Inventory Management System");

            document.save(output);

            return output.toByteArray();
        }
    }


    private void drawText(
            PDPageContentStream stream,
            PDFont font,
            float fontSize,
            Color color,
            float x,
            float y,
            String text
    ) throws IOException {

        stream.beginText();

        stream.setFont(font, fontSize);

        stream.setNonStrokingColor(color);

        stream.newLineAtOffset(x, y);

        stream.showText(text);

        stream.endText();
    }

    // =============================
    // Draw Rectangle
    // =============================

    private void drawRectangle(
            PDPageContentStream stream,
            float x,
            float y,
            float width,
            float height,
            Color color
    ) throws IOException {

        stream.setNonStrokingColor(color);

        stream.addRect(x, y, width, height);

        stream.fill();
    }

    // =============================
    // Draw KPI Card
    // =============================

    private void drawKpiCard(
            PDPageContentStream stream,
            PDFont regularFont,
            PDFont boldFont,
            float x,
            float y,
            float width,
            float height,
            String title,
            String value,
            Color valueColor
    ) throws IOException {

        drawRectangle(
                stream,
                x,
                y,
                width,
                height,
                LIGHT_GRAY
        );

        drawRectangle(
                stream,
                x + 1,
                y + 1,
                width - 2,
                height - 2,
                WHITE
        );

        drawRectangle(
                stream,
                x,
                y,
                3,
                height,
                valueColor
        );

        drawText(
                stream,
                regularFont,
                10,
                GRAY,
                x + 13,
                y + height - 20,
                title
        );

        drawText(
                stream,
                boldFont,
                fitFontSize(
                        boldFont,
                        value,
                        22,
                        width - 26
                ),
                valueColor,
                x + 13,
                y + 15,
                value
        );
    }

    // =============================
    // Draw Financial Chart Bar
    // =============================

    private void drawChartBar(
            PDPageContentStream stream,
            PDFont regularFont,
            PDFont boldFont,
            float x,
            float y,
            float width,
            String label,
            BigDecimal value,
            BigDecimal maxValue,
            Color color
    ) throws IOException {

        drawText(
                stream,
                regularFont,
                10,
                GRAY,
                x,
                y,
                label
        );

        String formattedValue = formatMoney(value);

        float textWidth =
                boldFont.getStringWidth(formattedValue)
                        / 1000 * 10;

        drawText(
                stream,
                boldFont,
                10,
                BLACK,
                x + width - textWidth,
                y,
                formattedValue
        );

        drawRectangle(
                stream,
                x,
                y - 17,
                width,
                9,
                LIGHT_GRAY
        );

        if (value != null && value.signum() != 0) {

            float ratio = value.abs()
                    .divide(
                            maxValue,
                            8,
                            RoundingMode.HALF_UP
                    )
                    .floatValue();

            float barWidth = width * ratio;

            drawRectangle(
                    stream,
                    x,
                    y - 17,
                    barWidth,
                    9,
                    color
            );
        }
    }

    // =============================
    // Draw Table Row
    // =============================

    private void drawTableRow(
            PDPageContentStream stream,
            PDFont regularFont,
            PDFont boldFont,
            float x,
            float y,
            float width,
            String label,
            String value
    ) throws IOException {

        drawText(
                stream,
                regularFont,
                11,
                GRAY,
                x,
                y,
                label
        );

        float textWidth =
                boldFont.getStringWidth(value)
                        / 1000 * 11;

        drawText(
                stream,
                boldFont,
                11,
                BLACK,
                x + width - textWidth,
                y,
                value
        );

        drawRectangle(
                stream,
                x,
                y - 9,
                width,
                0.5f,
                LIGHT_GRAY
        );
    }

    // =============================
    // Fit Text Inside KPI Card
    // =============================

    private float fitFontSize(
            PDFont font,
            String text,
            float preferredSize,
            float availableWidth
    ) throws IOException {

        float textWidth =
                font.getStringWidth(text) / 1000;

        if (textWidth == 0) {
            return preferredSize;
        }

        return Math.min(
                preferredSize,
                availableWidth / textWidth
        );
    }

    // =============================
    // Formatting Helpers
    // =============================

    private String formatMoney(BigDecimal value) {

        if (value == null) {
            return "N/A";
        }

        return value.setScale(
                2,
                RoundingMode.HALF_UP
        ).toPlainString();
    }

    private String formatPercent(BigDecimal value) {

        if (value == null) {
            return "N/A";
        }

        return formatMoney(value) + "%";
    }

    private BigDecimal absolute(BigDecimal value) {

        return value == null
                ? BigDecimal.ZERO
                : value.abs();
    }

    private Color financialColor(BigDecimal value) {

        if (value == null) {
            return GRAY;
        }

        return value.signum() < 0
                ? RED
                : GREEN;
    }
}
