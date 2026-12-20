# Aushadhi on Oracle

The application requires a running external Oracle database (19c or later recommended) and a dedicated schema. SQL Developer is a client for that same database. The deployed app connects to Oracle. Existing local data is not migrated.

## Running on this Windows PC

Stop the backend with Ctrl+C. From the Aushadhi directory run .\Set-Login.cmd in a terminal. Enter your username and a password of at least 12 characters twice. Then run .\Start.cmd and visit http://127.0.0.1:8080. If no local login file exists, Start.cmd runs setup first.

The local application.properties beside Start.cmd holds spring.security.user.name and spring.security.user.password (a BCrypt hash). Spring Security reads these at startup. Protect write access to the directory. Never distribute the local file. Use Set-Login.cmd and restart to change credentials without rebuilding. The old Aushadhi-login.xml is no longer read.

Spring Boot uses jdbc:oracle:thin:@//localhost:1521/FREEPDB1 with the AUSHADHI schema. Launch.ps1 still reads the database password from %LOCALAPPDATA%\\Aushadhi-Oracle.xml. Changing the login does not change Oracle credentials.

Watch the console or run Get-Content .\logs\aushadhi.log -Tail 100 -Wait in another PowerShell terminal. Treat logs as private. SQL parameter tracing is disabled. Logs roll at 10 MB with seven days of history.

In SQL Developer, the medInventory connection uses SYSTEM. To see application tables in that worksheet run

    SELECT owner, table_name FROM all_tables
    WHERE owner = 'AUSHADHI' ORDER BY table_name;

MED_STOCK stores a medicine batch, purchase details, current quantity, unit cost and unit MRP. Opening stock is the database balance before the latest save. Enter only newly purchased units. Saved total = opening stock + new units. Leave purchased stock at zero for a details-only edit. MED_BILL holds patient, OPD, payment and time. MED_LINE links each bill and batch and stores the original unit prices, quantities and combined line discount rounded to paise. Historical lines without a discount retain full value. Summary and sale totals are computed from these records. The workbook informed the fields and formulas. No patient records were imported.

## Configuration and build

For direct Spring Boot execution supply ORACLE_URL (jdbc:oracle:thin:@//host:1521/service), ORACLE_USER, ORACLE_PASSWORD via environment variables and use the local application.properties for login. Keep credentials outside source control. The launcher also accepts these variables.

With JDK 17+ and JAVA_HOME set, run .\mvnw.cmd clean package to rebuild target/Aushadhi.jar. The HTTP integration test uses a disposable H2 database in Oracle compatibility mode. H2 is test-scoped and excluded from the deployed JAR. The test does not validate Oracle-specific DDL or schema permissions.


## Units and reporting

Select Tablet for whole tablets, Oil / loose for whole mL, or Oil / bottle or Syrup / bottle for sealed bottles. For bottles enter the mL in one bottle. All stock, quantity, cost and selling price fields refer to the selected selling unit. Example: six 100 mL syrup bottles are entered as 6 units of size 100. Selling two deducts 2 and reports 200 mL. Loose oil sold in 25 mL quantities deducts 25. Use separate batches for loose and packaged sales. Legacy records without types display as tablets. After a sale the batch's selling unit is fixed to keep stock reversals consistent.

Apply inclusive start and end dates in Indian local time. Sales reports omit deleted invoices. Recent bills are independent of the period. Stock cards always show today's position. Gross profit equals sales before discount less discounts and historical cost of goods sold. The warning shows lines where recorded cost exceeds net proceeds. Confirm the original purchase records before correcting historical figures. Changing inventory today will not change the cost saved on past bills.

## Pricing, dates and returns

Use four prices per selling unit. Purchase rate is before GST. Purchase with GST supplies the cost of new sales. Product MRP is the reference price. Medical selling price is the base for billing. The 10% discount is checked by default on each line. Uncheck it to remove it for that medicine. Extra discount (0 to 90 percentage points) is independent. Review older batches on first edit because their previous unit cost fills the new purchase price fields when no purchase rate was recorded.

Bill date defaults to today in India. Past dates use the current stock balance and prices for new lines. Expiry is checked against the selected date. The invoice will appear in the report for that date. No historical inventory ledger is reconstructed.

Open a receipt and choose Edit / return. Reduce a quantity or remove an item and save. Existing lines keep the prices and costs saved when sold. This changes the invoice in place and adjusts current stock. Full cancellation requires the eight-character invoice number and retains the cancelled invoice. Payments and refunds are handled separately.

## Excel export

Export Excel uses both dates currently entered, including the end date. Sales sheets use the bill date. Master Stock uses purchase date and excludes undated batches. Stock quantities show the current balance. Export Excel creates one workbook with six tabs. Patient Bill follows the supplied ten-column layout, oldest first. Each active invoice shows the patient details once and its red total on the last medicine. The MRP column uses the billed unit rate before discount. Sale Register repeats the patient details on every line for filtering. Bill Summary lists all medicines together for each invoice. Cancelled invoices remain in Sale Register and Bill Summary. Master Stock includes archived batches. Medicine Sales and Monthly Summary exclude cancelled bills. The workbook contains patient information. Store it privately.
# Aushadhi-Application
# Aushadhi-Application
