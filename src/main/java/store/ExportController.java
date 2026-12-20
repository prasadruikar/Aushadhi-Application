package store;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.*;
import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
public class ExportController {
    private final JdbcTemplate db;
    ExportController(JdbcTemplate db) { this.db=db; }

    @GetMapping("/api/export")
    @Transactional(readOnly=true, isolation=org.springframework.transaction.annotation.Isolation.SERIALIZABLE)
    public void export(HttpServletResponse response,@RequestParam LocalDate startDate,@RequestParam LocalDate endDate) throws IOException {
        if(startDate.isAfter(endDate)){
            response.sendError(400,"Start date must be on or before end date.");
            return;
        }
        Timestamp from=Timestamp.valueOf(startDate.atStartOfDay());
        Timestamp until=Timestamp.valueOf(endDate.plusDays(1).atStartOfDay());
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Cache-Control","no-store");
        response.setHeader("Content-Disposition","attachment; filename=\"Aushadhi-"+startDate+"-to-"+endDate+".xlsx\"");
        try(var book=new SXSSFWorkbook(100)) {
            var styles=new Styles(book);
            invoices(book,styles,from,until);
            report(book,styles,from,until,"Master Stock","""
                select name,batch,purchase_date,expiry,tablet_grams,purchase_grams,sale_type,bottle_ml,qty,active,maker,
                       opening_stock,purchase_qty,purchase_rate,purchase_rate_gst,pack_mrp,price,
                       cost,qty*cost,qty*price
                from med_stock where purchase_date>=? and purchase_date<? order by active desc,lower(name),expiry
                ""","Medicine Name|Batch No.|Purchase Date|Expiry Date|1 Tab in gram|Grm|Sold as|Bottle size (mL)|Available stock|Status|Manufacturer|Opening stock|Purchased stock|Purchase rate|With GST|Product MRP|Selling price|Unit cost|Stock at cost|Stock at selling price");
            String totals="sum(qty*price),sum(coalesce(discount,0)),sum(qty*price-coalesce(discount,0)),"
                +"sum(qty*cost),sum(qty*(price-cost)-coalesce(discount,0))";
            String amounts="|Before discount|Discount|Net sales|Cost of sales|Gross profit";
            report(book,styles,from,until,"Medicine Sales","select l.name,coalesce(l.sale_type,'TABLET'),l.bottle_ml,sum(qty),"
                +totals+" from med_line l join med_bill b on b.id=l.bill_id where b.deleted_at is null and b.issued>=? and b.issued<? "
                +"group by l.name,coalesce(l.sale_type,'TABLET'),l.bottle_ml order by 7 desc",
                "Medicine|Sold as|Bottle size (mL)|Quantity sold"+amounts);
            report(book,styles,from,until,"Monthly Summary","select to_char(b.issued,'YYYY-MM'),count(distinct b.id),"
                +totals+" from med_line l join med_bill b on b.id=l.bill_id where b.deleted_at is null and b.issued>=? and b.issued<? "
                +"group by to_char(b.issued,'YYYY-MM') order by 1 desc","Month|Bills"+amounts);
            book.write(response.getOutputStream());
        }
    }

