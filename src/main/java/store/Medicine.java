package store;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name="med_stock")
public class Medicine {
    @Id @Column(length=36) public String id;
    @Column(name="sale_type",length=20) public String saleType;
    @Column(name="bottle_ml") public Integer bottleMl;
    @Column(nullable=false,length=120) public String name;
    @Column(length=120) public String maker;
    @Column(nullable=false,length=60) public String batch;
    @Column(nullable=false) public LocalDate expiry;
    @Column(nullable=false) public int qty;
    @Column(nullable=false,precision=12,scale=2) public BigDecimal price;
    @Column(nullable=false,precision=12,scale=2) public BigDecimal cost;
    @Version public Integer revision;
    @Column(nullable=false) public int active=1;
    public LocalDate purchaseDate;
    @Column(precision=15,scale=4) public BigDecimal tabletGrams;
    @Column(precision=15,scale=4) public BigDecimal purchaseGrams;
    public Integer purchaseQty;
    public Integer openingStock;
    @Column(precision=12,scale=2) public BigDecimal packMrp;
    @Column(precision=12,scale=2) public BigDecimal purchaseRateGst;
    @Column(precision=12,scale=2) public BigDecimal purchaseRate;
    @Transient public Integer received;
}
