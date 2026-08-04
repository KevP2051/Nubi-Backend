package com.numi.modules.savings.entity;

import com.numi.common.domain.BaseEntity;
import com.numi.modules.user.entity.User;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "savings_goals")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SavingsGoal extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "description", length = 255)
    private String description;

    @Column(name = "target_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal targetAmount;

    @Column(name = "target_date")
    private LocalDate targetDate;

    @Column(name = "icon", nullable = false, length = 50)
    @Builder.Default
    private String icon = "piggy-bank";

    @Column(name = "color", nullable = false, length = 7)
    @Builder.Default
    private String color = "#009688";

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    @Builder.Default
    private GoalStatus status = GoalStatus.ACTIVE;

    @Column(name = "completed_at")
    private Instant completedAt;

    @OneToMany(mappedBy = "goal", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @Builder.Default
    private List<SavingsContribution> contributions = new ArrayList<>();

    public boolean isActive() {
        return status == GoalStatus.ACTIVE;
    }

    public void markCompleted() {
        this.status = GoalStatus.COMPLETED;
        this.completedAt = Instant.now();
    }

    public void reopen() {
        this.status = GoalStatus.ACTIVE;
        this.completedAt = null;
    }

    public void addContribution(SavingsContribution contribution) {
        contributions.add(contribution);
        contribution.setGoal(this);
    }
}
