
package com.ayman.inventorymanagementsystem.service;

import com.ayman.inventorymanagementsystem.dto.FinancialReportResponse;
import com.ayman.inventorymanagementsystem.dto.InventoryValuationResponse;
import com.ayman.inventorymanagementsystem.dto.ReportExportMetadata;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;

import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

@Service
public class ExcelExportService {

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss XXX");

    private static final DateTimeFormatter DATE_FORMAT_DATE =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ZoneId applicationZone;
    private final Clock clock;

    public ExcelExportService(ZoneId applicationZone, Clock clock) {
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
    // Generate Financial Workbook
    // =============================

    public byte[] generateFinancialReport(
            FinancialReportResponse report,
            ReportExportMetadata metadata
    ) throws IOException {

        try (
                XSSFWorkbook workbook = new XSSFWorkbook();
                ByteArrayOutputStream output =
                        new ByteArrayOutputStream()
        ) {

            // Create reusable styles
            CellStyle titleStyle = createTitleStyle(workbook);
            CellStyle headerStyle = createHeaderStyle(workbook);
            CellStyle textStyle = createTextStyle(workbook);
            CellStyle moneyStyle = createMoneyStyle(workbook);
            CellStyle integerStyle = createIntegerStyle(workbook);
            CellStyle percentStyle = createPercentStyle(workbook);
            CellStyle warningStyle = createWarningStyle(workbook);

            // =============================
            // Sheet 1 - Financial Summary
            // =============================

            Sheet financialSheet =
                    workbook.createSheet("Financial Summary");

            createTitle(
                    financialSheet,
                    "FINANCIAL PERFORMANCE REPORT",
                    titleStyle
            );

            createTextRow(
                    financialSheet,
                    2,
                    "Start Date",
                    formatCalendarDate(metadata.startDate())
                            + formatZoneLabel(metadata.timeZone()),
                    textStyle
            );

            createTextRow(
                    financialSheet,
                    3,
                    "End Date",
                    formatCalendarDate(metadata.endDate())
                            + formatZoneLabel(metadata.timeZone()),
                    textStyle
            );

            createHeader(
                    financialSheet,
                    5,
                    "Financial Indicator",
                    "Value",
                    headerStyle
            );

            createNumberRow(
                    financialSheet,
                    6,
                    "Total Revenue",
                    report.getTotalRevenue(),
                    textStyle,
                    moneyStyle
            );

            createNumberRow(
                    financialSheet,
                    7,
                    "Cost of Goods Sold",
                    report.getTotalCogs(),
                    textStyle,
                    moneyStyle
            );

            createNumberRow(
                    financialSheet,
                    8,
                    "Gross Profit",
                    report.getGrossProfit(),
                    textStyle,
                    moneyStyle
            );

            BigDecimal margin = report.getProfitMargin();

            createNumberRow(
                    financialSheet,
                    9,
                    "Profit Margin",
                    margin == null
                            ? null
                            : margin.movePointLeft(2),
                    textStyle,
                    percentStyle
            );

            configureSheet(financialSheet, 6);

            // =============================
            // Sheet 2 - Operational Statistics
            // =============================

            Sheet operationalSheet =
                    workbook.createSheet("Operational Statistics");

            createTitle(
                    operationalSheet,
                    "OPERATIONAL STATISTICS",
                    titleStyle
            );

            createHeader(
                    operationalSheet,
                    2,
                    "Operational Indicator",
                    "Value",
                    headerStyle
            );

            createNumberRow(
                    operationalSheet,
                    3,
                    "Completed Sales",
                    BigDecimal.valueOf(report.getTotalSales()),
                    textStyle,
                    integerStyle
            );

            createNumberRow(
                    operationalSheet,
                    4,
                    "Units Sold",
                    BigDecimal.valueOf(report.getUnitsSold()),
                    textStyle,
                    integerStyle
            );

            createNumberRow(
                    operationalSheet,
                    5,
                    "Average Order Value",
                    report.getAverageOrderValue(),
                    textStyle,
                    moneyStyle
            );

            String costQuality =
                    report.getTotalSales() == 0
                            ? "No Sales"
                            : report.isCostDataComplete()
                            ? "Complete"
                            : "Incomplete";

            createTextRow(
                    operationalSheet,
                    6,
                    "Cost Data Quality",
                    costQuality,
                    report.isCostDataComplete()
                            ? textStyle
                            : warningStyle
            );

            configureSheet(operationalSheet, 3);

            // =============================
            // Sheet 3 - Data Quality
            // =============================

            Sheet qualitySheet =
                    workbook.createSheet("Data Quality");

            createTitle(
                    qualitySheet,
                    "DATA QUALITY AND REPORT INFORMATION",
                    titleStyle
            );

            createHeader(
                    qualitySheet,
                    2,
                    "Data Quality Indicator",
                    "Value",
                    headerStyle
            );

            createNumberRow(
                    qualitySheet,
                    3,
                    "Sales Without Completion Date",
                    BigDecimal.valueOf(
                            report.getSalesWithoutCompletionDate()
                    ),
                    textStyle,
                    integerStyle
            );

            createNumberRow(
                    qualitySheet,
                    4,
                    "Missing Historical Costs",
                    BigDecimal.valueOf(
                            report.getMissingHistoricalCosts()
                    ),
                    textStyle,
                    integerStyle
            );

            createNumberRow(
                    qualitySheet,
                    5,
                    "Known COGS",
                    report.getKnownCogs(),
                    textStyle,
                    moneyStyle
            );

            createTextRow(
                    qualitySheet,
                    6,
                    "Cost Data Complete",
                    report.isCostDataComplete() ? "Yes" : "No",
                    textStyle
            );

            createTextRow(
                    qualitySheet,
                    7,
                    "Start Date",
                    formatCalendarDate(metadata.startDate())
                            + formatZoneLabel(metadata.timeZone()),
                    textStyle
            );

            createTextRow(
                    qualitySheet,
                    8,
                    "End Date",
                    formatCalendarDate(metadata.endDate())
                            + formatZoneLabel(metadata.timeZone()),
                    textStyle
            );

            createTextRow(
                    qualitySheet,
                    9,
                    "Generated At",
                    formatNow(metadata.timeZone())
                            + formatZoneLabel(metadata.timeZone()),
                    textStyle
            );

            int warningRow = 11;

            if (report.getSalesWithoutCompletionDate() > 0) {

                createWarningRow(
                        qualitySheet,
                        warningRow++,
                        "Historical Data Warning: "
                                + report.getSalesWithoutCompletionDate()
                                + " completed sale(s) are excluded "
                                + "because completion dates are missing.",
                        warningStyle
                );
            }

            if (!report.isCostDataComplete()) {

                createWarningRow(
                        qualitySheet,
                        warningRow++,
                        "Incomplete Cost Data: "
                                + report.getMissingHistoricalCosts()
                                + " sale item(s) have missing historical costs. "
                                + "Known COGS represents partial costs only. "
                                + "Total COGS, gross profit and profit margin "
                                + "are unavailable.",
                        warningStyle
                );
            }

            if (report.getTotalSales() == 0) {

                createWarningRow(
                        qualitySheet,
                        warningRow,
                        "No dated completed sales were found "
                                + "for the selected period.",
                        warningStyle
                );
            }

            configureSheet(qualitySheet, 3);

            // Workbook metadata
            workbook.getProperties()
                    .getCoreProperties()
                    .setTitle("Financial Performance Report");

            workbook.getProperties()
                    .getCoreProperties()
                    .setCreator("Inventory Management System");

            workbook.setActiveSheet(0);

            workbook.write(output);

            return output.toByteArray();
        }
    }

    // =============================
    // Create Sheet Title
    // =============================

    // =============================
    // Generate Inventory Valuation Workbook
    // =============================

    public byte[] generateInventoryValuationReport(
            InventoryValuationResponse report,
            ReportExportMetadata metadata
    ) throws IOException {

        try (
                XSSFWorkbook workbook = new XSSFWorkbook();
                ByteArrayOutputStream output =
                        new ByteArrayOutputStream()
        ) {

            CellStyle titleStyle = createTitleStyle(workbook);
            CellStyle headerStyle = createHeaderStyle(workbook);
            CellStyle textStyle = createTextStyle(workbook);
            CellStyle moneyStyle = createMoneyStyle(workbook);
            CellStyle integerStyle = createIntegerStyle(workbook);
            CellStyle percentStyle = createPercentStyle(workbook);
            CellStyle warningStyle = createWarningStyle(workbook);

            // =============================
            // Sheet 1 - Inventory Summary
            // =============================

            Sheet summarySheet =
                    workbook.createSheet("Inventory Summary");

            createTitle(
                    summarySheet,
                    "INVENTORY VALUATION REPORT",
                    titleStyle
            );

            createTextRow(
                    summarySheet,
                    2,
                    "Snapshot Date",
                    formatDateTime(
                            report.getGeneratedAt(),
                            metadata.timeZone()
                    ) + formatZoneLabel(metadata.timeZone()),
                    textStyle
            );

            createHeader(
                    summarySheet,
                    4,
                    "Financial Indicator",
                    "Value",
                    headerStyle
            );

            createNumberRow(
                    summarySheet,
                    5,
                    "Total Inventory Value",
                    report.getTotalInventoryValue(),
                    textStyle,
                    moneyStyle
            );

            createNumberRow(
                    summarySheet,
                    6,
                    "Potential Revenue",
                    report.getPotentialRevenue(),
                    textStyle,
                    moneyStyle
            );

            createNumberRow(
                    summarySheet,
                    7,
                    "Potential Gross Profit",
                    report.getPotentialGrossProfit(),
                    textStyle,
                    moneyStyle
            );

            BigDecimal margin =
                    report.getPotentialProfitMargin();

            createNumberRow(
                    summarySheet,
                    8,
                    "Potential Profit Margin",
                    margin == null
                            ? null
                            : margin.movePointLeft(2),
                    textStyle,
                    percentStyle
            );

            createWarningRow(
                    summarySheet,
                    10,
                    "Potential revenue and profit are estimates "
                            + "based on current stock, recorded costs "
                            + "and selling prices. They are not realized earnings.",
                    warningStyle
            );

            configureSheet(summarySheet, 5);

            // =============================
            // Sheet 2 - Inventory Statistics
            // =============================

            Sheet statisticsSheet =
                    workbook.createSheet("Inventory Statistics");

            createTitle(
                    statisticsSheet,
                    "INVENTORY STATISTICS",
                    titleStyle
            );

            createHeader(
                    statisticsSheet,
                    2,
                    "Inventory Indicator",
                    "Value",
                    headerStyle
            );

            createNumberRow(
                    statisticsSheet,
                    3,
                    report.getProductsWithInvalidQuantity() > 0
                            ? "Known Stock Units (Partial)"
                            : "Total Stock Units",
                    BigDecimal.valueOf(
                            report.getTotalStockUnits()
                    ),
                    textStyle,
                    integerStyle
            );

            createNumberRow(
                    statisticsSheet,
                    4,
                    "Total Products",
                    BigDecimal.valueOf(
                            report.getTotalProducts()
                    ),
                    textStyle,
                    integerStyle
            );

            createNumberRow(
                    statisticsSheet,
                    5,
                    "In Stock Products",
                    BigDecimal.valueOf(
                            report.getInStockProducts()
                    ),
                    textStyle,
                    integerStyle
            );

            createNumberRow(
                    statisticsSheet,
                    6,
                    "Out of Stock Products",
                    BigDecimal.valueOf(
                            report.getOutOfStockProducts()
                    ),
                    textStyle,
                    integerStyle
            );

            createTextRow(
                    statisticsSheet,
                    7,
                    "Data Quality",
                    report.isDataComplete()
                            ? "Complete"
                            : "Incomplete",
                    report.isDataComplete()
                            ? textStyle
                            : warningStyle
            );

            configureSheet(statisticsSheet, 3);

            // =============================
            // Sheet 3 - Data Quality
            // =============================

            Sheet qualitySheet =
                    workbook.createSheet("Data Quality");

            createTitle(
                    qualitySheet,
                    "INVENTORY DATA QUALITY",
                    titleStyle
            );

            createHeader(
                    qualitySheet,
                    2,
                    "Data Quality Indicator",
                    "Value",
                    headerStyle
            );

            createNumberRow(
                    qualitySheet,
                    3,
                    "Products With Invalid Cost",
                    BigDecimal.valueOf(
                            report.getProductsWithInvalidCost()
                    ),
                    textStyle,
                    integerStyle
            );

            createNumberRow(
                    qualitySheet,
                    4,
                    "Products With Invalid Selling Price",
                    BigDecimal.valueOf(
                            report.getProductsWithInvalidSellingPrice()
                    ),
                    textStyle,
                    integerStyle
            );

            createNumberRow(
                    qualitySheet,
                    5,
                    "Products With Invalid Quantity",
                    BigDecimal.valueOf(
                            report.getProductsWithInvalidQuantity()
                    ),
                    textStyle,
                    integerStyle
            );

            createNumberRow(
                    qualitySheet,
                    6,
                    "Known Inventory Value",
                    report.getKnownInventoryValue(),
                    textStyle,
                    moneyStyle
            );

            createNumberRow(
                    qualitySheet,
                    7,
                    "Known Potential Revenue",
                    report.getKnownPotentialRevenue(),
                    textStyle,
                    moneyStyle
            );

            createTextRow(
                    qualitySheet,
                    8,
                    "Inventory Value Complete",
                    report.isInventoryValueComplete()
                            ? "Yes"
                            : "No",
                    textStyle
            );

            createTextRow(
                    qualitySheet,
                    9,
                    "Potential Revenue Complete",
                    report.isPotentialRevenueComplete()
                            ? "Yes"
                            : "No",
                    textStyle
            );

            createTextRow(
                    qualitySheet,
                    10,
                    "Data Complete",
                    report.isDataComplete()
                            ? "Yes"
                            : "No",
                    textStyle
            );

            createTextRow(
                    qualitySheet,
                    11,
                    "Snapshot Date",
                    formatDateTime(
                            report.getGeneratedAt(),
                            metadata.timeZone()
                    ) + formatZoneLabel(metadata.timeZone()),
                    textStyle
            );

            if (!report.isDataComplete()) {

                createWarningRow(
                        qualitySheet,
                        13,
                        "Incomplete Inventory Data: "
                                + "Known values may represent partial totals. "
                                + "Unavailable financial indicators "
                                + "are displayed as N/A.",
                        warningStyle
                );
            }

            configureSheet(qualitySheet, 3);

            // =============================
            // Workbook Metadata
            // =============================

            workbook.getProperties()
                    .getCoreProperties()
                    .setTitle("Inventory Valuation Report");

            workbook.getProperties()
                    .getCoreProperties()
                    .setCreator("Inventory Management System");

            workbook.setActiveSheet(0);

            workbook.write(output);

            return output.toByteArray();
        }
    }


    private void createTitle(
            Sheet sheet,
            String title,
            CellStyle style
    ) {

        Row row = sheet.createRow(0);

        row.setHeightInPoints(36);

        Cell firstCell = row.createCell(0);
        firstCell.setCellValue(title);
        firstCell.setCellStyle(style);

        Cell secondCell = row.createCell(1);
        secondCell.setCellStyle(style);

        sheet.addMergedRegion(
                new CellRangeAddress(0, 0, 0, 1)
        );
    }

    // =============================
    // Create Table Header
    // =============================

    private void createHeader(
            Sheet sheet,
            int rowIndex,
            String firstColumn,
            String secondColumn,
            CellStyle style
    ) {

        Row row = sheet.createRow(rowIndex);

        row.setHeightInPoints(25);

        Cell firstCell = row.createCell(0);
        firstCell.setCellValue(firstColumn);
        firstCell.setCellStyle(style);

        Cell secondCell = row.createCell(1);
        secondCell.setCellValue(secondColumn);
        secondCell.setCellStyle(style);
    }

    // =============================
    // Create Text Row
    // =============================

    private void createTextRow(
            Sheet sheet,
            int rowIndex,
            String label,
            String value,
            CellStyle style
    ) {

        Row row = sheet.createRow(rowIndex);

        row.setHeightInPoints(23);

        Cell labelCell = row.createCell(0);
        labelCell.setCellValue(label);
        labelCell.setCellStyle(style);

        Cell valueCell = row.createCell(1);
        valueCell.setCellValue(value);
        valueCell.setCellStyle(style);
    }

    // =============================
    // Create Numeric Row
    // =============================

    private void createNumberRow(
            Sheet sheet,
            int rowIndex,
            String label,
            BigDecimal value,
            CellStyle textStyle,
            CellStyle numberStyle
    ) {

        Row row = sheet.createRow(rowIndex);

        row.setHeightInPoints(23);

        Cell labelCell = row.createCell(0);
        labelCell.setCellValue(label);
        labelCell.setCellStyle(textStyle);

        Cell valueCell = row.createCell(1);

        if (value == null) {

            valueCell.setCellValue("N/A");
            valueCell.setCellStyle(textStyle);

        } else {

            valueCell.setCellValue(value.doubleValue());
            valueCell.setCellStyle(numberStyle);
        }
    }

    // =============================
    // Create Warning Row
    // =============================

    private void createWarningRow(
            Sheet sheet,
            int rowIndex,
            String message,
            CellStyle style
    ) {

        Row row = sheet.createRow(rowIndex);

        row.setHeightInPoints(65);

        Cell firstCell = row.createCell(0);
        firstCell.setCellValue(message);
        firstCell.setCellStyle(style);

        Cell secondCell = row.createCell(1);
        secondCell.setCellStyle(style);

        sheet.addMergedRegion(
                new CellRangeAddress(
                        rowIndex,
                        rowIndex,
                        0,
                        1
                )
        );
    }

    // =============================
    // Configure Worksheet
    // =============================

    private void configureSheet(
            Sheet sheet,
            int frozenRows
    ) {

        sheet.setColumnWidth(0, 48 * 256);
        sheet.setColumnWidth(1, 32 * 256);

        sheet.createFreezePane(0, frozenRows);

        sheet.setDisplayGridlines(false);

        sheet.setFitToPage(true);

        PrintSetup printSetup = sheet.getPrintSetup();

        printSetup.setPaperSize(PrintSetup.A4_PAPERSIZE);
        printSetup.setLandscape(false);
        printSetup.setFitWidth((short) 1);
        printSetup.setFitHeight((short) 1);
    }

    // =============================
    // Title Style
    // =============================

    private CellStyle createTitleStyle(
            XSSFWorkbook workbook
    ) {

        XSSFCellStyle style = workbook.createCellStyle();

        style.setFillForegroundColor(
                rgb(23, 23, 23)
        );

        style.setFillPattern(
                FillPatternType.SOLID_FOREGROUND
        );

        Font font = workbook.createFont();

        font.setBold(true);
        font.setFontHeightInPoints((short) 16);
        font.setColor(IndexedColors.WHITE.getIndex());

        style.setFont(font);

        style.setVerticalAlignment(
                VerticalAlignment.CENTER
        );

        return style;
    }

    // =============================
    // Header Style
    // =============================

    private CellStyle createHeaderStyle(
            XSSFWorkbook workbook
    ) {

        XSSFCellStyle style = workbook.createCellStyle();

        style.setFillForegroundColor(
                rgb(212, 175, 55)
        );

        style.setFillPattern(
                FillPatternType.SOLID_FOREGROUND
        );

        Font font = workbook.createFont();

        font.setBold(true);
        font.setFontHeightInPoints((short) 11);

        style.setFont(font);

        style.setVerticalAlignment(
                VerticalAlignment.CENTER
        );

        return style;
    }

    // =============================
    // Standard Text Style
    // =============================

    private CellStyle createTextStyle(
            XSSFWorkbook workbook
    ) {

        CellStyle style = workbook.createCellStyle();

        Font font = workbook.createFont();

        font.setFontHeightInPoints((short) 11);

        style.setFont(font);

        style.setVerticalAlignment(
                VerticalAlignment.CENTER
        );

        style.setBorderBottom(BorderStyle.THIN);

        style.setBottomBorderColor(
                IndexedColors.GREY_25_PERCENT.getIndex()
        );

        return style;
    }

    // =============================
    // Money Style
    // =============================

    private CellStyle createMoneyStyle(
            XSSFWorkbook workbook
    ) {

        CellStyle style = createTextStyle(workbook);

        DataFormat format = workbook.createDataFormat();

        style.setDataFormat(
                format.getFormat(
                        "#,##0.00;[Red](#,##0.00)"
                )
        );

        style.setAlignment(HorizontalAlignment.RIGHT);

        return style;
    }

    // =============================
    // Integer Style
    // =============================

    private CellStyle createIntegerStyle(
            XSSFWorkbook workbook
    ) {

        CellStyle style = createTextStyle(workbook);

        style.setDataFormat(
                workbook.createDataFormat()
                        .getFormat("#,##0")
        );

        style.setAlignment(HorizontalAlignment.RIGHT);

        return style;
    }

    // =============================
    // Percentage Style
    // =============================

    private CellStyle createPercentStyle(
            XSSFWorkbook workbook
    ) {

        CellStyle style = createTextStyle(workbook);

        style.setDataFormat(
                workbook.createDataFormat()
                        .getFormat("0.00%;[Red](0.00%)")
        );

        style.setAlignment(HorizontalAlignment.RIGHT);

        return style;
    }

    // =============================
    // Warning Style
    // =============================

    private CellStyle createWarningStyle(
            XSSFWorkbook workbook
    ) {

        XSSFCellStyle style = workbook.createCellStyle();

        style.setFillForegroundColor(
                rgb(255, 247, 229)
        );

        style.setFillPattern(
                FillPatternType.SOLID_FOREGROUND
        );

        Font font = workbook.createFont();

        font.setBold(true);
        font.setFontHeightInPoints((short) 10);

        style.setFont(font);

        style.setWrapText(true);

        style.setVerticalAlignment(
                VerticalAlignment.CENTER
        );

        return style;
    }

    // =============================
    // RGB Color Helper
    // =============================

    private XSSFColor rgb(int red, int green, int blue) {

        return new XSSFColor(
                new byte[]{
                        (byte) red,
                        (byte) green,
                        (byte) blue
                },
                null
        );
    }
}
