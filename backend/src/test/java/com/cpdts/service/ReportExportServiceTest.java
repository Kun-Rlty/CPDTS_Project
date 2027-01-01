package com.cpdts.service;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
class ReportExportServiceTest {
    @Test void escapesFormulaAndCsvDelimiters() {
        String csv = new String(ReportExportService.encode(List.of(List.of("=1+1", " \t@SUM(1)", "A,\"B\"", "123.45", "\rHello"))), StandardCharsets.UTF_8);
        assertThat(csv).isEqualTo("\uFEFF\"'=1+1\",\"' \t@SUM(1)\",\"A,\"\"B\"\"\",\"123.45\",\"'\rHello\"\r\n");
    }
    @Test void nativeDocumentsContainExactText() throws Exception {
        var rows=List.of(
            List.of("company_code","basis","observed_at","business_date","currency","from","to","customer","amount"),
            List.of("JMX","CURRENT_BALANCE","2027-01-01T00:00:00Z","2027-01-01","TZS","","","=1+1","123456789012.34"));
        byte[] xlsx=ReportDocumentEncoder.xlsx(rows);
        try (var wb=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(xlsx))) {
            var sheet=wb.getSheetAt(0);
            assertThat(sheet.getRow(1).getCell(7).getCellType()).isEqualTo(org.apache.poi.ss.usermodel.CellType.STRING);
            assertThat(sheet.getRow(1).getCell(7).getStringCellValue()).isEqualTo("=1+1");
            assertThat(sheet.getRow(1).getCell(8).getStringCellValue()).isEqualTo("123456789012.34");
        }
        byte[] pdf=ReportDocumentEncoder.pdf(rows,"JMX","customers");
        try(var doc=org.apache.pdfbox.Loader.loadPDF(pdf)) {
            assertThat(doc.getNumberOfPages()).isEqualTo(1);
            assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(doc)).contains("123456789012.34","JMX","=1+1");
        }
    }
}
