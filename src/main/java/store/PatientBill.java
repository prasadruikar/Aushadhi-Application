package store;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name="med_bill",indexes=@Index(name="idx_med_bill_issued",columnList="issued"))
public class PatientBill {
    @Id @Column(length=36) String id;
    @Column(nullable=false,length=120) String patient;
    @Column(length=20) String phone;
    @Column(length=40) String opd;
    @Column(nullable=false,length=20) String payment;
    @Column(nullable=false) LocalDateTime issued;
    @Column(name="deleted_at") LocalDateTime deletedAt;
    @Column(name="edit_version") Integer editVersion;
}
