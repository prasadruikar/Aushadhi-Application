package store;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;

@SpringBootApplication(proxyBeanMethods = false)
@RestController
public class Application {
    public static void main(String[] args) throws java.io.IOException {
        if (Arrays.asList(args).contains("--set-login")) {
            LoginSettings.configure();
            return;
        }
        SpringApplication.run(Application.class, args);
    }

    private final JdbcTemplate db;

    Application(JdbcTemplate db) {
        this.db = db;
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http) throws Exception {
        return http
                .authorizeHttpRequests(
                        a -> a.requestMatchers("/login.html", "/style.css", "/token", "/login.js").permitAll()
                                .anyRequest().authenticated())
                .formLogin(f -> f.loginPage("/login.html").loginProcessingUrl("/login")
                        .defaultSuccessUrl("/", true).failureUrl("/login.html?error").permitAll())
                .logout(l -> l.logoutSuccessUrl("/login.html")).build();
    }

    @GetMapping("/token")
    Map<String, String> token(CsrfToken csrf) {
        return Map.of("token", csrf.getToken());
    }

    @jakarta.persistence.PersistenceContext
    jakarta.persistence.EntityManager em;

    record Item(String id, int qty, Integer revision, BigDecimal extraPercent, Boolean standardDiscount) {
    }

    record Order(String id, String patient, String phone, String opd, String payment, List<Item> items,
            LocalDate billDate, Integer version) {
    }

    record Line(String id, BigDecimal extraPercent, boolean standardDiscount, String name, String batch,
            LocalDate expiry, int qty, BigDecimal price, BigDecimal cost, BigDecimal discount, String saleType,
            Integer bottleMl) {
    }

    record Bill(String id, String patient, String phone, String opd, String payment, LocalDateTime issued, int version,
            List<Line> lines) {
    }

