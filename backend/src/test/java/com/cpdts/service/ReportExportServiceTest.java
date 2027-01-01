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
}
