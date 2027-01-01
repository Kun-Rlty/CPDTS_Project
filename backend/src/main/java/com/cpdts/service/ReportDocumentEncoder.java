package com.cpdts.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;

/** Native, bounded documents generated from the same audited, exact-text export rows. */
final class ReportDocumentEncoder {
    private ReportDocumentEncoder() { }

    static byte[] xlsx(List<List<String>> rows) {
        try (var workbook = new XSSFWorkbook(); var bytes = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("CPDTS Report");
            CellStyle header = workbook.createCellStyle();
            Font bold = workbook.createFont(); bold.setBold(true); header.setFont(bold);
            for (int i=0;i<rows.size();i++) {
                var row = sheet.createRow(i);
                for (int j=0;j<rows.get(i).size();j++) {
                    var cell = row.createCell(j);
                    // Strings are intentional: formula injection and IEEE-754 rounding are avoided.
                    cell.setCellValue(rows.get(i).get(j));
                    if (i==0) cell.setCellStyle(header);
                }
            }
            sheet.createFreezePane(0,1);
            for (int j=0;j<rows.getFirst().size();j++) sheet.setColumnWidth(j, 24*256);
            workbook.write(bytes);
            return bytes.toByteArray();
        } catch (IOException e) { throw new IllegalStateException("Could not generate spreadsheet",e); }
    }

    static byte[] pdf(List<List<String>> rows, String company, String kind) {
        if (rows.size() > 501) throw new IllegalArgumentException("PDF export exceeds 500 rows; narrow filters or use CSV/XLSX");
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream bytes = new ByteArrayOutputStream();
             InputStream input = ReportDocumentEncoder.class.getResourceAsStream("/fonts/NotoSans-Regular.ttf")) {
            if (input == null) throw new IllegalStateException("Report font is unavailable");
            PDType0Font font = PDType0Font.load(doc,input);
            // First seven columns are metadata; show them at the top of each page,
            // retaining more space for the financial columns.
            List<String> header = rows.getFirst().subList(7,rows.getFirst().size());
            String context = rows.size() > 1 ? "Basis: " + rows.get(1).get(1) + " | Observed: "
                    + rows.get(1).get(2) + " | Business date: " + rows.get(1).get(3)
                    + " | Currency: TZS" : "No matching records | Currency: TZS";
            String dates = rows.size() > 1 ? "Date filter: " + rows.get(1).get(5) + " to " + rows.get(1).get(6) : "";
            float width = 842, height = 595, margin = 30, column = (width-2*margin)/header.size();
            try (TablePage table = new TablePage(doc,font,company,kind,context,dates,header,column,width,height,margin)) {
                for (int i=1;i<rows.size();i++) table.add(rows.get(i).subList(7,rows.get(i).size()),false);
            }
            doc.save(bytes);
            return bytes.toByteArray();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("PDF cannot render one or more characters; use CSV or XLSX for exact data");
        } catch (IOException e) { throw new IllegalStateException("Could not generate PDF",e); }
    }

    private static final class TablePage implements AutoCloseable {
        final PDDocument doc; final PDType0Font font; final String company,kind,context,dates;
        final List<String> header; final float column,width,height,margin;
        PDPageContentStream content; float y; int page;
        TablePage(PDDocument doc,PDType0Font font,String company,String kind,String context,String dates,
                List<String> header,float column,float width,float height,float margin) throws IOException {
            this.doc=doc; this.font=font; this.company=company; this.kind=kind; this.context=context; this.dates=dates;
            this.header=header;this.column=column;this.width=width;this.height=height;this.margin=margin;
            next();
        }
        void next() throws IOException {
            if (content!=null) content.close();
            PDPage p = new PDPage(new PDRectangle(width,height));doc.addPage(p);
            content=new PDPageContentStream(doc,p);page++;
            text(margin,height-35,14,"CPDTS | " + company + " | " + kind + " | Page " + page);
            text(margin,height-53,8,context);
            text(margin,height-67,8,dates);
            y=height-85; add(header,true);
        }
        void add(List<String> row,boolean isHeader) throws IOException {
            List<List<String>> wrapped=new ArrayList<>(); int lines=1;
            for (String value:row) {
                List<String> parts=wrap(isHeader ? value.replace('_',' ') : value,font,column-8,8);
                wrapped.add(parts);lines=Math.max(lines,parts.size());
            }
            float h=lines*11+8;
            if (!isHeader && y-h<margin) next();
            if (y-h<margin) throw new IllegalArgumentException("Report row exceeds page length");
            for(int j=0;j<row.size();j++) {
                float x=margin+j*column;
                content.addRect(x,y-h,column,h);content.stroke();
                for(int i=0;i<wrapped.get(j).size();i++) text(x+4,y-11-i*11,8,wrapped.get(j).get(i));
            }
            y-=h;
        }
        void text(float x,float y,float size,String text) throws IOException {
            content.beginText(); content.setFont(font,size); content.newLineAtOffset(x,y); content.showText(text);content.endText();
        }
        @Override public void close() throws IOException { if(content!=null)content.close(); }
    }
    /** Wraps instead of truncating long names or amounts. */
    private static List<String> wrap(String raw,PDType0Font font,float width,float size) throws IOException {
        List<String> result=new ArrayList<>();StringBuilder line=new StringBuilder();
        for(int offset=0;offset<raw.length();) {
            int cp=raw.codePointAt(offset);offset+=Character.charCount(cp);
            String ch=Character.isISOControl(cp) ? " " : new String(Character.toChars(cp));
            if (line.length()>0 && font.getStringWidth(line.toString()+ch)*size/1000>width) {
                result.add(line.toString());line.setLength(0);
            }
            line.append(ch);
        }
        result.add(line.toString());return result;
    }
}
