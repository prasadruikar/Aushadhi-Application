package store;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.io.Serializable;
import java.util.Objects;

@Entity
@Table(name="med_line")
public class BillLine {
    @Embeddable
    public static class Key implements Serializable {
        @Column(name="bill_id",length=36) String billId;
        @Column(name="medicine",length=36) String medicineId;
        public boolean equals(Object other) {
            return other instanceof Key key && Objects.equals(billId,key.billId)
                && Objects.equals(medicineId,key.medicineId);
        }
        public int hashCode() { return Objects.hash(billId,medicineId); }
    }

    @EmbeddedId Key id;
    @MapsId("billId") @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="bill_id") PatientBill bill;
    @MapsId("medicineId") @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="medicine") Medicine medicine;

    // Snapshot the batch and prices so later inventory edits preserve the invoice.
    @Column(name="sale_type",length=20) public String saleType;
    @Column(name="bottle_ml") public Integer bottleMl;
    @Column(nullable=false,length=120) String name;
    @Column(nullable=false,length=60) String batch;
    @Column(nullable=false) LocalDate expiry;
    @Column(nullable=false) int qty;
    @Column(nullable=false,precision=12,scale=2) BigDecimal price;
    @Column(nullable=false,precision=12,scale=2) BigDecimal cost;
    @Column(precision=20,scale=2) BigDecimal discount;
    @Column(name="standard_discount") Integer standardDiscount;
    @Column(name="extra_percent",precision=5,scale=2) BigDecimal extraPercent;
}