    private void invoices(SXSSFWorkbook book,Styles styles,Timestamp from,Timestamp until){
        var details=new Report(book,styles,"Patient Bill",
            "SR.NO.|Date|OPD No.|Patient Name|Medicine Name|MRP|Quantity|Discount|Final Amount|Patient Total");
        var register=new Report(book,styles,"Sale Register",
            "Patient name|OPD number|Bill date|Medicine|Quantity|Unit|Selling price|Before discount|Discount|Final amount|Bill total|Status|Payment|Batch|Expiry date|Standard discount %|Extra discount %|Unit cost|Gross profit|Phone|Cancelled on");
        var overview=new Report(book,styles,"Bill Summary",
            "Patient name|OPD number|Bill date|Medicines and quantities|Status|Payment|Before discount|Discount|Bill total|Cost of sales|Gross profit|Phone|Cancelled on");
        // Use the internal bill key only to group adjacent rows, including distinct bills for the same patient.
        db.query("""
            select b.id,b.patient,b.opd,b.issued,b.payment,b.phone,b.deleted_at,
                   l.name,l.batch,l.expiry,l.qty,l.sale_type,l.bottle_ml,l.price,l.cost,
                   coalesce(l.standard_discount,1) standard_discount,coalesce(l.discount,0) discount,coalesce(l.extra_percent,0) extra_percent
            from med_bill b join med_line l on l.bill_id=b.id
            where b.issued>=? and b.issued<?
            order by b.issued,b.id,lower(l.name),l.batch,l.medicine
            """,(ResultSetExtractor<Void>)rs->{
            int group=0,serial=0;
            boolean more=rs.next();
            while(more){
                String key=rs.getString("id"),patient=rs.getString("patient"),opd=rs.getString("opd"),
                    phone=rs.getString("phone"),payment=rs.getString("payment");
                Timestamp issued=rs.getTimestamp("issued"),cancelled=rs.getTimestamp("deleted_at");
                String status=cancelled==null?"Active":"Cancelled";
                if(cancelled==null)serial++;
                var names=new StringJoiner("\n");
                BigDecimal before=BigDecimal.ZERO,off=BigDecimal.ZERO,cost=BigDecimal.ZERO;
                int count=0;
                do{
                    String medicine=rs.getString("name"),unit=unit(rs.getString("sale_type"),rs.getInt("bottle_ml"));
                    int qty=rs.getInt("qty");
                    BigDecimal rate=rs.getBigDecimal("price"),unitCost=rs.getBigDecimal("cost"),
                        gross=rate.multiply(BigDecimal.valueOf(qty)),discount=rs.getBigDecimal("discount"),
                        net=gross.subtract(discount),expense=unitCost.multiply(BigDecimal.valueOf(qty));
                    before=before.add(gross);
                    off=off.add(discount);
                    cost=cost.add(expense);
                    names.add(medicine+"  -  "+qty+" "+unit);
                    count++;
                    Object[] line={patient,opd,issued,medicine,qty,unit,rate,gross,discount,net,null,status,payment,
                        rs.getString("batch"),rs.getDate("expiry"),rs.getInt("standard_discount")==1?0.10:0,rs.getBigDecimal("extra_percent").movePointLeft(2),
                        unitCost,net.subtract(expense),phone,cancelled};
                    more=rs.next();
                    boolean last=!more || !key.equals(rs.getString("id"));
                    if(last)line[10]=before.subtract(off);
                    register.add(group,line);
                    if(cancelled==null){
                        boolean first=count==1;
                        String label=unit.equals("Tablet")?medicine:medicine+" - "+unit;
                        details.add(serial,first?serial:null,first?issued.toLocalDateTime().toLocalDate():null,
                            first?opd:null,first?patient:null,label,rate,qty,discount,net,last?before.subtract(off):null);
                    }
                    if(last)break;
                }while(true);
                var total=before.subtract(off);
                var row=overview.add(group,patient,opd,issued,names.toString(),status,payment,before,off,total,
                    cost,total.subtract(cost),phone,cancelled);
                row.setHeightInPoints(Math.min(405,12+18*count));
                group++;
            }
            return null;
        },from,until);
        register.finish();
        details.finish();
        overview.finish();
    }

    private static String unit(String type,int ml){
        return switch(type==null?"TABLET":type){
            case "OIL_LOOSE" -> "mL (loose oil)";
            case "OIL_BOTTLE" -> "Oil bottle ("+ml+" mL)";
            case "SYRUP_BOTTLE" -> "Syrup bottle ("+ml+" mL)";
            default -> "Tablet";
        };
    }

