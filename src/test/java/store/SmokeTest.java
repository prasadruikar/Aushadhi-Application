package store;
import java.net.*;
import java.net.http.*;
import java.util.regex.*;
import java.util.UUID;
import java.time.*;
import static java.net.http.HttpRequest.BodyPublishers.*;
import static org.springframework.boot.SpringApplication.run;

class SmokeTest {
 static String base,token="";
 static HttpClient client=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
 static String call(String path,String data,int expected)throws Exception{
  var b=HttpRequest.newBuilder(URI.create(base+path)).header("X-CSRF-TOKEN",token);
  if(data!=null)b.header("Content-Type",path.equals("/login")?"application/x-www-form-urlencoded":"application/json").POST(ofString(data));
  var r=client.send(b.build(),HttpResponse.BodyHandlers.ofString());
  if(r.statusCode()!=expected)throw new AssertionError(path+" "+r.statusCode()+" "+r.body());
  return r.body();
 }
 static String field(String s,String key){var m=Pattern.compile("\""+key+"\":\"([^\"]+)").matcher(s);if(!m.find())throw new AssertionError(s);return m.group(1);}
 static void require(boolean b){if(!b)throw new AssertionError();}
 @org.junit.jupiter.api.Test void workflow(@org.junit.jupiter.api.io.TempDir java.nio.file.Path folder)throws Exception{
  var config=folder.resolve("application.properties");
  LoginSettings.save(config,"dispensary","first-password");
  LoginSettings.save(config,"pharmacy","testpassword");
  require(!java.nio.file.Files.readString(config).contains("testpassword"));
  try(var ctx=run(store.Application.class,"--server.port=0","--spring.datasource.username=sa","--spring.datasource.password=","--spring.datasource.driver-class-name=org.h2.Driver","--spring.datasource.url=jdbc:h2:mem:smoke;MODE=Oracle","--spring.config.additional-location="+config.toUri())){
   base="http://127.0.0.1:"+ctx.getEnvironment().getProperty("local.server.port");
   String stock="/api/stock",bills="/api/bills";
   call(stock,null,302);
   call("/login.html",null,200);
   token=field(call("/token",null,200),"token");
   for(String invalid:java.util.List.of("username=dispensary&password=first-password","username=admin&password=testpassword","username=pharmacy&password=wrong")){
       call("/login",invalid,302);
       call(stock,null,302);
       token=field(call("/token",null,200),"token");
   }
   call("/login","username=pharmacy&password=testpassword",302);
   token=field(call("/token",null,200),"token");
   call("/",null,200);
   String sample="{\"name\":\"Herb\",\"batch\":\"B1\",\"received\":5,\"purchaseRate\":2.5,\"purchaseRateGst\":3,\"packMrp\":7,\"price\":6.50,\"expiry\":\"2099-10-01\"}";
   require(call(stock,sample.replace("2099-10-01\"", "2099-10-01\",\"purchaseDate\":\"2100-01-01\""),400).contains("Expiry date"));
   require(call(stock,sample.replace("6.50","100000000"),400).contains("Selling price"));
   require(call(stock,sample.replace("B1","  "),400).contains("batch number"));
   require(call(stock,null,200).equals("[]"));
   call(stock,sample,200);
   String id=field(call(stock,null,200),"id");
   String order="{\"id\":\""+UUID.randomUUID()+"\",\"opd\":\"OP1\",\"patient\":\"Test\",\"payment\":\"Cash\",\"items\":[{\"id\":\""+id+"\",\"qty\":2}]}";
   require(call(bills,order.replace("Test","  "),400).contains("patient name"));
   require(call(bills,order.replace("Cash","Other"),400).contains("payment"));
   String withPhone=order.replace("\"patient\"", "\"phone\":\"+91 98765\u201143210\",\"patient\"");
   require(call(bills,withPhone.replace("98765","abc"),400).contains("phone number"));
   call(bills,order.replace("]}",",{\"id\":\"zz\",\"qty\":1}]}"),400);
   require(call(stock,null,200).contains("\"qty\":5"));
   call(bills,withPhone,200);
   String removeId=UUID.randomUUID().toString();
   String second=withPhone.replace(field(order,"id"),removeId);
   call(bills,second,200);
   var request=HttpRequest.newBuilder(URI.create(base+bills+"/"+removeId))
       .header("X-CSRF-TOKEN",token).header("Content-Type","application/json");
   var wrong=request.method("DELETE",ofString("{\"number\":\"wrong\"}")).build();
   require(client.send(wrong,HttpResponse.BodyHandlers.ofString()).statusCode()==400);
   require(call(stock,null,200).contains("\"qty\":1"));
   require(call(bills+"?id="+removeId,null,200).contains(removeId));
   var confirmed=request.method("DELETE",ofString("{\"number\":\""+removeId.substring(0,8).toUpperCase()+"\"}")).build();
   require(client.send(confirmed,HttpResponse.BodyHandlers.ofString()).statusCode()==200);
   require(client.send(confirmed,HttpResponse.BodyHandlers.ofString()).statusCode()==400);
   require(call(bills+"?id="+removeId,null,200).equals("[]"));
   require(!call(bills,null,200).contains(removeId));
   String saved=call(stock,null,200);
   require(saved.contains("\"qty\":3"));
   call(stock,saved.substring(1,saved.length()-1).replace("Herb","Changed").replace("\"received\":null","\"received\":0"),200);
   String recent=call(bills,null,200);
   require(recent.contains("+919876543210") && recent.contains("OP1") && recent.contains("\"discount\":1.3") && recent.contains("Herb") && !recent.contains("Changed"));
   require(call(bills+"?month="+YearMonth.now(ZoneId.of("Asia/Kolkata")),null,200).equals(recent));
   require(call(bills+"?month=2000-02",null,200).equals("[]"));
   var delete=HttpRequest.newBuilder(URI.create(base+stock+"/"+id+"/4")).header("X-CSRF-TOKEN",token).DELETE().build();
   require(client.send(delete,HttpResponse.BodyHandlers.ofString()).statusCode()==200);
   require(call(stock,null,200).equals("[]") && call(bills,null,200).equals(recent));
   String liquid=sample.replace("\"name\"", "\"saleType\":\"SYRUP_BOTTLE\",\"name\"");
   call(stock,liquid,400);
   call(stock,liquid.replace("\"received\":5","\"received\":50,\"bottleMl\":100"),200);
   String liquidId=field(call(stock,null,200),"id");
   for(int i=0;i<11;i++) {
       String sale=order.replace(id,liquidId).replace(field(order,"id"),UUID.randomUUID().toString());
       call(bills,sale.replace("\"qty\":2","\"qty\":2,\"revision\":"+i),200);
   }
   require(call(bills+"/count",null,200).equals("12"));
   require(call(bills+"?page=1",null,200).split("\"patient\"").length==3);
   String search=bills+"/search";
   String matches=call(search,"{\"term\":\" eS \",\"page\":0}",200);
   require(matches.contains("\"count\":12") && matches.split("\"patient\"").length==11);
   require(call(search,"{\"term\":\"p1\",\"page\":1}",200).split("\"patient\"").length==3);
   require(call(search,"{\"term\":\"%\",\"page\":0}",200).contains("\"count\":0"));
   call(search,"{\"term\":\"  \",\"page\":0}",400);
   var today=LocalDate.now(ZoneId.of("Asia/Kolkata"));
   var range=call(bills+"?startDate="+today+"&endDate="+today,null,200);
   require(range.contains("\"bottleMl\":100") && range.contains("SYRUP_BOTTLE") && range.split("\"patient\"").length==13);
   call(bills+"?startDate="+today+"&endDate="+today.minusDays(1),null,400);
   call(stock,liquid.replace("SYRUP_BOTTLE","OIL_LOOSE").replace("Herb","Aloe"),200);
   String oil=field(call(stock,null,200),"id");
   call(bills,order.replace(id,oil).replace(field(order,"id"),UUID.randomUUID().toString()),200);
   require(call(stock,null,200).contains("\"qty\":3"));
   require(call(bills,null,200).contains("OIL_LOOSE"));
   call(stock,liquid.replace("SYRUP_BOTTLE","OIL_BOTTLE").replace("Herb","Oil").replace("\"received\":5","\"received\":5,\"bottleMl\":75"),200);
   String oilRow=call(stock,null,200).substring(1).split("\\},\\{")[0]+"}";
   require(oilRow.contains("Aloe"));
   String purchase=oilRow.replace("\"received\":null","\"received\":7").replace("\"qty\":3","\"qty\":500");
   call(stock,purchase,200);
   call(stock,purchase,400);
   require(call(stock,null,200).contains("\"qty\":10"));
   String datedId=UUID.randomUUID().toString();
   String dated=order.replace(field(order,"id"),datedId).replace(id,oil)
       .replace("\"items\"","\"billDate\":\"2020-02-29\",\"items\"")
       .replace("\"qty\":2","\"qty\":4,\"extraPercent\":5");
   dated=dated.replace("]}",",{\"id\":\""+liquidId+"\",\"qty\":2}]}");
   call(bills,dated.replace("2020-02-29","2099-01-01"),400);
   call(bills,dated.replace("Percent\":5","Percent\":91"),400);
   call(bills,dated,200);
   String original=call(bills+"?month=2020-02",null,200);
   require(original.contains("\"discount\":3.9") && original.contains(datedId));
   String revised=dated.replace("\"qty\":4","\"qty\":2").replace("\"items\"","\"version\":0,\"items\"");
   var edit=HttpRequest.newBuilder(URI.create(base+bills+"/"+datedId)).header("X-CSRF-TOKEN",token).header("Content-Type","application/json");
   require(client.send(edit.PUT(ofString(revised.replace("\"qty\":2","\"qty\":99"))).build(),HttpResponse.BodyHandlers.ofString()).statusCode()==400);
   var put=edit.PUT(ofString(revised)).build();
   require(client.send(put,HttpResponse.BodyHandlers.ofString()).statusCode()==200);
   require(client.send(put,HttpResponse.BodyHandlers.ofString()).statusCode()==400);
   require(call(stock,null,200).contains("\"qty\":8"));
   require(call(bills+"?id="+datedId,null,200).contains("\"discount\":1.95"));
   String noBase=revised.replace("\"version\":0","\"version\":1")
       .replace("\"id\":\""+liquidId+"\"","\"id\":\""+liquidId+"\",\"standardDiscount\":false");
   require(client.send(edit.PUT(ofString(noBase)).build(),HttpResponse.BodyHandlers.ofString()).statusCode()==200);
   String mixed=call(bills+"?id="+datedId,null,200);
   require(mixed.contains("\"standardDiscount\":false") && mixed.contains("\"standardDiscount\":true"));
   var singleDay=HttpRequest.newBuilder(URI.create(base+"/api/export?startDate=2020-02-29&endDate=2020-02-29")).GET().build();
   var daily=client.send(singleDay,HttpResponse.BodyHandlers.ofByteArray());
   try(var book=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(daily.body()))){
       require(book.getSheet("Patient Bill").getLastRowNum()==2);
       require(book.getSheet("Bill Summary").getLastRowNum()==1);
       require(book.getSheet("Sale Register").getLastRowNum()==2);
       require(book.getSheet("Master Stock").getLastRowNum()==0);
       require(book.getSheet("Monthly Summary").getLastRowNum()==1);
       require(book.getSheet("Medicine Sales").getLastRowNum()==2);
       require(book.getSheetAt(0).getRow(2).getCell(7).getNumericCellValue()==0);
   }
   call("/api/export?startDate=2020-03-01&endDate=2020-02-29",null,400);
   var download=HttpRequest.newBuilder(URI.create(base+"/api/export?startDate=2020-02-29&endDate="+today)).GET().build();
   var result=client.send(download,HttpResponse.BodyHandlers.ofByteArray());
   require(result.statusCode()==200);
   try(var book=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(result.body()))){
       require(book.getNumberOfSheets()==6);
       var details=book.getSheetAt(0);
       require(details.getSheetName().equals("Patient Bill") && details.getLastRowNum()==15);
       require(details.getRow(0).getLastCellNum()==10);
       var first=details.getRow(1);
       var last=details.getRow(2);
       require(first.getCell(0).getNumericCellValue()==1);
       require(first.getCell(1).getLocalDateTimeCellValue().toLocalDate().equals(LocalDate.of(2020,2,29)));
       require(first.getCell(2).getStringCellValue().equals("OP1"));
       require(first.getCell(3).getStringCellValue().equals("Test"));
       require(first.getCell(4).getStringCellValue().startsWith("Aloe"));
       require(last.getCell(4).getStringCellValue().startsWith("Herb"));
       for(int i=0;i<4;i++) require(last.getCell(i).getCellType()==org.apache.poi.ss.usermodel.CellType.BLANK);
       require(first.getCell(9).getCellType()==org.apache.poi.ss.usermodel.CellType.BLANK);
       require(last.getCell(9).getNumericCellValue()==24.05);
       require(book.getFontAt(last.getCell(9).getCellStyle().getFontIndex()).getColor()==org.apache.poi.ss.usermodel.IndexedColors.RED.getIndex());
       require(details.getRow(3).getCell(0).getNumericCellValue()==2);
       require(book.getSheet("Sale Register").getLastRowNum()==16);
       require(book.getSheet("Master Stock").getRow(0).getCell(4).getStringCellValue().equals("1 Tab in gram"));
       var overview=book.getSheet("Bill Summary");
       require(overview.getLastRowNum()==15);
       String names=overview.getRow(1).getCell(3).getStringCellValue();
       require(names.contains("Aloe  -  2 mL") && names.contains("Herb  -  2 Syrup bottle"));
       for(var sheet:book)for(var row:sheet)for(var cell:row)
           require(!cell.toString().matches("(?i).*[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}.*"));
       require(book.getSheet("Monthly Summary").getLastRowNum()==2);
       require(book.getSheet("Medicine Sales").getLastRowNum()==3);
   }
   var historicalDelete=HttpRequest.newBuilder(URI.create(base+bills+"/"+datedId))
       .header("X-CSRF-TOKEN",token).header("Content-Type","application/json")
       .method("DELETE",ofString("{\"number\":\""+datedId.substring(0,8)+"\"}")).build();
   require(client.send(historicalDelete,HttpResponse.BodyHandlers.ofString()).statusCode()==200);
   require(call(bills+"?month=2020-02",null,200).equals("[]"));
   require(call(stock,null,200).contains("\"qty\":10"));
   System.out.println("SMOKE PASSED");
  }
 }
}
