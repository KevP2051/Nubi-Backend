package com.numi.modules.budget.entity;

import com.numi.common.domain.BaseEntity;
import com.numi.modules.user.entity.User;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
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
@Table(name = "budgets")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Budget extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Column(name = "period", nullable = false, updatable = false)
    private LocalDate period;

    @Column(name = "total_limit", precision = 19, scale = 4)
    private BigDecimal totalLimit;

    @Column(name = "notes", columnDefinition = "text")
    private String notes;

    @OneToMany(mappedBy = "budget", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @Builder.Default
    private List<BudgetCategoryLimit> categoryLimits = new ArrayList<>();

    public YearMonth yearMonth() {
        return YearMonth.from(period);
    }

    
    public BigDecimal sumOfCategoryLimits() {
        return categoryLimits.stream()
                .map(BudgetCategoryLimit::getLimitAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public void addLimit(BudgetCategoryLimit limit) {
        categoryLimits.add(limit);
        limit.setBudget(this);
    }

    public void removeLimit(BudgetCategoryLimit limit) {
        categoryLimits.remove(limit);
        limit.setBudget(null);
    }
}