    static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    static void check(boolean ok, String message) {
        if (!ok)
            throw new IllegalArgumentException(message);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<?> invalid(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
    }

    static boolean valid(String s, int max) {
        return s != null && !s.isBlank() && s.length() <= max;
    }

    static boolean money(BigDecimal n) {
        return n != null && n.signum() >= 0 && n.scale() <= 2 && n.compareTo(BigDecimal.valueOf(100000000)) < 0;
    }

    @GetMapping("/api/stock")
    List<Medicine> stock() {
        return em.createQuery("select m from Medicine m where m.active=1 order by lower(m.name),m.expiry",
                Medicine.class).getResultList();
    }

    @PostMapping("/api/stock")
    @Transactional
    void save(@RequestBody Medicine m) {
        check(valid(m.name, 120), "Enter a medicine name (up to 120 characters).");
        check(valid(m.batch, 60), "Enter a batch number (up to 60 characters).");
        check(m.maker == null || m.maker.length() <= 120, "Manufacturer must be at most 120 characters.");
        check(m.expiry != null, "Enter an expiry date.");
        check(m.purchaseDate == null || !m.purchaseDate.isAfter(m.expiry),
                "Expiry date must be on or after the purchase date.");
        check(m.received != null && m.received >= 0 && m.received <= 999999999,
                "Enter purchased stock, or zero for an edit.");
        check(money(m.purchaseRate), "Enter a valid purchase rate.");
        check(money(m.purchaseRateGst), "Enter the purchase price with GST.");
        check(money(m.packMrp), "Enter the product MRP.");
        m.cost = m.purchaseRateGst;
        check(m.tabletGrams == null || m.tabletGrams.signum() > 0,
                "Tablet weight must be positive. Leave it blank for non-tablets.");
        check(m.purchaseGrams == null || m.purchaseGrams.signum() >= 0, "Purchased weight cannot be negative.");
        String range = " must be between 0 and 99999999.99 with at most two decimal places.";
        check(money(m.price), "Selling price" + range);
        check(money(m.cost), "Unit cost" + range);
        check(m.packMrp == null || money(m.packMrp), "Pack MRP" + range);
        check(m.purchaseRateGst == null || money(m.purchaseRateGst), "Purchase including GST" + range);
        if (m.saleType == null)
            m.saleType = "TABLET";
        check(Set.of("TABLET", "OIL_LOOSE", "OIL_BOTTLE", "SYRUP_BOTTLE").contains(m.saleType),
                "Choose a medicine type.");
        if (m.saleType.endsWith("_BOTTLE"))
            check(m.bottleMl != null && m.bottleMl > 0 && m.bottleMl <= 1000000, "Enter the bottle size in whole mL.");
        else
            m.bottleMl = null;
        m.name = m.name.trim();
        m.batch = m.batch.trim();
        m.active = 1;
        if (m.id == null) {
            check(db.queryForObject(
                    "select count(*) from med_stock where active=1 and lower(name)=lower(?) and lower(batch)=lower(?)",
                    Integer.class, m.name, m.batch) == 0,
                    "This batch exists. Open it in Master stock to add a purchase.");
            m.openingStock = 0;
            m.qty = m.purchaseQty = m.received;
            m.id = UUID.randomUUID().toString();
            m.revision = null;
            em.persist(m);
        } else {
            Medicine current = em.find(Medicine.class, m.id, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
            check(current != null && current.active == 1 && Objects.equals(current.revision, m.revision),
                    "Stock changed. Reload before editing.");
            if (!Objects.equals(current.saleType, m.saleType) || !Objects.equals(current.bottleMl, m.bottleMl)) {
                boolean legacyTablet = current.saleType == null && m.saleType.equals("TABLET");
                check(legacyTablet || db.queryForObject("select count(*) from med_line where medicine=?", Integer.class,
                        m.id) == 0,
                        "This batch has sales. Add a new batch to change its unit or bottle size.");
            }
            check(current.qty <= 999999999 - m.received, "Total stock exceeds the allowed quantity.");
            m.openingStock = current.qty;
            m.purchaseQty = m.received;
            m.qty = current.qty + m.received;
            em.merge(m);
        }
    }

    @DeleteMapping("/api/stock/{id}/{revision}")
    void delete(@PathVariable String id, @PathVariable int revision) {
        check(db.update("update med_stock set active=0 where id=? and revision=? and active=1", id, revision) == 1,
                "Stock changed. Reload first.");
    }

    @PostMapping("/api/bills")
    @Transactional
    Map<String, String> sell(@RequestBody Order order) {
        return writeBill(order, false);
    }

    @PutMapping("/api/bills/{id}")
    @Transactional
    Map<String, String> editBill(@PathVariable String id, @RequestBody Order order) {
        check(id.equals(order.id), "Invoice number mismatch.");
        return writeBill(order, true);
    }

    private Map<String, String> writeBill(Order order, boolean editing) {
        check(valid(order.patient, 120), "Enter a patient name of up to 120 characters.");
        check(order.opd == null || order.opd.length() <= 40, "OPD number must be at most 40 characters.");
        String phone = order.phone == null ? "" : order.phone.replaceAll("[\\p{Zs}\\p{Pd}().]", "");
        check(phone.isEmpty() || phone.length() <= 20 && phone.matches("[+]?[0-9]+"),
                "Enter a phone number with digits and an optional leading +, or leave Phone blank.");
        check(order.payment != null && Set.of("Cash", "UPI", "Card").contains(order.payment),
                "Choose Cash, UPI or Card for payment.");
        check(order.items != null && !order.items.isEmpty(), "Add a medicine before creating the bill.");
        check(order.items.size() <= 100, "A bill can contain at most 100 medicine batches.");
        check(order.id != null && UUID.fromString(order.id).toString().equals(order.id), "Invalid bill number.");
        var now = LocalDateTime.now(INDIA);
        LocalDate date = order.billDate == null ? now.toLocalDate() : order.billDate;
        check(!date.isAfter(now.toLocalDate()), "Bill date cannot be in the future.");
        Map<String, Line> previous = new HashMap<>();
        if (editing) {
            check(order.version != null && db.update(
                    "update med_bill set patient=?,phone=?,opd=?,payment=?,edit_version=coalesce(edit_version,0)+1 where id=? and deleted_at is null and coalesce(edit_version,0)=?",
                    order.patient.trim(), phone, order.opd, order.payment, order.id, order.version) == 1,
                    "The bill changed or was cancelled. Reopen it before editing.");
            Bill before = bills(null, order.id, null, null, 0).get(0);
            for (Line line : before.lines)
                previous.put(line.id, line);
            db.update("update med_bill set issued=? where id=?",
                    java.sql.Timestamp.valueOf(date.atTime(before.issued.toLocalTime())), order.id);
        } else {
            db.update("insert into med_bill(id,patient,phone,opd,issued,payment,edit_version) values(?,?,?,?,?,?,0)",
                    order.id, order.patient.trim(), phone, order.opd,
                    java.sql.Timestamp.valueOf(date.atTime(now.toLocalTime())), order.payment);
        }
        Map<String, Item> wanted = new HashMap<>();
        for (Item item : order.items)
            check(item != null && item.qty > 0 && item.id != null && wanted.put(item.id, item) == null,
                    "Use one positive quantity per batch.");
        // Consistent lock order for multi-batch sales and returns.
        var ids = new TreeSet<>(previous.keySet());
        ids.addAll(wanted.keySet());
        for (String id : ids) {
            Line old = previous.get(id);
            Item item = wanted.get(id);
            int q = item == null ? 0 : item.qty;
            int delta = q - (old == null ? 0 : old.qty);
            if (old != null && q > 0)
                check(!date.isAfter(old.expiry), "Bill date is after the original batch expiry.");
            if (delta > 0) {
                if (item.revision != null)
                    check(!db.queryForList("select revision from med_stock where id=? and revision=? for update",
                            Integer.class, id, item.revision).isEmpty(),
                            "Stock or pricing changed. Refresh the bill.");
                check(db.update(
                        "update med_stock set qty=qty-?,revision=revision+1 where id=? and active=1 and qty>=? and expiry>=?",
                        delta, id, delta, java.sql.Date.valueOf(date)) == 1,
                        "Insufficient stock or batch expired on the bill date.");
            } else if (delta < 0) {
                check(db.update("update med_stock set qty=qty+?,revision=revision+1 where id=? and qty<=?",
                        -delta, id, 999999999 + delta) == 1, "Cannot restore the original quantity.");
            }
            if (item == null) {
                db.update("delete from med_line where bill_id=? and medicine=?", order.id, id);
                continue;
            }
            boolean standard = item.standardDiscount != null ? item.standardDiscount
                    : old == null || old.standardDiscount;
            BigDecimal extra = item.extraPercent == null ? BigDecimal.ZERO : item.extraPercent;
            check(money(extra) && extra.compareTo(BigDecimal.valueOf(90)) <= 0,
                    "Extra discount must be 0 to 90% with at most two decimal places.");
            BigDecimal price = old == null
                    ? db.queryForObject("select price from med_stock where id=?", BigDecimal.class, id)
                    : old.price;
            BigDecimal discount = price.multiply(BigDecimal.valueOf(q))
                    .multiply((standard ? BigDecimal.TEN : BigDecimal.ZERO).add(extra))
                    .movePointLeft(2).setScale(2, java.math.RoundingMode.HALF_UP);
            if (old != null)
                db.update(
                        "update med_line set qty=?,discount=?,extra_percent=?,standard_discount=? where bill_id=? and medicine=?",
                        q, discount, extra, standard ? 1 : 0, order.id, id);
            else
                db.update(
                        "insert into med_line(bill_id,medicine,name,batch,expiry,qty,price,cost,discount,sale_type,bottle_ml,extra_percent,standard_discount) select ?,id,name,batch,expiry,?,price,cost,?,coalesce(sale_type,'TABLET'),bottle_ml,?,? from med_stock where id=?",
                        order.id, q, discount, extra, standard ? 1 : 0, id);
        }
        return Map.of("id", order.id);
    }

    @DeleteMapping("/api/bills/{id}")
    @Transactional
    void deleteBill(@PathVariable String id, @RequestBody Map<String, String> confirmation) {
        check(id.length() == 36 && id.substring(0, 8).equalsIgnoreCase(confirmation.get("number")),
                "Enter the eight-character invoice number to confirm.");
        // Claim the reversal before touching stock. Only one request can change this
        // row.
        check(db.update("update med_bill set deleted_at=? where id=? and deleted_at is null",
                java.sql.Timestamp.valueOf(LocalDateTime.now(INDIA)), id) == 1,
                "Bill missing or already deleted. Refresh the bill list.");
        var items = db.query("select medicine,qty from med_line where bill_id=? order by medicine",
                (r, i) -> new Item(r.getString("medicine"), r.getInt("qty"), null, null, null), id);
        check(!items.isEmpty(), "Missing bill items. No changes were made.");
        for (Item item : items) {
            check(item.qty > 0 && db.update("update med_stock set qty=qty+?,revision=revision+1 where id=? and qty<=?",
                    item.qty, item.id, 999999999 - item.qty) == 1,
                    "Cannot restore the original batch quantity. No changes were made.");
        }
    }

    @GetMapping("/api/bills/count")
    long countBills() {
        return db.queryForObject("select count(*) from med_bill where deleted_at is null", Long.class);
    }

    @GetMapping("/api/bills")
    List<Bill> bills(@RequestParam(required = false) String month, @RequestParam(required = false) String id,
            @RequestParam(required = false) LocalDate startDate, @RequestParam(required = false) LocalDate endDate,
            @RequestParam(defaultValue = "0") int page) {
        String filter = "";
        Object[] params = {};
        if (id != null) {
            filter = " where b.id=?";
            params = new Object[] { id };
        } else if (startDate != null || endDate != null) {
            check(startDate != null && endDate != null && !startDate.isAfter(endDate),
                    "Choose a valid start and end date.");
            filter = " where b.issued>=? and b.issued<?";
            params = new Object[] { java.sql.Timestamp.valueOf(startDate.atStartOfDay()),
                    java.sql.Timestamp.valueOf(endDate.plusDays(1).atStartOfDay()) };
        } else if (month != null) {
            var start = YearMonth.parse(month).atDay(1).atStartOfDay();
            filter = " where b.issued>=? and b.issued<?";
            params = new Object[] { java.sql.Timestamp.valueOf(start),
                    java.sql.Timestamp.valueOf(start.plusMonths(1)) };
        } else {
            check(page >= 0, "Invalid page.");
            filter = " where b.id in (select id from med_bill where deleted_at is null order by issued desc,id offset ? rows fetch next 10 rows only)";
            params = new Object[] { page * 10L };
        }
        return readBills(filter, params);
    }

    record Search(String term, int page) {
    }

    record Matches(long count, List<Bill> bills) {
    }

    // Keep patient identifiers out of request URLs and access logs.
    @PostMapping("/api/bills/search")
    Matches search(@RequestBody Search search) {
        check(valid(search.term, 120) && search.page >= 0, "Enter a patient name or OPD number.");
        String term = search.term.strip();
        String where = " from med_bill where deleted_at is null and "
                + "(instr(lower(patient),lower(?))>0 or instr(lower(opd),lower(?))>0)";
        long count = db.queryForObject("select count(*)" + where, Long.class, term, term);
        String filter = " where b.id in (select id" + where
                + " order by issued desc,id offset ? rows fetch next 10 rows only)";
        return new Matches(count, readBills(filter, term, term, search.page * 10L));
    }

    private List<Bill> readBills(String filter, Object... params) {
        Map<String, Bill> result = new LinkedHashMap<>();
        db.query(
                "select b.*,l.medicine,l.extra_percent,coalesce(l.standard_discount,1) standard_discount,l.name,l.batch,l.expiry,l.qty,l.price,l.cost,l.discount,l.sale_type,l.bottle_ml from med_bill b join med_line l on b.id=l.bill_id"
                        + filter + " and b.deleted_at is null order by b.issued desc,b.id,l.name",
                r -> {
                    String key = r.getString("id");
                    if (!result.containsKey(key))
                        result.put(key, new Bill(key, r.getString("patient"), r.getString("phone"), r.getString("opd"),
                                r.getString("payment"), r.getTimestamp("issued").toLocalDateTime(),
                                r.getInt("edit_version"), new ArrayList<>()));
                    result.get(key).lines.add(new Line(r.getString("medicine"), r.getBigDecimal("extra_percent"),
                            r.getInt("standard_discount") == 1, r.getString("name"), r.getString("batch"),
                            r.getDate("expiry").toLocalDate(),
                            r.getInt("qty"), r.getBigDecimal("price"), r.getBigDecimal("cost"),
                            r.getBigDecimal("discount"), r.getString("sale_type"),
                            r.getObject("bottle_ml", Integer.class)));
                }, params);
        return List.copyOf(result.values());
    }
}
