package com.cpdts.service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntFunction;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.cpdts.security.CpdtsPrincipal;
import com.cpdts.security.Permissions;
import com.cpdts.web.ReportingController.Basis;
import com.cpdts.web.ReportingController.Page;

/** Bounded, company-scoped exports. Each export is one snapshot and an audited action. */
@Service
public class ReportExportService {
    private static final int LIMIT = 2000;
    private static final int SIZE = 100;
    private final ReportingService reports;
    private final JdbcTemplate jdbc;
    private final AccessControlService access;

    public ReportExportService(ReportingService reports, JdbcTemplate jdbc, AccessControlService access) {
        this.reports = reports; this.jdbc = jdbc; this.access = access;
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public byte[] export(long companyId, String format, String kind, String q, Long customerId, boolean overdueOnly,
            String status, String method, LocalDate from, LocalDate to) {
        if (!List.of("csv", "xlsx", "pdf").contains(format)) throw new IllegalArgumentException("Unsupported export format");
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof CpdtsPrincipal p))
            throw new AccessDeniedException("no authenticated actor");
        access.requirePermission(p.userId(), companyId, Permissions.REPORT_VIEW);
        String company = jdbc.queryForObject("SELECT code FROM companies WHERE id=?", String.class, companyId);
        List<List<String>> rows = new ArrayList<>();
        // Prefix each data row with the context needed to interpret the figures.
        switch (kind) {
            case "customers" -> {
                header(rows, "customer_code", "customer_name", "account_status", "gross_outstanding_tzs",
                        "overdue_tzs", "verified_unallocated_credit_tzs");
                collect(n -> reports.customers(companyId,n,SIZE,q), (b,c) ->
                    row(rows,company,b,c.customerCode(),c.customerName(),c.customerStatus(),
                        c.outstandingAmount(),c.overdueAmount(),c.unallocatedCredit()));
            }
            case "invoices" -> {
                header(rows, "invoice_number", "customer_name", "issue_date", "due_date", "current_state",
                        "invoice_total_tzs", "outstanding_tzs");
                collect(n -> reports.invoices(companyId,n,SIZE,q,customerId,overdueOnly), (b,i) ->
                    row(rows,company,b,i.invoiceNumber(),i.customerName(),i.issueDate(),i.dueDate(),
                        i.derivedStatus(),i.totalAmount(),i.outstandingAmount()));
            }
            case "payments" -> {
                header(rows, "payment_number", "customer_name", "received_at", "method",
                        "current_status", "amount_tzs", "allocated_tzs", "available_credit_tzs");
                collect(n -> reports.payments(companyId,n,SIZE,q,status,method,customerId,from,to), (b,pay) ->
                    row(rows,company,b,pay.paymentNumber(),pay.customerName(),pay.receivedAt(),pay.method(),
                        pay.status(),pay.amount(),pay.allocatedAmount(),pay.availableCredit()));
            }
            case "statement" -> {
                if (customerId == null || customerId <= 0) throw new IllegalArgumentException("customerId is required");
                var first = reports.statement(companyId,customerId,0,0,SIZE);
                if (first.invoices().totalElements() + first.payments().totalElements() > LIMIT)
                    throw new IllegalArgumentException("Statement exceeds the export row limit");
                header(rows, "record_type", "customer_name", "reference", "date", "state",
                        "amount_tzs", "outstanding_tzs", "allocated_tzs", "verified_unallocated_credit_tzs",
                        "overdue_tzs");
                var c = first.customer();
                row(rows,company,first.basis(),"CURRENT_SUMMARY",c.customerName(),c.customerCode(),null,c.customerStatus(),
                        null,c.outstandingAmount(),null,c.unallocatedCredit(),c.overdueAmount());
                collect(n -> reports.statement(companyId,customerId,n,0,SIZE).invoices(), (b,i) ->
                    row(rows,company,b,"INVOICE",i.customerName(),i.invoiceNumber(),i.issueDate(),i.derivedStatus(),
                        i.totalAmount(),i.outstandingAmount(),null,null,null));
                collect(n -> reports.statement(companyId,customerId,0,n,SIZE).payments(), (b,pay) ->
                    row(rows,company,b,"PAYMENT",pay.customerName(),pay.paymentNumber(),pay.receivedAt(),pay.status(),
                        pay.amount(),null,pay.allocatedAmount(),pay.availableCredit(),null));
            }
            default -> throw new IllegalArgumentException("Unsupported report");
        }
        byte[] result = switch (format) {
            case "csv" -> encode(rows);
            case "xlsx" -> ReportDocumentEncoder.xlsx(rows);
            case "pdf" -> ReportDocumentEncoder.pdf(rows, company, kind);
            default -> throw new IllegalArgumentException("Unsupported export format");
        };
        // No customer name, search terms, notes, or payment evidence are copied into this event.
        jdbc.update("""
                INSERT INTO audit_logs(company_id,actor_user_id,action,entity_type,entity_id,after_data)
                VALUES (?,?,'REPORT_EXPORTED','REPORT',?,jsonb_build_object('kind',?::text,'format',?::text,'rows',?::integer))
                """, companyId,p.userId(),"statement".equals(kind) ? customerId : null,kind,format.toUpperCase(java.util.Locale.ROOT),rows.size()-1);
        return result;
    }

    private interface Consumer<T> { void accept(Basis basis, T row); }
    private static <T> void collect(IntFunction<Page<T>> fetch, Consumer<T> consumer) {
        Page<T> page = fetch.apply(0);
        if (page.totalElements() > LIMIT) throw new IllegalArgumentException("Export exceeds 2000 rows; narrow the filters");
        Basis basis = page.basis();
        for (int n = 0; n < page.totalPages(); n++) {
            Page<T> current = n == 0 ? page : fetch.apply(n);
            for (T row : current.items()) consumer.accept(basis,row);
        }
    }
    private static void header(List<List<String>> rows,String... columns) {
        List<String> row = new ArrayList<>(List.of("company_code","basis","observed_at","business_date","currency","from","to"));
        row.addAll(Arrays.asList(columns)); rows.add(row);
    }
    private static void row(List<List<String>> rows,String company,Basis b,Object... values) {
        List<String> row = new ArrayList<>();
        for (Object value : new Object[]{company,b.kind(),b.observedAt(),b.businessDate(),b.currency(),b.from(),b.to()})
            row.add(value == null ? "" : value.toString());
        for (Object value : values) row.add(value == null ? "" : value.toString());
        rows.add(row);
    }
    /** RFC 4180 style quoting plus spreadsheet formula injection defense. */
    static byte[] encode(List<List<String>> rows) {
        StringBuilder csv = new StringBuilder("\uFEFF");
        for (List<String> row : rows) {
            for (int j=0;j<row.size();j++) {
                if (j>0) csv.append(',');
                String value = row.get(j);
                String stripped = value.stripLeading();
                if (!stripped.isEmpty() && "=+-@".indexOf(stripped.charAt(0)) >= 0
                        || !value.isEmpty() && (value.charAt(0)=='\t' || value.charAt(0)=='\r' || value.charAt(0)=='\n'))
                    value = "'" + value;
                csv.append('"').append(value.replace("\"", "\"\"")).append('"');
            }
            csv.append("\r\n");
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }
}