    private void report(SXSSFWorkbook book,Styles styles,Timestamp from,Timestamp until,String name,String sql,String headings){
        var sheet=new Report(book,styles,name,headings);
        db.query(sql,(ResultSetExtractor<Void>)rs->{
            int index=0;
            while(rs.next()){
                Object[] values=new Object[sheet.headers.length];
                for(int i=0;i<values.length;i++){
                    int col=i+1;
                    values[i]=switch(sheet.headers[i]){
                        case "Expiry Date","Purchase Date" -> rs.getDate(col);
                        case "Status" -> rs.getInt(col)==1?"Active":"Archived";
                        case "Sold as" -> unit(rs.getString(col),rs.getInt(col+1));
                        case "Medicine","Medicine Name","Batch No.","Manufacturer","Month" -> rs.getString(col);
                        default -> rs.getBigDecimal(col);
                    };
                }
                sheet.add(index++,values);
            }
            return null;
        },from,until);
        sheet.finish();
    }

    static class Styles {
        final Workbook book;
        final Map<String,CellStyle> cache=new HashMap<>();
        Styles(Workbook book){this.book=book;}
        CellStyle reference(String title,boolean patient,boolean header,boolean archived){
            String key="ref"+title+patient+header+archived;
            return cache.computeIfAbsent(key,k->{
                var style=(org.apache.poi.xssf.usermodel.XSSFCellStyle)book.createCellStyle();
                var font=book.createFont();
                font.setFontName("Calibri");
                font.setFontHeightInPoints((short)11);
                font.setBold(header);
                font.setColor((header&&!patient?IndexedColors.WHITE:title.equals("Patient Total")?IndexedColors.RED:
                    archived?IndexedColors.DARK_RED:IndexedColors.BLACK).getIndex());
                style.setFont(font);
                style.setVerticalAlignment(VerticalAlignment.CENTER);
                style.setWrapText(header||title.equals("Patient Name")||title.equals("Medicine Name"));
                if(header||!patient&&!title.equals("Medicine Name")&&!title.equals("Manufacturer"))
                    style.setAlignment(HorizontalAlignment.CENTER);
                style.setBorderBottom(BorderStyle.THIN);
                style.setBorderTop(BorderStyle.THIN);
                style.setBorderLeft(BorderStyle.THIN);
                style.setBorderRight(BorderStyle.THIN);
                String color=header?(patient?"DDEBF7":"1F4E78"):archived?"FCE4D6":title.equals("1 Tab in gram")?"FFC7CE":"FFFFFF";
                style.setFillForegroundColor(new org.apache.poi.xssf.usermodel.XSSFColor(
                    java.util.HexFormat.of().parseHex(color),new org.apache.poi.xssf.usermodel.DefaultIndexedColorMap()));
                style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
                String fmt=switch(title){
                    case "Date","Expiry Date","Purchase Date" -> "dd-mm-yyyy";
                    case "1 Tab in gram" -> "0.00##";
                    case "MRP","Discount","Final Amount","Patient Total","Purchase rate","With GST","Product MRP",
                         "Selling price","Unit cost","Stock at cost","Stock at selling price" -> "#,##0.00";
                    default -> "General";
                };
                if(!header)style.setDataFormat(book.createDataFormat().getFormat(fmt));
                return style;
            });
        }
        CellStyle get(String title,int band,boolean cancelled){
            String key=title+band+cancelled;
            return cache.computeIfAbsent(key,k->{
                var style=book.createCellStyle();
                var font=book.createFont();
                boolean header=band==-1,total=title.equals("Bill total")||title.equals("Net sales");
                font.setBold(header||total||title.equals("Patient name"));
                font.setColor((header?IndexedColors.WHITE:cancelled?IndexedColors.DARK_RED:IndexedColors.DARK_TEAL).getIndex());
                style.setFont(font);
                style.setVerticalAlignment(VerticalAlignment.CENTER);
                style.setWrapText(!header && (title.equals("Medicines and quantities")||title.equals("Medicine")||title.equals("Patient name")));
                var fill=header?IndexedColors.DARK_TEAL:cancelled?IndexedColors.ROSE:
                    total?IndexedColors.LIGHT_GREEN:band==0?IndexedColors.WHITE:IndexedColors.LIGHT_TURQUOISE;
                style.setFillForegroundColor(fill.getIndex());
                style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
                if(!header){
                    String fmt=switch(title){
                        case "Bill date","Cancelled on" -> "dd-mmm-yyyy hh:mm";
                        case "Expiry date","Purchase date" -> "dd-mmm-yyyy";
                        case "Standard discount %","Extra discount %" -> "0.00%";
                        case "Selling price","Purchase rate","Product MRP","With GST","Stock at cost","Stock at selling price",
                             "Unit cost","Before discount","Discount","Final amount","Bill total","Net sales","Cost of sales","Gross profit"
                             -> "\"INR \"#,##0.00;[Red]-\"INR \"#,##0.00";
                        default -> "General";
                    };
                    style.setDataFormat(book.createDataFormat().getFormat(fmt));
                }
                return style;
            });
        }
    }

