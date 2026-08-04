package com.numi.modules.planning.entity;

import com.numi.common.domain.BaseEntity;
import com.numi.common.enums.TransactionType;
import com.numi.modules.user.entity.User;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "monthly_plans")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MonthlyPlan extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Column(name = "period", nullable = false, updatable = false)
    private LocalDate period;

    @Column(name = "expected_income", nullable = false, precision = 19, scale = 4)
    @Builder.Default
    private BigDecimal expectedIncome = BigDecimal.ZERO;

    @Column(name = "expected_expense", nullable = false, precision = 19, scale = 4)
    @Builder.Default
    private BigDecimal expectedExpense = BigDecimal.ZERO;

    @Column(name = "expected_savings", nullable = false, precision = 19, scale = 4)
    @Builder.Default
    private BigDecimal expectedSavings = BigDecimal.ZERO;

    @Column(name = "notes", columnDefinition = "text")
    private String notes;

    @OneToMany(mappedBy = "plan", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("type, expectedAmount DESC")
    @Builder.Default
    private List<MonthlyPlanItem> items = new ArrayList<>();

    public YearMonth yearMonth() {
        return YearMonth.from(period);
    }

    public BigDecimal projectedBalance() {
        return expectedIncome.subtract(expectedExpense);
    }

    public BigDecimal plannedItems(TransactionType type) {
        return items.stream()
                .filter(i -> i.getType() == type)
                .map(MonthlyPlanItem::getExpectedAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public void raiseTotalsToItems() {
        expectedIncome = expectedIncome.max(plannedItems(TransactionType.INCOME));
        expectedExpense = expectedExpense.max(plannedItems(TransactionType.EXPENSE));
    }

    public void addItem(MonthlyPlanItem item) {
        items.add(item);
        item.setPlan(this);
    }

    public void removeItem(MonthlyPlanItem item) {
        items.remove(item);
        item.setPlan(null);
    }
}