    static class Report {
        final String[] headers;
        final Sheet sheet;
        final Styles styles;
        final boolean patient,stock;
        int rows;
        Report(SXSSFWorkbook book,Styles styles,String name,String titles){
            this.styles=styles;
            patient=name.equals("Patient Bill");
            stock=name.equals("Master Stock");
            headers=titles.split("[|]");
            sheet=book.createSheet(name);
            sheet.setDisplayGridlines(false);
            sheet.createFreezePane(name.startsWith("Bill")||name.startsWith("Patient")?2:1,1);
            sheet.setFitToPage(true);
            sheet.getPrintSetup().setLandscape(true);
            sheet.getPrintSetup().setFitWidth((short)1);
            sheet.getPrintSetup().setFitHeight((short)0);
            sheet.setRepeatingRows(CellRangeAddress.valueOf("1:1"));
            var row=sheet.createRow(0);
            row.setHeightInPoints(patient?21:stock?46:32);
            for(int i=0;i<headers.length;i++){
                String title=headers[i];
                var cell=row.createCell(i);
                cell.setCellValue(title);
                cell.setCellStyle(patient||stock?styles.reference(title,patient,true,false):styles.get("",-1,false));
                int width=switch(title){
                    case "Medicines and quantities" -> 55;
                    case "Medicine","Patient name","Manufacturer" -> 30;
                    case "Bill date","Cancelled on","Unit","Sold as" -> 24;
                    case "Quantity","Status","Bills","Payment" -> 14;
                    default -> 19;
                };
                if(patient)width=new int[]{10,15,16,26,34,13,13,14,17,17}[i];
                if(stock&&i<6)width=new int[]{32,14,17,17,17,13}[i];
                sheet.setColumnWidth(i,256*(patient||stock&&i<6?width:Math.max(width,title.length()+5)));
            }
        }
        Row add(int group,Object... values){
            Row row=sheet.createRow(++rows);
            row.setHeightInPoints(patient||stock?17:31);
            boolean cancelled=false;
            for(int i=0;i<headers.length;i++)
                if(headers[i].equals("Status") && !"Active".equals(values[i]))cancelled=true;
            for(int i=0;i<headers.length;i++){
                Cell cell=row.createCell(i);
                Object value=values[i];
                cell.setCellStyle(patient||stock?styles.reference(headers[i],patient,false,cancelled):styles.get(headers[i],group%2,cancelled));
                if((patient||stock)&&value instanceof String text && (headers[i].equals("Patient Name")||headers[i].equals("Medicine Name"))){
                    int chars=sheet.getColumnWidth(i)/256-3;
                    row.setHeightInPoints(Math.max(row.getHeightInPoints(),17*((text.length()+chars-1)/chars)));
                }
                if(value instanceof LocalDate date){cell.setCellValue(date);continue;}
                if(value instanceof Number n)cell.setCellValue(n.doubleValue());
                else if(value instanceof Timestamp t)cell.setCellValue(t.toLocalDateTime());
                else if(value instanceof java.sql.Date d)cell.setCellValue(d.toLocalDate());
                else if(value!=null)cell.setCellValue(value.toString());
            }
            return row;
        }
        void finish(){sheet.setAutoFilter(new CellRangeAddress(0,rows,0,headers.length-1));}
    }
}
